#include "../src/boot/image_format.hpp"

#include <algorithm>
#include <cassert>
#include <vector>

namespace image = ksud::boot::lkm_image;

int main() {
    constexpr std::size_t page = 4096;
    std::vector<std::uint8_t> input(3 * page + 23);
    std::copy_n("ANDROID!", 8, input.begin());
    const auto set_field = [&input](std::size_t offset, std::uint32_t value) {
        assert(image::write_u32_le(input.data(), input.size(), offset, value));
    };
    set_field(8, 1);
    set_field(12, 2);
    set_field(20, 1580);
    set_field(40, 3);

    const auto parsed = image::parse_boot_image(input);
    assert(parsed && parsed.value().kind == image::BootHeaderKind::kV3);
    assert(parsed.value().header.size == page);
    assert(parsed.value().kernel.offset == page && parsed.value().kernel.size == 1);
    assert(parsed.value().ramdisk.offset == 2 * page && parsed.value().ramdisk.size == 2);
    assert(parsed.value().signature.empty() && parsed.value().payload_end == 3 * page);

    const auto truncated = image::parse_boot_image(input.data(), 2 * page + 1);
    assert(!truncated && truncated.error().code == image::ErrorCode::kMalformedBootImage);
    assert(truncated.error().message ==
           "boot image block at 0x2000 with size 0x2 exceeds the input");

    const auto unaligned = image::parse_boot_image(input.data(), 2 * page + 2);
    assert(!unaligned && unaligned.error().code == image::ErrorCode::kMalformedBootImage);
    assert(unaligned.error().message ==
           "aligned boot image block ending at 0x3000 exceeds the input");

    set_field(20, 1579);
    const auto short_header = image::parse_boot_image(input);
    assert(!short_header && short_header.error().code == image::ErrorCode::kMalformedBootImage);
    assert(short_header.error().message == "invalid Android boot v3 header size");

    const auto null = image::parse_boot_image(nullptr, 0);
    assert(!null && null.error().code == image::ErrorCode::kInvalidArgument);
    assert(null.error().message == "boot image buffer is null");
}
