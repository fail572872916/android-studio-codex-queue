# 多平台构建

[文档目录](README.md) · [测试步骤](testing.md) · [诊断与日志](logging.md)

工作流：[Build plugin](../.github/workflows/build.yml)。触发条件为 push、pull_request 和 workflow_dispatch。三个平台独立运行，一个失败不会取消其他平台的结果；同一分支的新提交会取消旧运行。

## 固定 SDK

当前安装发行版本为 `2026.2.3.5`（Rabbit 3 RC 2），完整 build 为 `AI-262.10968.63.2623.17021952`。版本号、官方下载地址和 SHA-256 来自 JetBrains 发布的 [Android Studio releases metadata](https://jb.gg/android-studio-releases-list.xml)，固定在 [ci/android-studio.json](../ci/android-studio.json)。工作流不动态选择“最新版”。

SDK 准备脚本先下载和校验整个发行包，再只保留构建所需的 lib、JBR、Gemini 插件库和 product-info.json。Linux 使用 tar.gz，Windows 使用无需安装的 ZIP，macOS 只读挂载 DMG 并复制所需目录。不会安装或启动 Android Studio，也不会读取 Agent 登录配置。只解包完整 build 匹配的 SDK。

缓存目录位于 runner 的临时目录，缓存键包含操作系统、CPU 架构、SDK 清单和准备脚本内容。命中缓存后仍检查 build 和必需文件。更新支持的 IDE 时，同时更新 `build.py`、SDK 清单、运行时 build 限制与文档。

## 测试与产物

| 检查 | Linux / macOS | Windows |
| --- | --- | --- |
| SDK 准备脚本测试 | 6 个 | 5 个通过，跳过 Unix tar 符号链接测试 |
| 插件测试（含布局检查） | 19 组 | 19 组 |
| 需要真实窗口的 WindowOwnerTest | 跳过，在本机桌面运行 | 跳过，在本机桌面运行 |
| 编译与 ZIP 打包 | 使用各自 SDK 自带 JBR | 使用 SDK 自带 JBR，经 PowerShell 包装脚本调用 |
| 原生 Agent 交互 | 按实机验收记录另行检查 | 按实机验收记录另行检查 |

成功的运行产出插件 ZIP、SHA-256 和 `build-result.json`，保留 14 天。每个平台在运行摘要中列出 IDE build、通过与跳过数、安装包哈希。失败时仍尝试上传编译日志和已生成的布局预览，保留 7 天。

GitHub Artifact 自身也是一个压缩包。请先解开 Artifact，取出里面的 `acp-session-diagnostics-版本.zip`，再从 IDE 的 Install Plugin from Disk 安装。

## 本地检查工作流配套脚本

使用 Python 3.12 或更新版本：

```sh
python3 -m unittest discover -s ci -p 'test_*.py' -v
```

需要复现 SDK 下载时，用一个新的独立目录：

```sh
python3 ci/prepare_sdk.py --destination '/path/to/Android Studio SDK'
python3 build.py --ide-home '/path/to/Android Studio SDK' --headless
```

已有目录会先验证；若版本不符则报错，不覆盖原有内容。脚本会拒绝 SHA-256 不符的下载以及越界的归档路径。普通源码构建不需要执行 SDK 下载脚本。

工作流权限仅为 `contents: read`，第三方 Actions 固定到提交 SHA。工作流不会发布 Release 或上传插件市场；RC 的版本命名、发布说明和界面验收需单独确认。

## 版本 tag

最新代码统一维护在 `main`。`codex/0.6-ci-and-acceptance` 的最新代码与 `candidate/builtin-rc9` 的历史已归并到主分支；旧 Built-in 功能此前已在 `2941096` 移植，因此归并历史保留 rc12 的实现及更完整的测试。归并并验证后清理旧分支，历史提交仍可追溯。

候选版本使用带注释的 `v版本号` tag，当前为 `v0.6.0-rc12`，与插件清单中的 `0.6.0-rc12` 对应。tag 应指向包含变更日志、版本说明和验收记录的版本提交。历史 tag 不随新候选版移动。

当前 push 触发条件同时覆盖分支与 tag。分别推送二者时，Actions 会各自产生一次运行；核对产物时应确认提交哈希和 `build-result.json` 中的版本。创建 tag 不会自动创建 GitHub Release。

候选版可在验证后单独发布为 GitHub 预发布版，附上安装 ZIP、同次构建的 SHA-256 和 `build-result.json`。发布页附件不依赖 Actions 产物的 14 天保留期；安装时选择插件 ZIP，不要选择 GitHub 自动生成的源码压缩包。
