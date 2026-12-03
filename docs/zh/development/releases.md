# 发布与版本管理

[简体中文](../README.md) · [构建与签名](build.md#apk-签名)

## 发布方式

在公开仓库运行 **Actions → Release / 发布与版本管理**。手动运行默认只生成构建产物。开启 `publish_release` 后会发布，使用 `release_tag` 指定标签，或选中已有标签运行。通过 `prerelease` 标记预发布。

推送 `v*` 标签也会触发发布。以这种方式触发时，带 `-` 的标签标记为预发布。正式发布通常保留 `kmi=all`，使 APK 包含全部默认目标的 LKM。 [发布工作流](../../../.github/workflows/release.yml)

发布任务要求配置 `KEYSTORE`。沿用已有 APK 的签名密钥，保证覆盖升级。工作流通过 `GITHUB_TOKEN` 发布到运行工作流的公开仓库。设置 `GPG_PRIVATE_KEY` 和 `GPG_PASSPHRASE` 可为产物附加独立 GPG 签名。Fork 的发布在 Fork 自己的仓库中，若要让 Manager 从该仓库检查更新，也要改它的更新地址。 [更新客户端](../../../manager/app/src/main/java/com/zying/zysu/update/ReleaseUpdateClient.kt)

## 版本

Manager、ksud 和内核模块各有版本名称和数字版本。Release 工作流允许分别覆盖。名称默认取发布标签或 Git 信息，数字版本结合提交历史和已有发布计算。显式指定的 Manager 发布版本码须高于已有发布的版本码，并达到自动计算的下限。保留每个 Release 的源码标签并令其指向实际构建提交。 [版本解析脚本](../../../scripts/ci/resolve_versions.py)

## 发布附件

工作流核对标签、构建提交和 APK 版本，先创建 Release 草稿，附件上传后再公开。若同名 Release 草稿因上次失败保留下来，先处理该草稿再重试。

正式版 APK 为 `ZySU_<版本名称>_<数字版本>-release.apk`。Release 还包含独立 ksud、所选 KMI 的 LKM、可用的 GPG 签名和 `update.json`。ksuinit 随 ksud 打包。 [附件整理脚本](../../../scripts/ci/prepare_release.py)

Manager 查询本仓库的最新正式 Release，优先使用同一发行版中的 `update.json`，必要时按兼容的 APK 文件名识别版本。找到新版本后，界面会打开下载地址。 [正式版下载](https://github.com/wuluoy-creator/ZySU/releases/latest)

## 旧更新地址

若已安装的 APK 仍访问 `ZySU-Releases`，从当前仓库下载并手动安装一次使用新地址的构建。覆盖安装要求相同签名和更高版本码。更新地址在构建时写入 APK，迁移的历史附件仍使用构建时的地址。 [当前发布列表](https://github.com/wuluoy-creator/ZySU/releases)
