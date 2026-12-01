// Production functions are extracted by run_module_host_tests.py. The fake
// filesystem/process calls exercise failure paths without touching /data or
// requiring a device, privileges, or POSIX process support on the host.
#include <array>
#include <cassert>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <iostream>
#include <map>
#include <optional>
#include <set>
#include <string>
#include <string_view>
#include <vector>

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif
#ifdef WIFEXITED
#undef WIFEXITED
#undef WEXITSTATUS
#endif

namespace fixture {

constexpr auto MODULE_DIR = "/data/adb/modules/";
constexpr auto MODULE_CONFIG_DIR = "/data/adb/ksu/module_configs/";
constexpr auto PERSIST_CONFIG_NAME = "persist.config";
constexpr auto TEMP_CONFIG_NAME = "tmp.config";
constexpr auto REMOVE_FILE_NAME = "remove";
constexpr auto DISABLE_FILE_NAME = "disable";
constexpr auto BINARY_DIR = "/data/adb/ksu/bin/";
constexpr auto INSTALLER_SCRIPT_NAME = "installer.sh";
constexpr auto BUSYBOX_PATH = "/data/adb/ksu/bin/busybox";
constexpr int DT_UNKNOWN = 0, DT_DIR = 4, DT_LNK = 10, DT_REG = 8;
constexpr int AT_SYMLINK_NOFOLLOW = 0x100, O_CLOEXEC = 0x80000;
using pid_t = int;
using mode_t = unsigned int;
struct FILE {};
struct dirent {
    unsigned char d_type;
    char d_name[128];
};
struct DIR {
    size_t offset = 0;
};
struct stat {
    unsigned st_mode;
};

std::vector<dirent> entries;
std::map<std::string, unsigned> entry_modes;
std::set<std::string> files;
std::set<std::string> failed_flags;
std::map<std::string, std::string> contents;
std::map<std::string, mode_t> config_modes;
std::vector<std::string> config_operations;
std::vector<std::string> applied_rules, applied_properties;
std::string config_output;
std::string config_error;
DIR directory;
int stat_calls = 0, rc_refreshes = 0;
bool missing_directory = false, save_ok = true;
bool wrapper_write_ok = true, wrapper_close_ok = true;
int closes = 0, waits = 0, forks = 0, unlinks = 0;
int unlink_error = 0;
std::vector<int> wait_errors;
int exit_status = 0;
std::string module_env = "test_module";

void reset() {
    entries = {{DT_DIR, "first"},
               {DT_UNKNOWN, "second"},
               {DT_LNK, "linked"},
               {DT_DIR, ".hidden"},
               {DT_REG, "plain"}};
    entry_modes = {{"second", DT_DIR}};
    files = {std::string(MODULE_DIR) + "first", std::string(MODULE_DIR) + "second",
             std::string(BINARY_DIR) + INSTALLER_SCRIPT_NAME, BUSYBOX_PATH};
    failed_flags.clear();
    contents.clear();
    config_modes.clear();
    config_operations.clear();
    applied_rules.clear();
    applied_properties.clear();
    config_output.clear();
    config_error.clear();
    stat_calls = rc_refreshes = 0;
    closes = waits = forks = unlinks = 0;
    unlink_error = 0;
    missing_directory = false;
    save_ok = wrapper_write_ok = wrapper_close_ok = true;
    wait_errors.clear();
    exit_status = 0;
    module_env = "test_module";
}

DIR* opendir(const char*) {
    directory.offset = 0;
    return missing_directory ? nullptr : &directory;
}
dirent* readdir(DIR* dir) {
    return dir->offset < entries.size() ? &entries[dir->offset++] : nullptr;
}
int closedir(DIR*) {
    return 0;
}
int dirfd(DIR*) {
    return 7;
}
int fstatat(int fd, const char* name, struct stat* output, int flags) {
    assert(fd == 7 && flags == AT_SYMLINK_NOFOLLOW);
    ++stat_calls;
    auto entry = entry_modes.find(name);
    if (entry == entry_modes.end())
        return -1;
    output->st_mode = entry->second;
    return 0;
}
bool S_ISDIR(unsigned mode) {
    return mode == DT_DIR;
}
bool file_exists(const std::string& path) {
    return files.count(path) != 0;
}
bool ensure_file_exists(const std::string& path) {
    if (failed_flags.count(path))
        return false;
    files.insert(path);
    return true;
}
bool ensure_dir_exists(const std::string& path) {
    config_operations.push_back("ensure " + path);
    return true;
}
int regenerate_preinit() {
    return ++rc_refreshes, 0;
}
void warn_regenerate_preinit_failed(int) {}
template <typename... Args>
void log(const char*, Args...) {}
#define LOGE(...) log(__VA_ARGS__)
#define LOGW(...) log(__VA_ARGS__)
#define LOGI(...) log(__VA_ARGS__)
#define RESETPROP_ALONE_AVAILABLE 1

int sepolicy_live_patch(const std::string& rules) {
    applied_rules.push_back(rules);
    return 0;
}

int resetprop_main(int argc, char** argv) {
    assert(argc == 4 && std::string_view(argv[1]) == "-n");
    applied_properties.push_back(std::string(argv[2]) + "=" + argv[3]);
    return 0;
}

std::optional<std::string> read_file(const std::string& path) {
    config_operations.push_back("read " + path);
    const auto it = contents.find(path);
    return it == contents.end() ? std::nullopt : std::optional<std::string>{it->second};
}
using std::printf;
int printf(const char* format, const char* value) {
    if (std::string_view(format) != "%s\n")
        return std::printf(format, value);
    config_output = value;
    config_output += '\n';
    return static_cast<int>(config_output.size());
}
int printf(const char* format, const char* key, const char* value) {
    if (std::string_view(format) != "%s=%s\n")
        return std::printf(format, key, value);
    const auto row = std::string(key) + '=' + value + '\n';
    config_output += row;
    return static_cast<int>(row.size());
}
int stat(const char* path, struct stat* output) {
    config_operations.push_back(std::string("stat ") + path);
    if (contents.count(path) == 0) {
        errno = ENOENT;
        return -1;
    }
    output->st_mode = config_modes.at(path);
    return 0;
}
bool write_file_atomic(const std::string& path, const std::string& content, mode_t mode) {
    config_operations.push_back("write " + path);
    if (!save_ok)
        return false;
    contents[path] = content;
    config_modes[path] = mode;
    return true;
}
template <typename Fn>
void for_each_line(std::string_view text, Fn fn) {
    while (!text.empty()) {
        const auto end = text.find('\n');
        auto line = text.substr(0, end);
        if (!line.empty() && line.back() == '\r')
            line.remove_suffix(1);
        fn(line);
        if (end == std::string_view::npos)
            break;
        text.remove_prefix(end + 1);
    }
}
const char* getenv(const char* key) {
    assert(std::string_view(key) == "KSU_MODULE");
    return module_env.c_str();
}
namespace terminal {
int error(const char* message, const char*) {
    config_error = message;
    return 1;
}
int errorf(const char* message) {
    config_error = message;
    return 1;
}
int errorf(const char* format, const char* value) {
    std::array<char, 128> message{};
    std::snprintf(message.data(), message.size(), format, value);
    config_error = message.data();
    return 1;
}
int file_error(const char* message, const std::string& path, int error) {
    config_error = std::string(message) + " " + path + " " + std::to_string(error);
    return 1;
}
}  // namespace terminal

char* realpath(const char* path, char* resolved) {
    std::strcpy(resolved, path);
    return resolved;
}
int mkostemp(char*, int flags) {
    assert(flags == O_CLOEXEC);
    return 8;
}
FILE* fdopen(int, const char*) {
    return reinterpret_cast<FILE*>(1);
}
int close(int) {
    return 0;
}
int fputs(const char*, FILE*) {
    return wrapper_write_ok ? 0 : EOF;
}
int fclose(FILE*) {
    ++closes;
    return wrapper_close_ok ? 0 : EOF;
}
int chmod(const char*, unsigned) {
    return 0;
}
int unlink(const char* path) {
    ++unlinks;
    config_operations.push_back(std::string("unlink ") + path);
    if (unlink_error != 0) {
        errno = unlink_error;
        return -1;
    }
    contents.erase(path);
    return 0;
}
struct CommonScriptEnv {};
CommonScriptEnv build_common_script_env() {
    return {};
}
void apply_common_script_env(const CommonScriptEnv&, const char*) {}
std::string build_install_wrapper_script(bool) {
    return "#!/system/bin/sh\n";
}
pid_t fork() {
    ++forks;
    return 42;
}
int setenv(const char*, const char*, int) {
    return 0;
}
int execl(const char*, const char*, const char*, std::nullptr_t) {
    return 0;
}
void _exit(int) {
    std::abort();
}
pid_t waitpid(pid_t pid, int* status, int) {
    assert(pid == 42 && unlinks == 0);
    const auto index = static_cast<size_t>(waits++);
    if (index < wait_errors.size() && wait_errors[index] != 0) {
        errno = wait_errors[index];
        return -1;
    }
    *status = exit_status;
    return pid;
}
bool WIFEXITED(int status) {
    return status >= 0;
}
int WEXITSTATUS(int status) {
    return status;
}

#include "module_under_test.inc"

void test_directory_and_ids() {
    reset();
    assert(is_module_directory(&directory, entries[0]));
    assert(stat_calls == 0);
    assert(is_module_directory(&directory, entries[1]));
    assert(stat_calls == 1);
    assert(!is_module_directory(&directory, entries[2]));
    assert(stat_calls == 1);
    entry_modes["second"] = DT_LNK;
    assert(!is_module_directory(&directory, entries[1]));
    entry_modes.clear();
    assert(!is_module_directory(&directory, entries[1]));
    for (auto id : {"module", "My_Module-1.2", "a0"})
        assert(validate_module_id(id));
    for (auto id : {"", "a", "../other", "a/b", "1module", "a b", "a\n", "\xc3\xa9"})
        assert(!validate_module_id(id));
}

void test_batch_changes() {
    reset();
    assert(disable_all_modules() == 0);
    assert(files.count(std::string(MODULE_DIR) + "first/disable"));
    assert(files.count(std::string(MODULE_DIR) + "second/disable"));
    assert(!files.count(std::string(MODULE_DIR) + "linked/disable"));
    assert(rc_refreshes == 1);
    reset();
    failed_flags.insert(std::string(MODULE_DIR) + "first/remove");
    assert(uninstall_all_modules() == 0);
    assert(!files.count(std::string(MODULE_DIR) + "first/remove"));
    assert(files.count(std::string(MODULE_DIR) + "second/remove"));
    assert(rc_refreshes == 1);
    reset();
    failed_flags = {std::string(MODULE_DIR) + "first/disable",
                    std::string(MODULE_DIR) + "second/disable"};
    assert(disable_all_modules() == 0);
    assert(rc_refreshes == 0);
    reset();
    missing_directory = true;
    assert(disable_all_modules() == 0 && uninstall_all_modules() == 0);
    assert(rc_refreshes == 0);
    reset();
    assert(module_disable("first") == 0 && module_uninstall("second") == 0);
    assert(rc_refreshes == 2);
}

void test_inactive_module_policy_and_properties() {
    reset();
    entries = {{DT_DIR, "active"}, {DT_DIR, "disabled"}, {DT_DIR, "removed"}};
    for (const std::string name : {"active", "disabled", "removed"}) {
        const std::string prefix = MODULE_DIR + name + "/";
        files.insert(prefix + "sepolicy.rule");
        files.insert(prefix + "system.prop");
        contents[prefix + "sepolicy.rule"] = "allow " + name + "\n";
        contents[prefix + "system.prop"] = "module.name=" + name + "#1\n";
    }
    files.insert(std::string(MODULE_DIR) + "disabled/disable");
    files.insert(std::string(MODULE_DIR) + "removed/remove");
    assert(load_sepolicy_rule() == 0 && load_system_prop() == 0);
    assert(applied_rules == std::vector<std::string>{"allow active\n"});
    assert(applied_properties == std::vector<std::string>{"module.name=active#1"});
}

void test_installer_cleanup_and_wait() {
    reset();
    wrapper_write_ok = false;
    assert(!exec_install_script("/module.zip", false, "module"));
    assert(closes == 1 && unlinks == 1 && forks == 0);
    reset();
    wrapper_close_ok = false;
    assert(!exec_install_script("/module.zip", false, "module"));
    assert(closes == 1 && unlinks == 1 && forks == 0);
    reset();
    wait_errors = {EINTR, EINTR, 0};
    assert(exec_install_script("/module.zip", false, "module"));
    assert(waits == 3 && unlinks == 1 && closes == 1);
    reset();
    wait_errors = {ECHILD};
    assert(!exec_install_script("/module.zip", false, "module"));
    assert(waits == 1 && unlinks == 1);
    reset();
    exit_status = 1;
    assert(!exec_install_script("/module.zip", false, "module"));
}

void test_config_validation() {
    reset();
    const std::string persist = std::string(MODULE_CONFIG_DIR) + "test_module/persist.config";
    const std::string temporary = std::string(MODULE_CONFIG_DIR) + "test_module/tmp.config";
    assert(module_config_handle({"set", "manage.test", "true"}) == 0);
    assert(contents[persist] == "manage.test=true\n");
    assert(config_modes[persist] == 0644);
    config_modes[persist] = 0600;
    assert(module_config_handle({"set", "manage.test", "true"}) == 0);
    assert(config_modes[persist] == 0600);
    assert(module_config_handle({"set", "manage.test", "false", "--temp"}) == 0);
    assert(contents[temporary] == "manage.test=false\n");
    assert(module_config_handle({"get", "manage.test"}) == 0);
    assert(module_config_handle({"set", "url", "https://example.com?a=b"}) == 0);
    const auto before = contents;
    for (auto id : {"../escape", "a/b", "", "1bad"}) {
        module_env = id;
        assert(module_config_handle({"set", "key", "value"}) != 0);
    }
    module_env = "test_module";
    for (const auto& args :
         std::vector<std::vector<std::string>>{{"set", "", "value"},
                                               {"set", "key=value", "value"},
                                               {"set", "key\nother", "value"},
                                               {"set", "key", "value\nother=true"},
                                               {"set", "key", "value\r"}})
        assert(module_config_handle(args) != 0);
    assert(contents == before);
    assert(config_modes[persist] == 0600);
    save_ok = false;
    assert(module_config_handle({"set", "manage.test", "changed"}) != 0);
    assert(contents == before);
    save_ok = true;
    assert(module_config_handle({"delete", "manage.test", "--temp"}) == 0);
    assert(contents[temporary].empty());
    assert(contents[persist].find("manage.test=true\n") != std::string::npos);
}

void test_config_lookup() {
    reset();
    const std::string persistent = std::string(MODULE_CONFIG_DIR) + "test_module/persist.config";
    const std::string temporary = std::string(MODULE_CONFIG_DIR) + "test_module/tmp.config";
    contents[persistent] = "key=first\ninvalid line\nkey=https://example.com?a=b\nblank=saved";
    contents[temporary] = "blank=first\r\nblank=\r\n";

    assert(module_config_handle({"get", "blank"}) == 0);
    assert(config_output == "\n");
    assert(config_operations == (std::vector{"read " + temporary}));

    config_operations.clear();
    assert(module_config_handle({"get", "key"}) == 0);
    assert(config_output == "https://example.com?a=b\n");
    assert(config_operations == (std::vector{"read " + temporary, "read " + persistent}));

    config_output.clear();
    assert(module_config_handle({"get", "missing"}) == 1);
    assert(config_output.empty());
    assert(config_error == "Key 'missing' not found\n");
}

void test_config_list_and_mutations() {
    reset();
    const std::string dir = std::string(MODULE_CONFIG_DIR) + "test_module/";
    const std::string persistent = dir + PERSIST_CONFIG_NAME;
    const std::string temporary = dir + TEMP_CONFIG_NAME;
    contents[persistent] = "c=saved\na=saved\n";
    config_modes[persistent] = 0600;
    contents[temporary] = "b=temp\r\na=earlier\r\na=\r\n";
    config_modes[temporary] = 0644;

    assert(module_config_handle({"list"}) == 0);
    assert(config_output == "a=\nb=temp\nc=saved\n");
    assert(config_operations == (std::vector{"read " + persistent, "read " + temporary}));

    config_operations.clear();
    assert(module_config_handle({"set", "flag", "-t", "ignored", "--temp"}) == 0);
    assert(contents[persistent] == "a=saved\nc=saved\nflag=-t\n");
    assert(config_operations == (std::vector{"read " + persistent, "ensure " + dir,
                                             "stat " + persistent, "write " + persistent}));

    config_operations.clear();
    assert(module_config_handle({"delete", "missing", "-t"}) == 0);
    assert(contents[temporary] == "a=\nb=temp\n");
    assert(config_operations == (std::vector{"read " + temporary, "ensure " + dir,
                                             "stat " + temporary, "write " + temporary}));

    config_operations.clear();
    for (const std::string cmd : {"get", "set", "delete"}) {
        assert(module_config_handle({cmd}) == 1);
        assert(config_error == "Unknown config command: " + cmd + "\n");
    }
    module_env = "1bad";
    assert(module_config_handle({"clear"}) == 1);
    assert(config_error == "Invalid KSU_MODULE ID");
    assert(config_operations.empty());

    module_env = "test_module";
    assert(module_config_handle({"clear", "ignored", "--temp"}) == 0);
    assert(config_operations == (std::vector{"unlink " + persistent}));
    assert(contents.count(temporary) == 1);
    config_operations.clear();
    unlink_error = ENOENT;
    assert(module_config_handle({"clear", "--temp"}) == 0);
    assert(config_operations == (std::vector{"unlink " + temporary}));
    unlink_error = EACCES;
    assert(module_config_handle({"clear", "-t"}) == 1);
    assert(config_error ==
           "cannot clear configuration " + temporary + " " + std::to_string(EACCES));
}
}  // namespace fixture

int main() {
    fixture::test_directory_and_ids();
    fixture::test_batch_changes();
    fixture::test_inactive_module_policy_and_properties();
    fixture::test_installer_cleanup_and_wait();
    fixture::test_config_validation();
    fixture::test_config_lookup();
    fixture::test_config_list_and_mutations();
    std::cout << "module management regressions passed\n";
}
