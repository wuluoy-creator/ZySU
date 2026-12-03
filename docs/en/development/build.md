# GitHub Actions and local builds

[English](../README.md) · [简体中文](../../zh/development/build.md)

## GitHub Actions

In a repository you can write to, open **Actions → Build ZySU / 自选编译 → Run workflow**. Choose a branch or tag, the components, and a KMI. The defaults build Manager for all four targets. Clear the Manager selection to build individual components. [Build workflow](https://github.com/wuluoy-creator/ZySU/actions/workflows/build.yml)

| Component | Dependencies built automatically | Artifact |
| --- | --- | --- |
| Manager | ksud, ksuinit, and the selected LKMs | `Manager-arm64-v8a` |
| LKM | — | `<KMI>-lkm` |
| ksud | ksuinit and the selected LKMs | `ksud-aarch64-linux-android` |
| ksuinit | — | `ksuinit-aarch64-linux-android` |

Selecting a single KMI limits the LKMs embedded in ksud and the final APK. [KMI list](../../../scripts/supported-kmis.txt)

Download `Manager-arm64-v8a` from the run summary. The packaging job adds ksud to the APK and signs it. `Manager-gradle-arm64-v8a` is the input to that job. [Build planner](../../../scripts/ci/plan_build.py) · [Release guide (Chinese)](../../zh/development/releases.md)

## APK signing

Set the signing secrets in the repository running Actions.

| Secret | Value |
| --- | --- |
| `KEYSTORE` | Base64-encoded JKS keystore |
| `KEY_ALIAS` | Signing key alias |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Signing key password |

With a keystore configured, the LKM build records the public certificate's length and SHA-256. The packaging job checks that the final APK matches that certificate. Without a configured keystore, Actions uses a temporary APK key for test builds and the LKM keeps its default trusted certificate. Use a persistent key and build a matching LKM to use a self-signed Manager on your device. Updating an installed APK also requires the same signing key. [Signing action](../../../.github/actions/setup-manager-signing/action.yml) · [Manager identity](kernel-module.md#manager-identity)

## Local builds

Initialize submodules and keep the `kernel/include/uapi` symbolic link intact.

```sh
git submodule update --init --recursive
```

Install JDK 21, Android SDK 37.1, Build Tools 36.1.0, NDK 30.0.16248370, CMake (3.22.1 for Manager), Ninja, and Python 3. Configure `JAVA_HOME` and the Android SDK path for Gradle. The Bash script expects `ANDROID_NDK_HOME` and `cmake`, `ninja`, and `python3` on `PATH`. Docker must be able to run `linux/amd64` containers and pull DDK images from `ghcr.io/ylarod/ddk-min`. The Windows script uses Docker for LKMs and native Windows tools for the other components. [Gradle settings](../../../manager/build.gradle.kts) · [NDK version](../../../manager/gradle/libs.versions.toml)

From the repository root, run the build for your target.

```sh
bash scripts/build.sh --kmi android14-6.1
```

```powershell
.\scripts\build.bat --kmi android14-6.1
```

Omit `--kmi` to build all four targets. Use `--skip-lkm` to reuse the matching `.ko` files in `out/`. `--clean` clears native and Manager build outputs and disables the Gradle build cache for that run. `--install` installs the APK via adb. Follow the installation guide to flash a boot image. [Bash script](../../../scripts/build.sh) · [PowerShell script](../../../scripts/build.ps1) · [Installation](../guide/installation.md)

| Local output | Path |
| --- | --- |
| LKM | `out/<KMI>_kernelsu.ko` |
| ksuinit | `userspace/ksuinit/build/ksuinit` |
| ksud | `userspace/ksud/build/ksud` |
| Manager APK | `manager/app/build/outputs/renamed_apk/release/` |

For local APK signing, set `ZYSU_KEYSTORE`, `ZYSU_KEYSTORE_PASSWORD`, `ZYSU_KEY_ALIAS`, and `ZYSU_KEY_PASSWORD`. Use a signed APK for installation and configure the corresponding certificate when building the LKM. [Build the kernel module](kernel-module.md#manager-identity)
