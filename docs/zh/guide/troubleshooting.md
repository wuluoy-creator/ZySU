# 故障排查

[简体中文](../README.md) · [安装与恢复](installation.md)

## 首次启动与认证

| 现象 | 检查 |
| --- | --- |
| 设备无法进入系统 | 从外部恢复工具刷回匹配固件的原始镜像，覆盖日志中实际写过的分区和槽位。模块问题可先尝试安全模式。 |
| 已启动，Manager 显示未安装 | 核对当前槽位和目标 KMI，确认刷入的是本次修补的镜像。自定义 LKM 还需检查内核模块的符号、ABI 和签名要求。 |
| 检出内核但没有 Manager 权限 | 核对 APK 包名和签名是否匹配 LKM 的构建配置。使用 SuperKey 时核对安装所用的认证设置。 |
| ksud 版本或校验不一致 | 在取得 Manager 权限后点击首页 ksud 卡片，同步当前 APK 内的程序。同步后查看版本和校验结果。 |

[安全模式与恢复](installation.md#恢复与卸载) · [自签 Manager 的证书配置](../development/kernel-module.md#manager-身份)

## 挂载与规则

先核对模块是否启用、全局模式是否覆盖逐模块配置、挂载是否由 MetaModule 接管。查看「设置 → 挂载与隔离」中的状态和运行规则。当前源码使用 UAPI 7 和 SUMH 协议 3。遇到协议不匹配时同步更新 Manager、ksud 和内核模块，再重启。挂载统计和 SUMH 规则分别读取。 [内核 UAPI](../../../uapi/supercall.h) · [SUMH 协议](../../../uapi/sumh.h)

已授权的 root shell 可读取控制器实际状态。

```sh
/data/adb/ksud sumhp api backends
/data/adb/ksud sumhp api mounts
/data/adb/ksud sumhp api sumh
/data/adb/ksud sumhp module list --all
/data/adb/ksud sumhp recovery status
```

如果挂载恢复保护已触发，先停用有问题的模块。确认后可执行 `/data/adb/ksud sumhp recovery reset`，重启后重新检查。模块的 preinit 失败计数单独管理。 [模块 preinit](../reference/module-preinit.md#状态和恢复)

## 诊断日志

从 Manager 的「诊断与日志」导出报告。补充设备型号和固件、`uname -r`、KMI、Manager / ksud / 内核模块版本、修补方式、分区和槽位、是否使用自定义 LKM、涉及的模块及复现步骤。分享前移除密钥、设备标识和私人数据。 [问题反馈](https://github.com/wuluoy-creator/ZySU/issues) · [上游 KernelSU 安全报告](../../../SECURITY.md)

在已授权的 root shell 中补充下列输出。SUMHP 日志位于 `/data/adb/ksu/log/sumhp.log`。

```sh
/data/adb/ksud --version
/data/adb/ksud boot-info current-kmi
/data/adb/ksud debug info
/data/adb/ksud sumhp api system
```

排查 SELinux 状态时，`/data/adb/ksud feature get selinux_hide` 显示已请求的配置，`/data/adb/ksud feature get selinux_hide_status` 查询内核运行状态。若显示需要重启，重启后再次读取。按应用划分的模块视图应在目标应用重启后观察。 [ksud CLI（英文）](../../en/reference/ksud-cli.md)
