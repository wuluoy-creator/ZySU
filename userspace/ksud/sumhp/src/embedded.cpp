#include "sumhp/embedded.hpp"
#include <unistd.h>
#include <cerrno>
#include <filesystem>
#include <fstream>
#include <iostream>
#include "core/command.hpp"
#include "core/daemon.hpp"
#include "core/json.hpp"
#include "core/ksucalls.hpp"
#include "core/log.hpp"
#include "core/runtime.hpp"
#include "module/metamodule.hpp"
#include "mount/backend.hpp"
#include "sumhp/config.hpp"
#include "sumhp/sumh_client.hpp"
#include "terminal.hpp"
#include "utils.hpp"

namespace sumhp {
namespace {
std::filesystem::path mount_result_file() {
    return runtime_data_dir() / "run" / "mount_result";
}
}  // namespace

void embedded_record_mount_result(const std::string& owner, const std::string& state,
                                  const std::string& detail) {
    JsonValue record = JsonValue::object();
    record.o["owner"] = owner;
    record.o["state"] = state;
    record.o["detail"] = detail;
    const auto level = state == "failed" ? logging::Level::Error : logging::Level::Info;
    logging::write(level, "boot", "mount " + state + " owner=" + owner + ": " + detail);
    if (!write_boot_marker(mount_result_file(), stringify_json(record)))
        logging::write(logging::Level::Error, "boot", "could not record the boot mount result");
}

std::string embedded_mount_result_json() {
    std::ifstream in(mount_result_file());
    const auto boot = runtime_boot_id();
    std::string line;
    JsonValue record;
    std::string error;
    if (boot.empty() || !std::getline(in, line) || line != boot || !std::getline(in, line) ||
        !parse_json(line, record, error) || !record.is_object())
        return "null";
    return line;
}

int embedded_command(const std::vector<std::string>& args) try {
    if (!args.empty() && (args[0] == "version" || args[0] == "--version"))
        return run_command(args);
    if (geteuid() != 0) {
        return ksud::terminal::error("SUMHP requires root",
                                     "Run this command from an authorized root shell.");
    }
    if (args.empty() || args[0] == "help" || args[0] == "--help" || args[0] == "-h" ||
        args[0] == "version" || args[0] == "--version" || args[0] == "daemon")
        return run_command(args);
    return run_via_daemon(args, true);
} catch (const std::exception& error) {
    return ksud::terminal::error(std::string("SUMHP: ") + error.what());
}

int embedded_mount() try {
    std::string error;
    if (!prepare_runtime(error) ||
        (!std::filesystem::exists(runtime_config_file()) && !write_default_config(error))) {
        embedded_record_mount_result("sumh", "failed", error);
        return 1;
    }
    std::string output;
    const int result = run_via_daemon({"module", "mount-all"}, false, &output);
    JsonValue report;
    if (!parse_json(output, report, error) || !report.is_object()) {
        embedded_record_mount_result("sumh", "failed", "mount report unavailable (see controller log)");
        return 1;
    }
    const auto* detail = report.find("detail");
    const auto* skipped = report.find("skipped");
    const auto* replacements = report.find("skipped_replacements");
    const char* state = "completed";
    if (result != 0)
        state = "failed";
    else if (skipped && skipped->is_bool() && skipped->b)
        state = "skipped";
    else if (replacements && replacements->is_number() && replacements->n > 0)
        state = "partial";
    embedded_record_mount_result("sumh", state, detail && detail->is_string() ? detail->s : "");
    return result;
} catch (const std::exception& error) {
    embedded_record_mount_result("sumh", "failed", error.what());
    return 1;
}

void embedded_restore_kernel_build(bool boot_completed) {
    if (ksud::is_safe_mode()) {
        return;
    }
    // Kernel identity is independent of which backend owns module mounts.
    if (sumh::is_available()) {
        Config config;
        std::string error;
        if (!prepare_runtime(error)) {
            logging::write(logging::Level::Error, "boot",
                           "prepare kernel build settings: " + error);
            return;
        }
        errno = 0;
        if (read_config_file(config, error)) {
            if (config.enable_kernel_build_spoof && !boot_completed &&
                config.kernel_build_apply_stage == "boot-completed")
                return;
            if (!sumh::set_kernel_build(config.enable_kernel_build_spoof,
                                        config.kernel_build_release, config.kernel_build_version)) {
                logging::write(logging::Level::Error, "boot",
                               "failed to restore kernel build spoof");
            }
        } else if (errno != ENOENT) {
            logging::write(logging::Level::Error, "boot", "read kernel build settings: " + error);
        }
    }
}

void embedded_boot_completed() {
    logging::write(logging::Level::Info, "boot", "boot completed");
    mount::recovery_boot_completed();
    // Retry an early restoration that could not reach the kernel yet.
    embedded_restore_kernel_build(true);
    if (ksud::is_safe_mode()) {
        return;
    }
    // Path identities are resolved only after module mounts have settled.
    // Maps filtering is independent of which controller owns those mounts.
    if (sumh::is_available() && run_via_daemon({"sumh", "maps", "apply"}) != 0) {
        logging::write(logging::Level::Error, "boot", "failed to restore maps path rules");
    }
    if (sumh::is_available() && run_via_daemon({"sumh", "kstat", "apply"}) != 0) {
        logging::write(logging::Level::Error, "boot", "failed to restore kstat path rules");
    }
    if (!embedded_external_mount_owner().empty()) {
        return;
    }
    if (run_via_daemon({"hide", "apply"}) != 0) {
        logging::write(logging::Level::Error, "boot", "failed to restore user hide rules");
    }
}

void embedded_post_fs_data() {
    std::string error;
    if (!prepare_runtime(error) || !logging::prepare_boot_log(error)) {
        logging::write(logging::Level::Error, "boot", "prepare built-in controller: " + error);
        return;
    }
    logging::write(logging::Level::Info, "boot",
                   "post-fs-data; state=" + runtime_data_dir().string());
}

void embedded_mount_skipped(const std::string& reason) {
    embedded_record_mount_result("", "skipped", reason);
}

std::string embedded_external_mount_owner() {
    return ksud::metamodule_mount_owner();
}
}  // namespace sumhp

extern "C" int ksu_sumh_ioctl(unsigned long cmd, void* arg) {
    return ksud::ksuctl(static_cast<int>(cmd), arg);
}
