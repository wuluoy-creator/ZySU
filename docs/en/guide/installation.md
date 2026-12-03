# Installation, updates, and recovery

[English](../README.md) · [Other languages](../../README.md)

## Before you install

- Use an ARM64 device running Android 12 (API 31) or later with a Linux 6.1 or newer kernel. Packaged modules target `android14-6.1`, `android15-6.6`, `android16-6.12`, and `android17-6.18`.
- Confirm that you can flash and restore the device's boot partitions. This usually requires an unlocked bootloader. Keep stock images for the target firmware.
- Check the running kernel with `adb shell uname -r`. On A/B devices, `adb shell getprop ro.boot.slot_suffix` reports the active slot. For an OTA target, use the KMI and images for that slot's firmware.

## Patch an image

1. Install the Manager APK and open the installation page from the status card on the home screen. For an Actions build, use the complete `Manager-arm64-v8a` artifact. [Release APK](https://github.com/wuluoy-creator/ZySU/releases/latest) · [Build guide](../development/build.md)
2. Locate the partition containing the system ramdisk. Select the corresponding stock `boot.img` or `init_boot.img` in Manager. Use an embedded module or choose a custom `.ko` built for the target kernel.
3. Standard patching adds ksuinit and the LKM to the ramdisk. Manager tries to identify the KMI. If it asks you to choose, use the target firmware's actual KMI. For `init_boot.img`, check the kernel in `boot.img` from the same firmware.
4. Set a SuperKey if your installation uses one, then run the patch. The patched file is saved in `Download`. Check the patch log for its name.
5. Flash the patched image to the matching partition and slot with the device's supported tool, then reboot.

The download option can extract and patch an image from an HTTPS firmware archive. Check the source firmware and select the target partition from the list Manager detects.

## Direct installation and boot kernel injection

- With root access, Manager can write directly to the current slot. On A/B devices, use the inactive-slot option after the OTA has written the target slot and before rebooting. Check the target and result in the installation log before rebooting.
- Local files and both direct-install methods can use direct LKM injection. It requires a kernel-bearing ARM64 `boot.img` or `boot` partition and checks the kernel format, symbols, and ABI. Switching methods can also clear older ramdisk patches in the same slot. Keep stock images for each partition listed in the log.

## After reboot

Check the home screen for the loaded kernel module and complete Manager authentication with a matching APK signature. For a SuperKey installation, use the configured credentials. Tap the ksud card if the installed binary needs to be synchronized with the APK. Grant root to individual apps when needed. [Root access and modules (Chinese)](../../zh/guide/modules.md) · [Troubleshooting (Chinese)](../../zh/guide/troubleshooting.md)

## Updates

Manager checks official releases in `wuluoy-creator/ZySU`. Update the APK, then synchronize ksud if required. To update the kernel module, patch the target boot image with the new module and reboot. Recheck the firmware and KMI after an OTA.

If an older APK still checks `ZySU-Releases`, manually install a build that uses the new update address. An in-place update requires the same signing key and a higher version code. [Release APK](https://github.com/wuluoy-creator/ZySU/releases/latest)

## Recovery and removal

- **Restore stock image** searches for a matching backup. A standard ramdisk installation can also be restored by removing the patch. Deleting the APK only removes Manager.
- **Permanent uninstall** deletes userspace files and modules, attempts to restore the boot image, uninstalls Manager, and requests a reboot. It continues if boot restoration fails. Keep stock images and an external recovery method ready before running it.
- For a module-related boot problem, try pressing Volume Down at least three times early in boot. If the kernel detects the presses, ksud disables modules in safe mode. If Android still cannot boot, restore the original firmware images to the modified partitions and slot using an external tool.

When filing an issue, include `uname -r`, the firmware and KMI, Manager / ksud / kernel versions, the patch method, the partition and slot, and the relevant logs. Remove credentials before sharing logs. [Issues](https://github.com/wuluoy-creator/ZySU/issues) · [ksud CLI](../reference/ksud-cli.md)
