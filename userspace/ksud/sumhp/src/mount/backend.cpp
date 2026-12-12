#include "mount/backend.hpp"
#include <iterator>

#include "core/json.hpp"
#include "core/runtime.hpp"
#include "mount/mount_fs.hpp"
#include "mount/sumh.hpp"
#include "sumhp/sumh_client.hpp"
#include "utils.hpp"

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <functional>
#include <map>
#include <set>
#include <sstream>
#include <string>
#include <vector>

#include <fcntl.h>
#include <sys/file.h>
#include <unistd.h>

namespace sumhp::mount {

namespace fs = std::filesystem;

namespace {
bool apply_sumh_features(const Config& config, bool& rule_restore_ok) {
    rule_restore_ok = true;
    if (!::sumhp::sumh::is_available()) {
        return true;
    }
    std::string error;
    if (!sumh::apply_feature_config(config, error, false, false)) {
        fsutil::mlog("sumh: feature apply failed: " + error, logging::Level::Error);
        return false;
    }
    const bool restore_maps = ksud::getprop("sys.boot_completed") == "1";
    if (!sumh::apply_maps_config(config, error, restore_maps)) {
        rule_restore_ok = false;
        fsutil::mlog("sumh: maps apply failed: " + error, logging::Level::Error);
        return false;
    }
    if (restore_maps && !sumh::restore_managed_kstat_rules(config, error)) {
        rule_restore_ok = false;
        fsutil::mlog("sumh: kstat apply failed: " + error, logging::Level::Error);
        return false;
    }
    return true;
}
}  // namespace

// --- bootloop protection state ---
constexpr int kMaxBootAttempts = 3;

namespace {
fs::path recovery_attempts_file() {
    return runtime_data_dir() / "run" / "boot_attempts";
}
fs::path recovery_disabled_file() {
    return runtime_data_dir() / "run" / "mount_disabled";
}
fs::path mount_orchestrator_file() {
    return runtime_data_dir() / "run" / "mount_orchestrator_boot";
}

bool claim_mount_orchestrator() {
    return !marker_matches_current_boot(mount_orchestrator_file()) &&
           write_boot_marker(mount_orchestrator_file());
}

int read_boot_attempts() {
    std::ifstream in(recovery_attempts_file());
    int n = 0;
    in >> n;
    return n > 0 ? n : 0;
}

void write_boot_attempts(int n) {
    std::error_code ec;
    fs::create_directories(recovery_attempts_file().parent_path(), ec);
    std::ofstream out(recovery_attempts_file(), std::ios::trunc);
    out << n << "\n";
}
}  // namespace

fs::path hot_unmount_marker(const std::string& id) {
    return runtime_data_dir() / "run" / "hot_unmounted" / id;
}

bool module_hot_unmounted(const std::string& id) {
    const auto path = hot_unmount_marker(id);
    std::error_code ec;
    return fs::is_regular_file(fs::symlink_status(path, ec)) && marker_matches_current_boot(path);
}

std::vector<ModuleEntry> enumerate_mountable_modules() {
    std::vector<ModuleEntry> out;
    const fs::path root = runtime_modules_dir();
    std::error_code ec;
    if (!fs::is_directory(root, ec)) {
        return out;
    }
    for (const auto& e : fs::directory_iterator(root, ec)) {
        if (!e.is_directory(ec)) {
            continue;
        }
        const fs::path& p = e.path();
        if (!fs::exists(p / "module.prop", ec)) {
            continue;
        }
        if (fs::exists(p / "disable", ec) || fs::exists(p / "remove", ec) ||
            fs::exists(p / "skip_mount", ec) || module_hot_unmounted(p.filename().string())) {
            continue;
        }
        out.push_back({p.filename().string(), p});
    }
    std::sort(out.begin(), out.end(),
              [](const ModuleEntry& a, const ModuleEntry& b) { return a.id < b.id; });
    return out;
}

// Share the config/migration lock so legacy two-file imports and direct CLI
// mutations cannot race the daemon's module configuration snapshots.
class ModuleConfigLock {
public:
    ModuleConfigLock() = default;
    ModuleConfigLock(const ModuleConfigLock&) = delete;
    ModuleConfigLock& operator=(const ModuleConfigLock&) = delete;
    ModuleConfigLock(ModuleConfigLock&&) = delete;
    ModuleConfigLock& operator=(ModuleConfigLock&&) = delete;
    ~ModuleConfigLock() {
        if (fd_ >= 0) {
            (void)::flock(fd_, LOCK_UN);
            ::close(fd_);
        }
    }
    bool acquire(std::string& error) {
        if (!prepare_private_directory(runtime_data_dir(), error))
            return false;
        const auto path = runtime_config_file().string() + ".lock";
        fd_ = ::open(path.c_str(), O_CREAT | O_RDWR | O_CLOEXEC | O_NOFOLLOW, 0600);
        if (fd_ < 0 || ::flock(fd_, LOCK_EX) != 0) {
            error = "lock module configuration: " + std::string(std::strerror(errno));
            return false;
        }
        return true;
    }

private:
    int fd_ = -1;
};

namespace {
struct ModuleConfigRecord {
    std::string mode = "auto";
    std::vector<ModuleRule> rules;
};
using ModuleConfiguration = std::map<std::string, ModuleConfigRecord>;

bool valid_module_mode(const std::string& mode, bool path_rule = false) {
    return mode == "auto" || mode == "sumh" || mode == "none" || (path_rule && mode == "hide");
}

// Persisted configurations from the OverlayFS/Magic Mount era used these
// backends; both mounted module content, so SUMH is their direct replacement.
std::string normalized_legacy_mode(const std::string& mode) {
    return mode == "overlay" || mode == "magic" ? std::string("sumh") : mode;
}

bool valid_stored_module_rule_path(const std::string& path) {
    return !path.empty() && path.front() == '/' && path.size() < 4096 &&
           path.find('\0') == std::string::npos && path.find_first_of("\r\n") == std::string::npos;
}

JsonValue module_rules_json(const std::vector<ModuleRule>& rules) {
    JsonValue array;
    array.type = JsonValue::Type::Array;
    for (const auto& rule : rules) {
        JsonValue item = JsonValue::object();
        item.o["path"] = JsonValue(rule.path);
        item.o["mode"] = JsonValue(rule.mode);
        array.a.push_back(std::move(item));
    }
    return array;
}

bool validate_module_rules(const std::vector<ModuleRule>& rules, std::string& error) {
    if (rules.size() > 256) {
        error = "module supports at most 256 path rules";
        return false;
    }
    std::set<std::string> paths;
    std::size_t slash_escaping = 0;
    for (std::size_t index = 0; index < rules.size(); ++index) {
        const auto& rule = rules[index];
        if (!valid_module_rule_path(rule.path) || !valid_module_mode(rule.mode, true)) {
            error = "invalid module path or mode at index " + std::to_string(index);
            return false;
        }
        if (!paths.insert(rule.path).second) {
            error = "duplicate module path at index " + std::to_string(index);
            return false;
        }
        // Android JSONObject escapes '/' during both serialization passes.
        slash_escaping +=
            3 * static_cast<std::size_t>(std::count(rule.path.begin(), rule.path.end(), '/'));
    }
    if (json_quote(stringify_json(module_rules_json(rules))).size() + slash_escaping >
        56UL * 1024) {
        error = "module rules exceed the 56 KiB encoded configuration budget";
        return false;
    }
    return true;
}

bool parse_module_rules_value(const JsonValue& value, std::vector<ModuleRule>& rules,
                              std::string& error, bool strict = true) {
    if (!value.is_array()) {
        error = "module rules must be a JSON array";
        return false;
    }
    std::vector<ModuleRule> parsed;
    for (const auto& entry : value.a) {
        const auto* path = entry.find("path");
        const auto* mode = entry.find("mode");
        if (!entry.is_object() || entry.o.size() != 2 || !path || !path->is_string() || !mode ||
            !mode->is_string()) {
            error = "module rules require path and mode strings";
            return false;
        }
        if (!valid_stored_module_rule_path(path->s)) {
            error = "invalid saved module path";
            return false;
        }
        const std::string rule_mode = strict ? mode->s : normalized_legacy_mode(mode->s);
        if (!valid_module_mode(rule_mode, true)) {
            error = "invalid saved module mode";
            return false;
        }
        parsed.push_back({path->s, rule_mode});
    }
    if (strict && !validate_module_rules(parsed, error))
        return false;
    rules = std::move(parsed);
    return true;
}

bool read_module_document(const char* name, JsonValue& root, std::string& error) {
    errno = 0;
    const auto input = ksud::read_file((runtime_data_dir() / name).string());
    if (!input) {
        if (errno == ENOENT) {
            root = JsonValue::object();
            return true;
        }
        error = std::string("read ") + name + ": " + std::strerror(errno ? errno : EIO);
        return false;
    }
    if (!parse_json(*input, root, error) || !root.is_object()) {
        error = std::string("invalid ") + name + ": " +
                (error.empty() ? "expected a JSON object" : error);
        return false;
    }
    return true;
}

bool read_module_configuration(ModuleConfiguration& records, std::string& error) {
    JsonValue modes;
    JsonValue rules;
    if (!read_module_document("module_mode.json", modes, error) ||
        !read_module_document("module_rules.json", rules, error))
        return false;
    ModuleConfiguration parsed;
    for (const auto& [id, value] : modes.o) {
        // Canonical entries own their mode, including explicit auto.
        const auto* configured = rules.find(id);
        if (configured && configured->is_object())
            continue;
        if (!valid_module_id(id) || !value.is_string()) {
            error = "invalid legacy module mode for " + id;
            return false;
        }
        parsed[id].mode = normalized_legacy_mode(value.s);
        if (!valid_module_mode(parsed[id].mode)) {
            error = "invalid legacy module mode for " + id;
            return false;
        }
    }
    for (const auto& [id, value] : rules.o) {
        if (!valid_module_id(id)) {
            error = "invalid module id in module_rules.json";
            return false;
        }
        auto& record = parsed[id];
        const JsonValue* entries = &value;
        if (value.is_object()) {
            const auto* mode = value.find("mode");
            entries = value.find("rules");
            if (value.o.size() != 2 || !mode || !mode->is_string() || !entries) {
                error = "invalid module configuration for " + id;
                return false;
            }
            record.mode = normalized_legacy_mode(mode->s);
            if (!valid_module_mode(record.mode)) {
                error = "invalid module configuration for " + id;
                return false;
            }
        }
        // Existing controllers accepted noncanonical prefixes and unbounded
        // arrays. Preserve their exact matching behavior so users can repair
        // them through configure/removal; new rule sets use strict validation.
        if (!parse_module_rules_value(*entries, record.rules, error, false)) {
            error.insert(0, "invalid module configuration for " + id + ": ");
            return false;
        }
    }
    records = std::move(parsed);
    return true;
}

bool write_module_configuration(const ModuleConfiguration& records, std::string& error) {
    JsonValue root = JsonValue::object();
    for (const auto& [id, record] : records) {
        JsonValue value = JsonValue::object();
        value.o["mode"] = JsonValue(record.mode);
        value.o["rules"] = module_rules_json(record.rules);
        root.o[id] = std::move(value);
    }
    if (!ksud::write_file_atomic(runtime_data_dir() / "module_rules.json",
                                 stringify_json(root, 2) + "\n")) {
        error = "write module configuration: " + std::string(std::strerror(errno ? errno : EIO));
        return false;
    }
    return true;
}

bool update_module_configuration(const std::string& id,
                                 const std::function<void(ModuleConfigRecord&)>& update,
                                 std::string& error, bool validate_rules = true) {
    error.clear();
    if (!valid_module_id(id)) {
        error = "invalid module id";
        return false;
    }
    ModuleConfigLock lock;
    ModuleConfiguration records;
    if (!lock.acquire(error) || !read_module_configuration(records, error))
        return false;
    auto& record = records[id];
    update(record);
    if (!valid_module_mode(record.mode) ||
        (validate_rules && !validate_module_rules(record.rules, error))) {
        if (error.empty())
            error = "invalid module mode";
        return false;
    }
    // Keep auto/empty records so old module_mode.json values never reappear.
    return write_module_configuration(records, error);
}
}  // namespace

bool valid_module_id(const std::string& id) {
    return !id.empty() && id != "." && id != ".." &&
           std::all_of(id.begin(), id.end(), [](unsigned char byte) {
               return (byte >= 'a' && byte <= 'z') || (byte >= 'A' && byte <= 'Z') ||
                      (byte >= '0' && byte <= '9') || byte == '_' || byte == '-' || byte == '.';
           });
}

bool valid_module_rule_path(const std::string& path) {
    if (!valid_stored_module_rule_path(path) || (path.size() > 1 && path.back() == '/'))
        return false;
    if (path == "/")
        return true;
    std::size_t start = 1;
    while (start < path.size()) {
        const auto end = path.find('/', start);
        const auto segment = path.substr(start, end == std::string::npos ? end : end - start);
        if (segment.empty() || segment == "." || segment == "..")
            return false;
        if (end == std::string::npos)
            break;
        start = end + 1;
    }
    return true;
}

bool parse_module_rules(const std::string& json, std::vector<ModuleRule>& rules,
                        std::string& error) {
    error.clear();
    JsonValue value;
    return parse_json(json, value, error) && parse_module_rules_value(value, rules, error);
}

bool load_module_configuration(ModuleModeMap& modes, ModuleRuleMap& rules, std::string& error) {
    error.clear();
    ModuleConfigLock lock;
    ModuleConfiguration records;
    if (!lock.acquire(error) || !read_module_configuration(records, error))
        return false;
    ModuleModeMap parsed_modes;
    ModuleRuleMap parsed_rules;
    for (const auto& [id, record] : records) {
        if (record.mode != "auto")
            parsed_modes[id] = record.mode;
        if (!record.rules.empty())
            parsed_rules[id] = record.rules;
    }
    modes = std::move(parsed_modes);
    rules = std::move(parsed_rules);
    return true;
}

bool configure_module(const std::string& id, const std::string& mode,
                      const std::vector<ModuleRule>& rules, std::string& error) {
    return update_module_configuration(
        id,
        [&](auto& record) {
            record.mode = mode;
            record.rules = rules;
        },
        error);
}

bool set_module_mode(const std::string& id, const std::string& mode, std::string& error) {
    return update_module_configuration(id, [&](auto& record) { record.mode = mode; }, error, false);
}

bool upsert_module_rule(const std::string& id, const ModuleRule& rule, std::string& error) {
    return update_module_configuration(
        id,
        [&](auto& record) {
            const auto found =
                std::find_if(record.rules.begin(), record.rules.end(),
                             [&](const auto& existing) { return existing.path == rule.path; });
            if (found == record.rules.end())
                record.rules.push_back(rule);
            else
                found->mode = rule.mode;
        },
        error);
}

bool remove_module_rule(const std::string& id, const std::string& path, std::string& error) {
    if (!valid_stored_module_rule_path(path)) {
        error = "invalid module path";
        return false;
    }
    return update_module_configuration(
        id,
        [&](auto& record) {
            record.rules.erase(std::remove_if(record.rules.begin(), record.rules.end(),
                                              [&](const auto& rule) { return rule.path == path; }),
                               record.rules.end());
        },
        error, false);
}

namespace {
// True if the module has any managed-partition tree (i.e. contributes mounts).
bool module_has_content(const ModuleEntry& m, const Config& config) {
    for (const auto& part : fsutil::managed_partitions(config.partitions)) {
        std::error_code ec;
        if (fs::is_directory(m.path / part, ec)) {
            return true;
        }
    }
    return false;
}

bool sumh_usable() {
    const auto version = ::sumhp::sumh::version_info();
    return version.status == ::sumhp::sumh::Status::Available;
}
}  // namespace

std::string resolve_module_backend(const ModuleEntry& m, const Config& config,
                                   const ModuleModeMap& modes) {
    if (!config.module_mount_enabled || !module_has_content(m, config)) {
        return "none";  // no managed-partition tree → contributes no mounts
    }
    std::string mode = "auto";
    const auto it = modes.find(m.id);
    if (it != modes.end() && !it->second.empty()) {
        mode = it->second;
    }
    if (mode == "none") {
        return "none";
    }
    return sumh_usable() ? "sumh" : "none";
}

MountReport mount_all_enabled(const Config& config) {
    MountReport report;
    fsutil::mlog("mount plan begin config=" + runtime_config_file().string());
    ModuleModeMap modes;
    ModuleRuleMap rules;
    if (config.module_mount_enabled && !load_module_configuration(modes, rules, report.detail)) {
        fsutil::mlog(report.detail, logging::Level::Error);
        return report;
    }

    if (!::sumhp::sumh::is_available()) {
        if (!config.module_mount_enabled) {
            report.ok = report.skipped = true;
            report.backend = "none";
            report.detail = "built-in module mounting is disabled by configuration";
            fsutil::mlog(report.detail);
        } else {
            report.detail = "SUMH is unavailable; refusing module mount-all";
            fsutil::mlog(report.detail, logging::Level::Error);
        }
        return report;
    }

    const auto modules = config.module_mount_enabled ? enumerate_mountable_modules()
                                                     : std::vector<ModuleEntry>{};
    report.modules = static_cast<int>(modules.size());

    // SUMH is the only mount capability: every module with managed-partition
    // content mounts through the kernel, unless its saved mode is "none".
    std::vector<ModuleEntry> sumh_set;
    for (const auto& m : modules) {
        const std::string mode = resolve_module_backend(m, config, modes);
        fsutil::mlog("selected module=" + m.id + " backend=" + mode);
        if (mode == "sumh") {
            sumh_set.push_back(m);
        }
        // "none" → skip
    }

    fsutil::mlog("orchestrator: sumh=" + std::to_string(sumh_set.size()));

    if (!fsutil::run_in_init_mount_ns(
            [&]() {
                sumh::ModuleMountPlan plan;
                return sumh::prepare_modules(sumh_set, config, rules, plan, report.detail, true);
            },
            report.detail)) {
        fsutil::mlog("sumh: mount preflight failed: " + report.detail, logging::Level::Error);
        return report;
    }

    if (!claim_mount_orchestrator()) {
        report.detail = "module mount-all already ran this boot or its state could not be recorded";
        fsutil::mlog(report.detail, logging::Level::Warning);
        return report;
    }
    sumh::invalidate_active_state();
    sumh::clear_replayable_mappings();

    // Bootloop protection: refuse to mount if previous boots never confirmed
    // completion, so a bad mount cannot brick boot. The counter is bumped here
    // and cleared by recovery_boot_completed() once boot_completed is reached.
    std::error_code ec;
    fs::create_directories(recovery_attempts_file().parent_path(), ec);
    if (fs::exists(recovery_disabled_file(), ec)) {
        std::string error;
        const bool cleanup_ok = sumh::reset_runtime_state(error);
        if (!cleanup_ok) {
            fsutil::mlog("sumh: bootloop cleanup failed: " + error, logging::Level::Error);
        }
        report.ok = report.skipped = cleanup_ok;
        report.detail =
            cleanup_ok ? "mounting disabled by bootloop protection; run 'ksud sumhp recovery reset'"
                       : "mounting disabled, but SUMH cleanup failed (see controller log)";
        return report;
    }
    const int attempts = read_boot_attempts();
    if (attempts >= kMaxBootAttempts) {
        std::string error;
        const bool cleanup_ok = sumh::reset_runtime_state(error);
        if (!cleanup_ok) {
            fsutil::mlog("sumh: bootloop cleanup failed: " + error, logging::Level::Error);
        }
        std::ofstream(recovery_disabled_file().string(), std::ios::trunc).put('\n');
        report.ok = report.skipped = cleanup_ok;
        report.detail =
            cleanup_ok
                ? "bootloop protection tripped after " + std::to_string(attempts) +
                      " unconfirmed boots; mounting disabled (run 'ksud sumhp recovery reset')"
                : "bootloop protection tripped, but SUMH cleanup failed (see controller log)";
        return report;
    }
    write_boot_attempts(attempts + 1);

    bool sumh_rules_ok = true;
    {
        std::string error;
        sumh_rules_ok = fsutil::run_in_init_mount_ns(
            [&]() {
                sumh::ModuleMountPlan plan;
                if (!sumh::prepare_modules(sumh_set, config, rules, plan, error, true))
                    return false;
                for (const auto& rejection : plan.rejected_replacements)
                    fsutil::mlog("sumh: skipping module " + rejection, logging::Level::Warning);
                if (sumh::reset_runtime_state(error) && sumh::apply_modules(plan)) {
                    if (sumh::record_replayable_mappings(plan.modules))
                        return true;
                    error = "failed to commit the boot mapping plan";
                }
                std::string cleanup_error;
                (void)sumh::reset_runtime_state(cleanup_error);
                if (error.empty())
                    error = "failed to apply prepared module mappings";
                return false;
            },
            error);
        if (!sumh_rules_ok) {
            report.detail = "SUMH rebuild failed: " + error;
            fsutil::mlog(report.detail, logging::Level::Error);
            sumh::clear_replayable_mappings();
        }
    }

    bool features_ok = true;
    bool rule_restore_ok = true;
    if (sumh_rules_ok) {
        features_ok = apply_sumh_features(config, rule_restore_ok);
    } else {
        features_ok = false;
    }
    // A failed path-rule restore must not erase module rules that were successfully
    // rebuilt. Base feature failures retain the existing transaction cleanup.
    if (sumh_rules_ok && !features_ok && rule_restore_ok) {
        std::string error;
        (void)sumh::reset_runtime_state(error);
    }
    const bool ok = features_ok && sumh_rules_ok;

    const auto accepted = sumh_rules_ok ? sumh::replayable_module_ids().size() : 0;
    report.skipped_replacements = sumh_rules_ok && accepted < sumh_set.size()
                                      ? sumh_set.size() - accepted
                                      : 0;
    report.backend = config.module_mount_enabled ? "sumh(" + std::to_string(accepted) + ")" : "none";
    report.ok = ok;
    report.skipped = ok && (!config.module_mount_enabled ||
                            (accepted == 0 && report.skipped_replacements > 0));
    report.mounts = 0;  // SUMH redirects in-kernel; no mount points are created
    if (report.detail.empty()) {
        if (!ok)
            report.detail = "SUMH configuration could not be applied (see controller log)";
        else if (!config.module_mount_enabled)
            report.detail = "built-in module mounting is disabled by configuration";
        else if (report.skipped_replacements != 0)
            report.detail = "modules with directory replacement were skipped (see controller log)";
        else
            report.detail = "ok";
    }
    fsutil::mlog("mount plan complete backend=" + report.backend + " modules=" +
                     std::to_string(report.modules) + " result=" + (ok ? "ok" : "failed"),
                 ok ? logging::Level::Info : logging::Level::Error);
    return report;
}

bool unmount_all(const Config& config) {
    return fsutil::run_in_init_mount_ns([&]() { return sumh::unmount_all(config); });
}

bool refresh_sumh_modules(const Config& config, bool* mappings_applied) {
    if (mappings_applied)
        *mappings_applied = false;
    if (!config.module_mount_enabled || !sumh_usable()) {
        return false;
    }
    const auto replayable = sumh::replayable_module_ids();
    if (replayable.empty()) {
        fsutil::mlog("sumh: refusing post-boot mapping replay without a "
                     "SUMH-owned boot plan",
                     logging::Level::Error);
        return false;
    }
    const std::set<std::string> replayable_set(replayable.begin(), replayable.end());
    const auto all = enumerate_mountable_modules();
    std::vector<ModuleEntry> selected;
    for (const auto& module : all) {
        if (replayable_set.count(module.id) != 0) {
            selected.push_back(module);
        }
    }
    ModuleModeMap modes;
    ModuleRuleMap rules;
    std::string error;
    if (!load_module_configuration(modes, rules, error)) {
        fsutil::mlog(error, logging::Level::Error);
        return false;
    }
    // Compilation must finish before clearing the live store. The prepared
    // batch stays in this callback because namespace entry forks on Android.
    const bool mount_ok = fsutil::run_in_init_mount_ns(
        [&]() {
            sumh::ModuleMountPlan plan;
            if (!sumh::prepare_modules(selected, config, rules, plan, error))
                return false;
            if (sumh::reset_runtime_state(error) && sumh::apply_modules(plan))
                return true;
            std::string cleanup_error;
            (void)sumh::reset_runtime_state(cleanup_error);
            if (error.empty())
                error = "failed to apply prepared module mappings";
            return false;
        },
        error);
    if (!mount_ok) {
        fsutil::mlog("sumh: refresh failed: " + error, logging::Level::Error);
        return false;
    }
    bool rule_restore_ok = true;
    const bool features_ok = apply_sumh_features(config, rule_restore_ok);
    if (!features_ok && rule_restore_ok) {
        std::string cleanup_error;
        (void)sumh::reset_runtime_state(cleanup_error);
    } else {
        if (mappings_applied)
            *mappings_applied = true;
        (void)sumh::restore_persisted_hide_rules(error);
    }
    return features_ok;
}

void recovery_boot_completed() {
    if (!marker_matches_current_boot(mount_orchestrator_file()))
        return;
    std::error_code ec;
    fs::remove(recovery_attempts_file(), ec);  // boot confirmed: clear the counter
}

void recovery_reset() {
    std::error_code ec;
    fs::remove(recovery_attempts_file(), ec);
    fs::remove(recovery_disabled_file(), ec);
}

std::string recovery_status_json() {
    std::error_code ec;
    const bool disabled = fs::exists(recovery_disabled_file(), ec);
    std::ostringstream out;
    out << "{\"boot_attempts\":" << read_boot_attempts() << ",\"max_attempts\":" << kMaxBootAttempts
        << ",\"mounting_disabled\":" << (disabled ? "true" : "false") << "}";
    return out.str();
}

}  // namespace sumhp::mount
