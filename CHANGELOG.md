# 更新日志

## 0.5.0-rc9 · 2026-12-03

- **支持 Built-in Agent。** 在 Android Studio 原生 Built-in Agent 会话中启用队列后，可以在 A 执行时加入 B。A 结束且会话持续就绪后，B 才会发往同一会话。原有 Codex ACP 入口继续保留。
- **启用时显示目标 Agent。** 确认框显示项目、Agent 和会话；从确认到实际提交前，队列会复核目标。如果切换会话或 Agent，本轮停止，未提交的任务留在原队列，切回不会补发。已提交的任务可在原生窗口核对。
- **验证范围。** Windows build `AI-262.10968.63.2623.17021952` 通过 15 组自动化测试，并在隔离 IDE 实测 Built-in Agent 文本任务串行和切换会话停发。macOS、Built-in Agent 的文件和工具调用尚未实机验证。[实测事件日志](docs/evidence/rc9-built-in.md) · [复现步骤](docs/testing.md)

## 0.5.0-rc8

首个入库版本，仅支持原生 Codex ACP 会话。支持文字与文件一并入队、执行中追加、调整等待顺序，以及切换项目窗口后手动恢复发送。
