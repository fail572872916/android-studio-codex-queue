package local.acp.diagnostics;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SerialQueueStateTest {
    private static int checks;
    private static final long Q = SerialQueueState.QUIET_NANOS;
    private static final long T = 100;
    private static SingleSubmissionState.Guard guard(String id, String status, boolean trust) {
        return new SingleSubmissionState.Guard(true, true, true, true, "A", id,
                "codex-acp", "codex-acp", status, trust);
    }
    private static final SingleSubmissionState.Guard READY = guard("A", "READY", true);
    private static final SingleSubmissionState.Guard BUSY = guard("A", "RUNNING", true);
    private static SerialQueueState create() {
        var queue = new SerialQueueState(new AtomicBoolean());
        check(queue.add("Task E private content") == null, "add E");
        check(queue.add("Task F") == null, "add F");
        check(queue.begin(READY) == null, "explicit start");
        return queue;
    }
    private static SerialQueueState.Dispatch first(SerialQueueState queue) {
        check(queue.takeNext(READY, T) == null, "initial READY starts quiet interval");
        var request = queue.takeNext(READY, T + Q);
        check(request != null && request.id() == 1 && request.target().equals("A"), "first request on pinned target");
        check(queue.invoked(request), "first invocation accepted");
        return request;
    }
    private static void successful(SerialQueueState queue, SerialQueueState.Dispatch request) {
        queue.apiSuccess(request, "A");
        queue.started(request, "A");
        queue.finished(request, "A", false);
    }
    private static SerialQueueState.Dispatch advance(SerialQueueState queue, long now) {
        check(queue.takeNext(READY, now) == null, "first post-finish READY starts interval");
        check(queue.takeNext(READY, now + Q - 1) == null, "entire interval required");
        return queue.takeNext(READY, now + Q);
    }

    public static void main(String[] args) {
        statistics();
        var latch = new AtomicBoolean();
        var queue = new SerialQueueState(latch);
        check(queue.add(" ") != null && queue.add(null) != null, "blank tasks refused");
        check(queue.add("x".repeat(SerialQueueState.MAX_PROMPT + 1)) != null, "oversize refused");
        check(queue.begin(READY) != null && !latch.get(), "empty start does not reserve owner");
        check(queue.add("Task E") == null && queue.add("Task F") == null, "can enqueue before native observation");
        check(queue.takeNext(READY, T + 100 * Q) == null, "no automatic startup");
        check(queue.begin(guard("B", "READY", true)) != null && !latch.get(), "wrong conversation cannot reserve");
        check(queue.begin(READY) == null, "reserve");
        check(queue.begin(READY) != null, "double start rejected");
        var other = new SerialQueueState(latch); other.add("other");
        check(other.begin(READY) != null, "second panel cannot dispatch");
        var e = first(queue);
        check(!queue.invoked(e), "no duplicate invocation");
        check(!queue.delete(e.id()) && !queue.move(e.id(), 1), "active task cannot be edited");
        check(queue.add("Task G") == null, "append during execution");
        check(queue.pendingCount() == 2, "F and G pending");
        check(queue.takeNext(READY, T + 2 * Q) == null, "no overlapping dispatch");
        queue.apiSuccess(e, "A");
        check(queue.takeNext(READY, T + 3 * Q) == null, "API success is not completion");
        queue.started(e, "A");
        check(queue.takeNext(READY, T + 4 * Q) == null, "start is not completion");
        queue.finished(e, "A", false);
        check(queue.takeNext(BUSY, T + 5 * Q) == null, "finish must be followed by READY");
        var f = advance(queue, T + 6 * Q);
        check(f != null && f.id() == 2 && f != e, "automatic next F");
        check(queue.invoked(f), "invoke F");
        queue.started(e, "A"); queue.finished(e, "A", true); queue.apiOther(e, "late failure");
        check(!queue.halted() && queue.current() == f, "stale callbacks cannot affect F");
        successful(queue, f);
        var g = advance(queue, T + 8 * Q);
        check(g != null && g.id() == 3 && queue.invoked(g), "appended G dispatched after F");
        successful(queue, g);
        check(advance(queue, T + 10 * Q) == null && queue.current() == null, "queue drains");
        check(queue.running() && queue.summary().contains("已排空"), "drained queue stays armed");
        check(!queue.delete(g.id()) && !queue.move(g.id(), -1), "completed tasks immutable");
        check(queue.add("Task H") == null, "append after drain");
        var h = queue.takeNext(READY, T + 12 * Q);
        check(h != null && h.id() == 4, "later append automatically dispatched without another start");

        var edit = new SerialQueueState(new AtomicBoolean());
        edit.add("one"); edit.add("two"); edit.add("three");
        check(edit.move(3, -1) && edit.move(3, -1), "pending move to front");
        check(!edit.move(3, -1) && !edit.move(2, 1) && !edit.move(1, 2), "bounds and invalid direction rejected");
        check(edit.delete(1) && !edit.delete(1), "delete pending only once");
        check(edit.rows().size() == 2 && edit.rows().getFirst().id() == 3 && edit.rows().getLast().id() == 2,
                "display follows pending execution order");
        edit.begin(READY); edit.takeNext(READY, T);
        check(edit.takeNext(READY, T + Q).id() == 3, "edited front actually dispatches first");

        var paused = create(); e = first(paused);
        paused.pause();
        check(paused.paused() && paused.current() == e, "pause keeps invoked native task");
        check(paused.add("G") == null, "append while paused");
        successful(paused, e);
        check(advance(paused, T + 2 * Q) == null && paused.current() == null, "pause tracks completion without sending next");
        check(paused.takeNext(READY, T + 20 * Q) == null, "paused queue never sends");
        check(paused.resume(READY) == null, "resume same target");
        check(paused.takeNext(READY, T + 21 * Q) == null, "resume requires fresh READY interval");
        check(paused.takeNext(READY, T + 22 * Q).id() == 2, "resume preserves pending order");

        var prepared = create(); prepared.takeNext(READY, T);
        var old = prepared.takeNext(READY, T + Q);
        prepared.pause();
        check(prepared.current() == null && prepared.pendingCount() == 2 && !prepared.invoked(old),
                "pause retracts claimed but uninvoked task");
        check(prepared.resume(READY) == null, "resume retracted dispatch");
        prepared.takeNext(READY, T + 2 * Q);
        var fresh = prepared.takeNext(READY, T + 3 * Q);
        check(fresh.id() == old.id() && fresh != old && !prepared.accepts(old), "new identity for same task");
        check(prepared.invoked(fresh), "only fresh identity invokes");
        prepared.apiOther(old, "late exception");
        check(!prepared.halted(), "retracted callback ignored");

        var busy = new SerialQueueState(new AtomicBoolean()); busy.add("B");
        check(busy.begin(BUSY) == null, "can arm behind running native A");
        check(busy.takeNext(READY, T) == null && busy.takeNext(READY, T + 100 * Q) == null,
                "sampled READY cannot substitute for A finish event");
        busy.externalEvent("A", false, false);
        var b = advance(busy, T + 101 * Q);
        check(b != null && b.id() == 1, "B waits for A finish then continuous READY");

        var manual = create();
        manual.externalEvent("A", true, false);
        check(manual.takeNext(READY, T + 100 * Q) == null, "native start delays pending queue");
        manual.externalEvent("A", false, false);
        check(advance(manual, T + 101 * Q) != null, "native successful finish allows eventual dispatch");
        var foreign = create();
        foreign.externalEvent("B", true, true);
        check(!foreign.halted(), "foreign native events ignored");
        e = first(foreign); foreign.started(e, "B"); foreign.finished(e, "B", true);
        check(!foreign.halted() && foreign.takeNext(READY, T + 100 * Q) == null, "foreign lifecycle cannot advance");

        var quiet = create(); e = first(quiet); successful(quiet, e);
        quiet.takeNext(READY, T + 2 * Q); quiet.takeNext(BUSY, T + 2 * Q + Q / 2);
        check(quiet.takeNext(READY, T + 3 * Q) == null, "RUNNING resets quiet interval");
        check(quiet.takeNext(READY, T + 4 * Q) != null, "new full interval dispatches");
        var delayed = create(); e = first(delayed); delayed.started(e, "A"); delayed.finished(e, "A", false);
        check(delayed.takeNext(READY, T + 100 * Q) == null, "finish before API reply cannot advance");
        delayed.apiSuccess(e, "A");
        check(advance(delayed, T + 101 * Q) != null, "late API success plus interval permits next");

        var wrong = create(); e = first(wrong); wrong.apiSuccess(e, "B");
        check(wrong.halted(), "wrong returned ID halts");
        var rejected = create(); e = first(rejected); rejected.apiOther(e, "RequestNotSubmitted");
        check(rejected.halted() && rejected.takeNext(READY, T + 100 * Q) == null, "uncertain API never retried");
        var duplicate = create(); e = first(duplicate); duplicate.started(e, "A"); duplicate.started(e, "A");
        check(duplicate.halted(), "duplicate start halts");
        var finishFirst = create(); e = first(finishFirst); finishFirst.finished(e, "A", false);
        check(finishFirst.halted(), "finish before start halts");
        var twice = create(); e = first(twice); successful(twice, e); twice.finished(e, "A", false);
        check(twice.halted(), "duplicate finish halts");
        var cancelled = create(); e = first(cancelled); cancelled.started(e, "A"); cancelled.finished(e, "A", true);
        check(cancelled.halted(), "error/cancellation blocks following tasks");
        check(cancelled.add("new") != null && !cancelled.delete(2) && !cancelled.move(2, -1), "halted queue is immutable");
        check(cancelled.summary().contains("已阻止发送"), "blocked pending visibly identified");
        var nativeError = create(); nativeError.externalEvent("A", false, true);
        check(nativeError.halted(), "external native error halts");
        var nullToken = create(); e = first(nullToken); nullToken.externalEvent("A", false, false);
        check(nullToken.halted(), "late null-token event never completes later queued task");
        var repeatedManual = create(); repeatedManual.externalEvent("A", true, false); repeatedManual.externalEvent("A", true, false);
        check(repeatedManual.halted(), "ambiguous external starts halt");
        var repeatedExternalFinish = create();
        repeatedExternalFinish.externalEvent("A", false, false); repeatedExternalFinish.externalEvent("A", false, false);
        check(repeatedExternalFinish.halted(), "duplicate external finish halts");
        var switched = create(); switched.observe(guard("B", "READY", true), T);
        check(switched.halted() && switched.begin(READY) != null, "switch is irreversible");
        var trust = create(); trust.pause(); trust.observe(guard("A", "RUNNING", false), T);
        check(trust.halted(), "guard loss checked even while paused");
        var resuming = create(); resuming.pause();
        check(resuming.resume(guard("B", "READY", true)) != null && resuming.halted(), "resume cannot change target");
        var stopped = create(); stopped.halt("observation stopped");
        check(stopped.takeNext(READY, T + 100 * Q) == null, "stop prevents future sending");

        var privacy = create();
        check(!privacy.summary().contains("private content") && privacy.rows().getFirst().preview().contains("private content"),
                "diagnosis excludes prompts while UI retains preview");
        check(privacy.prompt(1).equals("Task E private content") && privacy.prompt(999).isEmpty(), "selection exposes full task only in UI");
        var limit = new SerialQueueState(new AtomicBoolean());
        for (int i = 0; i < SerialQueueState.MAX_TASKS; i++) check(limit.add("task " + i) == null, "bounded enqueue " + i);
        check(limit.add("overflow") != null, "count bounded");
        check(limit.delete(100) && limit.add("replacement") == null && limit.rows().getLast().id() == 101,
                "deleted slot reusable without reusing task ID");
        System.out.println("PASS: " + checks + " editable-queue scheduling, mutation, pause and correlation checks");
    }
    private static void statistics() {
        var q = create();
        q.takeNext(READY,T); var a=q.takeNext(READY,T+Q);
        check(q.stats().equals(new SerialQueueState.Stats(2,0,0,0,0)), "reservation is still unsent");
        q.invoked(a);q.apiSuccess(a,"A");q.started(a,"A",T);q.finished(a,"A",false,T+1_500_000_000L);
        check(q.stats().equals(new SerialQueueState.Stats(1,1,0,0,0)), "finished event still needs quiet READY");
        var b=advance(q,T+2*Q);
        check(q.stats().equals(new SerialQueueState.Stats(1,0,1,0,0)), "new reservation does not double count");
        q.invoked(b);q.started(b,"A",T);q.add("C");q.finished(b,"A",true,T+40_000_000L);
        var expected=new SerialQueueState.Stats(1,0,1,1,0);
        check(q.stats().equals(expected), "confirmed native failure is separate; blocked item remains unsent");
        var xml=com.intellij.util.xmlb.XmlSerializer.serialize(q.snapshot("",List.of(),true,true));
        var restored=SerialQueueState.restore(com.intellij.util.xmlb.XmlSerializer.deserialize(xml,QueueSnapshot.class));
        check(restored.stats().equals(expected) && restored.pendingCount()==1, "error stays terminal after XML restore");
        check(restored.historyText().contains("用时 1.500 秒") && restored.historyText().contains("用时 0.040 秒"),"measured native duration survives XML restore");
        var lost=create();var invoked=first(lost);lost.started(invoked,"A");lost.halt("会话切换");
        var unknown=new SerialQueueState.Stats(1,0,0,0,1);
        check(lost.stats().equals(unknown) && !lost.historyText().contains("用时"),"missing finish is uncertain with no manufactured duration");
        var recovered=SerialQueueState.restore(lost.snapshot("",List.of(),true,true));
        check(recovered.stats().equals(unknown),"unknown result is still uncertain after restart");
        recovered.delete(2);
        check(recovered.stats().total()==1 && recovered.stats().waiting()==0,"deleted waiting item is not counted");
    }

    private static void check(boolean condition, String description) {
        checks++;
        if (!condition) throw new AssertionError(description);
    }
}
