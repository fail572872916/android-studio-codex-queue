package local.acp.diagnostics;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SessionPinStateTest {
    private static int checks;
    private static SingleSubmissionState.Guard guard(String expected, String current, String status) {
        return new SingleSubmissionState.Guard(true, true, true, true, expected, current,
                "codex-acp", "codex-acp", status, true);
    }
    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    public static void main(String[] args) {
        var owner = new AtomicBoolean();
        var queue = new SerialQueueState(owner);
        queue.add("first task");
        queue.add("second task");
        var pin = new SessionPinState();
        check(pin.effectiveId() == null, "no target exists before explicit lock");
        check(SerialQueueState.armRefusal(guard("old", "new", "READY")) != null,
                "launcher mismatch remains blocked before an explicit pin");
        check(pin.lock(guard("old", "new", "READY"), "new", NativeAgent.CODEX, false) == null,
                "explicit confirmation can select the initialized existing conversation");
        check(pin.locked() && "new".equals(pin.effectiveId()), "runtime pin becomes effective");
        check(!owner.get() && !queue.reserved() && queue.pendingCount() == 2,
                "pinning neither reserves the process nor changes queued tasks");
        var ready = guard(pin.effectiveId(), "new", "READY");
        for (long tick : new long[]{0, SerialQueueState.QUIET_NANOS, 100 * SerialQueueState.QUIET_NANOS}) {
            check(queue.takeNext(ready, tick) == null && queue.current() == null,
                    "polling a locked but unstarted queue cannot dispatch");
        }
        check(!pin.observe(guard("old", "new", "RUNNING")) && pin.locked(),
                "normal READY to RUNNING transitions retain the explicit pin");
        check(pin.lock(guard("old", "another", "READY"), "another", NativeAgent.CODEX, false) != null,
                "a live explicit pin cannot be silently replaced");

        check(queue.begin(ready) == null && owner.get(), "starting requires its separate explicit action");
        check(queue.takeNext(ready, 0) == null, "explicit start still requires a fresh READY interval");
        var changed = guard(pin.effectiveId(), "another", "READY");
        check(pin.observe(changed), "a conversation change invalidates the explicit pin");
        check(pin.effectiveId() == null, "an invalid pin never falls back to launcher settings");
        check(queue.takeNext(guard(pin.effectiveId(), "another", "READY"),
                SerialQueueState.QUIET_NANOS) == null && queue.halted(),
                "changed conversation halts the queue before any first dispatch");
        check(!pin.observe(ready) && !pin.locked(), "returning to the old ID does not resurrect a pin");
        check(pin.lock(guard("old", "another", "READY"), "another", NativeAgent.CODEX, owner.get()) != null,
                "a process that already started its queue cannot be repinned");

        var stale = new SessionPinState();
        check(stale.lock(guard(null, "B", "READY"), "A", NativeAgent.CODEX, false) != null && stale.target() == null,
                "ID changes during the confirmation dialog are refused without mutation");
        check(stale.lock(guard(null, "A", "INITIALIZING"), "A", NativeAgent.CODEX, false) != null,
                "initializing conversation cannot yet be pinned");
        check(stale.lock(guard(null, null, "READY"), null, NativeAgent.CODEX, false) != null,
                "no candidate cannot be pinned");
        check(stale.lock(guard(null, " ", "READY"), " ", NativeAgent.CODEX, false) != null,
                "blank candidate cannot be pinned");
        for (var bad : List.of(
                new SingleSubmissionState.Guard(false, true, true, true, null, "A", "codex-acp", "codex-acp", "READY", true),
                new SingleSubmissionState.Guard(true, false, true, true, null, "A", "codex-acp", "codex-acp", "READY", true),
                new SingleSubmissionState.Guard(true, true, false, true, null, "A", "codex-acp", "codex-acp", "READY", true),
                new SingleSubmissionState.Guard(true, true, true, false, null, "A", "codex-acp", "codex-acp", "READY", true),
                new SingleSubmissionState.Guard(true, true, true, true, null, "A", "other", "codex-acp", "READY", true),
                new SingleSubmissionState.Guard(true, true, true, true, null, "A", "codex-acp", "other", "READY", true),
                new SingleSubmissionState.Guard(true, true, true, true, null, "A", "codex-acp", "codex-acp", "READY", false))) {
            check(stale.lock(bad, "A", NativeAgent.CODEX, false) != null && stale.target() == null,
                    "environment, listener, agent and trust checks cannot be bypassed by runtime pinning");
        }
        check(stale.lock(guard(null, "A", "READY"), "A", NativeAgent.CODEX, false) == null, "no launcher ID is needed after explicit confirmation");
        check(stale.invalidate("observation stopped") && !stale.locked(), "observation stop invalidates the pin");
        check(!stale.invalidate("duplicate") && "observation stopped".equals(stale.invalidReason()),
                "repeated invalidation preserves its first cause");
        check(stale.effectiveId() == null, "same launcher ID cannot undo an invalidation");
        check(stale.lock(guard(null, "B", "READY"), "B", NativeAgent.CODEX, false) == null,
                "unused queue permits a fresh explicit confirmation after invalidation");
        check(stale.observe(guard("B", null, "READY")) && !stale.locked(),
                "disappearing candidate invalidates the new pin");
        System.out.println("SessionPinStateTest: " + checks + " checks passed");
    }
}
