# Ramdisk editor protocol

[English](../README.md) · [ksud CLI](ksud-cli.md#direct-kernel-injection)

Manager starts a ksud process and exchanges binary frames over stdin and stdout.

```text
ksud ramdisk-editor <ramdisk.cpio>
ksud boot-ramdisk-editor <source.img> <output.img>
```

Both commands keep CPIO documents in memory. A successful `DUMP` writes changes atomically. Raw mode replaces the input CPIO. Boot mode writes the output image, replacing the source if both paths are the same. `CLOSE` and EOF discard changes made since the last dump. Read diagnostics from stderr and protocol frames from stdout. [Server implementation](../../../userspace/ksud/src/boot/ramdisk_editor.cpp) · [MagiskbootAlone submodule](../../../userspace/ksud/third_party/MagiskbootAlone)

## Supported images and limits

Boot mode requires a plain AOSP `boot`, `init_boot`, or `vendor_boot` image with a version 3 or 4 header and a nonempty ramdisk. Each vendor v4 ramdisk-table entry opens as a separate document.

Each fragment retains its compression. Supported formats are uncompressed, gzip/zopfli, xz, lz4, lz4 legacy, and lz4 LG. Rebuilding preserves the supported AVB footer and vbmeta layout and adjusts offsets. The rebuilt image must fit before the existing footer. Modified content requires a fresh signature for verified boot.

Current source limits include 512 MiB CPIO content, 262,144 entries per document, 65,536-byte CPIO path limit, 16 MiB control/list bodies, 528 MiB maximum request payload and 256 MiB boot-image output. Boot loading also bounds combined decompressed fragments. Clients must read `HELLO` limits and capabilities instead of treating these numbers as a permanent contract.

## Frame format

All wire integers are unsigned little-endian. Each frame starts with a 20-byte header.

| Field | Type | Value |
| --- | --- | --- |
| Magic | 4 bytes | ASCII `YRCP` |
| Protocol version | `u16` | `3` |
| Opcode | `u16` | Request opcode with `0x8000` set on responses |
| Request ID | `u32` | Chosen by client and echoed by server |
| Payload size | `u64` | Bytes after the header |

Every response payload begins with a `u32` status. The successful response bodies below exclude those four status bytes.

| Status | Meaning |
| ---: | --- |
| 0 | OK |
| 1 | Invalid request |
| 2 | Node not found |
| 3 | Operation failed |
| 4 | I/O error |
| 5 | Limit exceeded |
| 6 | Unsupported protocol version |

Strings are a `u32` byte length followed by that many bytes, with no terminator. The Android client uses UTF-8. Optional strings use length `0xffffffff` for absence. Capture stderr for textual diagnostics.

Send the entire request payload before awaiting its response. `REPLACE` and `CREATE_FILE` stream the bytes remaining in their frame as content. Fixed-layout requests reject trailing bytes. `READ` returns at most `min(length, size - offset)` bytes and rejects offsets beyond EOF.

Malformed/truncated headers terminate the session. Unsupported version, a request with the response bit set, or an oversized frame sends the corresponding error when possible and then terminates. Ordinary rejected operations can leave the session usable after their remaining payload is drained. An incomplete response must be treated as a transport failure even if its status prefix was OK.

## Node IDs and records

Wire IDs encode `(document_index + 1)` in the high 16 bits and the local node ID in the low 48 bits. Each document's local root is zero. Use the full wire IDs returned by `HELLO` or `LIST_RAMDISKS`. IDs are valid only for this process and remain stable across moves/renames of an existing node.

Each node returned by `STAT` or `LIST` uses this layout.

```text
u64 id
u64 parent_id
u64 size
u32 inode
u32 mode
u32 uid
u32 gid
u32 nlink
u32 mtime_seconds
u32 dev_major
u32 dev_minor
u32 rdev_major
u32 rdev_minor
u8  synthetic_directory
u8  content_kind
string name
string normalized_path
optional-string symbolic_link_target
```

`mode` contains the file type and permission bits. Synthetic directories represent missing parent directory entries in the source archive. Content kind `0` means unknown, `1` means ELF. Detection uses ELF magic, so a truncated ELF can be classified as ELF while its `ELF_HEADER` request fails.

## Operations

| Opcode | Name | Request payload | Successful response body |
| ---: | --- | --- | --- |
| 1 | HELLO | Empty | `u32 version`, `u64 first_root_id`, `u64 max_content`, `u64 max_entries`, `u32 capabilities`, `u8 dirty` |
| 2 | STAT | `u64 id` | Node record |
| 3 | LIST | `u64 directory_id` | `u32 count`, node records |
| 4 | READ | `u64 id`, `u64 offset`, `u64 length` | Raw bytes |
| 5 | REPLACE | `u64 id`, raw content | Empty |
| 6 | CREATE_FILE | `u64 parent`, `u32 permissions`, `u32 uid`, `u32 gid`, `string name`, raw content | `u64 created_id` |
| 7 | CREATE_DIRECTORY | `u64 parent`, `u32 permissions`, `u32 uid`, `u32 gid`, `string name` | `u64 created_id` |
| 8 | CREATE_SYMBOLIC_LINK | `u64 parent`, `u32 uid`, `u32 gid`, `string name`, `string target` | `u64 created_id` |
| 9 | CREATE_HARD_LINK | `u64 parent`, `u64 target_id`, `string name` | `u64 created_id` |
| 10 | COPY | `u64 id`, `u64 destination_directory`, `string new_name` | `u64 created_id` |
| 11 | MOVE | `u64 id`, `u64 destination_directory`, `string new_name` | Empty |
| 12 | REMOVE | `u64 id`, `u8 recursive` | Empty |
| 13 | UPDATE_METADATA | `u64 id`, `u32 mask`, selected `u32` values | Empty |
| 14 | DUMP | Empty | Empty |
| 15 | CLOSE | Empty | Empty, then process exits |
| 16 | LIST_RAMDISKS | Empty | `u32 count`, fragment records |
| 17 | ELF_HEADER | `u64 id` | Structured ELF header record |

Hard links, copies and moves require source/target IDs from the same fragment. `recursive` must be `0` or `1`. Metadata mask values are `0x1` permissions, `0x2` UID, `0x4` GID and `0x8` mtime; selected values appear in that order. A zero mask or unknown bits is invalid. A failed mutation returns `OPERATION_FAILED`, including when the mutation target cannot be found.

A successful mutation sets the session dirty flag. A successful `DUMP` clears it and keeps the session open. A failed `DUMP` leaves the flag unchanged.

### Capabilities

`HELLO` advertises the following capabilities.

| Bit | Capability | Bit | Capability |
| ---: | --- | ---: | --- |
| 0 | Read content | 8 | Remove |
| 1 | Replace content | 9 | Update metadata |
| 2 | Create regular file | 10 | Atomic dump |
| 3 | Create directory | 11 | Ranged read |
| 4 | Create symbolic link | 12 | Implicit directories |
| 5 | Create hard link | 13 | Multiple fragments |
| 6 | Copy | 14 | Content types |
| 7 | Move / rename | 15 | Structured ELF header |

### Ramdisk fragment record

`LIST_RAMDISKS` uses the following record for each entry.

```text
u32 index
u64 root_id
u64 packed_size
u32 vendor_type
u8  is_vendor
string name
string compression
u32 board_id[16]
```

`packed_size` reports the fragment size at load time. Raw CPIO mode returns one fragment named `ramdisk`, packed size zero, non-vendor, compression `none`. Boot mode returns original fragment names, vendor types and board IDs. `HELLO` returns only the first root, so use `LIST_RAMDISKS` to discover all fragments.

### ELF header record

`ELF_HEADER` requires a regular file with ELF magic. It reads up to 64 header bytes and calls the structured `readelf_toyboxAlone` API, rather than parsing CLI output. The version 1 body occupies 96 bytes.

```text
u16 schema_version = 1
u16 fixed_size = 96
u32 readelf_api_version
u32 header_flags
u32 reserved
u64 file_size
u8  ident[16]
u8  elf_class
u8  data_encoding
u8  ident_version
u8  os_abi
u8  abi_version
u8  reserved[3]
u16 type
u16 machine
u32 elf_version
u64 entry
u64 program_header_offset
u64 section_header_offset
u32 flags
u16 header_size
u16 program_header_entry_size
u16 program_header_count
u16 section_header_entry_size
u16 section_header_count
u16 section_name_index
```

All wire values remain little-endian even for a big-endian ELF. Header flag bits `0`, `1` and `2` identify extended program-header count, section-header count and section-name index encodings. The flags describe encodings in the inspected header.

Send `HELLO` when the process starts and discover roots with `LIST_RAMDISKS`. Inspect and edit the selected ramdisk, save with `DUMP`, then send `CLOSE`. Check each response status and the process exit status.
