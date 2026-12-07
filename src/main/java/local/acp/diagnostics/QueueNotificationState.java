package local.acp.diagnostics;

/** Edge detection is independent of IDE balloons and consumes events even when notifications are muted. */
final class QueueNotificationState {
    record Notice(boolean error, String title, String message) {
        void deliver(boolean notificationsEnabled, boolean soundEnabled, Runnable show, Runnable playSound) {
            if (!notificationsEnabled) return;
            show.run();
            if (!error && soundEnabled) playSound.run();
        }
    }
    private int notifiedCompleted;
    private boolean haltNotified;

    QueueNotificationState(SerialQueueState queue) { notifiedCompleted = queue.completedCount(); }

    Notice poll(SerialQueueState queue) {
        if (queue.halted() && !haltNotified) {
            haltNotified = true;
            return new Notice(true, "Codex 队列已停止", queue.haltReason() + "。后续任务未发送，请查看队列。");
        }
        int completed = queue.completedCount();
        if (queue.running() && queue.current() == null && queue.pendingCount() == 0 && completed > notifiedCompleted) {
            int newlyCompleted = completed - notifiedCompleted;
            notifiedCompleted = completed;
            return new Notice(false, "Codex 队列已完成", "本次完成 " + newlyCompleted
                    + " 个任务的原生执行流程，请在原生会话核对结果。"
                    + (queue.paused() ? "队列当前已暂停，新任务会先暂存。" : "队列仍已启用，新加入的任务会自动发送。"));
        }
        return null;
    }
}
