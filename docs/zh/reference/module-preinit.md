# 模块 preinit

[简体中文](../README.md) · [安装与恢复](../guide/installation.md)

模块可提供 `preinit/preinit.conf`，在 SELinux 策略加载和 `init.rc` 解析前执行。ksud 将已启用模块的 `preinit/` 同步到 metadata 分区。下次启动时，内核的 preinit runner 在 PID 1 进入 `selinux_setup` 时执行动作，然后交回原始 init。

## 写入模块包

```text
preinit/
├── preinit.conf
├── bin/fixup
└── kmod/example.ko
```

配置每行一个动作，以空白分隔参数。用双引号保留参数中的空白，可转义 `\"`、`\\`。留空或以 `#` 开头的行会跳过。相对路径从该模块的 `preinit/` 解析。配置最多 64 KiB，单行最多 4 KiB。

| 动作 | 语法 | 行为 |
| --- | --- | --- |
| 加载内核模块 | `insmod <文件.ko> [参数...]` | 解析内核符号后加载模块 |
| 执行程序 | `exec [-t <毫秒>] <程序> [参数...]` | 运行静态链接程序并等待退出，默认超时 5000 毫秒 |
| 写入现有文件 | `write <路径> <内容>` | 按给定内容写入，保留原始字符串长度 |

动作名后缀 `?` 允许失败后继续。普通动作失败时跳过当前模块剩余动作，继续处理下一个模块。模块按目录名排序。可在安装脚本中设置程序权限。

```sh
set_perm "$MODPATH/preinit/bin/fixup" 0 0 0755
```

程序以 root 运行，工作目录为模块的 `preinit/`。此时属性服务和 ueventd 尚未启动，`/apex` 尚未挂载。环境变量包括 `KSU=true`、`KSU_PREINIT=1`、`MODID` 和 `PREINIT_DIR`。输出写入内核日志。整个阶段的时限为 30 秒。

## 状态和恢复

模块安装、启停、卸载及 post-fs-data 会同步下一次启动要执行的配置。`modules_update/` 优先，任一副本的禁用或删除标记都会阻止该模块执行。ksud 按内核接口选用 `/metadata/vold/ksu`、`/metadata/watchdog/ksu` 或 `/metadata/ksu`，只复制普通文件和目录。总预算为 4 MiB，metadata 预留至少 8 MiB。放不下的模块会整体跳过，复制失败时会清理对应的旧副本。

在已授权的 root shell 中查询。

```sh
/data/adb/ksud module preinit status
```

Manager 和 `ksud module list` 显示准备状态 `ok`、`no_space`、`error`、`bootloop` 或 `unsupported`。启动动作的执行结果见内核日志。

连续三次启动未达到 `boot-completed` 后，后续启动会跳过 preinit。修正模块内容后可用 `/data/adb/ksud module preinit reset` 清除计数。关机充电模式跳过执行。安全模式禁用模块后，ksud 会清理对应副本，供下次启动使用。

修补镜像可用 `--no-preinit` 停用此阶段。普通修补使用模块参数 `preinit=0`，直接注入要求支持版本 4 配置的 LKM。设备无法启动时，从 recovery 清理 metadata 上实际使用的 `preinit/` 目录，或恢复对应分区和槽位的原始镜像。 [修补参数（英文）](../../en/reference/ksud-cli.md#ramdisk-patching) · [开发测试](../development/testing.md)
