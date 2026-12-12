#pragma once
#include <string>
#include <vector>

namespace sumhp {
int embedded_command(const std::vector<std::string>& args);
int embedded_mount();
void embedded_post_fs_data();
void embedded_restore_kernel_build(bool boot_completed = false);
void embedded_mount_skipped(const std::string& reason);
void embedded_record_mount_result(const std::string& owner, const std::string& state,
                                  const std::string& detail);
std::string embedded_mount_result_json();
void embedded_boot_completed();
std::string embedded_external_mount_owner();
}  // namespace sumhp
