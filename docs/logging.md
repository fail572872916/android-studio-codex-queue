# 诊断与日志

[文档目录](README.md) · [测试步骤](testing.md)

## 取得队列诊断

在出现问题的项目中打开 **Codex 队列 → 更多… → 查看诊断**，查看版本、完整 IDE build、隔离目录、当前会话、队列状态和观察事件。可在对话框点击 **复制诊断**，也可直接使用 **更多… → 复制诊断**。

队列观察事件保存在当前面板的内存中，最多保留最近 200 条，超过后移除最早的记录。时间格式为本机时间 `HH:mm:ss.SSS`。关闭项目或 IDE 后，这份事件日志不会恢复；排查时应在关闭项目之前复制。

任务和草稿的工作区持久化与事件日志分开：`.idea/workspace.xml` 保存队列状态、草稿和通知偏好，不保存这份观察事件流。

## 事件含义

| 事件 | 表示什么 |
| --- | --- |
| `QUEUE_ADD` / `QUEUE_BATCH_ADD` | 单项或批量暂存成功；包含任务数及附件数量。 |
| `QUEUE_EDIT` | 等待项已更新、移动或移除。 |
| `PROJECT_ENABLED` / `SESSION_PIN_LOCKED` / `QUEUE_ARMED` | 用户已确认项目、Agent 和目标会话，本轮发送已启用。rc2 起记录 `agent=codex-acp` 或 `agent=android-studio-agent-v2`；诊断中也显示锁定 Agent。 |
| `QUEUE_DISPATCH` | 开始处理某项的原生提交；还需看提交返回及生命周期。 |
| `SUBMIT_API Success` | 原生提交入口返回成功，不能单独判断任务已执行完成。 |
| `UserQueryStarted` / `UserQueryFinished` / `STATUS READY` | 原生主任务开始、结束及会话状态；队列结合这些事件确认执行流程结束。 |
| `WINDOW_HOLD` | 未检测到活动窗口，或活动窗口不属于绑定项目。暂缓后续发送，继续观察当前任务。 |
| `WINDOW_RETURN_VERIFIED` | 回到原窗口，锁定的会话和 Agent 通过核对，原生任务已不再阻塞发送。重新计时，至少持续就绪两秒后才可能派发下一项。 |
| `QUEUE_PAUSED` / `QUEUE_RESUMED` / `QUEUE_RESUME_REFUSED` | 后续发送已暂停、用户恢复成功或恢复条件不满足。 |
| `QUEUE_FILE_HOLD` | 附件在原生提交前不可读，当前项尚未调用提交接口，需修复后手动恢复。 |
| `QUEUE_RESTORED` | 工作区状态恢复，包含等待项和结果待核对项的数量。 |
| `QUEUE_RESTORE_FAILED` / `QUEUE_SAVE_FAILED` | 本地恢复或保存失败；诊断只记异常类型。 |
| `NOTIFICATION_FAILED` | 调用 IDE 通知失败；诊断只记异常类型。 |
| `SESSION_PIN_INVALIDATED` / `QUEUE_HALTED` | 绑定或观察条件失效，本轮停止关联或后续发送。 |
| `PROJECT_ENDED` | 本轮已结束，已保存的任务及草稿已清空。 |

### 判断是否重复发送

先按任务编号查看 `QUEUE_DISPATCH`、`SUBMIT_API` 和开始/结束事件，再核对原生 Agent 会话。API 返回成功、会话就绪、收到正确业务回复是不同的证据。恢复后的“结果待核对”项不会重新进入等待队列。

开发验收若需要确认原生 `session/prompt` 的次数，可在独立测试实例中检查 ACP 日志；加载会话时重放的历史消息不等于新的提交。原生日志可能含任务正文及工具输出，不适合直接公开上传。

### 判断完成通知

完成通知表示观察到原生执行流程结束。实测部分服务商错误只作为 Agent 文本显示，IDE 仍可能上报 `UserQueryFinished no_error`。遇到这类结果，需要在原生会话核对回复，插件不会自动重试。

## IDE 与构建日志

- **IDE 日志：** 使用 **Help → Show Log in Finder / Explorer / Files** 打开当前实例的日志目录，查看 `idea.log`。队列诊断也列出当前日志目录，隔离测试时应核对该目录属于测试实例。队列的 200 条内存事件不会自动写入 `idea.log`。
- **本机构建：** 构建入口在终端输出测试结果和 `PLUGIN_ZIP`；同一输出目录的 `build-result.json` 记录版本、IDE build、通过项、跳过项及 ZIP 的 SHA-256。需要保存终端输出时可将其重定向到本地日志。
- **CI 日志：** 成功运行的 `codex-queue-平台-架构` 产物包含安装 ZIP、校验文件和构建报告，保留 14 天。`build-log-平台-架构` 包含 `build-ci.log` 和已生成的布局预览，保留 7 天。

## 提交问题时附上

记录操作系统与架构、插件版本、IDE 完整 build、复现步骤、预期和实际结果，以及相关任务的事件片段。涉及显示问题时加上主题与窗口大小；涉及构建时附上 CI 运行链接或构建报告。

队列事件不会主动记录任务正文和附件完整列表，但整份诊断包含本地目录、会话 ID 和状态描述，部分原生拒绝原因也可能带额外信息。公开分享前请检查并遮盖相关内容。无需附上 `.idea/workspace.xml`、Agent 登录配置或整份原生对话日志。
