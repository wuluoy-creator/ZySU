#include "metamodule.hpp"
#include "../../sumhp/include/sumhp/embedded.hpp"
#include "../defs.hpp"
#include "../log.hpp"
#include "module.hpp"

#include <sys/stat.h>

namespace ksud {

namespace {
bool file_exists(const std::string& path) {
    struct stat st{};
    return stat(path.c_str(), &st) == 0;
}

std::string get_enabled_metamodule_script_path(const std::string& script_name,
                                               std::string& module_id) {
    const std::string module_path = get_metamodule_path();
    if (module_path.empty()) {
        return "";
    }

    if (file_exists(module_path + "/" + DISABLE_FILE_NAME)) {
        LOGI("Metamodule is disabled, skipping %s", script_name.c_str());
        return "";
    }

    std::string script_path = module_path + "/" + script_name;
    if (!file_exists(script_path)) {
        return "";
    }

    module_id = std::filesystem::path(module_path).filename().string();
    return script_path;
}
}  // namespace

int metamodule_exec_stage_script(const std::string& stage, ScriptWait wait) {
    std::string module_id;
    const std::string script = get_enabled_metamodule_script_path(stage + ".sh", module_id);
    return run_script(script, wait, module_id, nullptr, nullptr, ScriptExitPolicy::ObserveExit);
}

int metamodule_exec_mount_script() {
    std::string module_id;
    const std::string script =
        get_enabled_metamodule_script_path(METAMODULE_MOUNT_SCRIPT, module_id);

    if (script.empty()) {
        LOGI("Using built-in SUMHP mount backend");
        const int ret = sumhp::embedded_mount();
        if (ret != 0)
            LOGE("Built-in SUMHP mount failed: %d", ret);
        return ret;
    }

    LOGI("External metamodule found, executing metamount.sh: %s", script.c_str());
    struct stat info{};
    if (stat(script.c_str(), &info) != 0 || !S_ISREG(info.st_mode)) {
        sumhp::embedded_record_mount_result(module_id, "failed", "metamount.sh is not a regular file");
        return 1;
    }
    const int ret = run_script(script, ScriptWait::forever(), module_id, "MODULE_DIR", MODULE_DIR);

    if (ret == 0) {
        sumhp::embedded_record_mount_result(module_id, "completed", "");
        LOGI("External metamodule mount script executed successfully");
    } else {
        sumhp::embedded_record_mount_result(module_id, "failed",
                                            "metamount.sh exited with status " + std::to_string(ret));
        LOGE("External metamodule mount script failed with status: %d", ret);
    }

    return ret;
}

std::string metamodule_mount_owner() {
    std::string module_id;
    get_enabled_metamodule_script_path(METAMODULE_MOUNT_SCRIPT, module_id);
    return module_id;
}

int metamodule_exec_uninstall_script(const std::string& module_id) {
    std::string metamodule_id;
    const std::string script =
        get_enabled_metamodule_script_path(METAMODULE_METAUNINSTALL_SCRIPT, metamodule_id);
    return run_script(script, ScriptWait::forever(), metamodule_id, "MODULE_ID", module_id.c_str());
}

}  // namespace ksud
