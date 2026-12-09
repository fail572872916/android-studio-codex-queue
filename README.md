# Codex Queue for Android Studio

在 Android Studio 里用 Codex ACP 或 Built-in Agent 时，可以趁上一条任务还在执行，把后面的任务和附件排好。队列会把任务依次发到**同一个已确认的原生 Agent 会话**。回复、工具调用和审批都在 Android Studio 原来的 Agent 窗口里。支持本地恢复队列与草稿、编辑等待项，以及完成和异常通知。

*Queue tasks with files and instructions, then run them one at a time in the same native Codex ACP or Built-in Agent session in Android Studio.*

![Codex 队列面板：上方编辑任务和控制发送，下方查看本轮统计、当前任务及等待队列。左侧已开启，右侧已暂停。](docs/assets/queue-panel.png)

预览使用插件的 Swing 面板和示例任务渲染，展示亮色和暗色两种状态。

[文档目录](docs/README.md) · [版本变更日志](CHANGELOG.md) · [rc12 版本说明](docs/releases/0.6.0-rc12.md) · [诊断与日志](docs/logging.md)

最新代码统一维护在 `main`，当前版本标签为 `v0.6.0-rc12`。此前开发分支的提交和验收记录保留在主分支历史中，旧版本仍可通过历史 tag 查阅。

## 兼容性

| 项目 | 当前范围 |
| --- | --- |
| 插件版本 | `0.6.0-rc12`（支持直接粘贴截图；保留切窗自动续发、按会话筛选及导出统计） |
| IDE | Android Studio Rabbit 3 · 2026.2.3（以下两个完整 build） |
| 完整 build | `AI-262.10968.63.2623.17021952`、`AI-262.10968.63.2623.17128235`（可在 **Help → About** 核对） |
| Agent | 原生 Codex ACP（`codex-acp`，开发环境为 `2.12.1`）或 Built-in Agent（`android-studio-agent-v2`）；需先完成各自配置 |

插件使用 Android Studio 内部接口，**只有上述完整 build 能启用自动发送**。`0.6.0-rc2` 补入 rc9 分支的 Built-in Agent 支持；`0.6.0-rc1` 仍仅支持 Codex ACP。启用时同时锁定会话和 Agent，切换任一项都会停止后续发送并保留等待项。

`0.6.0-rc12` 已在 Windows 的 `17128235` build 上通过编译和自动化检查；归并主分支后也在 macOS arm64 的 `17021952` build 上通过全部 20 组检查并重新打包。该新版 IDE build 上的实际加载和 Agent 发送仍待验收。详情见 [Windows 验证记录](docs/validation/2026-12-08-rc12.md)和[主分支构建记录](docs/validation/2026-12-09-rc12-main.md)。

rc2 在 macOS arm64 的全部 18 组检查通过，恢复、编辑和通知用例分别覆盖两种 Agent 身份。隔离 IDE 的真实 Codex 回归与 [Mac Built-in 实测](docs/validation/2026-12-03-rc2-macos-built-in.md)均验证了正确回复和单次提交；Built-in 中 B 在 A 运行时入队，在 A 结束并回到 READY 的 `3.995` 秒后自动发送。后续[新项目附件实测](docs/validation/2026-12-05-rc2-built-in-attachments.md)通过了两份文本附件（含中文文件名）读取与同会话上下文衔接；复测 B 在 A 运行时入队，在 READY 后 `2.002` 秒自动发送，无重复提交。用户反馈的 [Windows 实测](docs/validation/2026-12-03-rc2-windows.md)也已确认 Built-in 文本队列支持运行中追加、串行发送且无重复提交；复测回复正确，首轮回复不符合预期的记录也予以保留。Windows 附件、图像或二进制附件及构建任务等范围仍待验证。完整范围见 [rc2 验证记录](docs/validation/2026-12-03-rc2.md)和 [rc2 说明](docs/releases/0.6.0-rc2.md)。

## 安装

1. 从 [v0.6.0-rc12 发布页](https://github.com/fail572872916/android-studio-codex-queue/releases/tag/v0.6.0-rc12)下载 `acp-session-diagnostics-0.6.0-rc12.zip`。也可按下方[从源码构建](#从源码构建)生成，或下载对应提交的[自动构建产物](#自动构建与下载)。GitHub 的 **Code → Download ZIP** 下载的是源码，不能直接安装。
2. 建议先用独立的 Android Studio 测试实例。打开 **Settings → Plugins → ⚙ → Install Plugin from Disk…**，选择安装包，不用解压，按 IDE 提示应用。
3. 打开项目和已完成配置的原生 Codex ACP 或 Built-in Agent 会话，在右侧工具窗口栏点 **Codex 队列**。找不到入口时，按 **Ctrl+Shift+A** 搜索 **添加到 Codex 队列**。

## 排第一组任务

1. 在 **新建任务** 中写「对照这两个文件，列出登录失败时提示不一致的地方」。点 **添加文件…** 选两份文件，也可以在 Project 树多选后右键 **添加到 Codex 任务草稿**。
2. 按 **Ctrl+Enter** 或点 **加入队列**。说明和文件组成一项，普通 Enter 只换行。再加一条「根据上一步发现，列出需要补测的场景」。此时可以检查顺序；默认不会发送。
3. 点 **启用队列…**，核对当前项目、Agent 和目标会话，再确认 **启用自动发送**。第一条结束、原生会话持续就绪后，队列才会发第二条。执行中也可以继续追加。

选中等待项可**上移、下移、编辑、移除或查看详情**，双击或按 Enter 可编辑。编辑保留原编号与顺序，说明和附件一起保存，不覆盖新建任务草稿。若队列已开启，编辑前会先暂停后续发送，保存或取消后需手动恢复。**暂停后续**不会中断当前原生任务。若只想体验界面，到第 2 步即可。

## 查看任务执行情况

队列主面板的 **本轮统计** 实时显示已完成数 / 本轮总数，以及待发送、处理中、异常、待核对的数量。尚未调用原生入口的任务属于待发送；已调用但仍在等待结束确认的任务属于处理中。只有匹配的原生任务明确报错或取消才计入异常；会话切换、断开等造成的不确定结果单列为待核对。

点 **明细** 可看各项状态和任务内容。对同时观察到原生开始和结束的任务，还会显示二者之间的用时，不含排队和等待会话就绪的时间。旧记录没有用时就不显示。本轮可随项目恢复；移除等待项会相应减少总数，**结束本轮** 后清零。

点 **项目报表** 可以统计多轮任务。选择今天、近 7 天、近 30 天、全部或自定义日期，再点 **查询 / 刷新**。每日汇总按调用时的本地日期、Agent 和会话分组，显示调用数、流程完成数、异常/取消数、未确认数，以及有用时的任务数、总用时和平均用时。正在处理或失去后续事件的调用计入未确认；从未调用的不计入。流程完成不等于业务成功。

**只看一个会话：** 在 **项目报表 → 全部会话** 中选目标会话。任务按实际调用时锁定的 IDE 会话归属，同一会话跨轮累计，同名会话用稳定代号区分。IDE 已加载会话标题时提供标题，当前仍锁定的会话标「本轮锁定」。找不到标题时，可用启用队列确认框里的「报表代号」核对。rc5/rc6 的历史记录没有会话信息，单列「未记录会话」。报表只统计通过队列调用的任务，不读取原生聊天正文。

**网页报表：** 可在导出前组合筛选会话、日期、Agent 和执行结果，点 **导出网页报表… → 保存 → 打开网页**。浏览器离线即可继续筛选；数量、图表和明细同步更新。文件仅包含选中的任务。若想在网页里切换多个会话，导出前保留「全部会话」。HTML 和 CSV 默认使用统计代号；需要可读名称时勾选 **导出时包含会话标题**，只会写入匹配记录对应的已加载标题。[交互示例（下载 HTML 后打开，演示三个会话）](docs/assets/queue-report-example.html)。

**缓存保留多久：** 每个项目单独计时。首次记录调用起计 7 天；在 IDE 打开、查询或导出项目报表会重新计时。仅执行任务、重开项目或查看导出的离线网页不会续期。连续 7 × 24 小时未查看会清空整份统计缓存，新调用从头累计。项目关闭期间到期则下次打开项目时清理。升级时已有的 rc5 统计获得 7 天初始保留期。结束本轮不影响缓存；缓存清理也不删除任务、草稿或已经导出的文件。

**CSV：** 每日汇总适合周报；任务明细每次调用一行，适合 Excel 透视表，合并导出时可按统计 ID 去重。两种 CSV 均使用相同筛选，未知用时留空。项目报表自 rc5 起记录，不保存任务正文、附件路径或会话 ID。[每日汇总样例](docs/assets/mac-builtin-daily-example.csv)按已有 Mac 验收日志生成，不会自动导入项目。

## 恢复队列与通知

- **保存位置：** 任务、执行顺序、草稿、附件路径及通知偏好保存在当前项目的 `.idea/workspace.xml`，跟随 IDE 保存工作区。记录包含任务正文和附件绝对路径，适合留在本机，不应提交到版本控制。
- **恢复方式：** 重开项目并打开队列面板后，等待项和草稿会恢复，但不恢复会话绑定或自动发送权限。核对原生会话后，重新点 **启用队列…**。每轮最多保留 100 条任务，包含历史记录。
- **已发送的任务：** 已完成项保留在历史；已调用原生提交入口、尚未确认完成的项显示为 **结果待核对（不会自动重发）**，不会放回等待队列。在 **更多… → 查看本轮任务…** 核对记录。异常退出可能恢复到 IDE 上次保存的状态，重新启用前仍需核对原生会话。
- **清空记录：** **更多… → 结束本轮…** 会同时清空本地已保存的队列和草稿，已送出的原生任务继续执行。未启用发送时也可以清空暂存内容。
- **通知：** 队列排空、异常停止或附件不可读时，通过 IDE 通知提醒，可点通知中的 **查看队列** 返回面板。**更多… → 完成与异常通知** 可关闭此插件的提醒；IDE 自身的通知设置仍然生效。通知只包含数量和状态，不含任务正文、文件路径或会话 ID。
- **声音：** 默认在最后一项结束、会话持续就绪且队列排空后响一次系统提示音。打开 **更多… → 试听完成提示音** 可直接试听，无需启用队列。取消 **队列完成提示音** 可保留文字通知；关闭 **完成与异常通知** 会同时静音。声音偏好按项目保存，音量由系统控制。

## 使用边界

- **会话和窗口：** 切到浏览器或其他项目窗口时，当前任务可以继续，后续任务暂缓。回到原项目窗口，队列核对锁定的会话和 Agent，并重新观察至少两秒 `READY` 后自动续发。等待原生审批时仍需自行处理；用户暂停、编辑等待项或附件缺失仍需手动恢复。切换原生会话或 Agent 会终止本轮，未发送项保留，切回不会重新启用。
- **附件：** 每条最多 8 个文件或截图。在「新建任务」或「编辑任务」的说明框按 **Ctrl+V**（Windows）或 **⌘V**（macOS），也可以点击「添加文件…」旁的**粘贴**。截图会显示为一个 PNG 附件；写好说明后再入队或保存。也可以用文件选择器、项目树或粘贴文件管理器复制的文件。截图（最多 2000 万像素、PNG 不超过 24 MB）保存在 IDE 本机缓存的 `codex-queue/clipboard` 目录下，普通关闭或重开项目不会删除。队列保留附件路径；手动清空缓存或删除原文件后，发送前的附件检查会暂停队列。
- **结果：** 完成通知表示观察到原生任务的执行流程结束，不代表业务验收通过。部分服务商错误（如余额不足）会以原生会话中的文本显示，IDE 仍可能上报正常结束，此时队列也会显示流程完成。请在 Agent 窗口核对回复。**更多…** 中可查看本轮任务及诊断。若公开报告问题，请先遮盖诊断中的项目目录和会话标识。

## 从源码构建

准备 Python 3 和**上述完整 build 的 Android Studio 安装目录**。编译、测试和打包均使用 IDE 自带的 JBR、平台库和 Agent 插件，无需 Gradle 或另装 JDK。

macOS 可以传 `.app` 路径，也可以传其 `Contents` 目录：

```sh
./build.sh --ide-home "$HOME/Applications/Android Studio.app"
```

Linux：

```sh
python3 build.py --ide-home /opt/android-studio
```

Windows PowerShell：

```powershell
.\build.ps1 -IdeHome 'C:\Program Files\Android\Android Studio'
```

所有平台都可以设置 `ANDROID_STUDIO_HOME`，或使用统一入口 `python3 build.py --ide-home ...`。macOS 还会尝试在 `~/Applications` 和 `/Applications` 中查找安装，Linux 会尝试 `/opt/android-studio` 和 `/usr/local/android-studio`。

脚本自动发现测试，当前共 20 组，通过后打印 `PLUGIN_ZIP=...`。该路径指向可安装的 ZIP。默认包含真实 AWT 窗口归属测试，需要桌面会话；无显示器的构建环境可加 `--headless`（PowerShell 用 `-Headless`），输出会明确列出跳过的测试。构建不需要登录 Codex，不启动 Android Studio，也不向 Agent 发送任务。

## 自动构建与下载

GitHub Actions 的 **Build plugin** 工作流会在提交、Pull Request 和手动运行时，分别使用 Linux、Windows、macOS 构建。SDK 下载地址与 SHA-256 固定在 `ci/android-studio.json`，解包后还会核对完整 IDE build。每个平台使用自身 SDK 内的 JBR 编译和测试。

在仓库的 **Actions → Build plugin → 某次成功运行 → Artifacts** 中下载 `codex-queue-平台-架构`，解开产物压缩包后，选择其中的 `acp-session-diagnostics-版本.zip` 安装。旁边的 `.zip.sha256` 可核对安装包，`build-result.json` 列出通过和跳过的测试。安装产物保留 14 天，日志与布局预览保留 7 天。

CI 使用 `--headless` 运行 19 组插件检查（含布局检查），明确跳过需要真实窗口的 `WindowOwnerTest`；另有 6 个 SDK 准备测试（Windows 跳过 Unix tar 符号链接测试）。CI 验证编译、自动检查和打包，原生 Agent 发送仍需按[实机验收步骤](docs/testing.md)检查。SDK 准备脚本需要 Python 3.12+，工作流会自动安装；普通本地构建仍可使用原有 Python 3 环境。实现与维护说明见 [CI 说明](docs/ci.md)。

## 仓库结构

| 路径 | 内容 |
| --- | --- |
| [`src/main/java`](src/main/java) | 工具窗口、草稿与附件、会话绑定、串行队列、本地恢复及通知 |
| [`src/main/resources`](src/main/resources) | 插件清单、IDE 动作和图标 |
| [`src/test/java`](src/test/java) | 调度、恢复与真实 XML 序列化、编辑、通知、切窗保护、原生文件引用及面板测试 |
| [`docs/testing.md`](docs/testing.md) | 可在测试项目中复现的手动验收步骤 |
| [`docs/validation`](docs/validation) | 按日期保留的实机验收与 CI 验证记录 |
| [`docs/logging.md`](docs/logging.md) | 队列诊断入口、事件含义、日志保留与问题排查 |
| [`docs/releases`](docs/releases) | 各版本的安装、功能和限制说明 |
| [`CHANGELOG.md`](CHANGELOG.md) | 按版本整理的用户可见变更 |
| [`.github/workflows/build.yml`](.github/workflows/build.yml) | Linux、Windows、macOS 构建与产物上传 |
| [`ci`](ci) | 固定 SDK 下载信息、安全解包及准备脚本测试 |
| [`build.py`](build.py) | 统一构建、测试和打包入口；`build.sh` / `build.ps1` 为平台包装脚本 |

本项目为第三方插件，与 Google、JetBrains 和 OpenAI 无官方隶属关系。
