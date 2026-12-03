# ZySU

<img align="right" src="docs/assets/ZySU-mini.png" width="140" alt="ZySU 标志">

ZySU 是基于 KernelSU 的 Android Root 项目，从 SukiSU-Ultra 分叉。

[下载 APK](https://github.com/wuluoy-creator/ZySU/releases/latest) · [安装指南](docs/zh/guide/installation.md) · [文档总览](docs/README.md) · [问题反馈](https://github.com/wuluoy-creator/ZySU/issues)

[简体中文](docs/zh/README.md) · [English](docs/en/README.md) · [日本語](docs/ja/README.md) · [Русский](docs/ru/README.md) · [Türkçe](docs/tr/README.md)

## 功能

- 按应用授予 Root，使用 App Profile 设置权限和模块隔离策略。
- 管理模块、模块仓库和 WebUI。内置 SUMHP，支持 OverlayFS、Magic Mount、SUMH 和不挂载模式。
- 修补和恢复启动镜像，支持普通 ramdisk LKM 修补和向 `boot` 内核直接注入 LKM。

## 设备要求

| 项目 | 要求 |
| --- | --- |
| 架构 | ARM64（`arm64-v8a`） |
| Manager / ksud | Android 12（API 31）及以上 |
| 内核 | Linux 6.1 及以上，可加载 `CONFIG_KSU=m` 构建的模块 |
| 默认 GKI 构建目标 | `android14-6.1`、`android15-6.6`、`android16-6.12`、`android17-6.18` |

按设备内核的 KMI 选择模块。先用 `adb shell uname -r` 查看内核版本，再核对固件和目标槽位。上表列的是发布构建的 KMI 范围。

## 快速开始

1. 从页面顶部的下载入口获取 Manager APK 并安装。
2. 准备与目标固件匹配的原始 `boot.img` 或 `init_boot.img`，保留恢复副本。
3. 从 Manager 首页进入安装页，修补对应镜像，按设备的刷写方式写入正确分区和槽位。 [安装、升级与恢复](docs/zh/guide/installation.md)
4. 重启后确认 Manager 已识别内核并通过认证，需要时点击首页的 ksud 卡片同步内置程序，再配置授权和模块。

## 从源码构建

```sh
git clone --recurse-submodules https://github.com/wuluoy-creator/ZySU.git
cd ZySU
```

在 Actions 运行 **Build ZySU / 自选编译**，勾选 Manager 后会同时构建 LKM、ksuinit 和 ksud。完整安装包在运行页面的 `Manager-arm64-v8a` 产物中。 [GitHub Actions](https://github.com/wuluoy-creator/ZySU/actions/workflows/build.yml)

本地入口为 `bash scripts/build.sh` 和 Windows 下的 `.\scripts\build.bat`。工具链、签名和自定义内核的构建方法见 [构建指南](docs/zh/development/build.md) · [LKM 集成](docs/zh/development/kernel-module.md)。

## 反馈

提交 Issue 时附上设备和固件、KMI、Manager / ksud / 内核模块版本、安装方式、复现步骤及日志。分享日志前移除密钥和个人信息。 [问题反馈](https://github.com/wuluoy-creator/ZySU/issues) · [上游 KernelSU 安全报告](SECURITY.md)

## 许可证与上游

内核部分采用 GPL v2，其余项目代码按根目录 GPL v3 许可证及各文件声明授权。第三方组件和 WebUI 库适用各自的许可证。 [内核许可证](kernel/LICENSE) · [根目录许可证](LICENSE) · [第三方组件](userspace/ksud/third_party/README.md)

感谢上游项目的维护者。 [KernelSU](https://github.com/tiann/KernelSU) · [SukiSU-Ultra](https://github.com/ShirkNeko/SukiSU-Ultra) · [Magisk](https://github.com/topjohnwu/Magisk)
