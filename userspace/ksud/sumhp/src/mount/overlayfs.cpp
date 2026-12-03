#include "mount/overlayfs.hpp"
#include "core/runtime.hpp"

#include "mount/backend.hpp"
#include "mount/mount_fs.hpp"
#include "mount/partition_alias.hpp"
#include "mount/storage.hpp"
#include "sumhp/sumh_client.hpp"
#include "uapi/sumh.h"

#include <dirent.h>
#include <fcntl.h>
#include <sys/mount.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cstddef>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <map>
#include <memory>
#include <optional>
#include <sstream>
#include <stdexcept>
#include <string>
#include <utility>
#include <vector>

// The new mount API (fsopen/fsconfig/fsmount/move_mount). bionic doesn't wrap
// these at our minSdk, so invoke them by number; the values are stable across
// the generic syscall table (arm64/x86_64).
#ifndef __NR_fsopen
#define __NR_fsopen 430
#endif
#ifndef __NR_fsconfig
#define __NR_fsconfig 431
#endif
#ifndef __NR_fsmount
#define __NR_fsmount 432
#endif
#ifndef __NR_move_mount
#define __NR_move_mount 429
#endif
#ifndef __NR_open_tree
#define __NR_open_tree 428
#endif

#ifndef MNT_DETACH
#define MNT_DETACH 2
#endif
#ifndef AT_RECURSIVE
#define AT_RECURSIVE 0x8000
#endif

namespace sumhp::mount::overlay {

namespace fs = std::filesystem;
using fsutil::mlog;

static constexpr unsigned kFsopenCloexec = 0x00000001u;
static constexpr unsigned kFsconfigSetString = 1u;
static constexpr unsigned kFsconfigCmdCreate = 6u;
static constexpr unsigned kFsmountCloexec = 0x00000001u;
static constexpr unsigned kMoveMountEmptyPath = 0x00000004u;
static constexpr unsigned kOpenTreeClone = 0x00000001u;    // OPEN_TREE_CLONE
static constexpr unsigned kOpenTreeCloexec = 0x00080000u;  // OPEN_TREE_CLOEXEC (== O_CLOEXEC)

namespace {
int sys_fsopen(const char* fsname, unsigned flags) {
    return static_cast<int>(syscall(__NR_fsopen, fsname, flags));
}
int sys_open_tree(int dfd, const char* path, unsigned flags) {
    return static_cast<int>(syscall(__NR_open_tree, dfd, path, flags));
}
int sys_fsconfig(int fd, unsigned cmd, const char* key, const char* value, int aux) {
    return static_cast<int>(syscall(__NR_fsconfig, fd, cmd, key, value, aux));
}
int sys_fsmount(int fd, unsigned flags, unsigned attr) {
    return static_cast<int>(syscall(__NR_fsmount, fd, flags, attr));
}
int sys_move_mount(int from_fd, const char* from, int to_fd, const char* to, unsigned flags) {
    return static_cast<int>(syscall(__NR_move_mount, from_fd, from, to_fd, to, flags));
}
}  // namespace

struct AttachedMount {
    std::string path;
    bool registered = false;
    bool overlay = true;
    fsutil::MountRecord identity;
};

namespace {
bool record_mount(const std::string& target, std::vector<AttachedMount>& attached,
                  bool register_path = true, bool overlay = true) {
    attached.push_back({target, false, overlay, {}});
    if (!fsutil::capture_mount_identity(target, attached.back().identity)) {
        mlog("overlay: cannot identify attached mount " + target, logging::Level::Error);
        return false;
    }
    if (!register_path)
        return true;
    attached.back().registered = fsutil::register_umount(target);
    return attached.back().registered;
}

bool starts_with(const std::string& s, const std::string& prefix) {
    return s.size() >= prefix.size() && s.compare(0, prefix.size(), prefix) == 0;
}
}  // namespace

struct LayerSelection {
    std::vector<std::string> dirs;
    bool include_stock = true;
};

namespace {
bool select_layers(const std::vector<std::string>& roots, const std::string& relative,
                   LayerSelection& selected) {
    selected = {};
    std::vector<std::string> components;
    for (const auto& component : fs::path(relative).relative_path())
        components.push_back(component.string());
    for (const auto& root : roots) {
        std::string path = root;
        bool present = true;
        bool cutoff = false;
        for (size_t i = 0;; ++i) {
            struct stat st{};
            if (lstat(path.c_str(), &st) != 0) {
                if (errno != ENOENT && errno != ENOTDIR)
                    return false;
                present = false;
                break;
            }
            if (!S_ISDIR(st.st_mode)) {
                cutoff = true;
                present = false;
                break;
            }
            bool opaque = false;
            if (!fsutil::directory_is_opaque(path, opaque))
                return false;
            cutoff = cutoff || opaque;
            if (i == components.size())
                break;
            path += "/" + components[i];
        }
        if (present)
            selected.dirs.push_back(path);
        if (cutoff) {
            selected.include_stock = false;
            break;
        }
    }
    return true;
}

// Escape \ , and : inside a single lowerdir path for the classic mount(2)
// fallback, whose data string is parsed by the kernel option tokenizer
// (Hybrid Mount behaviour).
std::string escape_mount_option_value(const std::string& value) {
    std::string escaped;
    escaped.reserve(value.size());
    for (const char ch : value) {
        if (ch == '\\' || ch == ',' || ch == ':')
            escaped.push_back('\\');
        escaped.push_back(ch);
    }
    return escaped;
}

std::string join_layers(const std::vector<std::string>& layers, bool escape) {
    std::string joined;
    for (const auto& dir : layers) {
        if (!joined.empty())
            joined += ':';
        joined += escape ? escape_mount_option_value(dir) : dir;
    }
    return joined;
}

// Attach one OverlayFS mount at dest: fsopen first (no option-length limit),
// classic mount(2) as a fallback. Every published mount is registered with the
// kernel's managed-mount list so SUMH hides it from the filtered mountinfo
// view and detaches it consistently per app.
bool mount_overlay_core(const std::vector<std::string>& layers, const std::string& upperdir,
                        const std::string& workdir, const std::string& dest,
                        const std::string& source, std::vector<AttachedMount>& attached) {
    const bool writable =
        !upperdir.empty() && !workdir.empty() && fs::exists(upperdir) && fs::exists(workdir);

    const std::string lowerdir = join_layers(layers, false);
    const int fsfd = sys_fsopen("overlay", kFsopenCloexec);
    if (fsfd >= 0) {
        bool ok = sys_fsconfig(fsfd, kFsconfigSetString, "lowerdir", lowerdir.c_str(), 0) == 0;
        if (ok && writable) {
            ok = sys_fsconfig(fsfd, kFsconfigSetString, "upperdir", upperdir.c_str(), 0) == 0 &&
                 sys_fsconfig(fsfd, kFsconfigSetString, "workdir", workdir.c_str(), 0) == 0;
        }
        if (ok) {
            ok = sys_fsconfig(fsfd, kFsconfigSetString, "source", source.c_str(), 0) == 0;
        }
        if (ok) {
            ok = sys_fsconfig(fsfd, kFsconfigCmdCreate, nullptr, nullptr, 0) == 0;
        }
        const int mfd = ok ? sys_fsmount(fsfd, kFsmountCloexec, 0) : -1;
        if (mfd >= 0) {
            const bool moved =
                sys_move_mount(mfd, "", AT_FDCWD, dest.c_str(), kMoveMountEmptyPath) == 0;
            close(mfd);
            close(fsfd);
            if (moved) {
                return record_mount(dest, attached);
            }
        } else {
            close(fsfd);
        }
    }

    std::string data = "lowerdir=" + join_layers(layers, true);
    if (writable) {
        data += ",upperdir=" + escape_mount_option_value(upperdir) +
                ",workdir=" + escape_mount_option_value(workdir);
    }
    if (::mount(source.c_str(), dest.c_str(), "overlay", 0, data.c_str()) == 0) {
        return record_mount(dest, attached);
    }
    mlog("overlay: mount " + dest + " failed: " + std::strerror(errno), logging::Level::Error);
    return false;
}

// Mount an overlay at dest: selected module layers over lowest, with an optional
// writable upper/work layer. Past kMaxOverlayLayers layers the low-priority tail
// collapses into intermediate staging overlays first, keeping one mount within
// the kernel's practical layer budget and the classic mount(2) fallback within
// a page (Hybrid Mount MAX_LAYERS behaviour).
bool mount_overlayfs(LayerSelection selected, const std::string& lowest,
                     const std::string& upperdir, const std::string& workdir,
                     const std::string& dest, const std::string& source,
                     const std::string& staging_root, std::vector<AttachedMount>& attached) {
    static constexpr std::size_t kMaxOverlayLayers = 64;

    if (selected.dirs.empty())
        return false;
    const bool include_stock = selected.include_stock;
    std::vector<std::string> layers = std::move(selected.dirs);
    if (include_stock) {
        layers.push_back(lowest);
    } else if (layers.size() == 1) {
        // A read-only OverlayFS mount needs at least two lower directories.
        const auto empty = (runtime_data_dir() / "run" / "overlay_empty").string();
        if (!fsutil::prepare_empty_mountpoint(empty))
            return false;
        layers.push_back(empty);
    }
    static std::atomic<unsigned long> staging_sequence{0};
    while (layers.size() > kMaxOverlayLayers) {
        const std::size_t split = layers.size() - (kMaxOverlayLayers - 1);
        const std::vector<std::string> tail(layers.begin() + static_cast<std::ptrdiff_t>(split),
                                            layers.end());
        layers.resize(split);
        const std::string staging =
            staging_root + "/staging_" +
            std::to_string(staging_sequence.fetch_add(1, std::memory_order_relaxed));
        if (!fsutil::prepare_empty_mountpoint(staging)) {
            mlog("overlay: staging mountpoint " + staging + " failed", logging::Level::Error);
            return false;
        }
        if (!mount_overlay_core(tail, "", "", staging, source, attached)) {
            mlog("overlay: staging collapse failed for " + dest, logging::Level::Error);
            return false;
        }
        layers.push_back(staging);
    }
    return mount_overlay_core(layers, upperdir, workdir, dest, source, attached);
}

// Re-establish a (possibly overlay-shadowed) sub-mount onto dst. open_tree clones
// the source mount tree recursively and move_mount attaches it, faithfully
// reproducing sub-mounts even when the source path is shadowed by an overlay;
// fall back to a classic recursive bind if the new mount API is unavailable.
// The re-established bind is registered with the kernel's managed-mount list so
// SUMH hides it from the filtered mountinfo view (Hybrid Mount registers child
// binds for try-umount too); it is not an overlay superblock, so xattr hiding
// and the overlay journal exclude it.
bool rbind_mount(const std::string& src, const std::string& dst,
                 std::vector<AttachedMount>& attached) {
    const int tree =
        sys_open_tree(AT_FDCWD, src.c_str(), kOpenTreeClone | kOpenTreeCloexec | AT_RECURSIVE);
    if (tree >= 0) {
        const bool ok = sys_move_mount(tree, "", AT_FDCWD, dst.c_str(), kMoveMountEmptyPath) == 0;
        close(tree);
        if (ok) {
            return record_mount(dst, attached, true, false);
        }
    }
    return ::mount(src.c_str(), dst.c_str(), nullptr, MS_BIND | MS_REC, nullptr) == 0 &&
           record_mount(dst, attached, true, false);
}

// Snapshot after Magic Mount/storage setup and before publishing overlays. The
// plan uses disjoint depth-1 partition leaves, so mounting one leaf cannot add
// stock children to another. A sorted index avoids reparsing mountinfo for each
// leaf; each lookup visits only that leaf's child mounts.
struct MountPointIndex {
private:
    std::vector<std::string> paths;
    bool complete = false;

public:
    explicit MountPointIndex(std::istream& in) {
        if (!in)
            return;
        std::string line;
        while (std::getline(in, line)) {
            size_t begin = 0;
            size_t end = 0;
            for (int field = 0; field < 5; ++field) {
                begin = line.find_first_not_of(" \t", end);
                if (begin == std::string::npos)
                    break;
                end = line.find_first_of(" \t", begin);
                if (field == 4) {
                    paths.push_back(fsutil::decode_mount_path(line.substr(begin, end - begin)));
                    break;
                }
                if (end == std::string::npos)
                    break;
            }
        }
        std::sort(paths.begin(), paths.end());
        paths.erase(std::unique(paths.begin(), paths.end()), paths.end());
        complete = in.eof() && !in.bad();
    }

    [[nodiscard]] bool valid() const { return complete; }

    // Mount points strictly below root, with parents preceding descendants.
    [[nodiscard]] std::vector<std::string> children(const std::string& root) const {
        const std::string prefix = root + "/";
        const auto first = std::lower_bound(paths.begin(), paths.end(), prefix);
        auto last = first;
        while (last != paths.end() && starts_with(*last, prefix))
            ++last;
        return {first, last};
    }
};

std::optional<MountPointIndex> read_mount_points() {
    std::ifstream mountinfo("/proc/self/mountinfo");
    MountPointIndex mount_points(mountinfo);
    if (!mount_points.valid()) {
        mlog("overlay: cannot read complete stock mount snapshot", logging::Level::Error);
        return std::nullopt;
    }
    return mount_points;
}

// Re-establish a sub-mount that the root overlay just shadowed: overlay the
// modules that touch it on top of the stock content, or bind the stock back.
// A child overlay the kernel refuses falls back to the native stock bind
// instead of failing the whole leaf (Hybrid Mount behaviour): kernels seen in
// the field reject a pre-existing child mount as a lower layer (e.g. an f2fs
// EINVAL through both mount paths).
bool mount_overlay_child(const std::string& mount_point, const std::string& relative,
                         const std::vector<std::string>& module_roots, const std::string& stock,
                         const std::string& source, const std::string& staging_root,
                         std::vector<AttachedMount>& attached) {
    LayerSelection selected;
    if (!select_layers(module_roots, relative, selected))
        return false;
    if (selected.dirs.empty())
        return !selected.include_stock || rbind_mount(stock, mount_point, attached);
    if (mount_overlayfs(std::move(selected), stock, "", "", mount_point, source, staging_root,
                        attached))
        return true;
    mlog("overlay: child " + mount_point + " overlay failed; restoring native subtree",
         logging::Level::Warning);
    return rbind_mount(stock, mount_point, attached);
}

// Overlay module_roots over the stock partition at root, then re-overlay every
// sub-mount the root overlay shadowed. The stock layer is the pre-overlay root,
// reached as "." after chdir (the cwd stays pinned to it once root is covered).
bool mount_overlay(const std::string& root, const std::vector<std::string>& module_roots,
                   const std::string& upperdir, const std::string& workdir,
                   const std::string& source, std::vector<AttachedMount>& attached,
                   const MountPointIndex& mount_points) {
    mlog("overlay: " + root);
    if (chdir(root.c_str()) != 0) {
        mlog("overlay: chdir " + root + " failed: " + std::strerror(errno), logging::Level::Error);
        return false;
    }
    const std::string stock = ".";
    LayerSelection selected;
    if (!select_layers(module_roots, "", selected))
        return false;

    const bool include_stock = selected.include_stock;
    const std::string staging_root = (runtime_data_dir() / "run" / "overlay_staging").string();
    if (!mount_overlayfs(std::move(selected), stock, upperdir, workdir, root, source, staging_root,
                         attached)) {
        return false;
    }
    if (!include_stock)
        return true;
    for (const auto& mp : mount_points.children(root)) {
        const std::string relative = mp.substr(root.size());
        const std::string stock_child = stock + relative;
        struct stat visible{};
        struct stat original{};
        if (lstat(mp.c_str(), &visible) != 0) {
            if (errno == ENOENT || errno == ENOTDIR)
                continue;
            return false;
        }
        if (lstat(stock_child.c_str(), &original) != 0) {
            if (errno == ENOENT || errno == ENOTDIR)
                continue;
            return false;
        }
        if ((visible.st_mode & S_IFMT) != (original.st_mode & S_IFMT) ||
            (!S_ISDIR(visible.st_mode) && !S_ISREG(visible.st_mode))) {
            continue;
        }
        // A sub-mount that cannot be re-established is skipped with a warning;
        // the root overlay still serves the subtree's module content (Hybrid
        // Mount behaviour). It must not take the whole leaf down.
        if (!mount_overlay_child(mp, relative, module_roots, stock_child, source, staging_root,
                                 attached)) {
            mlog(std::string("overlay: child ")
                     .append(mp)
                     .append(" failed and could not be restored; skipping"),
                 logging::Level::Warning);
            continue;
        }
    }
    return true;
}

// True if name is a managed partition other than "system" (vendor/product/...).
// These appear under a module's system/ tree and remap to /<name>.
bool is_sub_partition(const std::string& name, const std::vector<std::string>& parts) {
    return std::any_of(parts.begin(), parts.end(),
                       [&name](const auto& part) { return part != "system" && part == name; });
}

// Record a leaf overlay op: target is the live stock dir to overlay, layer is a
// module's content for it. Reject unrepresentable targets before attaching mounts.
void add_leaf(std::map<std::string, std::vector<std::string>>& ops, const std::string& target,
              const std::string& layer) {
    struct stat st{};
    if (lstat(target.c_str(), &st) != 0 || !S_ISDIR(st.st_mode)) {
        const std::string error = "overlay: target must be an existing directory: " + target;
        mlog(error, logging::Level::Error);
        throw std::runtime_error(error);
    }
    ops[target].push_back(layer);
}

// Emit depth-1 leaves under a partition root: every subdirectory of subroot
// becomes an overlay at <mount>/<child>. The partition root itself is NEVER
// overlaid — doing so shadows its bind sub-mounts (e.g. /system/vendor, or
// /vendor's qcrild tree) and breaks the device. Deeper sub-mounts under a leaf
// are re-established at mount time by mount_overlay's child handling.
void plan_partition_root(std::map<std::string, std::vector<std::string>>& ops,
                         const std::string& subroot, const std::string& mount) {
    const std::unique_ptr<DIR, decltype(&closedir)> d(opendir(subroot.c_str()), closedir);
    if (!d) {
        return;
    }
    std::error_code ec;
    struct dirent* e;
    while ((e = readdir(d.get())) != nullptr) {
        if (std::strcmp(e->d_name, ".") == 0 || std::strcmp(e->d_name, "..") == 0) {
            continue;
        }
        const std::string layer = subroot + "/" + e->d_name;
        if (fs::is_directory(layer, ec)) {
            add_leaf(ops, mount + "/" + e->d_name, layer);
        }
    }
}

// Build the leaf overlay plan for all enabled modules. Module content lives at
// content_dir/<id>/<part>. Under system/, managed children (vendor/product/...)
// remap to /<part>; other system/ children and top-level partition trees become
// depth-1 leaves. Leaves are grouped by target so multiple modules stack.
std::map<std::string, std::vector<std::string>> plan_overlays(
    const std::string& content_dir, const std::vector<std::string>& enabled,
    const std::vector<std::string>& parts) {
    std::map<std::string, std::vector<std::string>> ops;
    std::error_code ec;
    for (const auto& id : enabled) {
        const std::string mbase = (fs::path(content_dir) / id).string();

        const std::string sysroot = mbase + "/system";
        const std::unique_ptr<DIR, decltype(&closedir)> d(opendir(sysroot.c_str()), closedir);
        if (d) {
            struct dirent* e;
            while ((e = readdir(d.get())) != nullptr) {
                if (std::strcmp(e->d_name, ".") == 0 || std::strcmp(e->d_name, "..") == 0) {
                    continue;
                }
                const std::string child = sysroot + "/" + e->d_name;
                if (!fs::is_directory(child, ec)) {
                    continue;
                }
                if (is_sub_partition(e->d_name, parts)) {
                    // The matching top-level tree is planned below. Adding
                    // both paths would repeat the same OverlayFS lower layer.
                    if (fsutil::module_partition_alias(child))
                        continue;
                    plan_partition_root(ops, child, std::string("/") + e->d_name);
                } else {
                    add_leaf(ops, (fs::path("/system") / e->d_name).string(), child);
                }
            }
        }

        for (const auto& p : parts) {
            if (p == "system") {
                continue;
            }
            const std::string top = (fs::path(mbase) / p).string();
            if (fs::is_directory(top, ec)) {
                plan_partition_root(ops, top, fsutil::partition_mount_point(p));
            }
        }
    }
    return ops;
}

std::string overlay_journal() {
    return (runtime_data_dir() / "run" / "overlay_mounts.list").string();
}

bool rollback_mounts(const std::vector<AttachedMount>& attached) {
    bool ok = true;
    for (auto it = attached.rbegin(); it != attached.rend(); ++it) {
        if (it->identity.path.empty()) {
            mlog("overlay: cannot safely roll back unidentified mount " + it->path,
                 logging::Level::Error);
            ok = false;
            continue;
        }
        if (!fsutil::mount_matches(it->identity))
            continue;
        if (umount2(it->path.c_str(), MNT_DETACH) != 0)
            mlog("overlay: rollback detach failed for " + it->path + ": " + std::strerror(errno),
                 logging::Level::Error);
    }
    std::vector<fsutil::MountRecord> remaining;
    for (const auto& entry : attached) {
        if (entry.identity.path.empty())
            continue;
        if (fsutil::mount_matches(entry.identity)) {
            ok = false;
            // Survivors — overlays, staging layers, and stock binds that
            // resisted a parent detach — are journaled so a later
            // unmount_all can finish them. xattr restoration never marks a
            // stock filesystem: it filters the journal by live fstype.
            remaining.push_back(entry.identity);
        } else if (entry.registered && !fsutil::unregister_umount(entry.path)) {
            mlog("overlay: rollback unregister failed for " + entry.path, logging::Level::Error);
            ok = false;
        }
    }
    if (!remaining.empty()) {
        if (!fsutil::write_mount_journal(overlay_journal(), remaining))
            mlog("overlay: cannot journal mounts left after rollback", logging::Level::Error);
    } else if (ok) {
        std::error_code ec;
        fs::remove(overlay_journal(), ec);
        ok = !ec;
    }
    return ok;
}

// True when path is currently a live overlayfs mount. The journal also tracks
// re-established stock binds, so overlay-only consumers (xattr restoration,
// active-mount reporting) filter by live fstype. The overlays live in PID 1's
// mount namespace; fall back to the caller's view.
bool mountinfo_stream_shows_overlay(std::istream& in, const std::string& path) {
    std::string line;
    while (std::getline(in, line)) {
        size_t begin = 0;
        size_t end = 0;
        std::string point;
        for (int field = 0; field < 5; ++field) {
            begin = line.find_first_not_of(" \t", end);
            if (begin == std::string::npos)
                break;
            end = line.find_first_of(" \t", begin);
            if (field == 4) {
                point = fsutil::decode_mount_path(line.substr(begin, end - begin));
            }
            if (end == std::string::npos)
                break;
        }
        if (point != path)
            continue;
        const auto sep = line.find(" - ");
        if (sep == std::string::npos)
            return false;
        std::istringstream rest(line.substr(sep + 3));
        std::string fstype;
        rest >> fstype;
        return fstype == "overlay";
    }
    return false;
}

bool mountinfo_shows_overlay(const char* mountinfo_path, const std::string& path) {
    std::ifstream in(mountinfo_path);
    return mountinfo_stream_shows_overlay(in, path);
}

bool mount_is_overlay(const std::string& path) {
    return mountinfo_shows_overlay("/proc/1/mountinfo", path) ||
           mountinfo_shows_overlay("/proc/self/mountinfo", path);
}

std::vector<std::string> our_overlays(const std::string& source) {
    (void)source;
    std::vector<fsutil::MountRecord> records;
    bool legacy;
    std::vector<std::string> paths;
    if (!fsutil::read_mount_journal(overlay_journal(), records, legacy) || legacy)
        return paths;
    for (const auto& record : records)
        if (fsutil::mount_matches(record, true) && mount_is_overlay(record.path))
            paths.push_back(record.path);
    return paths;
}

bool relabel_tree(const std::string& node, const std::string& target,
                  const std::string& parent_ctx) {
    std::string ctx;
    if (!fsutil::get_context(target, ctx)) {
        if (errno != ENOENT || parent_ctx.empty()) {
            mlog("overlay: read context " + target + ": " + std::strerror(errno),
                 logging::Level::Error);
            return false;
        }
        ctx = parent_ctx;
    }
    if (!fsutil::set_context(node, ctx)) {
        mlog("overlay: set context " + node + ": " + std::strerror(errno), logging::Level::Error);
        return false;
    }
    struct stat st{};
    if (lstat(node.c_str(), &st) != 0)
        return false;
    if (!S_ISDIR(st.st_mode))
        return true;
    std::error_code ec;
    for (fs::directory_iterator it(node, ec), end; it != end && !ec; it.increment(ec)) {
        if (!relabel_tree(it->path().string(), target + "/" + it->path().filename().string(), ctx))
            return false;
    }
    return !ec;
}

bool relabel_part(const std::string& dst, const std::string& part,
                  const std::vector<std::string>& parts) {
    if (part != "system")
        return relabel_tree(dst, fsutil::partition_mount_point(part), "");
    std::string ctx;
    if (!fsutil::get_context("/system", ctx) || !fsutil::set_context(dst, ctx)) {
        mlog("overlay: label system mirror: " + std::string(std::strerror(errno)),
             logging::Level::Error);
        return false;
    }
    std::error_code ec;
    for (fs::directory_iterator it(dst, ec), end; it != end && !ec; it.increment(ec)) {
        const auto name = it->path().filename().string();
        const auto target = is_sub_partition(name, parts) ? "/" + name : "/system/" + name;
        if (!relabel_tree(it->path().string(), target, ctx))
            return false;
    }
    return !ec;
}

bool component_name(const std::string& name) {
    return !name.empty() && name != "." && name != ".." &&
           name.find_first_of("/\\") == std::string::npos && name.find('\0') == std::string::npos;
}

bool validate_partition_tree(const fs::path& path, const std::vector<std::string>& parts,
                             bool system) {
    bool opaque = false;
    if (!fsutil::directory_is_opaque(path.string(), opaque))
        return false;
    if (opaque) {
        mlog("overlay: partition-root replacement requires Magic Mount: " + path.string(),
             logging::Level::Error);
        return false;
    }
    std::error_code ec;
    for (fs::directory_iterator it(path, ec), end; it != end && !ec; it.increment(ec)) {
        const auto status = it->symlink_status(ec);
        if (ec)
            return false;
        if (system && fs::is_symlink(status) &&
            is_sub_partition(it->path().filename().string(), parts)) {
            const auto target = fsutil::module_partition_alias(it->path());
            if (target && validate_partition_tree(*target, parts, false))
                continue;
            mlog("overlay: invalid partition alias: " + it->path().string(), logging::Level::Error);
            return false;
        }
        if (!fs::is_directory(status)) {
            mlog("overlay: partition-root file or whiteout requires Magic Mount: " +
                     it->path().string(),
                 logging::Level::Error);
            return false;
        }
        if (system && is_sub_partition(it->path().filename().string(), parts) &&
            !validate_partition_tree(it->path(), parts, false))
            return false;
    }
    return !ec;
}

// Rebuild the selected modules before publishing any overlay, including on ext4.
bool sync_content(const std::vector<ModuleEntry>& modules, const storage::Handle& base,
                  const std::vector<std::string>& partitions) {
    if (base.mode == storage::Mode::Erofs) {
        std::error_code ec;
        for (const auto& module : modules) {
            if (!component_name(module.id))
                return false;
            for (const auto& part : partitions) {
                if (!component_name(part))
                    return false;
                const auto tree = fs::path(base.content_dir) / module.id / part;
                if (!fs::is_directory(tree, ec)) {
                    if (ec && ec != std::errc::no_such_file_or_directory)
                        return false;
                    ec.clear();
                    continue;
                }
                if (!validate_partition_tree(tree, partitions, part == "system"))
                    return false;
                for (fs::recursive_directory_iterator it(tree, ec), end; it != end && !ec;
                     it.increment(ec)) {
                    if (it->path().filename() == ".replace") {
                        mlog("overlay: EROFS image contains an unconverted .replace marker: " +
                                 it->path().string(),
                             logging::Level::Error);
                        return false;
                    }
                }
                if (ec)
                    return false;
            }
        }
        return true;
    }
    for (const auto& part : partitions) {
        if (!component_name(part))
            return false;
    }
    std::error_code ec;
    if (fs::is_symlink(fs::symlink_status(base.content_dir, ec)))
        return false;
    ec.clear();
    fs::create_directories(base.content_dir, ec);
    if (ec)
        return false;
    for (const auto& module : modules) {
        if (!component_name(module.id) || module.id == ".rw" || module.id == "lost+found")
            return false;
        const fs::path cache = fs::path(base.content_dir) / module.id;
        fs::remove_all(cache, ec);
        if (ec)
            return false;
        for (const auto& part : partitions) {
            const auto src = module.path / part;
            const auto status = fs::symlink_status(src, ec);
            if (ec == std::errc::no_such_file_or_directory) {
                ec.clear();
                continue;
            }
            if (ec)
                return false;
            if (!fs::is_directory(status))
                continue;
            if (!validate_partition_tree(src, partitions, part == "system"))
                return false;
            const auto dst = cache / part;
            fs::create_directories(dst.parent_path(), ec);
            if (ec || !fsutil::copy_tree(src.string(), dst.string()) ||
                !relabel_part(dst.string(), part, partitions)) {
                mlog("overlay: sync failed for " + module.id + "/" + part, logging::Level::Error);
                return false;
            }
        }
    }
    return true;
}
}  // namespace

bool mount_modules(const std::vector<ModuleEntry>& modules, const Config& config) {
    bool hide_xattrs = false;
    if (::sumhp::sumh::is_available()) {
        const auto caps = ::sumhp::sumh::feature_capabilities();
        if (!caps.ok) {
            errno = caps.last_errno;
            mlog("overlay: failed to query xattr support: " + std::string(std::strerror(errno)),
                 logging::Level::Error);
            return false;
        }
        hide_xattrs = (caps.bitmask & SUMH_FEATURE_OVERLAY_XATTR_HIDE) != 0;
    }
    const storage::Handle base = storage::setup(config);
    if (!base.ok) {
        mlog("overlay: storage base setup failed", logging::Level::Error);
        return false;
    }
    mlog(std::string("overlay: base mode=") + storage::mode_name(base.mode) +
         " content=" + base.content_dir);

    const auto partitions = fsutil::managed_partitions(config.partitions);

    if (!sync_content(modules, base, partitions)) {
        mlog("overlay: content synchronization failed", logging::Level::Error);
        return false;
    }

    std::vector<std::string> enabled;
    enabled.reserve(modules.size());
    for (const auto& m : modules) {
        enabled.push_back(m.id);
    }

    // Overlay each module-touched leaf (a child of a partition root), never the
    // partition root itself. Shallower targets first so a parent leaf is mounted
    // before any nested leaf under it.
    const auto ops = plan_overlays(base.content_dir, enabled, partitions);
    const auto mount_points = read_mount_points();
    if (!mount_points)
        return false;
    std::vector<AttachedMount> attached;
    bool ok = !ops.empty();
    for (const auto& [target, layers] : ops) {
        if (layers.empty())
            continue;
        if (!mount_overlay(target, layers, "", "", config.mount_source, attached, *mount_points)) {
            ok = false;
            break;
        }
    }
    if (ok) {
        std::vector<fsutil::MountRecord> records;
        for (const auto& entry : attached) {
            if (!fsutil::mount_matches(entry.identity)) {
                mlog("overlay: attached mount changed before commit: " + entry.path,
                     logging::Level::Error);
                ok = false;
                break;
            }
            if (!entry.registered)
                continue;
            // Re-established stock binds are journaled for lifecycle tracking
            // but carry no overlay superblock: xattr hiding only applies to
            // overlay mounts, so a stock filesystem is never marked.
            records.push_back(entry.identity);
            if (hide_xattrs && entry.overlay && !::sumhp::sumh::hide_overlay_xattrs(entry.path)) {
                mlog("overlay: failed to hide xattrs for " + entry.path, logging::Level::Error);
                ok = false;
                break;
            }
        }
        if (ok)
            ok = fsutil::write_mount_journal(overlay_journal(), records);
    }
    if (!ok) {
        if (!rollback_mounts(attached))
            mlog("overlay: rollback incomplete; inspect mount journal and log",
                 logging::Level::Error);
        mlog("overlay: mount plan failed", logging::Level::Error);
        return false;
    }
    mlog("overlay: mounted " + std::to_string(ops.size()) + " leaf overlay(s)");
    return true;
}

bool unmount_all(const Config& config) {
    (void)config;
    std::vector<fsutil::MountRecord> records;
    bool legacy;
    if (!fsutil::read_mount_journal(overlay_journal(), records, legacy) || legacy)
        return false;
    bool ok = true;
    for (auto it = records.rbegin(); it != records.rend(); ++it) {
        if (!fsutil::mount_matches(*it)) {
            ok = fsutil::unregister_umount(it->path) && ok;
            continue;
        }
        if (umount2(it->path.c_str(), MNT_DETACH) != 0) {
            mlog("overlay: detach failed for " + it->path + ": " + std::strerror(errno),
                 logging::Level::Error);
            ok = false;
        } else {
            ok = fsutil::unregister_umount(it->path) && ok;
        }
    }
    if (ok) {
        std::error_code ec;
        fs::remove(overlay_journal(), ec);
        ok = !ec;
    }
    return ok;
}

bool restore_xattr_hiding(const Config& config) {
    const auto caps = ::sumhp::sumh::feature_capabilities();
    if (!caps.ok) {
        errno = caps.last_errno;
        mlog("overlay: failed to query xattr support: " + std::string(std::strerror(errno)),
             logging::Level::Error);
        return false;
    }
    if (!(caps.bitmask & SUMH_FEATURE_OVERLAY_XATTR_HIDE))
        return true;
    std::vector<fsutil::MountRecord> records;
    bool legacy;
    if (!fsutil::read_mount_journal(overlay_journal(), records, legacy) || legacy)
        return false;
    if (!::sumhp::sumh::clear_overlay_xattr_hiding())
        return false;
    bool ok = true;
    for (const auto& target : our_overlays(config.mount_source)) {
        if (!::sumhp::sumh::hide_overlay_xattrs(target)) {
            mlog("overlay: failed to restore xattr hiding for " + target, logging::Level::Error);
            ok = false;
        }
    }
    return ok;
}

std::vector<std::string> active_mounts(const Config& config) {
    return our_overlays(config.mount_source);
}

bool is_active(const Config& config) {
    return !our_overlays(config.mount_source).empty();
}

}  // namespace sumhp::mount::overlay