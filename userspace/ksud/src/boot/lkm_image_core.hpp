#pragma once

#include "image_format.hpp"

#include <unordered_map>

namespace ksud::boot::lkm_image {

struct RawImageInfo {
    std::uint64_t text_offset = 0;
    std::size_t image_size = 0;
    std::uint64_t flags = 0;
};

Result<std::vector<std::uint8_t>> extract_boot_kernel(const std::uint8_t* data, std::size_t size);
Result<std::vector<std::uint8_t>> replace_boot_kernel(const std::uint8_t* data, std::size_t size,
                                                      const std::uint8_t* kernel,
                                                      std::size_t kernel_size);

inline Result<std::vector<std::uint8_t>> extract_boot_kernel(
    const std::vector<std::uint8_t>& data) {
    return extract_boot_kernel(data.data(), data.size());
}

inline Result<std::vector<std::uint8_t>> replace_boot_kernel(
    const std::vector<std::uint8_t>& data, const std::vector<std::uint8_t>& kernel) {
    return replace_boot_kernel(data.data(), data.size(), kernel.data(), kernel.size());
}

Result<RawImageInfo> parse_arm64_image(const std::uint8_t* data, std::size_t size);

inline Result<RawImageInfo> parse_arm64_image(const std::vector<std::uint8_t>& data) {
    return parse_arm64_image(data.data(), data.size());
}

struct MapSymbol {
    std::uint64_t address = 0;
    std::string name;
};

class SymbolMap {
public:
    static Result<SymbolMap> create(std::vector<MapSymbol> entries);

    Result<MapSymbol> resolve(const std::string& requested_name) const;
    std::optional<MapSymbol> resolve_module_symbol(const std::string& requested_name) const;
    std::vector<MapSymbol> variants(const std::string& requested_name) const;
    std::optional<std::uint64_t> next_address(std::uint64_t address) const;
    const std::vector<MapSymbol>& entries() const { return entries_; }

private:
    explicit SymbolMap(std::vector<MapSymbol> entries);

    std::vector<MapSymbol> entries_;
    std::unordered_map<std::string, std::vector<std::size_t>> by_name_;
    std::unordered_map<std::string, std::vector<std::size_t>> by_normalized_name_;
};

struct RecoveredKallsyms {
    SymbolMap symbols;
    std::string layout;
    std::size_t count = 0;
    std::size_t token_table_offset = 0;
    std::size_t token_index_offset = 0;
    std::size_t names_offset = 0;
    std::size_t markers_offset = 0;
    std::size_t offsets_offset = 0;
    std::size_t relative_base_offset = 0;
};

std::vector<RecoveredKallsyms> recover_arm64_kallsyms_candidates(const std::uint8_t* data,
                                                                 std::size_t size);
Result<RecoveredKallsyms> recover_arm64_kallsyms(const std::uint8_t* data, std::size_t size);

}  // namespace ksud::boot::lkm_image
