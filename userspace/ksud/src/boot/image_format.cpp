#include "image_format.hpp"
#include "../hex.hpp"

#include <algorithm>
#include <array>
#include <cstring>
#include <limits>

namespace ksud::boot::lkm_image {
namespace {

constexpr std::array<std::uint8_t, 8> kBootMagic = {'A', 'N', 'D', 'R', 'O', 'I', 'D', '!'};
constexpr std::size_t kLegacyHeaderSize = 1632;
constexpr std::size_t kV1HeaderSize = 1648;
constexpr std::size_t kV2HeaderSize = 1660;
constexpr std::size_t kModernV3HeaderSize = 1580;
constexpr std::size_t kModernV4HeaderSize = 1584;
constexpr std::size_t kModernPageSize = 4096;
constexpr std::size_t kLegacyPageSizeOffset = 36;
constexpr std::size_t kHeaderVersionOffset = 40;
constexpr std::size_t kModernHeaderSizeOffset = 20;
constexpr std::size_t kV1RecoveryDtboSizeOffset = 1632;
constexpr std::size_t kV2DtbSizeOffset = 1648;
constexpr std::size_t kV4SignatureSizeOffset = 1580;
constexpr std::size_t kMinimumBootImageSize = 64;

std::string hex_value(std::size_t value) {
    std::string text;
    text.reserve(2 + (sizeof(value) * 2));
    append_hex(&text, value);
    return text;
}

bool is_power_of_two(std::size_t value) {
    return value != 0 && (value & (value - 1)) == 0;
}

Result<std::size_t> append_aligned_block(std::size_t input_size, std::size_t offset,
                                         std::size_t block_size, std::size_t alignment,
                                         ByteRange& range) {
    auto block_end = checked_add(offset, block_size);
    if (!block_end) {
        return Result<std::size_t>::failure(block_end.error().code, block_end.error().message);
    }
    if (block_end.value() > input_size) {
        return Result<std::size_t>::failure(ErrorCode::kMalformedBootImage,
                                            "boot image block at " + hex_value(offset) +
                                                " with size " + hex_value(block_size) +
                                                " exceeds the input");
    }
    range = ByteRange{offset, block_size};
    auto next = checked_align_up(block_end.value(), alignment);
    if (!next) {
        return Result<std::size_t>::failure(next.error().code, next.error().message);
    }
    if (next.value() > input_size) {
        return Result<std::size_t>::failure(
            ErrorCode::kMalformedBootImage,
            "aligned boot image block ending at " + hex_value(next.value()) + " exceeds the input");
    }
    return next;
}

}  // namespace

Result<std::size_t> checked_add(std::size_t left, std::size_t right) {
    if (right > std::numeric_limits<std::size_t>::max() - left) {
        return Result<std::size_t>::failure(ErrorCode::kOverflow, "size addition overflow");
    }
    return Result<std::size_t>::success(left + right);
}

Result<std::size_t> checked_mul(std::size_t left, std::size_t right) {
    if (left != 0 && right > std::numeric_limits<std::size_t>::max() / left) {
        return Result<std::size_t>::failure(ErrorCode::kOverflow, "size multiplication overflow");
    }
    return Result<std::size_t>::success(left * right);
}

Result<std::size_t> checked_align_up(std::size_t value, std::size_t alignment) {
    if (!is_power_of_two(alignment)) {
        return Result<std::size_t>::failure(ErrorCode::kInvalidArgument,
                                            "alignment must be a non-zero power of two");
    }
    auto adjusted = checked_add(value, alignment - 1);
    if (!adjusted) {
        return adjusted;
    }
    return Result<std::size_t>::success(adjusted.value() & ~(alignment - 1));
}

Result<ByteRange> checked_range(std::size_t buffer_size, std::size_t offset, std::size_t length) {
    auto end = checked_add(offset, length);
    if (!end) {
        return Result<ByteRange>::failure(end.error().code, end.error().message);
    }
    if (end.value() > buffer_size) {
        return Result<ByteRange>::failure(ErrorCode::kOutOfRange,
                                          "range at " + hex_value(offset) + " with size " +
                                              hex_value(length) + " exceeds buffer size " +
                                              hex_value(buffer_size));
    }
    return Result<ByteRange>::success(ByteRange{offset, length});
}

Result<std::uint16_t> read_u16_le(const std::uint8_t* data, std::size_t size, std::size_t offset) {
    if (data == nullptr) {
        return Result<std::uint16_t>::failure(ErrorCode::kInvalidArgument, "input buffer is null");
    }
    auto range = checked_range(size, offset, sizeof(std::uint16_t));
    if (!range) {
        return Result<std::uint16_t>::failure(range.error().code, range.error().message);
    }
    return Result<std::uint16_t>::success(static_cast<std::uint16_t>(data[offset]) |
                                          (static_cast<std::uint16_t>(data[offset + 1]) << 8));
}

Result<std::uint32_t> read_u32_le(const std::uint8_t* data, std::size_t size, std::size_t offset) {
    if (data == nullptr) {
        return Result<std::uint32_t>::failure(ErrorCode::kInvalidArgument, "input buffer is null");
    }
    auto range = checked_range(size, offset, sizeof(std::uint32_t));
    if (!range) {
        return Result<std::uint32_t>::failure(range.error().code, range.error().message);
    }
    std::uint32_t value = 0;
    for (std::size_t index = 0; index < sizeof(value); ++index) {
        value |= static_cast<std::uint32_t>(data[offset + index]) << (index * 8);
    }
    return Result<std::uint32_t>::success(value);
}

Result<std::int32_t> read_i32_le(const std::uint8_t* data, std::size_t size, std::size_t offset) {
    auto value = read_u32_le(data, size, offset);
    if (!value) {
        return Result<std::int32_t>::failure(value.error().code, value.error().message);
    }
    std::int32_t signed_value = 0;
    const std::uint32_t raw = value.value();
    std::memcpy(&signed_value, &raw, sizeof(signed_value));
    return Result<std::int32_t>::success(signed_value);
}

Result<std::uint64_t> read_u64_le(const std::uint8_t* data, std::size_t size, std::size_t offset) {
    if (data == nullptr) {
        return Result<std::uint64_t>::failure(ErrorCode::kInvalidArgument, "input buffer is null");
    }
    auto range = checked_range(size, offset, sizeof(std::uint64_t));
    if (!range) {
        return Result<std::uint64_t>::failure(range.error().code, range.error().message);
    }
    std::uint64_t value = 0;
    for (std::size_t index = 0; index < sizeof(value); ++index) {
        value |= static_cast<std::uint64_t>(data[offset + index]) << (index * 8);
    }
    return Result<std::uint64_t>::success(value);
}

Result<std::int64_t> read_i64_le(const std::uint8_t* data, std::size_t size, std::size_t offset) {
    auto value = read_u64_le(data, size, offset);
    if (!value) {
        return Result<std::int64_t>::failure(value.error().code, value.error().message);
    }
    std::int64_t signed_value = 0;
    const std::uint64_t raw = value.value();
    std::memcpy(&signed_value, &raw, sizeof(signed_value));
    return Result<std::int64_t>::success(signed_value);
}

Result<void> write_u32_le(std::uint8_t* data, std::size_t size, std::size_t offset,
                          std::uint32_t value) {
    if (data == nullptr) {
        return Result<void>::failure(ErrorCode::kInvalidArgument, "output buffer is null");
    }
    auto range = checked_range(size, offset, sizeof(value));
    if (!range) {
        return Result<void>::failure(range.error().code, range.error().message);
    }
    for (std::size_t index = 0; index < sizeof(value); ++index) {
        data[offset + index] = static_cast<std::uint8_t>(value >> (index * 8));
    }
    return Result<void>::success();
}

Result<void> write_u64_le(std::uint8_t* data, std::size_t size, std::size_t offset,
                          std::uint64_t value) {
    if (data == nullptr) {
        return Result<void>::failure(ErrorCode::kInvalidArgument, "output buffer is null");
    }
    auto range = checked_range(size, offset, sizeof(value));
    if (!range) {
        return Result<void>::failure(range.error().code, range.error().message);
    }
    for (std::size_t index = 0; index < sizeof(value); ++index) {
        data[offset + index] = static_cast<std::uint8_t>(value >> (index * 8));
    }
    return Result<void>::success();
}

Result<BootImageInfo> parse_boot_image(const std::uint8_t* data, std::size_t size) {
    if (data == nullptr) {
        return Result<BootImageInfo>::failure(ErrorCode::kInvalidArgument,
                                              "boot image buffer is null");
    }
    if (size < kMinimumBootImageSize || !std::equal(kBootMagic.begin(), kBootMagic.end(), data)) {
        return Result<BootImageInfo>::failure(ErrorCode::kMalformedBootImage,
                                              "input is not an Android boot image");
    }

    auto raw_version = read_u32_le(data, size, kHeaderVersionOffset);
    if (!raw_version) {
        return Result<BootImageInfo>::failure(raw_version.error().code,
                                              raw_version.error().message);
    }
    auto kernel_size_value = read_u32_le(data, size, image_header::kKernelSizeOffset);
    if (!kernel_size_value) {
        return Result<BootImageInfo>::failure(kernel_size_value.error().code,
                                              kernel_size_value.error().message);
    }

    BootImageInfo info;
    std::size_t offset = 0;
    if (raw_version.value() == 3 || raw_version.value() == 4) {
        info.kind = raw_version.value() == 3 ? BootHeaderKind::kV3 : BootHeaderKind::kV4;
        info.header_version = raw_version.value();
        info.page_size = kModernPageSize;
        auto header_size = read_u32_le(data, size, kModernHeaderSizeOffset);
        auto ramdisk_size = read_u32_le(data, size, 12);
        if (!header_size || !ramdisk_size) {
            const Error& error = !header_size ? header_size.error() : ramdisk_size.error();
            return Result<BootImageInfo>::failure(error.code, error.message);
        }
        const std::size_t minimum_header_size =
            raw_version.value() == 3 ? kModernV3HeaderSize : kModernV4HeaderSize;
        if (header_size.value() < minimum_header_size || header_size.value() > kModernPageSize ||
            size < kModernPageSize) {
            return Result<BootImageInfo>::failure(
                ErrorCode::kMalformedBootImage,
                "invalid Android boot v" + std::to_string(raw_version.value()) + " header size");
        }
        info.header_size = header_size.value();
        info.header = ByteRange{0, kModernPageSize};
        offset = kModernPageSize;
        auto next = append_aligned_block(size, offset, kernel_size_value.value(), kModernPageSize,
                                         info.kernel);
        if (!next) {
            return Result<BootImageInfo>::failure(next.error().code, next.error().message);
        }
        offset = next.value();
        next =
            append_aligned_block(size, offset, ramdisk_size.value(), kModernPageSize, info.ramdisk);
        if (!next) {
            return Result<BootImageInfo>::failure(next.error().code, next.error().message);
        }
        offset = next.value();
        std::uint32_t signature_size = 0;
        if (raw_version.value() == 4) {
            auto value = read_u32_le(data, size, kV4SignatureSizeOffset);
            if (!value) {
                return Result<BootImageInfo>::failure(value.error().code, value.error().message);
            }
            signature_size = value.value();
        }
        next = append_aligned_block(size, offset, signature_size, kModernPageSize, info.signature);
        if (!next) {
            return Result<BootImageInfo>::failure(next.error().code, next.error().message);
        }
        info.payload_end = next.value();
        return Result<BootImageInfo>::success(info);
    }

    auto page_size_value = read_u32_le(data, size, kLegacyPageSizeOffset);
    auto ramdisk_size = read_u32_le(data, size, 16);
    auto second_size = read_u32_le(data, size, 24);
    if (!page_size_value) {
        return Result<BootImageInfo>::failure(page_size_value.error().code,
                                              page_size_value.error().message);
    }
    if (!ramdisk_size) {
        return Result<BootImageInfo>::failure(ramdisk_size.error().code,
                                              ramdisk_size.error().message);
    }
    if (!second_size) {
        return Result<BootImageInfo>::failure(second_size.error().code,
                                              second_size.error().message);
    }
    if (!is_power_of_two(page_size_value.value()) || page_size_value.value() < kLegacyHeaderSize ||
        page_size_value.value() > 64 * 1024 || page_size_value.value() > size) {
        return Result<BootImageInfo>::failure(ErrorCode::kMalformedBootImage,
                                              "invalid legacy boot page size");
    }

    info.kind = BootHeaderKind::kLegacy;
    info.header_version = raw_version.value() <= 2 ? raw_version.value() : 0;
    info.page_size = page_size_value.value();
    info.header_size = static_cast<std::uint32_t>(kLegacyHeaderSize);
    if (info.header_version >= 1) {
        auto declared_header_size = read_u32_le(data, size, 1644);
        if (!declared_header_size) {
            return Result<BootImageInfo>::failure(declared_header_size.error().code,
                                                  declared_header_size.error().message);
        }
        const std::size_t minimum = info.header_version == 1 ? kV1HeaderSize : kV2HeaderSize;
        if (declared_header_size.value() < minimum ||
            declared_header_size.value() > info.page_size) {
            return Result<BootImageInfo>::failure(ErrorCode::kMalformedBootImage,
                                                  "invalid legacy boot header size");
        }
        info.header_size = declared_header_size.value();
    }
    info.header = ByteRange{0, info.page_size};
    offset = info.page_size;
    auto next =
        append_aligned_block(size, offset, kernel_size_value.value(), info.page_size, info.kernel);
    if (!next) {
        return Result<BootImageInfo>::failure(next.error().code, next.error().message);
    }
    offset = next.value();
    next = append_aligned_block(size, offset, ramdisk_size.value(), info.page_size, info.ramdisk);
    if (!next) {
        return Result<BootImageInfo>::failure(next.error().code, next.error().message);
    }
    offset = next.value();
    next = append_aligned_block(size, offset, second_size.value(), info.page_size, info.second);
    if (!next) {
        return Result<BootImageInfo>::failure(next.error().code, next.error().message);
    }
    offset = next.value();

    const std::uint32_t extra_size = info.header_version == 0 ? raw_version.value() : 0;
    next = append_aligned_block(size, offset, extra_size, info.page_size, info.extra);
    if (!next) {
        return Result<BootImageInfo>::failure(next.error().code, next.error().message);
    }
    offset = next.value();

    if (info.header_version >= 1) {
        auto recovery_size = read_u32_le(data, size, kV1RecoveryDtboSizeOffset);
        auto recovery_offset = read_u64_le(data, size, image_header::kV1RecoveryDtboOffsetOffset);
        if (!recovery_size || !recovery_offset) {
            const Error& error = !recovery_size ? recovery_size.error() : recovery_offset.error();
            return Result<BootImageInfo>::failure(error.code, error.message);
        }
        info.recovery_dtbo_offset = recovery_offset.value();
        if (recovery_size.value() != 0) {
            if (recovery_offset.value() > std::numeric_limits<std::size_t>::max() ||
                recovery_offset.value() < offset || recovery_offset.value() % info.page_size != 0) {
                return Result<BootImageInfo>::failure(
                    ErrorCode::kMalformedBootImage,
                    "invalid recovery_dtbo offset in legacy boot image");
            }
            offset = static_cast<std::size_t>(recovery_offset.value());
        }
        next = append_aligned_block(size, offset, recovery_size.value(), info.page_size,
                                    info.recovery_dtbo);
        if (!next) {
            return Result<BootImageInfo>::failure(next.error().code, next.error().message);
        }
        offset = next.value();
    }

    if (info.header_version >= 2) {
        auto dtb_size = read_u32_le(data, size, kV2DtbSizeOffset);
        if (!dtb_size) {
            return Result<BootImageInfo>::failure(dtb_size.error().code, dtb_size.error().message);
        }
        next = append_aligned_block(size, offset, dtb_size.value(), info.page_size, info.dtb);
        if (!next) {
            return Result<BootImageInfo>::failure(next.error().code, next.error().message);
        }
        offset = next.value();
    }
    info.payload_end = offset;
    return Result<BootImageInfo>::success(info);
}

}  // namespace ksud::boot::lkm_image
