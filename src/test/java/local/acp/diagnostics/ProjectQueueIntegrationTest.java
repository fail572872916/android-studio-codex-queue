package local.acp.diagnostics;

import java.nio.file.Path;
import java.util.concurrent.atomic.*;

public final class ProjectQueueIntegrationTest {
    private static int checks;
    private static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); checks++; }
    private static final String ROOT = Path.of("my-app").toAbsolutePath().toString();
    private static final String OTHER = Path.of("other", "my-app").toAbsolutePath().toString();
    private static final Object FRAME = new Object();
    private static final String BUILD = "AI-262.10968.63.2623.17128235";
    private static SingleSubmissionState.Guard guard(ProjectRunAccess access, SessionPinState pin, String status) {
        return new SingleSubmissionState.Guard(access.allows(ROOT,FRAME), true, true, true, pin.effectiveId(),
                "conversation", "codex-acp", "codex-acp", status, true);
    }
    public static void main(String[] args) {
        var owner = new AtomicReference<ProjectRunAccess>(); var access = new ProjectRunAccess(owner);
        var second = new ProjectRunAccess(owner); var pin = new SessionPinState();
        var queue = new SerialQueueState(new AtomicBoolean()); long q = SerialQueueState.QUIET_NANOS;
        check(!access.enabled() && !access.allows(ROOT,FRAME), "new panel has no project permission");
        check(ProjectRunAccess.supportsBuild("AI-262.10968.63.2623.17021952"), "RC 2 remains supported");
        check(!access.enable(BUILD, ROOT,OTHER, FRAME,true,true), "project changed during confirmation");
        check(!access.enable(BUILD, "my-app","my-app",FRAME,true,true), "relative path cannot bind a project");
        check(!access.enable(BUILD.replace("AI-","IU-"),ROOT,ROOT,FRAME,true,true), "wrong IDE product rejected");
        check(!access.enable(BUILD + "1",ROOT,ROOT,FRAME,true,true), "wrong full build rejected");
        check(!access.enable(BUILD,ROOT,ROOT,FRAME,false,true), "untrusted project refused");
        check(!access.enable(BUILD,ROOT,ROOT,FRAME,true,false), "broken sandbox cannot downgrade to normal mode");
        check(access.enable(BUILD,ROOT,ROOT,FRAME,true,true), "explicit normal-project opt-in");
        check(!access.allows(OTHER,FRAME) && !access.allows(ROOT,new Object()), "path and frame are both bound");
        check(!second.enable(BUILD,OTHER,OTHER,new Object(),true,true), "second panel cannot claim active owner");
        second.disable(); check(access.enabled(), "ending another panel does not release ownership");
        check(queue.add("only reply B_DONE") == null && queue.begin(guard(access,pin,"RUNNING")) != null,
                "enabling and staging do not replace explicit session lock");
        check(pin.lock(guard(access,pin,"RUNNING"),"conversation",NativeAgent.CODEX, false) == null, "pin existing native A while running");
        queue.bindBeforeStart("conversation", "RUNNING");
        check(queue.begin(guard(access,pin,"READY")) == null, "arm behind A even when metadata turns READY early");
        check(queue.takeNext(guard(access,pin,"READY"),0) == null && queue.takeNext(guard(access,pin,"READY"),2*q) == null,
                "sampled READY does not replace the native finish event");
        queue.externalEvent("conversation",false,false);
        check(queue.takeNext(guard(access,pin,"READY"),3*q) == null && queue.takeNext(guard(access,pin,"READY"),4*q-1) == null,
                "A's finish starts a fresh quiet interval");
        var b = queue.takeNext(guard(access,pin,"READY"),4*q);
        check(b != null && b.target().equals("conversation") && b.prompt().equals("only reply B_DONE") && queue.invoked(b),
                "B dispatched once to the pinned native conversation");
        check(queue.add("only reply C_DONE") == null && queue.pendingCount()==1, "single add while B is active");
        queue.apiSuccess(b,"conversation"); queue.started(b,"conversation");
        check(queue.takeNext(guard(access,pin,"READY"),5*q)==null,"no C before B finishes");
        queue.finished(b,"conversation",false);
        check(queue.takeNext(guard(access,pin,"READY"),6*q)==null,"B finish alone does not dispatch C");
        access.disable(); check(!access.allows(ROOT,FRAME),"leaving project revokes access");
        check(queue.takeNext(guard(access,pin,"READY"),7*q)==null && queue.halted(),"C blocked even at delivery boundary");
        check(pin.observe(guard(access,pin,"READY")) && pin.effectiveId()==null,"project loss also invalidates pin");
        check(second.enable(BUILD,OTHER,OTHER,new Object(),true,true),"other project can start only after fresh opt-in");
        second.disable(); check(access.enable(BUILD,ROOT,ROOT,FRAME,true,true),"returning requires a new opt-in");
        check(queue.takeNext(guard(access,pin,"READY"),10*q)==null,"old queue and pin never resume");
        var pin2 = new SessionPinState(); pin2.lock(guard(access,pin2,"READY"), "conversation", NativeAgent.CODEX, false);
        var waiting = new SerialQueueState(new AtomicBoolean()); waiting.bindBeforeStart("conversation", "READY");
        waiting.externalEvent("conversation",true,false); waiting.add("B");
        check(waiting.begin(guard(access,pin2,"READY"))==null && waiting.takeNext(guard(access,pin2,"READY"),0)==null
                && waiting.takeNext(guard(access,pin2,"READY"),2*q)==null, "native A start received during staging prevents premature B");
        var cancelled = new SerialQueueState(new AtomicBoolean()); cancelled.bindBeforeStart("conversation", "RUNNING");
        cancelled.externalEvent("conversation",false,true); cancelled.add("B");
        check(cancelled.begin(guard(access,pin2,"READY"))!=null && !cancelled.reserved(), "A cancelled before Start blocks B");
        System.out.println("ProjectQueueIntegrationTest: " + checks + " checks passed");
    }
}
