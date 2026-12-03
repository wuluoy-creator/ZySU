# Build the kernel module

[English](../README.md) · [Other languages](../../README.md)

ZySU builds `kernelsu.ko` for ARM64 kernels running Linux 6.1 or later. Set `CONFIG_KSU=m`.

## Use the GKI DDK

Run **Build LKM for KernelSU** in Actions. Select the KMI that matches the target kernel and download `<KMI>_kernelsu.ko` from the `<KMI>-lkm` artifact. The `all` option builds `android14-6.1`, `android15-6.6`, `android16-6.12`, and `android17-6.18`. [LKM workflow](../../../.github/workflows/build-lkm.yml) · [KMI list](../../../scripts/supported-kmis.txt)

## Use your device's kernel tree

1. On Linux, install Git, Make, Clang/LLVM, and any toolchain components required by the device kernel. Build that kernel first with the device configuration. Keep its generated headers, symbol information, and unstripped `vmlinux`.
2. Check out the full ZySU repository with symbolic links enabled. `kernel/include/uapi` must point to `../../uapi`. On Windows, you can check out the source in Linux or WSL.
3. Run the following from the ZySU root. Set `KDIR` to your configured kernel build directory, such as `out` for a kernel built with `O=out`.

```sh
export KDIR=/absolute/path/to/kernel/out
export PATH="/absolute/path/to/clang/bin:$PATH"
export ARCH=arm64 LLVM=1 LLVM_IAS=1
export CROSS_COMPILE=aarch64-linux-gnu-
make -C kernel CC=clang CONFIG_KSU=m CONFIG_KSU_SUPERKEY=y
```

The Makefile checks the module's symbols against `vmlinux` and writes `kernel/kernelsu.ko`. Check the target kernel's module configuration, module signature policy, and `CONFIG_HAVE_SYSCALL_TRACEPOINTS`. Use an image from the matching firmware to test loading and booting. [Makefile](../../../kernel/Makefile) · [Installation](../guide/installation.md)

## Manager identity

The module identifies Manager by the configured package and signing certificate. The default package is `com.zying.zysu`. If your fork changes `applicationId`, pass the same value as `KSU_MANAGER_PACKAGE` when you build the module.

For an APK signed with your own key, pass the byte length and SHA-256 of its public DER signing certificate as `KSU_MANAGER_CERT_SIZE` and `KSU_MANAGER_CERT_SHA256`. With signing secrets configured, Actions gets both values from the same keystore. [Build signing](build.md#apk-signing) · [Kbuild](../../../kernel/Kbuild)

The example enables SuperKey. See Kconfig for the other build options. To override the kernel module version, set `ZYSU_KERNEL_VERSION_NAME` and `ZYSU_KERNEL_VERSION_CODE`. Validation requires Python 3. [Kconfig](../../../kernel/Kconfig)
