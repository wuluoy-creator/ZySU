# 编译内核模块

[简体中文](../README.md) · [其他语言](../../README.md)

ZySU 构建 `kernelsu.ko`，内核要求为 ARM64、Linux 6.1 及以上，配置使用 `CONFIG_KSU=m`。

## 使用 GKI DDK

在 Actions 运行 **Build LKM for KernelSU**，选择与目标内核匹配的 KMI。模块位于 `<KMI>-lkm` 产物中，文件名为 `<KMI>_kernelsu.ko`。`all` 构建 `android14-6.1`、`android15-6.6`、`android16-6.12`、`android17-6.18`。 [LKM 工作流](../../../.github/workflows/build-lkm.yml) · [KMI 清单](../../../scripts/supported-kmis.txt)

## 使用设备的内核树

1. 在 Linux 上准备 Git、Make、Clang/LLVM 和设备内核所需的工具链。先按设备配置编译内核，保留构建目录中的生成头文件、符号信息和未剥离的 `vmlinux`。
2. 完整检出 ZySU，保留 `kernel/include/uapi` 指向 `../../uapi` 的符号链接。Windows 用户可在 Linux 或 WSL 中检出。
3. 从 ZySU 仓库根目录执行以下命令，把 `KDIR` 换成实际的内核构建目录。用 `O=out` 构建内核时，`KDIR` 指向 `out`。

```sh
export KDIR=/absolute/path/to/kernel/out
export PATH="/absolute/path/to/clang/bin:$PATH"
export ARCH=arm64 LLVM=1 LLVM_IAS=1
export CROSS_COMPILE=aarch64-linux-gnu-
make -C kernel CC=clang CONFIG_KSU=m CONFIG_KSU_SUPERKEY=y
```

`make` 会对照 `vmlinux` 检查模块符号，输出 `kernel/kernelsu.ko`。确认目标内核的模块配置、模块签名策略及 `CONFIG_HAVE_SYSCALL_TRACEPOINTS`，再用与设备固件匹配的镜像验证加载和启动。 [Makefile](../../../kernel/Makefile) · [安装指南](../guide/installation.md)

## Manager 身份

LKM 按构建时的包名和证书识别 Manager。默认包名为 `com.zying.zysu`。Fork 修改 `applicationId` 后，构建模块时传入同一个 `KSU_MANAGER_PACKAGE`。

APK 用自己的密钥签名时，将公共签名证书的 DER 字节数和 SHA-256 分别传给 `KSU_MANAGER_CERT_SIZE`、`KSU_MANAGER_CERT_SHA256`。配置 APK 签名 Secrets 后，Actions 会从同一密钥库提取这两项。 [构建与签名](build.md#apk-签名) · [Kbuild](../../../kernel/Kbuild)

上面的命令启用了 SuperKey。其他构建选项见 Kconfig。自定义内核版本使用 `ZYSU_KERNEL_VERSION_NAME` 和 `ZYSU_KERNEL_VERSION_CODE`，校验需要 Python 3。 [Kconfig](../../../kernel/Kconfig)
