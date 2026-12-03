# 安装、升级与恢复

[简体中文](../README.md) · [其他语言](../../README.md)

## 安装前准备

- 设备须为 ARM64，运行 Android 12（API 31）及以上，内核须为 Linux 6.1 及以上。内置 LKM 面向 `android14-6.1`、`android15-6.6`、`android16-6.12`、`android17-6.18`。
- 确认设备允许写入启动分区，通常需要解锁 Bootloader。保存与目标固件匹配的原始镜像，确认可用的刷写和恢复方式。
- 用 `adb shell uname -r` 查看运行中的内核版本和 KMI。A/B 设备可用 `adb shell getprop ro.boot.slot_suffix` 查看当前槽位。修补 OTA 目标槽位的镜像时，以该槽位的固件和内核为准。

## 修补镜像

1. 下载并安装 Manager APK，从首页状态卡片进入安装页。自行编译时，下载 Actions 的 `Manager-arm64-v8a` 完整产物。 [正式版 APK](https://github.com/wuluoy-creator/ZySU/releases/latest) · [构建指南](../development/build.md)
2. 找到目标系统 ramdisk 所在的分区，准备固件中的 `boot.img` 或 `init_boot.img`。选「选择一个需要修补的镜像」，再选内置 LKM 或与目标内核匹配的自定义 `.ko`。
3. 普通修补会将 LKM 与 ksuinit 写入 ramdisk。Manager 会尝试识别镜像的 KMI。使用 `init_boot.img` 时，可从同一固件的 `boot.img` 确认 KMI。界面要求手动选择时，按核对结果选择。
4. 按需配置 SuperKey，执行修补。输出镜像在设备的 `Download` 目录，文件名见修补日志。
5. 用设备支持的工具把输出镜像写入对应的分区和槽位，再重启。

「下载镜像」可从 HTTPS 固件包提取并修补镜像。使用界面识别出的目标分区，并核对来源与固件版本。

## 直接安装和 boot 内核注入

- 已有 Root 时可以直接安装到当前槽位。A/B 设备完成 OTA 写入后，可在重启前选「安装到未使用的槽位（OTA 后）」。直接安装会写入分区，重启前先确认日志中的目标和结果。
- 本地镜像和两种直接安装方式可选「将 LKM 直接嵌入 boot 内核」。该选项只处理含 ARM64 内核的 `boot.img` 或 `boot` 分区，要求镜像通过内核格式、符号与 ABI 检查。切换此方式时可能同时清理同槽位的旧 ramdisk 补丁。按日志保存所有涉及分区的原始镜像。

## 重启后检查

确认首页显示已加载的内核模块，使用匹配签名的 Manager 完成认证。选用 SuperKey 的设备按安装时的认证配置输入密钥。首页若提示 ksud 版本或校验不一致，点击 ksud 卡片同步 APK 内置载荷，再给需要的应用授权。 [授权、模块与挂载](modules.md) · [故障排查](troubleshooting.md)

## 升级

Manager 只从本仓库的正式 Release 检查更新。覆盖安装 APK 后，按需同步 ksud。更新内核模块时，要用新模块重新修补目标启动镜像并重启。OTA 后重新核对目标固件和 KMI。仍使用旧 `ZySU-Releases` 地址的 APK 需要手动安装一次使用新地址的版本。 [旧更新地址](../development/releases.md#旧更新地址)

## 恢复与卸载

- 在「设置 → 更新与卸载」中选择「恢复原厂镜像」。Manager 会查找匹配的镜像备份，普通 ramdisk 安装也可通过清理补丁恢复。单独删除 APK 只会卸载 Manager。
- 「永久卸载」会删除用户空间文件及模块、尝试恢复启动镜像、卸载 Manager 并请求重启。即使恢复失败也会继续卸载。执行前保存原始镜像和模块数据，确认可用的外部恢复方式。
- 模块导致启动异常时，可在开机早期按至少三次音量下键，尝试进入安全模式。内核收到按键后，ksud 会禁用模块。设备仍无法启动时，用外部工具将原始镜像写回实际修改的分区和槽位。

自定义模块的早期启动动作可单独停用。 [模块 preinit](../reference/module-preinit.md#状态和恢复)
