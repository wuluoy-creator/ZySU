// Compile the real partition alias resolver and managed partition list against
// real temporary directories. Only symlinks, directory handles and stat use
// portable adapters.
#include <algorithm>
#include <cassert>
#include <cerrno>
#include <chrono>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <map>
#include <memory>
#include <optional>
#include <set>
#include <string>
#include <vector>

namespace realfs = std::filesystem;
namespace fixture {
using realfs::file_status;
using realfs::file_type;
using realfs::path;
bool is_symlink(file_status status) {
    return realfs::is_symlink(status);
}
bool is_directory(file_status status) {
    return realfs::is_directory(status);
}
std::map<path, path> links;
std::set<path> device_directories;
path key(const path& value) {
    return value.lexically_normal();
}
path read_symlink(const path& value, std::error_code& ec) {
    const auto it = links.find(key(value));
    ec = it == links.end() ? std::make_error_code(std::errc::invalid_argument) : std::error_code{};
    return it == links.end() ? path{} : it->second;
}
file_status symlink_status(const path& value, std::error_code& ec) {
    ec.clear();
    if (device_directories.count(key(value)))
        return file_status(file_type::directory);
    return links.count(key(value)) ? file_status(file_type::symlink)
                                   : realfs::symlink_status(value, ec);
}
bool is_symlink(const path& value, std::error_code& ec) {
    return fixture::is_symlink(fixture::symlink_status(value, ec));
}
path resolve(const path& value) {
    path result;
    for (const auto& component : value) {
        result /= component;
        const auto it = links.find(key(result));
        if (it != links.end())
            result = (result.parent_path() / it->second).lexically_normal();
    }
    return result;
}
bool is_directory(const path& value, std::error_code& ec) {
    if (device_directories.count(resolve(value))) {
        ec.clear();
        return true;
    }
    return realfs::is_directory(resolve(value), ec);
}
void link(const path& value, const path& destination) {
    realfs::create_directories(value.parent_path());
    std::ofstream(value.string()).close();
    links[key(value)] = destination;
}
}  // namespace fixture
namespace fs = fixture;
namespace logging {
enum class Level { Error };
}
void mlog(const std::string&, logging::Level) {}
namespace fsutil {
#include "partition_alias_under_test.inc"
#include "partitions_under_test.inc"
}  // namespace fsutil

int main() {
    const auto root = realfs::temp_directory_path() /
                      ("sumhp-alias-" +
                       std::to_string(std::chrono::steady_clock::now().time_since_epoch().count()));
    const auto module = root / "module";
    realfs::create_directories(module / "system/app");
    realfs::create_directories(module / "vendor/etc");

    // The installer's canonical alias <module>/system/<part> -> ../<part>.
    fixture::link(module / "system/vendor", fs::path("..") / "vendor");
    assert(fsutil::module_partition_alias(module / "system/vendor") == module / "vendor");

    // Non-canonical destinations and wrong parents are never followed.
    for (const auto& destination : {fs::path("../missing"), fs::path("../product"),
                                    fs::path("vendor"), fs::path("../system/vendor")}) {
        fixture::links[fixture::key(module / "system/vendor")] = destination;
        assert(!fsutil::module_partition_alias(module / "system/vendor"));
    }
    // The alias must point at a real directory inside the same module.
    fixture::links[fixture::key(module / "system/vendor")] = fs::path("..") / "missing";
    assert(!fsutil::module_partition_alias(module / "system/vendor"));
    // The /system entry itself is a partition root, never an alias.
    fixture::links[fixture::key(module / "system/vendor")] = fs::path("..") / "vendor";
    assert(!fsutil::module_partition_alias(module / "system"));

    const auto managed = fsutil::managed_partitions();
    assert(managed.front() == "system");
    assert(std::find(managed.begin(), managed.end(), "vendor") != managed.end());
    const auto extended = fsutil::managed_partitions({"my_partition", "vendor", "system"});
    assert(extended.size() == managed.size() + 1);
    assert(extended.back() == "my_partition");

    fixture::links.clear();
    realfs::remove_all(root);
    std::cout << "SUMHP partition alias regressions passed\n";
}
