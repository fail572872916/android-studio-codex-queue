package local.acp.diagnostics;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Regression coverage for the batch-staging behavior recovered from installed 0.4.1. */
public final class BatchQueueStateTest {
    private static int checks;
    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }
    public static void main(String[] args) {
        var owner = new AtomicBoolean();
        var queue = new SerialQueueState(owner);
        var input = " first \r\n\r\nsecond\n\t \n third ";
        check(queue.previewBatch(input).prompts().equals(List.of("first", "second", "third")),
                "preview ignores blank lines and retains task order");
        check(queue.size() == 0 && !owner.get(), "preview has no queue or process side effects");
        check(queue.stageBatch(input) == null && queue.pendingCount() == 3 && !queue.reserved(),
                "batch staging leaves the queue unstarted");
        check(queue.add("a\nb") == null && queue.prompt(4).equals("a\nb"),
                "single task submission preserves multiline text");
        int before = queue.size();
        check(queue.stageBatch("good\n" + "x".repeat(SerialQueueState.MAX_PROMPT + 1)) != null
                && queue.size() == before, "oversize batch rejection is atomic");
        check(queue.stageBatch("\n \t\n") != null && queue.size() == before, "blank batch has no side effects");
        var ready = new SingleSubmissionState.Guard(true, true, true, true, "A", "A",
                "codex-acp", "codex-acp", "READY", true);
        check(queue.begin(ready) == null, "explicit start required");
        check(!queue.canStageBatch() && queue.stageBatch("later") != null,
                "batch staging is blocked while automatic dispatch is armed");
        queue.pause();
        check(queue.canStageBatch() && queue.stageBatch("four\nfive") == null,
                "paused queue accepts batch staging");
        check(queue.takeNext(ready, 0) == null
                && queue.takeNext(ready, 10 * SerialQueueState.QUIET_NANOS) == null,
                "batch staging never resumes a paused queue");
        var capped = new SerialQueueState(new AtomicBoolean());
        for (int i = 0; i < SerialQueueState.MAX_TASKS - 1; i++) capped.add("existing");
        check(capped.stageBatch("one\ntwo") != null && capped.size() == SerialQueueState.MAX_TASKS - 1,
                "capacity overflow rejects the entire batch");
        check(capped.stageBatch("last") == null && !capped.canStageBatch(), "exact remaining capacity is accepted");
        System.out.println("BatchQueueStateTest: " + checks + " checks passed");
    }
}
