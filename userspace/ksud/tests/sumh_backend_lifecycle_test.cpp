// Execute the production mount orchestration with independent failures in
// module installation and feature restoration.
#include "mount/backend.hpp"
#include "mount/sumh.hpp"

#include <algorithm>
#include <cassert>
#include <chrono>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <set>
#include <string>
#include <vector>

namespace {
namespace fs = std::filesystem;
fs::path fixture_dir;
bool available = true;
bool configuration_ok = true;
bool compile_ok = true;
bool prepare_ok = true;
bool mount_ok = true;
bool features_ok = true;
bool maps_ok = true;
bool kstat_ok = true;
bool record_ok = true;
bool mappings_active = false;
int reset_calls = 0;
int compile_calls = 0;
int namespace_call = 0;
int current_namespace_call = 0;
int mount_calls = 0;
int feature_calls = 0;
int maps_calls = 0;
int kstat_calls = 0;
int hide_restore_calls = 0;
int attempts = 0;
std::vector<std::string> replayable;
std::vector<sumhp::mount::ModuleEntry> modules{{"owned", "/modules/owned"},
                                               {"skipped", "/modules/skipped"}};
std::vector<std::string> installed_modules;
std::string unsupported_module;
sumhp::mount::ModuleModeMap configured_modes;
sumhp::mount::ModuleRuleMap configured_rules;

void reset() {
    available = prepare_ok = mount_ok = features_ok = maps_ok = kstat_ok = record_ok = true;
    configuration_ok = compile_ok = true;
    mappings_active = false;
    reset_calls = mount_calls = feature_calls = maps_calls = kstat_calls = hide_restore_calls =
        attempts = 0;
    compile_calls = namespace_call = current_namespace_call = 0;
    replayable = {"owned"};
    installed_modules.clear();
    unsupported_module.clear();
    configured_modes.clear();
    configured_rules.clear();
}
}  // namespace

namespace sumhp {
namespace logging {
enum class Level { Debug, Info, Warning, Error };
}
fs::path runtime_config_file() {
    return fixture_dir / "config.json";
}
}  // namespace sumhp

namespace sumhp::sumh {
bool is_available() {
    return available;
}
}  // namespace sumhp::sumh

namespace sumhp::ksud {
std::string getprop(const std::string&) {
    return "1";
}
}  // namespace sumhp::ksud

namespace sumhp::mount {
namespace fs = std::filesystem;
namespace fsutil {
void mlog(const std::string&, logging::Level = logging::Level::Info) {}
template <typename Callback>
bool run_in_init_mount_ns(Callback callback) {
    current_namespace_call = ++namespace_call;
    const bool ok = callback();
    current_namespace_call = 0;
    return ok;
}
template <typename Callback>
bool run_in_init_mount_ns(Callback callback, std::string&) {
    return run_in_init_mount_ns(callback);
}
}  // namespace fsutil

std::vector<ModuleEntry> enumerate_mountable_modules() {
    return modules;
}
bool load_module_configuration(ModuleModeMap& modes, ModuleRuleMap& rules, std::string& error) {
    modes = configured_modes;
    rules = configured_rules;
    if (!configuration_ok)
        error = "injected malformed module configuration";
    return configuration_ok;
}
std::string resolve_module_backend(const ModuleEntry& module, const Config& config,
                                   const ModuleModeMap&) {
    return config.module_mount_enabled && available &&
                   (module.id == "owned" || module.id == unsupported_module)
               ? "sumh"
               : "none";
}

namespace sumh {
void invalidate_active_state() {
    mappings_active = false;
}
void clear_replayable_mappings() {
    replayable.clear();
}
std::vector<std::string> replayable_module_ids() {
    return replayable;
}
bool record_replayable_mappings(const std::vector<ModuleEntry>& selected) {
    if (!record_ok)
        return false;
    replayable.clear();
    for (const auto& module : selected)
        replayable.push_back(module.id);
    return true;
}
bool reset_runtime_state(std::string& error) {
    ++reset_calls;
    mappings_active = false;
    installed_modules.clear();
    if (!prepare_ok)
        error = "injected runtime reset failure";
    return prepare_ok;
}
bool prepare_modules(const std::vector<ModuleEntry>& selected, const Config&, const ModuleRuleMap&,
                     ModuleMountPlan& plan, std::string& error, bool skip_replacements) {
    ++compile_calls;
    assert(current_namespace_call != 0);
    if (!compile_ok) {
        error = "injected invalid module tree";
        return false;
    }
    for (const auto& module : selected) {
        if (module.id == unsupported_module) {
            error = module.id + ": unsupported replacement";
            if (!skip_replacements)
                return false;
            plan.rejected_replacements.push_back(error);
            continue;
        }
        plan.modules.push_back(module);
        plan.mappings.push_back({module.id, std::to_string(current_namespace_call), false});
    }
    error.clear();
    return true;
}
bool apply_modules(const ModuleMountPlan& plan) {
    ++mount_calls;
    // A backend may install some rules before detecting a failed rule.
    mappings_active = true;
    for (const auto& mapping : plan.mappings) {
        // A plan compiled in an earlier namespace child cannot be carried in
        // ordinary parent memory: rebuild and apply must share this callback.
        assert(mapping.source == std::to_string(current_namespace_call));
        installed_modules.push_back(mapping.path);
    }
    return mount_ok;
}
bool apply_feature_config(const Config&, std::string& error, bool, bool) {
    ++feature_calls;
    if (!features_ok)
        error = "injected base feature failure";
    return features_ok;
}
bool apply_maps_config(const Config&, std::string& error, bool restore) {
    ++maps_calls;
    if (!restore || maps_ok)
        return true;
    error = "injected missing managed maps path";
    return false;
}
bool restore_managed_kstat_rules(const Config&, std::string& error) {
    ++kstat_calls;
    if (!kstat_ok)
        error = "injected missing managed kstat source";
    return kstat_ok;
}
bool restore_persisted_hide_rules(std::string&) {
    ++hide_restore_calls;
    return true;
}
}  // namespace sumh

namespace {
constexpr int kMaxBootAttempts = 3;
bool claim_mount_orchestrator() {
    return true;
}
fs::path recovery_attempts_file() {
    return fixture_dir / "run" / "boot_attempts";
}
fs::path recovery_disabled_file() {
    return fixture_dir / "run" / "mount_disabled";
}
int read_boot_attempts() {
    return attempts;
}
void write_boot_attempts(int value) {
    attempts = value;
}
bool sumh_usable() {
    return available;
}
#include "sumh_backend_features_under_test.inc"
}  // namespace
#include "sumh_backend_lifecycle_under_test.inc"
}  // namespace sumhp::mount

int main() {
    using sumhp::mount::mount_all_enabled;
    using sumhp::mount::refresh_sumh_modules;
    const sumhp::Config config;
    fixture_dir =
        fs::temp_directory_path() /
        fs::path("sumh-backend-" +
                 std::to_string(std::chrono::steady_clock::now().time_since_epoch().count()));

    // Invalid saved configuration must fail before touching live mappings or
    // marking this boot as mounted; replay cannot silently discard path rules.
    reset();
    configuration_ok = false;
    mappings_active = true;
    assert(!mount_all_enabled(config).ok);
    assert(mappings_active && reset_calls == 0 && mount_calls == 0 && attempts == 0);
    assert(replayable == std::vector<std::string>{"owned"});
    assert(!refresh_sumh_modules(config));
    assert(mappings_active && reset_calls == 0 && mount_calls == 0);

    // A well-formed configuration can still contain an unreadable or invalid
    // module tree; compilation failure must also preserve the live plan.
    reset();
    compile_ok = false;
    mappings_active = true;
    bool mappings_applied = true;
    assert(!mount_all_enabled(config).ok);
    assert(mappings_active && reset_calls == 0 && mount_calls == 0 && attempts == 0);
    assert(replayable == std::vector<std::string>{"owned"});
    assert(!refresh_sumh_modules(config, &mappings_applied));
    assert(!mappings_applied);
    assert(mappings_active && reset_calls == 0 && mount_calls == 0);
    assert(hide_restore_calls == 0);

    // Without a SUMH kernel the orchestrator refuses to mount anything.
    reset();
    available = false;
    assert(!mount_all_enabled(config).ok);
    assert(attempts == 0 && reset_calls == 0 && mount_calls == 0);
    assert(replayable == std::vector<std::string>{"owned"});

    reset();
    maps_ok = false;
    assert(!mount_all_enabled(config).ok);
    assert(reset_calls == 1 && mount_calls == 1 && feature_calls == 1 && maps_calls == 1);
    assert(mappings_active && installed_modules == std::vector<std::string>{"owned"});
    assert(replayable == std::vector<std::string>{"owned"});

    // A post-boot missing path reports failure without undoing the rebuilt
    // module plan or preventing independent persisted hide-rule restoration.
    reset();
    maps_ok = false;
    assert(!refresh_sumh_modules(config, &mappings_applied));
    assert(mappings_applied);
    assert(reset_calls == 1 && mount_calls == 1 && feature_calls == 1 && maps_calls == 1);
    assert(mappings_active && installed_modules == std::vector<std::string>{"owned"});
    assert(hide_restore_calls == 1 && replayable == std::vector<std::string>{"owned"});
    maps_ok = true;
    assert(refresh_sumh_modules(config, &mappings_applied));
    assert(mappings_applied);
    assert(mappings_active && hide_restore_calls == 2 && feature_calls == 2 && maps_calls == 2);

    reset();
    kstat_ok = false;
    assert(!mount_all_enabled(config).ok);
    assert(reset_calls == 1 && mount_calls == 1 && kstat_calls == 1);
    assert(mappings_active && installed_modules == std::vector<std::string>{"owned"});
    reset();
    kstat_ok = false;
    assert(!refresh_sumh_modules(config, &mappings_applied));
    assert(mappings_applied && reset_calls == 1 && kstat_calls == 1);
    assert(mappings_active && installed_modules == std::vector<std::string>{"owned"});
    assert(hide_restore_calls == 1);

    // Base feature failure still performs the original full cleanup; managed
    // path-rule restore failures are isolated from the module transaction.
    reset();
    features_ok = false;
    assert(!refresh_sumh_modules(config, &mappings_applied));
    assert(!mappings_applied);
    assert(reset_calls == 2 && !mappings_active && installed_modules.empty());
    assert(feature_calls == 1 && maps_calls == 0 && hide_restore_calls == 0);
    reset();
    features_ok = false;
    assert(!mount_all_enabled(config).ok);
    assert(reset_calls == 2 && !mappings_active && maps_calls == 0);

    // Failures constructing the module view still remove partial rules and
    // must not try applying features on top of an incomplete mapping set.
    for (int failure = 0; failure < 2; ++failure) {
        reset();
        prepare_ok = failure != 0;
        mount_ok = failure != 1;
        assert(!refresh_sumh_modules(config));
        assert(!mappings_active && installed_modules.empty());
        assert(feature_calls == 0 && hide_restore_calls == 0);
    }

    // A preflight failure happens before this boot is claimed: no cleanup,
    // no counter bump, and the saved replay plan survives. The preflight is
    // the prepare_modules compile step, so fail that, not the later
    // runtime-state reset.
    reset();
    compile_ok = false;
    assert(!mount_all_enabled(config).ok);
    assert(reset_calls == 0 && mount_calls == 0 && attempts == 0);
    assert(replayable == std::vector<std::string>{"owned"});

    for (int failure = 0; failure < 2; ++failure) {
        reset();
        mount_ok = failure != 0;
        record_ok = failure != 1;
        assert(!mount_all_enabled(config).ok);
        assert(reset_calls == 2 && !mappings_active && installed_modules.empty());
        assert(feature_calls == 0 && replayable.empty());
    }

    reset();
    const auto successful = mount_all_enabled(config);
    assert(successful.ok && !successful.skipped && successful.mounts == 0);
    assert(reset_calls == 1 && mappings_active && feature_calls == 1);
    reset();
    unsupported_module = "skipped";
    const auto partial = mount_all_enabled(config);
    assert(partial.ok && !partial.skipped && partial.skipped_replacements == 1 &&
           partial.backend == "sumh(1)");
    assert(replayable == std::vector<std::string>{"owned"});
    assert(installed_modules == replayable);
    reset();
    unsupported_module = "owned";
    const auto incompatible = mount_all_enabled(config);
    assert(incompatible.ok && incompatible.skipped && incompatible.skipped_replacements == 1);
    assert(installed_modules.empty() && replayable.empty());
    reset();
    auto disabled = config;
    disabled.module_mount_enabled = false;
    const auto skipped = mount_all_enabled(disabled);
    assert(skipped.ok && skipped.skipped && skipped.backend == "none");
    assert(installed_modules.empty() && replayable.empty() && feature_calls == 1);
    reset();
    available = false;
    assert(mount_all_enabled(disabled).skipped);
    assert(!refresh_sumh_modules(disabled) && mount_calls == 0);
    reset();
    replayable.clear();
    assert(!refresh_sumh_modules(config));
    assert(reset_calls == 0 && mount_calls == 0 && feature_calls == 0);
    reset();
    available = false;
    assert(!refresh_sumh_modules(config));
    assert(reset_calls == 0 && mount_calls == 0 && feature_calls == 0);

    fs::remove_all(fixture_dir);
    std::cout << "sumh_backend_lifecycle_test: all checks passed\n";
}
