# GitHub Actions 与本地构建

[简体中文](../README.md) · [English](../../en/development/build.md)

## GitHub Actions

在有写入权限的仓库或自己的 Fork 中打开 **Actions → Build ZySU / 自选编译 → Run workflow**。选择分支或标签、组件和 KMI。默认选择 Manager，`kmi=all`。单独构建其他组件时先取消 Manager。 [自选编译工作流](https://github.com/wuluoy-creator/ZySU/actions/workflows/build.yml)

| 组件 | 自动构建的依赖 | 产物 |
| --- | --- | --- |
| Manager | ksud、ksuinit、所选 KMI 的 LKM | `Manager-arm64-v8a` |
| LKM | — | `<KMI>-lkm` |
| ksud | ksuinit、所选 KMI 的 LKM | `ksud-aarch64-linux-android` |
| ksuinit | — | `ksuinit-aarch64-linux-android` |

`all` 使用四个 GKI KMI。选定单个 KMI 后，ksud 和最终 APK 只内置该目标的 LKM。 [KMI 清单](../../../scripts/supported-kmis.txt)

在运行页面的 Summary 下载 `Manager-arm64-v8a`。重打包步骤把 ksud 放入 Gradle APK 并重新签名。`Manager-gradle-arm64-v8a` 留给重打包任务。 [构建计划](../../../scripts/ci/plan_build.py) · [发布工作流](releases.md)

## APK 签名

Actions 从仓库 Secrets 读取签名配置。

| Secret | 值 |
| --- | --- |
| `KEYSTORE` | JKS 密钥库的 Base64 内容 |
| `KEY_ALIAS` | 密钥别名 |
| `KEYSTORE_PASSWORD` | 密钥库密码 |
| `KEY_PASSWORD` | 密钥密码 |

配置密钥库后，LKM 构建会写入公共证书的字节数和 SHA-256，APK 重打包会校验签名是否匹配。测试构建缺少密钥库时，Actions 使用临时签名，LKM 仍使用默认信任证书。需要在设备上使用自签 Manager 时，配置持久密钥并重建匹配的 LKM。覆盖安装也需要沿用原 APK 的签名。 [签名 Action](../../../.github/actions/setup-manager-signing/action.yml) · [LKM 的 Manager 身份](kernel-module.md#manager-身份)

## 本地构建

先初始化子模块，保留 `kernel/include/uapi` 的符号链接。

```sh
git submodule update --init --recursive
```

安装 JDK 21、Android SDK 37.1、Build Tools 36.1.0、NDK 30.0.16248370、CMake（Manager 使用 3.22.1）、Ninja 和 Python 3。为 Gradle 配置 Android SDK 路径和 `JAVA_HOME`。Bash 脚本要求设置 `ANDROID_NDK_HOME` 并能从 `PATH` 调用 `cmake`、`ninja`、`python3`。DDK 需要 Docker 能运行 `linux/amd64` 容器并从 `ghcr.io/ylarod/ddk-min` 拉取镜像。Windows 入口使用 Docker 构建 LKM，使用 Windows 工具构建其余组件。 [Gradle 配置](../../../manager/build.gradle.kts) · [NDK 版本](../../../manager/gradle/libs.versions.toml)

从仓库根目录执行。

```sh
bash scripts/build.sh --kmi android14-6.1
```

```powershell
.\scripts\build.bat --kmi android14-6.1
```

省略 `--kmi` 会构建全部四个目标。`--skip-lkm` 从 `out/` 复用对应的 `.ko`，`--clean` 清理原生和 Manager 构建产物并禁用本次 Gradle 构建缓存，`--install` 通过 adb 安装 APK。刷写启动镜像按安装指南操作。 [Bash 脚本](../../../scripts/build.sh) · [PowerShell 脚本](../../../scripts/build.ps1) · [安装指南](../guide/installation.md)

| 本地产物 | 路径 |
| --- | --- |
| LKM | `out/<KMI>_kernelsu.ko` |
| ksuinit | `userspace/ksuinit/build/ksuinit` |
| ksud | `userspace/ksud/build/ksud` |
| Manager APK | `manager/app/build/outputs/renamed_apk/release/` |

本地签名使用 `ZYSU_KEYSTORE`、`ZYSU_KEYSTORE_PASSWORD`、`ZYSU_KEY_ALIAS`、`ZYSU_KEY_PASSWORD`。安装前须签名。自签 APK 对应的 LKM 公共证书配置需另行处理。 [编译内核模块](kernel-module.md#manager-身份)
