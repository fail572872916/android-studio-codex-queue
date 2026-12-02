# Codex Queue for Android Studio

在 Android Studio 原生 Agent 窗口里，可以趁上一条任务还在执行，把后面的任务排好。队列依次把任务发到**启用时确认的同一个会话**，回复仍显示在原生窗口。`0.5.0-rc9` 候选版在 Codex ACP 之外，新增了对 **Built-in Agent** 的支持。

*Queue tasks while one is running, then send them in order to the same native Codex ACP or Built-in Agent conversation in Android Studio.*

![Codex 队列面板：上方编辑说明和附件，中间控制发送，下方查看执行顺序。左侧已开启，右侧已暂停。](docs/assets/queue-panel.png)

预览使用插件的 Swing 面板和示例任务渲染，展示亮色和暗色两种状态。

[更新日志](CHANGELOG.md) · [rc9 实机事件日志](docs/evidence/rc9-built-in.md)

## 兼容性

| 项目 | 当前范围 |
| --- | --- |
| 插件版本 | `0.5.0-rc9`（候选版，中文界面）；`rc8` 仅支持 Codex ACP |
| IDE | Windows 64 位，Android Studio Rabbit 3 · 2026.2.3 RC 2 |
| 完整 build | `AI-262.10968.63.2623.17021952`（可在 **Help → About** 核对） |
| Codex ACP | `codex-acp`；开发环境版本为 `2.12.1`。此前版本已有 Windows 实机记录，本轮未重跑 Codex 端到端用例。 |
| Built-in Agent | IDE 设置中显示 `Command: built-in`，已测 build 的运行时标识为 `android-studio-agent-v2`。先在原生窗口选好能正常回复的模型，无需为队列更换模型。 |

插件使用 Android Studio 内部接口，**只有上述完整 build 能启用自动发送**。rc9 已通过 Windows 构建和 15 组自动化测试。在隔离 IDE 的 Built-in Agent 中，已实测运行时追加文本任务、按序收到回复，以及切换会话后停止发送、切回不补发。此前 rc6 在 Windows 的 Codex ACP 会话中验证过附件、执行中追加和切换项目窗口后的恢复。macOS，以及 Built-in Agent 的附件、编辑、终端、构建和审批尚未做端到端验证。详见[实测记录与复现步骤](docs/testing.md)。

## 安装

1. 准备 `acp-session-diagnostics-0.5.0-rc9.zip`。若使用 rc9 候选源码，可按下方[从源码构建](#从源码构建)生成。GitHub 的 **Code → Download ZIP** 下载的是源码，不能直接安装。
2. 建议先用独立的 Android Studio 测试实例。打开 **Settings → Plugins → ⚙ → Install Plugin from Disk…**，选择安装包，不用解压，按 IDE 提示应用。
3. 打开项目，在原生 Agent 窗口选好 **Codex ACP** 或 **Built-in Agent** 并打开目标会话；在右侧工具窗口栏点 **Codex 队列**。找不到入口时，按 **Ctrl+Shift+A** 搜索 **添加到 Codex 队列**。

## 排第一组任务

1. 在 **新建任务** 中写「对照这两个文件，列出登录失败时提示不一致的地方」。点 **添加文件…** 选两份文件，也可以在 Project 树多选后右键 **添加到 Codex 任务草稿**。
2. 按 **Ctrl+Enter** 或点 **加入队列**。说明和文件组成一项，普通 Enter 只换行。再加一条「根据上一步发现，列出需要补测的场景」。此时可以检查顺序；默认不会发送。
3. 点 **启用队列…**，核对项目、Agent 和目标会话，再确认 **启用自动发送**。第一条结束、原生会话持续就绪后，队列才会发第二条。执行中也可以继续追加。首次试用 Built-in Agent，可先用两条「只回复 A」「只回复 B」验证顺序。

选中等待项可**上移、下移、移除或查看详情**。**暂停后续**会拦住还没有发出的任务，当前任务继续执行。若只想体验界面，到第 2 步即可。

## 使用边界

- **切换项目窗口：** 切到同一 IDE 的另一个项目窗口后，未发送的任务留在原项目；回到原窗口、确认还是原 Agent 和会话后，可手动点 **恢复发送**。
- **切换会话或 Agent：** 一旦队列检测到目标改变，本轮停止发送。尚未发出的任务保留在本轮列表；切回也不会自动补发。已提交的任务请到原会话核对。点 **结束本轮** 会清空列表和草稿，需要复用的任务请先复制说明、记下附件。
- **附件：** 每条最多 8 个本地普通文件。支持文件选择器、项目树和粘贴资源管理器复制的文件。队列保存的是文件引用，等候期间修改文件会影响 Agent 读到的内容；发送前发现附件不可读会暂停。粘贴截图像素前需先将图片保存为文件。
- **保存：** 队列只在内存中。关闭项目或 IDE 后不会恢复。**更多…** 中可查看本轮任务及诊断。若公开报告问题，请先遮盖诊断中的项目目录和会话标识。

## 从源码构建

在有桌面会话的 Windows 上，从仓库根目录运行 PowerShell。把示例路径替换为**上述 build 的 Android Studio 安装目录**（其中应有 `product-info.json`、`jbr` 和 `plugins`）：

```powershell
.\build.ps1 -IdeHome 'C:\Program Files\Android\Android Studio'
```

也可以设置 `ANDROID_STUDIO_HOME` 后直接运行 `.\build.ps1`。脚本使用 IDE 自带的 JBR、平台库和 Agent 插件编译，无需另装 Gradle。它会运行 15 组测试，然后打印 `PLUGIN_ZIP=...`；该路径指向可安装的 ZIP。构建不需要登录 Codex，不启动 Android Studio，也不向 Agent 发送任务。

## 仓库结构

| 路径 | 内容 |
| --- | --- |
| [`src/main/java`](src/main/java) | 工具窗口、草稿与附件、会话绑定和串行队列 |
| [`src/main/resources`](src/main/resources) | 插件清单、IDE 动作和图标 |
| [`src/test/java`](src/test/java) | 调度、会话和切窗保护、原生文件引用及面板测试 |
| [`docs/testing.md`](docs/testing.md) | 可在测试项目中复现的手动验收步骤 |
| [`build.ps1`](build.ps1) | Windows 构建、测试和打包入口 |

本项目为第三方插件，与 Google、JetBrains 和 OpenAI 无官方隶属关系。
