// Production module persistence and CLI dispatch with storage fault injection.
#include "core/json.hpp"
#include "mount/backend.hpp"

#include <algorithm>
#include <cassert>
#include <cerrno>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <functional>
#include <iostream>
#include <map>
#include <optional>
#include <set>
#include <sstream>
#include <string>
#include <vector>

namespace {
namespace fs = std::filesystem;

std::map<std::string, std::string> files;
std::string unreadable;
bool write_ok = true;
bool lock_ok = true;
int writes = 0;
const std::string mode_file = "module_mode.json";
const std::string rules_file = "module_rules.json";
const fs::path fixture_dir = fs::current_path() / "module-list-fixture";
}  // namespace

namespace ksud {
const fs::path MODULE_UPDATE_DIR = fixture_dir / "modules_update";

std::optional<std::string> read_file(const std::string& path) {
    const auto name = std::filesystem::path(path).filename().string();
    if (name == unreadable) {
        errno = EACCES;
        return std::nullopt;
    }
    const auto it = files.find(name);
    errno = it == files.end() ? ENOENT : 0;
    return it == files.end() ? std::nullopt : std::optional<std::string>(it->second);
}
bool write_file_atomic(const std::filesystem::path& path, const std::string& content) {
    ++writes;
    if (!write_ok) {
        errno = ENOSPC;
        return false;
    }
    files[path.filename().string()] = content;
    return true;
}
}  // namespace ksud

namespace sumhp {
std::filesystem::path runtime_data_dir() {
    return "/mock/runtime";
}
namespace logging {
enum class Level { Error };
}
namespace mount {
namespace fsutil {
void mlog(const std::string&, logging::Level) {}
std::vector<std::string> managed_partitions(const std::vector<std::string>&) {
    return {"system", "vendor"};
}
}  // namespace fsutil
namespace sumh {
std::vector<std::string> active_module_ids() {
    return {"sumh_owned"};
}
}  // namespace sumh
bool module_hot_unmounted(const std::string& id) {
    return fs::is_regular_file(fixture_dir / "runtime" / id);
}
class ModuleConfigLock {
public:
    bool acquire(std::string& error) {
        if (!lock_ok)
            error = "injected lock error";
        return lock_ok;
    }
};
#include "sumh_module_config_under_test.inc"
}  // namespace mount

fs::path modules_dir() {
    return fixture_dir / "modules";
}

bool read_mount_config(Config&, std::string&) {
    return true;
}

#include "sumh_module_list_helpers_under_test.inc"

int run_module_update(const std::vector<std::string>& args) {
    const auto sub = args.at(1);
#include "sumh_module_commands_under_test.inc"
#include "sumh_module_list_under_test.inc"
    return 1;
}
}  // namespace sumhp

namespace {
void create_module(const fs::path& path, const std::string& name,
                   const std::string& partition = "") {
    fs::create_directories(path / partition);
    std::ofstream(path / "module.prop") << "name=" << name << '\n';
}

std::map<std::string, sumhp::JsonValue> listed_modules(bool all) {
    std::ostringstream output;
    auto* previous = std::cout.rdbuf(output.rdbuf());
    std::vector<std::string> args{"module", "list"};
    if (all)
        args.push_back("--all");
    const int status = sumhp::run_module_update(args);
    std::cout.rdbuf(previous);
    assert(status == 0);

    std::string error;
    sumhp::JsonValue response;
    assert(sumhp::parse_json(output.str(), response, error));
    std::map<std::string, sumhp::JsonValue> modules;
    for (const auto& module : response.find("modules")->a)
        assert(modules.emplace(module.find("id")->s, module).second);
    return modules;
}

void test_pending_module_list() {
    const auto live = sumhp::modules_dir();
    const auto& staged = ksud::MODULE_UPDATE_DIR;
    create_module(live / "installed", "Installed", "system");
    assert(listed_modules(true).size() == 1);

    create_module(live / "new", "New");
    create_module(staged / "new", "New", "vendor");
    create_module(live / "updated", "Old version", "system");
    create_module(staged / "updated", "New version", "vendor");
    create_module(live / "sumh_owned", "SUMH", "system");
    create_module(staged / "sumh_owned", "SUMH update", "vendor");
    create_module(live / "no_mount_next_boot", "Old tree", "system");
    create_module(staged / "no_mount_next_boot", "No tree");
    create_module(live / "removed", "Removed", "system");
    std::ofstream(live / "removed" / "remove");
    create_module(staged / "removed", "Removed pending update", "vendor");

    const auto live_modules = listed_modules(false);
    assert(live_modules.size() == 4);
    assert(live_modules.at("updated").find("name")->s == "Old version");
    assert(sumhp::run_module_update({"module", "set-mode", "new", "sumh"}) == 0);

    const auto all_modules = listed_modules(true);
    assert(all_modules.size() == 4);
    const auto& pending = all_modules.at("new");
    assert(pending.find("mode")->s == "sumh" && pending.find("strategy")->s == "none");
    assert(fs::path(pending.find("path")->s) == staged / "new");
    const auto& updated = all_modules.at("updated");
    assert(updated.find("name")->s == "New version" && updated.find("strategy")->s == "none");
    assert(all_modules.at("sumh_owned").find("strategy")->s == "sumh");
    fs::create_directories(fixture_dir / "runtime");
    std::ofstream(fixture_dir / "runtime" / "sumh_owned").put('1');
    assert(listed_modules(true).at("sumh_owned").find("strategy")->s == "none");
    assert(listed_modules(false).count("sumh_owned") == 0);
}
}  // namespace

int main() {
    using namespace sumhp;
    using namespace sumhp::mount;
    std::string error;
    ModuleModeMap modes;
    ModuleRuleMap rules;
    assert(load_module_configuration(modes, rules, error));
    assert(modes.empty() && rules.empty());

    // First commit imports both legacy files and commits mode plus replacement
    // rules with one write; unrelated modules and literal path text survive.
    // Legacy overlay/magic modes normalize to SUMH on read.
    files[mode_file] = R"({"selected":"magic","other":"overlay","mode_only":"none"})";
    files[rules_file] =
        R"({"selected":[{"path":"/old","mode":"sumh"}],"other":[{"path":"/vendor/keep ","mode":"none"}],"rules_only":[{"path":"/literal\tpath","mode":"hide"}]})";
    const auto legacy_modes = files[mode_file];
    assert(run_module_update({"module", "configure", "selected", "sumh",
                              R"([{"path":"/new path ","mode":"hide"}])"}) == 0);
    assert(writes == 1 && files[mode_file] == legacy_modes);
    assert(load_module_configuration(modes, rules, error));
    assert(modes.at("selected") == "sumh" && modes.at("other") == "sumh");
    assert(modes.at("mode_only") == "none" && modes.count("rules_only") == 0);
    assert(rules.at("selected").size() == 1 && rules.at("selected")[0].path == "/new path ");
    assert(rules.at("other")[0].path == "/vendor/keep ");
    assert(rules.at("rules_only")[0].path == "/literal\tpath");
    JsonValue document;
    assert(parse_json(files[rules_file], document, error));
    assert(document.o.size() == 4 && document.find("mode_only")->find("rules")->a.empty());

    // Explicit auto is retained even if the old file still requests magic.
    assert(run_module_update({"module", "configure", "selected", "auto", "[]"}) == 0);
    assert(load_module_configuration(modes, rules, error));
    assert(modes.count("selected") == 0 && rules.count("selected") == 0);
    assert(parse_json(files[rules_file], document, error));
    assert(document.find("selected")->find("mode")->s == "auto");
    assert(run_module_update({"module", "add-rule", "selected", "/kept ", "hide"}) == 0);
    assert(run_module_update({"module", "set-mode", "selected", "sumh"}) == 0);
    assert(run_module_update({"module", "add-rule", "selected", "/kept ", "none"}) == 0);
    assert(load_module_configuration(modes, rules, error));
    assert(modes.at("selected") == "sumh" && rules.at("selected").size() == 1);
    assert(rules.at("selected")[0].mode == "none");
    assert(run_module_update({"module", "remove-rule", "selected", "/kept "}) == 0);
    assert(load_module_configuration(modes, rules, error));
    assert(modes.at("selected") == "sumh" && rules.count("selected") == 0);

    // Save, lock, parse and read failures preserve the complete previous file.
    const auto saved = files;
    write_ok = false;
    assert(!configure_module("selected", "none", {{"/change", "hide"}}, error));
    assert(!error.empty() && files == saved);
    write_ok = true;
    lock_ok = false;
    assert(!set_module_mode("selected", "none", error));
    assert(files == saved);
    lock_ok = true;
    unreadable = mode_file;
    assert(!configure_module("selected", "none", {}, error) && files == saved);
    unreadable.clear();
    for (const auto* malformed :
         {"", "[]", R"({"selected":null})", R"({"selected":{"mode":"hide","rules":[]}})",
          R"({"selected":{"mode":"sumh","rules":[{"path":"/bad\npath","mode":"hide"}]}})"}) {
        files[rules_file] = malformed;
        const auto before = files;
        assert(!configure_module("selected", "sumh", {}, error));
        assert(!error.empty() && files == before);
        modes = {{"untouched", "none"}};
        rules = {{"untouched", {{"/kept", "hide"}}}};
        assert(!load_module_configuration(modes, rules, error));
        assert(modes.count("untouched") && rules.count("untouched"));
    }
    files = saved;

    // Previously permitted prefixes, duplicates and oversized arrays remain
    // readable and untouched when configuring another module. They can be
    // repaired as a complete configure operation or removed incrementally.
    std::vector<ModuleRule> legacy_rules{
        {"/system/lib/", "hide"}, {"/same", "none"}, {"/same", "hide"}};
    for (int index = 0; index < 257; ++index)
        legacy_rules.push_back({"/" + std::to_string(index) + "/" + std::string(230, 'x'), "none"});
    JsonValue legacy = JsonValue::object();
    legacy.o["old"] = module_rules_json(legacy_rules);
    files[rules_file] = stringify_json(legacy);
    files[mode_file] = R"({"old":"sumh"})";
    assert(load_module_configuration(modes, rules, error));
    assert(rules.at("old").size() == 260 && rules.at("old")[0].path == "/system/lib/");
    assert(configure_module("new", "sumh", {{"/safe", "hide"}}, error));
    assert(load_module_configuration(modes, rules, error));
    assert(stringify_json(module_rules_json(rules.at("old"))) ==
           stringify_json(module_rules_json(legacy_rules)));
    assert(set_module_mode("old", "sumh", error));
    assert(remove_module_rule("old", "/system/lib/", error));
    assert(load_module_configuration(modes, rules, error));
    assert(rules.at("old").size() == 259 && modes.at("old") == "sumh");
    assert(!configure_module("old", "sumh", rules.at("old"), error));
    assert(configure_module("old", "sumh", {{"/system/lib", "hide"}}, error));
    assert(load_module_configuration(modes, rules, error));
    assert(rules.at("old").size() == 1 && rules.at("new")[0].path == "/safe");
    files = saved;

    // Validate exact bytes and components, without normalizing literal spaces.
    for (const auto* bad : {"", "relative", "//", "/a//b", "/a/", "/a/./b", "/a/../b", "/.", "/..",
                            "/line\nbreak", "/carriage\rreturn"})
        assert(!valid_module_rule_path(bad));
    assert(!valid_module_rule_path(std::string("/nul\0suffix", 11)));
    assert(valid_module_rule_path("/") && valid_module_rule_path("/space /last "));
    assert(valid_module_rule_path("/" + std::string(4094, 'x')));
    assert(!valid_module_rule_path("/" + std::string(4095, 'x')));
    assert(!valid_module_id(".") && !valid_module_id("..") && !valid_module_id("a/b"));
    assert(valid_module_id("module.name-1"));
    std::vector<ModuleRule> parsed{{"/unchanged", "hide"}};
    for (const auto* bad : {"[] garbage", "{}", R"([{"path":"/x","mode":"unknown"}])",
                            R"([{"path":"/x","mode":"hide","extra":1}])",
                            R"([{"path":"/same","mode":"hide"},{"path":"/same","mode":"none"}])"}) {
        assert(!parse_module_rules(bad, parsed, error));
        assert(parsed.size() == 1 && parsed[0].path == "/unchanged");
    }
    assert(!configure_module("selected", "hide", {}, error) && files == saved);
    std::vector<ModuleRule> many;
    for (int index = 0; index < 256; ++index)
        many.push_back({"/" + std::to_string(index), "hide"});
    assert(validate_module_rules(many, error));
    many.push_back({"/extra", "hide"});
    assert(!configure_module("selected", "sumh", many, error) && files == saved);
    many.clear();
    for (int index = 0; index < 30; ++index)
        many.push_back({"/" + std::to_string(index) + "/" + std::string(2000, 'x'), "hide"});
    assert(!configure_module("selected", "sumh", many, error) && files == saved);
    // Cross-language budget includes both quoting passes and Android '/' escaping.
    const std::vector<ModuleRule> sample{{"/system/a", "hide"}};
    assert(json_quote(stringify_json(module_rules_json(sample))).size() + 6 == 53);
    assert(run_module_update({"module", "configure", "selected", "sumh"}) == 1);
    assert(files == saved);
    test_pending_module_list();
    std::cout << "sumh_module_config_test: all checks passed\n";
}
