# ksud command-line reference

[English](../README.md) · [Installation](../guide/installation.md)

The installed binary is `/data/adb/ksud`. Manager also runs the copy packaged as `libruntime.so`. Use an authorized root shell for operations on partitions, modules, and kernel settings. Check the help for your installed version. [Argument parser](../../../userspace/ksud/src/cli_args.cpp) · [Command dispatch](../../../userspace/ksud/src/cli.cpp)

```sh
ksud --help
ksud help boot-patch
ksud sumhp module set-mode --help
```

## Global options

| Option | Effect |
| --- | --- |
| `-h`, `--help` | Show help and exit with status `0` |
| `--color auto\|always\|never` | Set diagnostic colors, default `auto` |
| `--verbose` | Include diagnostic logs |
| Top-level `-v`, `-V`, `--version` | Print the userspace and UAPI versions |

Global options can appear before or after most commands. The shared parser exits with status `2` on invalid arguments. Use `--` before operands beginning with `-` and `--option=-value` for option values beginning with `-`. `insmod` passes everything after the module filename to the loader.

Results use stdout and diagnostics use stderr. Individual commands determine the result format and runtime exit status. Automatic color uses a terminal with `TERM` set to a value other than `dumb` and `NO_COLOR` empty or unset.

Embedded `busybox`, `magiskboot`, `bootctl`, `resetprop`, `mkbootfs`, and `readelf` use their own argument parsers. Invoking the binary as `su` selects the su parser.

## Modules and features

| Command | Purpose |
| --- | --- |
| `module install <ZIP>` | Run the module installer |
| `module list` | List modules and preinit preparation state as JSON |
| `module preinit status` | Show preinit preparation and boot failure state |
| `module preinit reset` | Clear the preinit boot failure counter |
| `module enable <ID>`, `module disable <ID>` | Change enabled state |
| `module uninstall <ID>`, `module undo-uninstall <ID>` | Mark or cancel removal |
| `module action <ID>` | Run the module action script |
| `module config get <KEY>`, `module config list` | Read configuration for `KSU_MODULE` |
| `module config set <KEY> <VALUE>` | Save a value, with `-t` / `--temp` for temporary values |
| `module config delete <KEY>`, `module config clear` | Remove values, with `-t` / `--temp` for temporary values |
| `feature list`, `feature get <ID>`, `feature check <ID>` | Inspect values and support |
| `feature set <ID> <VALUE>`, `feature set-save <ID> <VALUE>` | Set an unsigned 64-bit value at runtime, optionally persisting it |
| `feature load`, `feature save` | Load saved values or persist current values |

Module commands enter init's mount namespace. `module config` uses the ID in `KSU_MODULE`, set by module scripts. Temporary values override persistent values until boot clears them. Keys exclude `=` and line breaks. Values exclude line breaks. Reboot after ordinary module enable, disable, or removal changes. [Module preinit (Chinese)](../../zh/reference/module-preinit.md)

## Boot images and userspace

`install [--magiskboot <PATH>] [--libadbroot <PATH>]` installs userspace components. To patch the boot image, use the commands below. `uninstall` removes userspace and modules, attempts boot restoration, removes Manager, and requests a reboot even if restoration fails. For image restoration alone, use `boot-restore`. [Recovery](../guide/installation.md#recovery-and-removal)

Read device and image information with the following commands.

```sh
ksud boot-info current-kmi
ksud boot-info available-partitions
ksud boot-info default-partition
ksud boot-info target-kmi --boot /path/to/boot.img
ksud boot-info slot-suffix
```

For A/B targets, use `boot-info is-ab-device` and `boot-info slot-suffix --ota`. `boot-info target-kmi --ota` queries the inactive slot. Choose either `--boot` or `--ota` for that query.

### Ramdisk patching

`boot-patch` installs ksuinit and the LKM in the selected ramdisk. File output is the default. `--flash` writes the result to the selected partition.

| Option | Effect |
| --- | --- |
| `-b`, `--boot <IMAGE>` | Read a file instead of the detected partition |
| `-f`, `--flash` | Write the patched image to the selected partition |
| `-o`, `--out <DIRECTORY>` | Write the output to this directory |
| `--out-name <NAME>` | Name the output image |
| `-m`, `--module <KO>` | Use a custom LKM |
| `-k`, `--kernel <IMAGE>` | Replace the kernel in a kernel-bearing image |
| `-i`, `--init <FILE>` | Supply replacement init |
| `-u`, `--ota` | Target the inactive A/B slot |
| `--partition boot\|init_boot` | Select the partition |
| `--kmi <KMI>` | Choose the KMI for embedded LKM selection |
| `--backup` | Back up the stock image |
| `-s`, `--superkey <KEY>` | Set SuperKey for the configured Manager package |
| `--signature-bypass` | Select SuperKey-only authentication for that package. Supply a SuperKey. |
| `--allow-shell` | Authorize Android's shell UID to request root |
| `--no-preinit` | Skip module preinit actions |
| `--no-custom-rc` | Skip custom `init.rc` injection |
| `--force-feature <FEATURE=VALUE>` | Set a boot-time feature override, repeatable |
| `--block-module <NAME[,NAME...]>` | Block kernel modules during boot, repeatable. Empty by default. |
| `--enable-adbd` | Enable the adbd root setup |
| `--adb-debug-prop <FILE>` | Embed the contents of the adb property file |

For file patching, ksud reads KMI from the selected boot image or the replacement kernel passed to `--kernel`. Supply `--kmi` for an `init_boot` image or when the kernel version cannot be detected. Replace `android15-6.6` below with the KMI from the target firmware.

```sh
ksud boot-patch --boot init_boot.img --kmi android15-6.6 --out patched --out-name patched.img
```

Both patchers support `--force-feature`, `--block-module`, `--no-custom-rc`, and `--no-preinit`. Ramdisk patching writes `/ksu_config`. The direct patcher uses a 512-byte ImgPatch block. Version 3 added feature overrides and module blocks, and version 4 added preinit control. The patcher checks the LKM's configuration version before writing. Repatch without the overrides to clear them.

`feature check` reports `forced` for boot overrides. A forced value takes precedence over saved configuration and rejects runtime writes. An override accepts a configurable feature name or ID and an unsigned 64-bit value. `shell_su_adb_only` (ID 6) restricts requests from an authorized shell UID to sessions descended from adbd or the ZySU root domain.

The module block list accepts letters, digits, and underscores, up to 64 characters per name and 255 for the full list. Blocking a module required by the device can prevent boot. Save the original images before adding entries. The kernel applies the list to later module loads for that boot.

### Direct kernel injection

`boot-patch-v2` requires a supported `boot` image containing an ARM64 kernel. File mode takes `--boot` (`-b`) and `--output` / `--out` (`-o`) with an output **file**. Device mode takes `--flash`, optionally `--ota`, and selects the partition itself.

```sh
ksud boot-patch-v2 --boot boot.img --output patched-boot.img
```

This path also accepts `--module`, `--superkey`, `--signature-bypass`, `--allow-shell`, `--enable-adbd`, `--no-custom-rc`, `--no-preinit`, `--force-feature`, and `--block-module`. In file mode `--force` allows replacing an existing output file. Use `--no-reuse` to repeat kernel analysis. SuperKey accepts 1–64 UTF-8 bytes with whitespace preserved and NUL excluded. A module must have the complete SuperKey block to accept a key. Omitting the key selects signature authentication and replaces any compiled key on modules with that block.

`boot-restore` accepts `--boot` / `-b`, `--flash` / `-f`, and `--out-name`. Keep the stock firmware image available in case usable restore data is missing. `ramdisk-editor <CPIO>` and `boot-ramdisk-editor <SOURCE> <OUTPUT>` open binary editing sessions. [Ramdisk editor protocol](ramdisk-editor-protocol.md)

## SUMHP and mount backends

SUMHP stores its state under `/data/adb/ksu/sumhp` and writes logs to `/data/adb/ksu/log/sumhp.log`.

| Command group | Operations |
| --- | --- |
| `sumhp config` | `show`, `gen`, `merge-json <JSON>`, `apply`, `sync-partitions` |
| `sumhp api` | `system`, `storage`, `sumh`, `features`, `hooks`, `mounts`, `backends`, `meta [--control-only]` |
| `sumhp daemon` | `status`, `start`, `serve`, `ping`, `stop`, `call <COMMAND> [ARGS...]` |
| `sumhp module` | `list [--all]`, `configure <ID> <MODE> <RULES-JSON>`, `set-mode <ID> <MODE>`, `add-rule <ID> <ABSOLUTE-PATH> <MODE>`, `remove-rule <ID> <ABSOLUTE-PATH>`, `check-conflicts`, `normalize <PATH>` |
| `sumhp module` runtime operations | `hot-mount <ID>`, `hot-unmount <ID>`, `mount-all`, `unmount` |
| `sumhp sumh` | `version`, `list`, `features`, `clear`, `hide-path <ABSOLUTE-PATH>`, `delete-rule <ABSOLUTE-PATH>`, `fix-mounts`, `maps-spoof off\|on` |
| `sumhp sumh maps` | `clear`, `add <TARGET-INO> <TARGET-DEV> <SPOOF-INO> <SPOOF-DEV> <PATH>`, `list-paths`, `add-path <TARGET-PATH> <REPLACEMENT-PATH>`, `remove-path <TARGET-PATH>`, `apply` |
| `sumhp sumh kstat` | `list-paths`, `status`, `add-path <TARGET-PATH> <SOURCE-PATH> <MODE>`, `add-custom <TARGET-PATH> <FIELDS-JSON>`, `remove-path <TARGET-PATH>`, `apply` |
| `sumhp sumh kernel-build` | `show`, `set <RELEASE> <VERSION>`, `reset` |
| `sumhp hide` | `list`, `apply`, `add <ABSOLUTE-PATH>`, `remove <ABSOLUTE-PATH>` |
| `sumhp debug` | `enable`, `disable` |
| `sumhp recovery` | `status`, `reset` |

Module modes are `auto`, `sumh`, `overlay`, `magic`, and `none`. The global `mount_backend` overrides module choices whenever it is set to a specific mode. `auto` tries OverlayFS, then Magic Mount, then skips mounting. Select SUMH explicitly. Use `sumhp api mounts` and the controller log to check actual mounts after boot.

`module configure` saves the mode and complete rule array together. Use `[]` to clear the module's path rules. Path rules apply to modules using SUMH. They accept `hide` as an additional mode. Reboot for backend changes. Hot operations replay eligible SUMH modules during the current boot, and `mount-all` runs at most once in the boot path. If recovery blocks mounting, read `recovery status`, address the module problem, clear recovery state, and reboot. [SUMH rules (Chinese)](../../zh/reference/sumh-rules.md) · [Mount troubleshooting (Chinese)](../../zh/guide/troubleshooting.md#挂载与规则)

`config merge-json` validates and saves the supplied settings. `config gen` writes defaults, and `config apply` applies supported runtime settings. For `kernel-build set`, `default` preserves one field's original string. Use `reset` to restore both.

Stealth, mount hiding, OverlayFS attribute hiding, and statfs views are fixed SUMH behavior. App profiles set the module-unmount policy. SUMHP registers the mounts and the kernel detaches eligible inherited module mounts. Use matching kernel, ksud, and Manager builds for UAPI 7 and SUMH protocol 3.

Daemon control requests wait up to 5 seconds and other requests up to 60 seconds. A request can still be running after the client times out. Inspect state before retrying a change. The newline-terminated transport limits requests to 64 KiB and client responses to 1 MiB.

## Partition and kernel tools

| Command | Purpose |
| --- | --- |
| `flash ak3 <ZIP>` | Execute an AnyKernel3 installer. Options include `--slot <SLOT>`, `--log <FILE>`, `--use-mkbootfs`, and `--verbose` / `-v`. |
| `flash ak3-info <ZIP>` | Inspect an archive |
| `flash image <IMAGE> <PARTITION>` | Write an image immediately, optionally with `--slot <SLOT>` |
| `flash backup <PARTITION> <OUTPUT>` | Back up a partition, optionally with `--slot <SLOT>` |
| `flash list` | List partitions, with `--slot <SLOT>` or `--all` |
| `flash info <PARTITION>`, `flash kernel` | Inspect a partition or kernel, optionally with `--slot <SLOT>` |
| `flash slots`, `flash boot-info` | Query slot and boot information |
| `flash map <SLOT>` | Map logical partitions |
| `flash avb [disable]` | Query AVB, or change verification settings with `disable` |
| `insmod <KO> [PARAMS...]` | Load an LKM with kallsyms support |
| `kernel nuke-ext4-sysfs <MOUNT>`, `kernel notify-module-mounted` | Kernel integration calls |

`SLOT` accepts `a`, `b`, `_a`, or `_b`. The current slot is the default. `flash image` and `flash ak3` write when invoked.

Use subcommand help for `sepolicy`, `profile`, `su-path`, and `debug`. For a diagnostic report, run `debug info`. `post-fs-data`, `services`, `boot-completed`, `initrc refresh`, and `sulogd` are boot or runtime entry points.

## Scripts and shells

Common, metamodule, and module `post-fs-data` and `post-mount` scripts share one 35-second wait. Once that time elapses, running scripts continue and later scripts still start. Service and boot-completed scripts run asynchronously. Action, uninstall, and metamodule mount scripts can wait until completion.

Interactive system mksh and bundled BusyBox ash use `/data/adb/ksu/bin/shellrc.sh` when readable. Put personal settings in `/data/adb/ksu/.shellrc`, which is sourced last. An explicit `ENV`, exported `PS1`, `su -p`, or a custom shell keeps its own configuration. `/data/adb/ksu/.ksurc` stores feature settings.
