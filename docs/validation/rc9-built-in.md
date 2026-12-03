# Built-in Agent：rc9 实机事件日志

历史记录，来自 `candidate/builtin-rc9` 分支的提交 [`0c64f36`](https://github.com/fail572872916/android-studio-codex-queue/commit/0c64f36)。以下为该分支已有的 Windows 验收证据，不能当作 0.6.0-rc2 的实测结果。

2026-12-03 · Windows 64 位 · Android Studio `AI-262.10968.63.2623.17021952` · 隔离测试项目。

以下摘自队列面板的「复制诊断」。保留了原始时间、事件顺序和状态字段；三个不同的 IDE 会话分别替换为 `session-A`、`session-C`、`session-new`。同一别名始终指向同一会话。时间为本机时间。

## A 运行时加入 B

任务 #1 为 A，任务 #2 为 B。B 入队时 A 已开始、尚未结束。A 结束并持续就绪后，B 才被派发；原生窗口依次显示 `ORANGE_A`、`BLUE_B` 两条助手回复。

```text
03:40:17.762  QUEUE_DISPATCH | task=#1 | conversation=session-A
03:40:17.778  SUBMIT_API Success | returned_conversation=session-A | task=#1 | 此返回不代表任务已开始或完成
03:40:17.779  STATUS RUNNING | conversation=session-A
03:40:17.810  UserQueryStarted | trajectory=session-A | conversation=session-A | task=#1
03:41:18.940  QUEUE_ADD | count=2 | pending=1 | files=0
03:41:46.004  UserQueryFinished | trajectory=session-A | no_error（不代表业务验收成功） | READY 需单独核对 | conversation=session-A | task=#1
03:41:47.803  STATUS READY | conversation=session-A
03:41:49.805  QUEUE_DISPATCH | task=#2 | conversation=session-A
03:41:49.817  SUBMIT_API Success | returned_conversation=session-A | task=#2 | 此返回不代表任务已开始或完成
03:41:49.818  STATUS RUNNING | conversation=session-A
03:41:49.818  UserQueryStarted | trajectory=session-A | conversation=session-A | task=#2
03:41:52.662  UserQueryFinished | trajectory=session-A | no_error（不代表业务验收成功） | READY 需单独核对 | conversation=session-A | task=#2
03:41:53.807  STATUS READY | conversation=session-A
```

## C2 运行时切换会话，D2 尚在等待

本轮任务 #1 为 C2，任务 #2 为 D2。下列派发与开始事件属于原会话。切换后新会话就绪，但原队列已停止。切回原会话看到 C2 的助手回复 `GREEN_C2`，D2 仍在等待列表。

```text
03:52:33.791  PROJECT_ENABLED | SESSION_PIN_LOCKED | QUEUE_ARMED | agent=android-studio-agent-v2 | conversation=session-C | pending=2
03:52:37.048  QUEUE_DISPATCH | task=#1 | conversation=session-C
03:52:37.058  SUBMIT_API Success | returned_conversation=session-C | task=#1 | 此返回不代表任务已开始或完成
03:52:37.059  STATUS RUNNING | conversation=session-C
03:52:37.059  UserQueryStarted | trajectory=session-C | conversation=session-C | task=#1
03:53:01.058  SESSION_PIN_INVALIDATED | 候选会话已切换或消失
03:53:01.060  候选绑定变更: session-new
03:53:01.060  STATUS READY | conversation=session-new
03:53:01.060  QUEUE_HALTED | 候选会话已切换或消失 | 后续任务不会发送；不会重试
```

切换后的队列快照：

```text
等待项: 1 | 任务正文不包含在复制诊断中
任务 #2: 已阻止发送 | API=未调用 | 开始=false | 结束=false | 持续 READY=false
```

首次尝试切换时，后续项在切换前已派发，那一轮未计入此用例。`SUBMIT_API Success` 仅表示提交入口返回；判定串行用的是开始、结束、就绪和原生回复，判定停发用的是等待项及其 `API=未调用` 状态。
