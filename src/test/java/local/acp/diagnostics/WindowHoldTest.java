package local.acp.diagnostics;

import java.util.concurrent.atomic.AtomicBoolean;
import static local.acp.diagnostics.SerialQueueState.Focus.*;

public final class WindowHoldTest {
    static final String ID = "original";
    static final long T = SerialQueueState.QUIET_NANOS;
    static int checks;
    static void check(boolean yes, String description) {
        if (!yes) throw new AssertionError(description);
        checks++;
    }
    static SingleSubmissionState.Guard guard(String id, String status, boolean trusted) {
        return new SingleSubmissionState.Guard(true,true,true,true,ID,id,"codex-acp","codex-acp",status,trusted);
    }
    static final SingleSubmissionState.Guard READY = guard(ID,"READY",true), BUSY = guard(ID,"RUNNING",true);
    static SerialQueueState queue() {
        var q = new SerialQueueState(new AtomicBoolean());q.add("A");q.add("B");
        check(q.begin(READY)==null && q.takeNext(READY,0,BOUND)==null,"arm, but wait for quiet");return q;
    }
    public static void main(String[] args) {
        var q=queue(); var a=q.takeNext(READY,T,BOUND);
        check(q.invoked(a) && q.waitingForAcknowledgement(),"native call made; reply/start are outstanding");
        q.apiSuccess(a,ID);check(q.waitingForAcknowledgement(),"success without start is still uncertain");
        q.started(a,ID);check(!q.waitingForAcknowledgement(),"long running work alone is not a 30-second warning");
        check(!q.noteFocus(NO_ACTIVE_WINDOW) && q.current()==a,"focus transient leaves already-invoked A associated");
        check(q.noteFocus(UNBOUND_WINDOW) && q.windowHold() && !q.halted(),"switch holds the queue instead of ending it");
        check(!q.noteFocus(UNBOUND_WINDOW) && q.pendingCount()==1 && q.accepts(a),"repeat focus signal preserves A and B");
        check(q.takeNext(BUSY,200*T,UNBOUND_WINDOW)==null && q.takeNext(READY,201*T,UNBOUND_WINDOW)==null,"no next task without finish");
        q.finished(a,ID,false);q.takeNext(READY,202*T,UNBOUND_WINDOW);
        check(q.takeNext(READY,203*T,UNBOUND_WINDOW)==null && q.current()==null && q.summary().contains("持续 READY=true"),"A finishes off-window; B held");
        check(q.resume(READY,UNBOUND_WINDOW)!=null && q.resume(READY,NO_ACTIVE_WINDOW)!=null && q.windowHold(),"cannot resume from other or unknown window");
        check(q.takeNext(READY,204*T,BOUND)==null && q.paused(),"focus return is not consent to send");
        check(q.resume(READY,BOUND)==null && !q.windowHold() && q.takeNext(READY,205*T,BOUND)==null,"explicit resume starts fresh quiet interval");
        var b=q.takeNext(READY,206*T,BOUND);
        check(b!=null && b.id()==2 && ID.equals(b.target()) && q.invoked(b) && !q.invoked(b),"only B goes to original conversation, exactly once");
        var r=queue();var reserved=r.takeNext(READY,T,BOUND);
        check(r.noteFocus(UNBOUND_WINDOW) && !r.invoked(reserved) && r.pendingCount()==2,"switch between reservation and native call puts unsent A back");
        r.apiOther(reserved,"stale callback");check(!r.halted(),"stale preparation callback cannot kill paused queue");
        check(r.resume(READY,BOUND)==null && r.takeNext(READY,2*T,BOUND)==null && r.takeNext(READY,3*T,BOUND).id()==1,"unsent A retains original position");
        var n=queue();var stale=n.takeNext(READY,T,BOUND);n.noteFocus(NO_ACTIVE_WINDOW);
        check(!n.invoked(stale) && n.pendingCount()==2 && !n.paused(),"null focus cannot dispatch or end the run");
        check(n.takeNext(READY,2*T,NO_ACTIVE_WINDOW)==null && n.takeNext(READY,9*T,NO_ACTIVE_WINDOW)==null,"no new reservation in unknown foreground");
        var again=n.takeNext(READY,10*T,BOUND);check(again!=null && again.id()==stale.id() && again!=stale && !n.invoked(stale),"transient null does not duplicate tasks");
        var e=queue();a=e.takeNext(READY,T,BOUND);e.invoked(a);e.apiSuccess(a,ID);e.started(a,ID);e.noteFocus(UNBOUND_WINDOW);e.finished(a,ID,true);
        check(e.halted() && e.resume(READY,BOUND)!=null,"native cancellation while away still ends the queue");
        var h=queue();h.noteFocus(UNBOUND_WINDOW);h.takeNext(guard("different","READY",true),T,UNBOUND_WINDOW);
        check(h.halted() && h.resume(READY,BOUND)!=null,"real session change is terminal even while held");
        var u=queue();u.noteFocus(UNBOUND_WINDOW);u.takeNext(guard(ID,"READY",false),T,UNBOUND_WINDOW);
        check(u.halted() && !u.windowHold(),"loss of trust remains terminal");
        var busy=queue();a=busy.takeNext(READY,T,BOUND);busy.invoked(a);busy.apiSuccess(a,ID);busy.started(a,ID);busy.noteFocus(UNBOUND_WINDOW);
        check(busy.resume(BUSY,BOUND)==null && busy.takeNext(READY,9*T,BOUND)==null && busy.current()==a,"return before A ends cannot preempt or repeat A");
        System.out.println("WindowHoldTest: "+checks+" checks passed");
    }
}
