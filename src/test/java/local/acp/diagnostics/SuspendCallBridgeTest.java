package local.acp.diagnostics;

import kotlin.ResultKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.intrinsics.IntrinsicsKt;
import kotlinx.coroutines.CompletableJob;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Exercise real Kotlin continuation behavior without loading IDE services. */
public final class SuspendCallBridgeTest {
    public static void main(String[] args) throws Exception {
        run(false, false);
        run(true, false);
        run(false, true);
        run(true, true);
        var cancelled = SuspendCallBridge.owner();
        cancelled.cancel(new java.util.concurrent.CancellationException("test"));
        AtomicInteger calls = new AtomicInteger();
        SuspendCallBridge.launch(cancelled, continuation -> { calls.incrementAndGet(); return "unexpected"; },
                (result,error) -> { throw new AssertionError("cancelled owner must not dispatch"); });
        check(cancelled.isCompleted() && calls.get() == 0, "cancelled scope dispatches nothing");
        System.out.println("PASS: 5 suspend bridge scenarios (sync/async success/failure, cancelled-before-dispatch)");
    }

    private static void run(boolean suspended, boolean fail) throws Exception {
        CompletableJob owner = SuspendCallBridge.owner();
        AtomicReference<Continuation<Object>> pending = new AtomicReference<>();
        CountDownLatch invoked = new CountDownLatch(1), delivered = new CountDownLatch(1), completed = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger(), results = new AtomicInteger();
        AtomicReference<Object> value = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        owner.invokeOnCompletion(cause -> { completed.countDown(); return Unit.INSTANCE; });
        SuspendCallBridge.launch(owner, continuation -> {
            calls.incrementAndGet();
            pending.set(continuation);
            invoked.countDown();
            if (suspended) return IntrinsicsKt.getCOROUTINE_SUSPENDED();
            if (fail) throw new IllegalStateException("test");
            return "ok";
        }, (result, failure) -> {
            results.incrementAndGet(); value.set(result); error.set(failure);
            owner.complete(); delivered.countDown();
        });
        check(invoked.await(5, TimeUnit.SECONDS), "call was scheduled");
        if (suspended) pending.get().resumeWith(fail ? ResultKt.createFailure(new IllegalStateException("test")) : "ok");
        check(delivered.await(5, TimeUnit.SECONDS), "result was delivered");
        check(completed.await(5, TimeUnit.SECONDS), "scope completes without leaked suspended child");
        check(calls.get() == 1 && results.get() == 1, "exactly one call and one result, no retry");
        check(fail ? error.get() instanceof IllegalStateException : "ok".equals(value.get()), "outcome preserved");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
