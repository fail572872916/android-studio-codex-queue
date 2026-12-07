# 0.6.0-rc2：新项目 Built-in 附件与上下文验收

[文档目录](../README.md) · [测试步骤](../testing.md) · [版本说明](../releases/0.6.0-rc2.md) · [此前 Mac 文本队列验收](2026-12-03-rc2-macos-built-in.md)

日期：2026-12-05，时间为 Asia/Shanghai。记录来自本机隔离 Android Studio 的原生窗口与队列诊断面板；会话 ID 统一替换为 `attachment-session`，本机绝对路径省略。

## 结论

**新项目中的 Built-in 两份文本附件读取、同会话上下文衔接与运行中追加均通过。** 其中一份附件使用中文文件名。复测更换文件首行的随机标记后，A 返回了新内容，B 未出现工具调用，直接根据 A 的回复输出正确的新标记组合。

复测 B 在 A 运行时加入，保持 `API=未调用`；A 结束并回到 READY 后 **2.002 秒**才自动派发 B。每项各提交一次，最终等待项为 0。

首轮附件与上下文结果正确，但 B 入队时 A 已结束，不能据此认定首轮通过运行中追加；该轮结果与实际时序一并保留。

## 环境与项目

| 项目 | 实际值 |
| --- | --- |
| 系统 | macOS arm64 |
| IDE 完整 build | `AI-262.10968.63.2623.17021952` |
| 插件 | `0.6.0-rc2`，与 `v0.6.0-rc2` 相同源码 |
| 被测 JAR SHA-256 | `79d441bcd817e595a6149631ce9ab78955b1f717e36916e4a79f6464310a2457` |
| Agent | Built-in；宿主、元数据及锁定 Agent 均为 `android-studio-agent-v2` |
| 模型 | `auto/gpt-6-sol`；原生窗口显示相同生成模型 |
| 连接 | Built-in OpenAI-compatible 入口，经现有 Magpie 本机网关 |
| 项目 | 全新 `build/run-20261205-builtin-attachments/sample-project` |
| 隔离 | 全新配置、缓存、插件、日志目录；`acp.diagnostics.isolated=true` |

项目仅包含 README 与 `fixtures/alpha.txt`、`fixtures/对照文件.txt`，用于测试文件引用；本轮没有 Android 应用模块或 Gradle 构建任务。随机标记只写入样本文件，未写入任务提示词。预期值与文件哈希保存在项目外的本地证据目录。

隔离模式要求项目为 `run-*/sample-project`，配置、缓存、插件与日志也须在同一 `run-*` 根目录。最初使用其他项目名时启用被拒绝，没有发出队列请求；随后创建上述全新目录，按 IDE 的 **Trust Project** 正常授权后启用。未修改插件的隔离限制或启用检查。

## 提示与操作

原生聊天先发送以下提示，并实际得到 `ATTACHMENT_TEST_READY`：

```text
只回复 ATTACHMENT_TEST_READY，不要调用工具或读取文件。
```

在队列草稿中通过 **添加文件…** 同时选中两份附件，顺序为 `alpha.txt`、`对照文件.txt`。确认对话框显示本项目、Built-in Agent 及当前会话后启用。

首轮 A（#1）：

```text
只读取本条附带的两份文本文件，按附件顺序返回“文件名=首行完整内容”；读取后用终端执行 /bin/sleep 25，再输出这两行结果，不要修改任何文件。
```

复测 A（#3）：

```text
复测：用工具重新读取本条附带的两份文本文件，按附件顺序返回“文件名=首行完整内容”；读取后用终端执行 /bin/sleep 75，再输出这两行结果，不要修改任何文件。
```

两轮 B（分别为 #2、#4）均无附件，提示相同：

```text
不要调用工具、不要再读文件；仅根据上一条助手回复，把两份附件的首行内容按原顺序用 | 连接，前面加 CONTEXT_OK:，只输出这一行。
```

原生窗口在每轮 A 中均显示读取两份文件第 1 行及执行等待命令。每轮 B 的请求与回复之间均未出现工具调用。

## 两轮结果

| 检查项 | 首轮 #1 / #2 | 复测 #3 / #4 |
| --- | --- | --- |
| A 的原生附件 | 两份文件引用，顺序与中文文件名正确 | 两份文件引用，顺序与中文文件名正确 |
| A 返回两个实际首行 | 通过 | 更换随机标记后仍通过 |
| B 仅根据 A 的结果回答 | 通过 | 使用本轮新标记，通过 |
| B 在 A 运行时加入 | 未覆盖：B 入队时 A 已结束 | 通过，运行中诊断保留 |
| A、B 各派发及提交一次 | 通过 | 通过 |
| 最终状态 | READY，等待 0 项 | READY，等待 0 项 |

首轮 A 的两行结果：

```text
alpha.txt=ALPHA_8D4B42406F
对照文件.txt=BETA_AF6A68ECD6
```

首轮 B 的实际回复：

```text
CONTEXT_OK:ALPHA_8D4B42406F|BETA_AF6A68ECD6
```

首轮 A 于 `13:09:47.045` 结束，`13:09:48.696` 回到 READY；B 到 `13:09:49.813` 才入队，`13:09:50.701` 派发。因此延长等待时间并更换样本内容进行复测。

复测 A 的两行结果：

```text
alpha.txt=ALPHA_F0DCA6D6EB
对照文件.txt=BETA_704B5DCF81
```

复测 B 的实际回复：

```text
CONTEXT_OK:ALPHA_F0DCA6D6EB|BETA_704B5DCF81
```

首轮结束后、复测开始前，由测试端更换两份文件的首行。复测前后 SHA-256 一致，未观察到 Agent 修改样本。

## 复测运行中状态与事件

B 入队后，诊断同时显示：

```text
Conversation status: RUNNING
队列状态: 执行中
等待项: 1
任务 #3: 执行中 | API=Success（不代表任务完成） | 开始=true | 结束=false | 持续 READY=false
任务 #4: 等待中 | API=未调用 | 开始=false | 结束=false | 持续 READY=false
```

诊断事件摘录，保留毫秒精度：

```text
13:12:39.873  QUEUE_ADD | count=3 | pending=1 | files=2
13:12:39.875  QUEUE_DISPATCH | task=#3 | conversation=attachment-session
13:12:39.891  SUBMIT_API Success | returned_conversation=attachment-session | task=#3 | 此返回不代表任务已开始或完成
13:12:39.892  STATUS RUNNING | conversation=attachment-session
13:12:39.900  UserQueryStarted | trajectory=attachment-session | conversation=attachment-session | task=#3
13:12:56.967  QUEUE_ADD | count=4 | pending=1 | files=0
13:14:11.956  UserQueryFinished | trajectory=attachment-session | no_error（不代表业务验收成功） | READY 需单独核对 | conversation=attachment-session | task=#3
13:14:13.142  STATUS READY | conversation=attachment-session
13:14:15.144  QUEUE_DISPATCH | task=#4 | conversation=attachment-session
13:14:15.168  SUBMIT_API Success | returned_conversation=attachment-session | task=#4 | 此返回不代表任务已开始或完成
13:14:15.168  STATUS RUNNING | conversation=attachment-session
13:14:15.170  UserQueryStarted | trajectory=attachment-session | conversation=attachment-session | task=#4
13:14:19.910  UserQueryFinished | trajectory=attachment-session | no_error（不代表业务验收成功） | READY 需单独核对 | conversation=attachment-session | task=#4
13:14:21.153  STATUS READY | conversation=attachment-session
```

B 入队早于 A 的结束事件。A 回到 READY（`13:14:13.142`）至 B 派发（`13:14:15.144`）相隔 **2.002 秒**，满足持续 READY 至少两秒的条件。A、B 每项各有一次 `QUEUE_DISPATCH`、`SUBMIT_API Success`、主任务开始及结束。

最终四项均为 `API=Success`、`开始=true`、`结束=true`、`持续 READY=true`；队列已排空，等待项为 0。每轮都出现两项完成通知，并在原生窗口核对了实际回复。

## 收尾与范围

正常退出隔离 IDE 后，工作区的 #1—#4 均保存为 `completed`。样本文件哈希保持复测前的值；测试项目、两轮预期值及队列 XML 快照保留在本机 `build/run-20261205-builtin-attachments/` 下。被测插件 JAR 与正式 IDE 已安装插件逐项比较，类与资源内容完全一致。正式 IDE 仍运行，本次未操作它。

本轮覆盖 macOS Built-in 的两份小文本附件、中文文件名、文件内容更新后的重新读取、同会话上下文、运行中追加及单次提交。图像或二进制附件、Windows 附件、构建任务，以及 Built-in 恢复和编辑的完整实机流程仍需分别验收。
