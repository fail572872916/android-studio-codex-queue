# 版本变更日志

按版本记录用户可见的功能变化。安装和使用见[项目首页](README.md)，验证过程见[验收记录](docs/validation/2026-12-03.md)。

## 0.6.0-rc2 · 2026-12-03

修复 rc1 未合入 rc9 分支 Built-in Agent 支持的问题，保留 0.6 的本地恢复、编辑和通知功能。

- 支持宿主与会话元数据同时为 `android-studio-agent-v2` 的 Built-in Agent，会话确认弹窗显示实际 Agent。
- 同时锁定会话 ID 和 Agent。确认期间、暂停恢复、轮询及原生调用前改变 Agent 均拒绝发送；未知或不一致的 Agent 仍拒绝。
- 终止前归还尚未调用原生入口的预留任务，保留为等待项；已调用但结果不明的任务仍不自动重发。
- 启用事件与诊断加入锁定 Agent ID，方便区分 Codex 与 Built-in 的路径。
- 新增两种 Agent 的串行、切换和提交边界检查；恢复、编辑与通知测试分别覆盖两种身份。本机全部 18 组检查及 6 个 SDK 准备测试通过。
- Mac 隔离 IDE 已验证 Built-in 启用、切换停发与等待项保留。rc9 的 Windows 实测作为历史证据单独保留。
- rc2 在同一隔离 IDE 实测两条 Codex 任务，正确回复各出现一次；B 在 A 结束且 READY 持续两秒后派发，无重复提交。
- 补录用户反馈的 Windows Built-in 文本队列实测：两轮均支持 A 运行时加入 B、A 完成后自动发送 B，每项各提交一次。复测在 READY 后 `2.001` 秒派发 B，依次回复 `ORANGE_A`、`BLUE_B`；首轮回复 `No tools.` 未达到标记预期，原记录保留。此结果不扩展到其他平台、Agent 或构建任务。
- Mac Built-in 使用 `auto/gpt-6-sol` 完成原生聊天与运行中追加实测：A 执行 `/bin/sleep 25` 时加入 B，A 结束并回到 READY 的 `3.995` 秒后自动派发 B；原生回复依次为 `ORANGE_A`、`BLUE_B`，各提交一次，最终等待项为 0。
- 2026-12-05 补测全新 Mac 项目的 Built-in 两份文本附件（含中文文件名）与同会话上下文。更换文件随机标记后，A 重新读取正确，B 无工具调用仍正确继承新结果；运行中追加的 B 在 READY 后 `2.002` 秒发送，每项各提交一次。详见[附件验收](docs/validation/2026-12-05-rc2-built-in-attachments.md)。

[完整版本说明](docs/releases/0.6.0-rc2.md) · [验证及限制](docs/validation/2026-12-03-rc2.md) · [Mac Built-in 验收](docs/validation/2026-12-03-rc2-macos-built-in.md) · [Windows Built-in 文本队列验收](docs/validation/2026-12-03-rc2-windows.md)

## 0.6.0-rc1 · 2026-12-03

候选版本，Git tag 为 `v0.6.0-rc1`。相较于仓库初始版本 `0.5.0-rc8`：

### 新增

- 本地保存任务、顺序、编号、草稿、附件路径和通知偏好。重开项目后恢复等待项，重新确认会话后可继续发送。
- 编辑等待项的说明和附件，保留原编号、顺序及新建任务草稿。编辑前暂停后续发送，保存或取消后手动恢复。
- 队列排空、异常停止及附件不可读时发送 IDE 通知，可返回原项目队列。支持关闭通知，重新开启不补发旧提醒。
- Windows、macOS、Linux 共用 Python 构建入口，并提供 PowerShell 和 Shell 包装脚本。
- GitHub Actions 三平台构建，固定 SDK 下载信息和 SHA-256，生成安装 ZIP、校验文件及测试报告。

### 恢复与保护

- 已提交但尚未确认完成的任务恢复为“结果待核对”，不会自动重发。
- 重新打开项目不会恢复自动发送权限或旧会话绑定。
- 结束本轮同时清空已保存的任务和草稿，保留通知偏好。

### 验证

- macOS 本机全部 17 组测试通过；三平台 CI 各通过 16 组插件测试，跳过真实窗口归属测试。
- 在 Mac 隔离 IDE 验证恢复、编辑、文件引用、串行提交、通知、清空重开和同进程跨项目暂停与恢复。
- 使用可用模型复验 RC 四条任务，预期回复全部正确，ACP 提交次数均为 1。

### 兼容性与限制

- 本版仅支持 Codex ACP；Built-in Agent 支持在 rc9 分支中，未合入 rc1，见 rc2 修复。
- 仅支持 Android Studio 完整 build `AI-262.10968.63.2623.17021952`。
- Windows/Linux 的原生 Agent 界面和 IDE 硬崩溃恢复边界仍待实机覆盖。
- 完成状态表示原生执行流程结束。部分服务商错误可能只显示在 Agent 文本中，需要核对原生回复。

[完整版本说明](docs/releases/0.6.0-rc1.md) · [代码变更](https://github.com/fail572872916/android-studio-codex-queue/compare/b0b874a...v0.6.0-rc1)

## 0.5.0-rc8 · 仓库初始版本

- 在同一原生 Codex ACP 会话中串行提交任务，支持执行中追加、排序、移除、暂停和恢复。
- 一条说明可携带多个本地文件引用，支持文件选择器、项目树及文件管理器粘贴。
- 提供项目与会话确认、切窗暂停、批量暂存预览、本轮任务和诊断查看。
- 提供 Windows PowerShell 构建入口；当时通过 14 组测试，该版本的完整 IDE 验收仍待执行。

基线提交：[`b0b874a`](https://github.com/fail572872916/android-studio-codex-queue/commit/b0b874a)。
