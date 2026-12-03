# 开发测试

[简体中文](../README.md) · [构建指南](build.md)

## 主机回归

在 Linux 上安装 Python 3、Clang 和支持 C++17 的 G++。从仓库根目录运行与改动对应的测试，完整命令见工作流。

| 范围 | 自动化入口 |
| --- | --- |
| 镜像修补、模块、preinit、早期 init | [ksud 与 ksuinit 回归](../../../.github/workflows/userspace-tests.yml) |
| 内核视图、规则、控制器和挂载后端 | [SUMH 与挂载回归](../../../.github/workflows/sumh-tests.yml) |
| 内核侧 Manager 识别、签名和 SuperKey | [Manager 识别回归](../../../.github/workflows/manager-tests.yml) |
| 构建计划、版本、JNI 和 APK 打包 | [Build ZySU](../../../.github/workflows/build.yml) |

```sh
python3 userspace/ksud/tests/run_boot_patch_host_tests.py --cxx clang++ --sanitize
python3 userspace/ksuinit/tests/run_host_tests.py --cxx clang++ --sanitize
python3 userspace/ksud/tests/run_sumh_host_tests.py --cxx g++
python3 scripts/ci/test_manager_scan.py --cc clang
```

## Manager 和 WebUI

从根目录运行 WebUI 接口测试。Manager 的单元测试和 lint 使用 Android 构建所需的 JDK、SDK 和 NDK。

```sh
node --test js/tests/webui.test.mjs
cd manager
./gradlew :app:testDebugUnitTest :app:lintDebug -PABI=arm64-v8a
```

## 设备验证

启动和挂载改动须在对应 KMI 的设备上确认。保留可恢复的原始镜像，记录固件、KMI、构建提交和三个组件版本。重启后核对 Manager 认证、模块后端和挂载结果。涉及镜像写入时确认修改的分区、槽位及原厂镜像恢复流程。 [安装与恢复](../guide/installation.md#恢复与卸载) · [诊断命令](../guide/troubleshooting.md)
