#include "mount/mount_fs.hpp"

#include "utils.hpp"

#include <fcntl.h>
#include <sys/stat.h>
#include <sys/sysmacros.h>
#include <sys/wait.h>
#include <sys/xattr.h>
#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <stdexcept>

namespace sumhp::mount::fsutil {

const std::vector<std::string>& managed_partitions() {
    static const std::vector<std::string> partitions = {
        "system", "vendor", "product", "system_ext", "odm", "oem",
    };
    return partitions;
}

std::vector<std::string> managed_partitions(const std::vector<std::string>& extra) {
    auto partitions = managed_partitions();
    for (const auto& partition : extra) {
        if (!partition.empty() &&
            std::find(partitions.begin(), partitions.end(), partition) == partitions.end()) {
            partitions.push_back(partition);
        }
    }
    return partitions;
}

void mlog(const std::string& msg, logging::Level level) {
    logging::write(level, "mount", msg);
}

bool directory_is_opaque(const std::string& path, bool& opaque) {
    opaque = false;
    struct stat marker{};
    if (lstat((path + "/.replace").c_str(), &marker) == 0) {
        opaque = true;
        return true;
    }
    if (errno != ENOENT)
        return false;
    char value[8]{};
    const ssize_t count = lgetxattr(path.c_str(), "trusted.overlay.opaque", value, sizeof(value));
    if (count < 0) {
        if (errno == ENODATA || errno == EOPNOTSUPP)
            return true;
        mlog("read opaque attribute " + path + ": " + std::strerror(errno), logging::Level::Error);
        return false;
    }
    opaque = count == 1 && value[0] == 'y';
    return true;
}

bool stat_is_whiteout(const std::string& path, const struct stat& st, bool& whiteout) {
    whiteout = S_ISCHR(st.st_mode) && st.st_rdev == makedev(0, 0);
    if (S_ISREG(st.st_mode) && st.st_size == 0) {
        const ssize_t count = lgetxattr(path.c_str(), "trusted.overlay.whiteout", nullptr, 0);
        if (count >= 0)
            whiteout = true;
        else if (errno != ENODATA && errno != EOPNOTSUPP) {
            mlog("read whiteout attribute " + path + ": " + std::strerror(errno),
                 logging::Level::Error);
            return false;
        }
    }
    return true;
}

bool path_is_whiteout(const std::string& path, bool& whiteout) {
    whiteout = false;
    struct stat st{};
    return lstat(path.c_str(), &st) == 0 && stat_is_whiteout(path, st, whiteout);
}

namespace {
[[noreturn]] void scan_error(const std::string& message) {
    mlog(message, logging::Level::Error);
    throw std::runtime_error(message);
}
}  // namespace

NType type_from_lstat(const std::string& path, const struct stat& st) {
    bool whiteout = false;
    if (!stat_is_whiteout(path, st, whiteout))
        scan_error("cannot read whiteout metadata: " + path);
    if (whiteout)
        return NType::Whiteout;
    if (S_ISDIR(st.st_mode))
        return NType::Directory;
    if (S_ISLNK(st.st_mode))
        return NType::Symlink;
    if (S_ISREG(st.st_mode))
        return NType::Regular;
    scan_error("unsupported module entry: " + path);
}

std::string decode_mount_path(const std::string& input) {
    std::string out;
    for (size_t i = 0; i < input.size(); ++i) {
        if (input[i] == '\\' && i + 3 < input.size() && input[i + 1] >= '0' &&
            input[i + 1] <= '3' && input[i + 2] >= '0' && input[i + 2] <= '7' &&
            input[i + 3] >= '0' && input[i + 3] <= '7') {
            out += static_cast<char>(((input[i + 1] - '0') * 64) + ((input[i + 2] - '0') * 8) +
                                     input[i + 3] - '0');
            i += 3;
        } else {
            out += input[i];
        }
    }
    return out;
}

bool run_in_init_mount_ns(const std::function<bool()>& fn) {
    const pid_t pid = fork();
    if (pid < 0) {
        mlog("fork failed: " + std::string(std::strerror(errno)), logging::Level::Error);
        return false;
    }
    if (pid == 0) {
        if (!ksud::switch_mnt_ns(1)) {
            mlog("enter init mount namespace failed", logging::Level::Error);
            _exit(2);
        }
        bool ok = false;
        try {
            ok = fn();
        } catch (...) {
            ok = false;
        }
        _exit(ok ? 0 : 1);
    }
    int status = 0;
    pid_t waited;
    do {
        waited = waitpid(pid, &status, 0);
    } while (waited < 0 && errno == EINTR);
    return waited == pid && WIFEXITED(status) && WEXITSTATUS(status) == 0;
}

bool run_in_init_mount_ns(const std::function<bool()>& fn, std::string& error) {
    // Keep the reply below PIPE_BUF: the existing helper waits for its child
    // before this parent reads, so the complete reply must fit without blocking.
    struct Reply {
        int error;
        char message[1024];
    } reply = {};
    static_assert(sizeof(Reply) <= PIPE_BUF);
    int channel[2];
    if (pipe2(channel, O_CLOEXEC) != 0) {
        error = "create namespace result pipe: " + std::string(std::strerror(errno));
        return false;
    }
    error.clear();
    errno = 0;
    const bool ok = run_in_init_mount_ns([&]() {
        close(channel[0]);
        errno = 0;
        const bool child_ok = fn();
        if (!child_ok)
            reply.error = errno ? errno : EIO;
        const auto length = std::min(error.size(), sizeof(reply.message) - 1);
        std::memcpy(reply.message, error.data(), length);
        const char* cursor = reinterpret_cast<const char*>(&reply);
        std::size_t remaining = sizeof(reply);
        while (remaining) {
            const auto written = write(channel[1], cursor, remaining);
            if (written < 0 && errno == EINTR)
                continue;
            if (written <= 0)
                break;
            cursor += written;
            remaining -= static_cast<std::size_t>(written);
        }
        close(channel[1]);
        return child_ok;
    });
    const int namespace_error = errno;
    close(channel[1]);
    char* cursor = reinterpret_cast<char*>(&reply);
    std::size_t received = 0;
    while (received < sizeof(reply)) {
        const auto count = read(channel[0], cursor + received, sizeof(reply) - received);
        if (count < 0 && errno == EINTR)
            continue;
        if (count <= 0)
            break;
        received += static_cast<std::size_t>(count);
    }
    close(channel[0]);
    if (ok && received == sizeof(reply) && reply.error == 0)
        return true;
    int failure = namespace_error ? namespace_error : EIO;
    if (received == sizeof(reply) && reply.error)
        failure = reply.error;
    errno = failure;
    error = received == sizeof(reply) && reply.message[0]
                ? std::string(reply.message)
                : "failed to run managed operation in init mount namespace";
    return false;
}

std::string partition_mount_point(const std::string& partition) {
    if (partition == "system") {
        return "/system";
    }
    return "/" + partition;
}

}  // namespace sumhp::mount::fsutil
