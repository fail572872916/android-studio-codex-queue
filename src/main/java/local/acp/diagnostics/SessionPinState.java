package local.acp.diagnostics;

import java.util.Objects;

/** A panel-local, explicit pin. Locking never starts or reserves a queue. */
final class SessionPinState {
    private String target;
    private NativeAgent agent;
    private String invalidReason;

    String target() { return target; }
    NativeAgent agent() { return agent; }
    String invalidReason() { return invalidReason; }
    boolean locked() { return target != null && invalidReason == null; }

    String effectiveId() {
        return locked() ? target : null;
    }

    static String lockRefusal(SingleSubmissionState.Guard guard, boolean queueUsed) {
        if (queueUsed) return "队列已占用本进程，不能更换锁定会话";
        if (guard.currentId() == null || guard.currentId().isBlank()) return "尚未读取唯一原生会话";
        // Locking a busy conversation is useful when the user wants to enqueue behind a native task.
        // The stricter READY check still runs immediately before every actual submission.
        return SerialQueueState.armRefusal(withExpected(guard, guard.currentId()));
    }

    String lock(SingleSubmissionState.Guard guard, String confirmedId, NativeAgent confirmedAgent, boolean queueUsed) {
        String refusal = lockRefusal(guard, queueUsed);
        if (refusal != null) return refusal;
        if (!Objects.equals(confirmedId, guard.currentId())) return "确认期间会话已改变，请重新核对";
        if (confirmedAgent == null || confirmedAgent != NativeAgent.from(guard)) return "确认期间 Agent 已改变，请重新核对";
        if (locked()) return "已有运行时锁定，请保持当前会话";
        target = confirmedId;
        agent = confirmedAgent;
        invalidReason = null;
        return null;
    }

    boolean observe(SingleSubmissionState.Guard guard) {
        if (!locked()) return false;
        if (agent != NativeAgent.from(guard)) return invalidate("锁定的 Agent 已改变或无法核对");
        String refusal = SerialQueueState.environmentRefusal(withExpected(guard, target));
        return refusal != null && invalidate(refusal);
    }

    boolean invalidate(String reason) {
        if (!locked()) return false;
        invalidReason = reason;
        return true;
    }

    private static SingleSubmissionState.Guard withExpected(SingleSubmissionState.Guard guard, String id) {
        return new SingleSubmissionState.Guard(guard.projectEnabled(), guard.observing(), guard.correctBuild(),
                guard.listenerAttached(), id, guard.currentId(), guard.hostAgent(), guard.metadataAgent(),
                guard.status(), guard.trusted());
    }
}
