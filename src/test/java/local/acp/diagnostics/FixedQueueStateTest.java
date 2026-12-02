package local.acp.diagnostics;

import java.util.concurrent.atomic.AtomicBoolean;

public final class FixedQueueStateTest {
    private static int checks;
    private static final long T = 100;
    private static final long QUIET = FixedQueueState.QUIET_NANOS;
    private static SingleSubmissionState.Guard guard(String id, String status, boolean trust) {
        return new SingleSubmissionState.Guard(true, true, true, true, "A", id,
                "codex-acp", "codex-acp", status, trust);
    }
    private static final SingleSubmissionState.Guard READY = guard("A", "READY", true);
    private static final SingleSubmissionState.Guard RUNNING = guard("A", "RUNNING", true);
    private static FixedQueueState create() {
        var queue = new FixedQueueState(new AtomicBoolean());
        check(queue.begin(READY) == null, "queue reserved");
        return queue;
    }
    private static FixedQueueState.Dispatch first(FixedQueueState queue) {
        var request = queue.takeNext(READY, T);
        check(request != null && request.name().equals("C") && request.target().equals("A"), "first task is C on A");
        check(queue.invoked(request), "dispatch may be invoked once");
        return request;
    }
    private static void successful(FixedQueueState queue, FixedQueueState.Dispatch request) {
        queue.apiSuccess(request, "A");
        queue.started(request, "A");
        queue.finished(request, "A", false);
    }

    public static void main(String[] args) {
        var latch = new AtomicBoolean();
        var queue = new FixedQueueState(latch);
        check(queue.takeNext(READY, T) == null, "no automatic startup");
        check(queue.begin(RUNNING) != null && !latch.get(), "busy target cannot consume the queue latch");
        check(queue.begin(READY) == null, "explicit idle start accepted");
        check(queue.begin(READY) != null, "double click cannot reserve twice");
        check(new FixedQueueState(latch).begin(READY) != null, "second panel cannot reset process latch");
        var c = first(queue);
        check(c.prompt().contains(c.marker()) && c.marker().equals("ACP_QUEUE_TEST_C_DONE"), "C has fixed unique marker");
        check(!queue.invoked(c), "same task cannot invoke twice");
        queue.apiSuccess(c, "A");
        check(queue.takeNext(READY, T + 10 * QUIET) == null, "API Success alone cannot advance");
        queue.started(c, "A");
        check(queue.takeNext(READY, T + 11 * QUIET) == null, "start and READY without finish cannot advance");
        queue.finished(c, "A", false);
        check(queue.takeNext(RUNNING, T + 12 * QUIET) == null, "finish while RUNNING cannot advance");
        check(queue.takeNext(READY, T + 13 * QUIET) == null, "first post-finish READY starts quiet interval");
        check(queue.takeNext(READY, T + 14 * QUIET - 1) == null, "full READY interval required");
        var d = queue.takeNext(READY, T + 14 * QUIET);
        check(d != null && d.name().equals("D") && d.token() != c.token(), "D automatically claimed after C gates");
        check(d.marker().equals("ACP_QUEUE_TEST_D_DONE"), "D has distinct marker");
        check(!queue.accepts(c) && queue.accepts(d), "old dispatch callback cannot correlate to D");
        check(queue.invoked(d), "D is invokable");
        queue.started(c, "A"); queue.finished(c, "A", true); queue.apiOther(c, "late failure");
        check(!queue.halted(), "old callbacks cannot stop or finish D");
        check(queue.takeNext(READY, T + 15 * QUIET) == null && !queue.complete(), "old callbacks cannot complete D");
        successful(queue, d);
        check(queue.takeNext(READY, T + 16 * QUIET) == null && !queue.complete(), "D also needs stable READY");
        check(queue.takeNext(READY, T + 17 * QUIET) == null && queue.complete(), "two-task queue ends without a third dispatch");
        check(queue.takeNext(READY, T + 18 * QUIET) == null, "completed queue never dispatches again");

        var delayedApi = create(); var request = first(delayedApi);
        delayedApi.started(request, "A"); delayedApi.finished(request, "A", false);
        check(delayedApi.takeNext(READY, T) == null && delayedApi.takeNext(READY, T + QUIET) == null,
                "lifecycle before API return cannot dispatch next");
        delayedApi.apiSuccess(request, "A");
        check(delayedApi.takeNext(READY, T + 2 * QUIET) == null, "quiet interval starts only once all gates hold");
        check(delayedApi.takeNext(READY, T + 3 * QUIET) != null, "late matching API return permits eventual next task");

        var interruptedReady = create(); request = first(interruptedReady); successful(interruptedReady, request);
        interruptedReady.takeNext(READY, T);
        interruptedReady.takeNext(RUNNING, T + QUIET / 2);
        check(interruptedReady.takeNext(READY, T + QUIET) == null, "non-READY resets quiet interval");
        check(interruptedReady.takeNext(READY, T + 2 * QUIET) != null, "new full quiet interval permits dispatch");

        var cancelled = create(); request = first(cancelled);
        cancelled.apiSuccess(request, "A"); cancelled.started(request, "A"); cancelled.finished(request, "A", true);
        check(cancelled.halted() && cancelled.takeNext(READY, T + 20 * QUIET) == null, "error/cancellation blocks D permanently");
        check(cancelled.summary().contains("任务 D: 已阻止发送"), "pending task visibly blocked after failure");

        var noStart = create(); request = first(noStart); noStart.finished(request, "A", false);
        check(noStart.halted(), "finish before start is ambiguous and stops queue");
        var duplicate = create(); request = first(duplicate); duplicate.started(request, "A"); duplicate.started(request, "A");
        check(duplicate.halted(), "duplicate start stops queue");
        var duplicateFinish = create(); request = first(duplicateFinish); successful(duplicateFinish, request);
        duplicateFinish.finished(request, "A", false);
        check(duplicateFinish.halted(), "duplicate finish stops queue");
        var wrongApi = create(); request = first(wrongApi); wrongApi.apiSuccess(request, "B");
        check(wrongApi.halted(), "wrong API target stops queue");
        var rejected = create(); request = first(rejected); rejected.apiOther(request, "RequestNotSubmitted");
        check(rejected.halted(), "rejected or uncertain dispatch stops queue without retry");

        var stopped = create(); request = first(stopped); stopped.halt("user stopped"); successful(stopped, request);
        check(stopped.takeNext(READY, T + 20 * QUIET) == null && stopped.begin(READY) != null, "stop is irreversible within process");
        var switched = create(); request = first(switched); successful(switched, request);
        switched.takeNext(READY, T); switched.observe(guard("B", "READY", true), T + 1);
        check(switched.halted() && switched.takeNext(READY, T + 20 * QUIET) == null, "switch away and back never resumes queue");
        var untrusted = create(); request = first(untrusted);
        untrusted.observe(guard("A", "RUNNING", false), T);
        check(untrusted.halted(), "lost trust during running also stops following tasks");

        var foreign = create(); request = first(foreign);
        foreign.started(request, "B"); foreign.finished(request, "B", false); foreign.apiSuccess(request, "A");
        check(!foreign.halted() && foreign.takeNext(READY, T + 20 * QUIET) == null, "foreign task events neither fail nor advance queue");
        var staleGuard = create(); request = first(staleGuard); successful(staleGuard, request);
        staleGuard.takeNext(READY, T);
        check(staleGuard.takeNext(guard("A", "READY", false), T + QUIET) == null && staleGuard.halted(),
                "guard rechecked before automatic next dispatch");
        System.out.println("PASS: " + checks + " fixed-queue serial scheduling and fail-closed checks");
    }
    private static void check(boolean condition, String description) {
        checks++;
        if (!condition) throw new AssertionError(description);
    }
}
