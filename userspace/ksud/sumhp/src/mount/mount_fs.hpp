#pragma once

// Shared low-level filesystem primitives for the SUMHP SUMH backend.

#include <cstdint>
#include <functional>
#include <string>
#include <vector>
#include "core/log.hpp"

struct stat;

namespace sumhp::mount::fsutil {

// Read native opaque metadata or the module .replace marker.
bool directory_is_opaque(const std::string& path, bool& opaque);
// Recognize both character-device and native OverlayFS attribute whiteouts.
bool path_is_whiteout(const std::string& path, bool& whiteout);
bool stat_is_whiteout(const std::string& path, const struct stat& st, bool& whiteout);

enum class NType : std::uint8_t { Regular, Directory, Symlink, Whiteout };
// Classify a module entry with whiteout detection. Throws on unreadable
// metadata or unsupported entry types.
NType type_from_lstat(const std::string& path, const struct stat& st);

std::string decode_mount_path(const std::string& input);

// Run fn inside PID 1's mount namespace (fork + setns(/proc/1/ns/mnt)).
// The caller's own namespace is never changed (safe to call from the daemon).
// Returns true iff the child ran fn and it returned true.
bool run_in_init_mount_ns(const std::function<bool()>& fn);
// Return the child's errno and a bounded diagnostic to the parent on failure.
// The callback writes its diagnostic to error before returning false.
bool run_in_init_mount_ns(const std::function<bool()>& fn, std::string& error);

// Append a line to the unified SUMHP diagnostic log.
void mlog(const std::string& msg, logging::Level level = logging::Level::Info);

// "/system" for system, "/<p>" otherwise.
std::string partition_mount_point(const std::string& partition);

// Partitions a metamodule manages, in mount order. system first.
const std::vector<std::string>& managed_partitions();
// Configured names extend the built-in partitions.
std::vector<std::string> managed_partitions(const std::vector<std::string>& extra);

}  // namespace sumhp::mount::fsutil
