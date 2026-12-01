#pragma once

#include <array>
#include <charconv>
#include <cstddef>
#include <cstdint>
#include <string>

namespace ksud {

/** Append a lowercase hexadecimal integer without locale or stream state.
 *  `min_digits` pads the digits (not the optional 0x prefix) with zeroes. */
inline void append_hex(std::string* out, uint64_t value, bool prefix = true,
                       size_t min_digits = 0) {
    std::array<char, 16> digits{};
    const auto [end, error] =
        std::to_chars(digits.data(), digits.data() + digits.size(), value, 16);
    if (error != std::errc{})
        return;
    if (prefix)
        out->append("0x");
    const size_t count = static_cast<size_t>(end - digits.data());
    if (count < min_digits)
        out->append(min_digits - count, '0');
    out->append(digits.data(), end);
}

}  // namespace ksud
