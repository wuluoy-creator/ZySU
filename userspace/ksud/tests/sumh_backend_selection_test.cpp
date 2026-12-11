// Execute production module handling selection over real module trees. No
// mounts or root privileges are needed; directory symlink cases also run when
// permitted.
#include "mount/backend.hpp"
#include "mount/partition_alias.hpp"

#include <algorithm>
#include <cassert>
#include <chrono>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

namespace {
namespace fs = std::filesystem;
bool sumh_available = true;
}  // namespace

namespace sumhp {
namespace logging {
enum class Level { Info, Warning, Error };
}
namespace sumh {
enum class Status { Available, Missing };
struct Version {
    Status status;
};
Version version_info() {
    return {sumh_available ? Status::Available : Status::Missing};
}
}  // namespace sumh
}  // namespace sumhp

namespace sumhp::mount {
namespace fs = std::filesystem;
namespace fsutil {
void mlog(const std::string&, logging::Level = logging::Level::Info) {}
#include "sumh_partitions_under_test.inc"
}  // namespace fsutil
#include "sumh_backend_selection_under_test.inc"
}  // namespace sumhp::mount

int main() {
    using namespace sumhp::mount;
    const fs::path root =
        fs::temp_directory_path() /
        ("sumh-selection-" +
         std::to_string(std::chrono::steady_clock::now().time_since_epoch().count()));
    const ModuleEntry module{"sample", root};
    sumhp::Config config;
    ModuleModeMap modes;

    // No managed-partition tree contributes nothing.
    assert(resolve_module_backend(module, config, modes) == "none");

    fs::create_directories(root / "system" / "etc");
    std::ofstream(root / "system" / "etc" / "sample.conf").put('x');
    // SUMH is the default and only mount capability.
    assert(resolve_module_backend(module, config, modes) == "sumh");

    // Root files are ordinary content for SUMH.
    std::ofstream(root / "system" / "build.prop").put('x');
    assert(resolve_module_backend(module, config, modes) == "sumh");
    fs::remove(root / "system" / "build.prop");

    // Configured partitions extend defaults consistently and are deduplicated.
    config.partitions = {"custom", "vendor", "custom", ""};
    const auto partitions = fsutil::managed_partitions(config.partitions);
    assert(partitions.size() == fsutil::managed_partitions().size() + 1);
    assert(std::count(partitions.begin(), partitions.end(), "custom") == 1);
    assert(std::count(partitions.begin(), partitions.end(), "system") == 1);
    fs::create_directories(root / "custom");
    std::ofstream(root / "custom" / "default.prop").put('x');
    assert(resolve_module_backend(module, config, modes) == "sumh");
    fs::remove(root / "custom" / "default.prop");

    // A normalized installer alias resolves the same content tree.
    fs::create_directories(root / "vendor" / "etc");
    std::error_code link_error;
    fs::create_directory_symlink(fs::path("..") / "vendor", root / "system" / "vendor", link_error);
    if (!link_error) {
        assert(resolve_module_backend(module, config, modes) == "sumh");
    } else {
        std::cout << "symlink fixtures unavailable: " << link_error.message() << '\n';
    }

    modes[module.id] = "sumh";
    assert(resolve_module_backend(module, config, modes) == "sumh");
    // Reporting without SUMH boot ownership reports not mounted.
    assert(resolve_module_backend(module, config, modes, false) == "none");
    modes[module.id] = "none";
    assert(resolve_module_backend(module, config, modes) == "none");
    modes.clear();
    sumh_available = false;
    assert(resolve_module_backend(module, config, modes) == "none");
    assert(resolve_module_backend(module, config, modes, false) == "none");

    fs::remove_all(root);
    std::cout << "sumh_backend_selection_test: all checks passed\n";
}
