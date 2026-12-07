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
        check(q.noteFocus(NO_ACTIVE_WINDOW) && q.current()==a,"an external app / focus transient holds future dispatch but keeps A associated");
        check(!q.noteFocus(UNBOUND_WINDOW) && q.windowHold() && !q.paused(),"switch holds the queue without a manual pause");
        check(!q.noteFocus(UNBOUND_WINDOW) && q.pendingCount()==1 && q.accepts(a),"repeat focus signal preserves A and B");
        check(q.takeNext(BUSY,200*T,UNBOUND_WINDOW)==null && q.takeNext(READY,201*T,UNBOUND_WINDOW)==null,"no next task without finish");
        q.finished(a,ID,false);q.takeNext(READY,202*T,UNBOUND_WINDOW);
        check(q.takeNext(READY,203*T,UNBOUND_WINDOW)==null && q.current()==null && q.summary().contains("持续 READY=true"),"A finishes off-window; B held");
        check(q.resume(READY,UNBOUND_WINDOW)!=null && q.resume(READY,NO_ACTIVE_WINDOW)!=null && q.windowHold(),"cannot resume from other or unknown window");
        check(q.takeNext(READY,204*T,BOUND)==null && !q.windowHold(),"verified return starts a fresh quiet interval");
        check(q.takeNext(READY,205*T-1,BOUND)==null,"background READY does not count");
        q.noteFocus(NO_ACTIVE_WINDOW);
        check(q.takeNext(READY,205*T,BOUND)==null,"even a brief second loss restarts the foreground quiet interval");
        var b=q.takeNext(READY,206*T,BOUND);
        check(b!=null && b.id()==2 && ID.equals(b.target()) && q.invoked(b) && !q.invoked(b),"only B goes to original conversation, exactly once");
        var r=queue();var reserved=r.takeNext(READY,T,BOUND);
        check(r.noteFocus(UNBOUND_WINDOW) && !r.invoked(reserved) && r.pendingCount()==2,"switch between reservation and native call puts unsent A back");
        r.apiOther(reserved,"stale callback");check(!r.halted(),"stale preparation callback cannot kill paused queue");
        check(r.takeNext(READY,2*T,BOUND)==null && r.takeNext(READY,3*T,BOUND).id()==1,"unsent A retains original position");
        var n=queue();var stale=n.takeNext(READY,T,BOUND);n.noteFocus(NO_ACTIVE_WINDOW);
        check(!n.invoked(stale) && n.pendingCount()==2 && !n.paused(),"null focus cannot dispatch or end the run");
        check(n.takeNext(READY,2*T,NO_ACTIVE_WINDOW)==null && n.takeNext(READY,9*T,NO_ACTIVE_WINDOW)==null,"no new reservation in unknown foreground");
        check(n.takeNext(READY,10*T,BOUND)==null,"return from external app requires new READY evidence");
        var again=n.takeNext(READY,11*T,BOUND);check(again!=null && again.id()==stale.id() && again!=stale && !n.invoked(stale),"transient null does not duplicate tasks");
        var e=queue();a=e.takeNext(READY,T,BOUND);e.invoked(a);e.apiSuccess(a,ID);e.started(a,ID);e.noteFocus(UNBOUND_WINDOW);e.finished(a,ID,true);
        check(e.halted() && e.resume(READY,BOUND)!=null,"native cancellation while away still ends the queue");
        var h=queue();h.noteFocus(UNBOUND_WINDOW);h.takeNext(guard("different","READY",true),T,UNBOUND_WINDOW);
        check(h.halted() && h.resume(READY,BOUND)!=null,"real session change is terminal even while held");
        var u=queue();u.noteFocus(UNBOUND_WINDOW);u.takeNext(guard(ID,"READY",false),T,UNBOUND_WINDOW);
        check(u.halted() && !u.windowHold(),"loss of trust remains terminal");
        var busy=queue();a=busy.takeNext(READY,T,BOUND);busy.invoked(a);busy.apiSuccess(a,ID);busy.started(a,ID);busy.noteFocus(UNBOUND_WINDOW);
        check(busy.takeNext(BUSY,8*T,BOUND)==null && busy.takeNext(READY,9*T,BOUND)==null && busy.windowHold() && busy.current()==a,"approval/unfinished A blocks return even on a READY sample");
        busy.finished(a,ID,false);check(busy.takeNext(READY,10*T,BOUND)==null && busy.takeNext(READY,11*T,BOUND).id()==2,"finish plus fresh READY releases B");
        var manual=queue();manual.noteFocus(UNBOUND_WINDOW);manual.pause();manual.noteFocus(NO_ACTIVE_WINDOW);
        check(manual.takeNext(READY,20*T,BOUND)==null && manual.takeNext(READY,30*T,BOUND)==null && manual.paused() && !manual.windowHold(),"manual/edit/end-confirmation pause dominates a window hold");
        check(manual.resume(READY,BOUND)==null && manual.takeNext(READY,31*T,BOUND)==null && manual.takeNext(READY,32*T,BOUND).id()==1,"manual resume still needs fresh READY");
        var file=queue();check(file.holdUnavailableFiles(file.takeNext(READY,T,BOUND)),"attachment hold before native invocation");
        file.noteFocus(NO_ACTIVE_WINDOW);check(file.takeNext(READY,2*T,BOUND)==null && file.takeNext(READY,3*T,BOUND)==null && file.paused(),"focus never releases missing-file hold");
        var changed=queue();changed.noteFocus(NO_ACTIVE_WINDOW);
        check(changed.takeNext(guard("different","READY",true),T,BOUND)==null && changed.takeNext(READY,3*T,BOUND)==null && changed.halted() && changed.pendingCount()==2,"different conversation on return stops this run permanently");
        var otherAgent=queue();otherAgent.noteFocus(UNBOUND_WINDOW);
        var swapped=new SingleSubmissionState.Guard(true,true,true,true,ID,ID,"android-studio-agent-v2","android-studio-agent-v2","READY",true);
        check(otherAgent.takeNext(swapped,T,BOUND)==null && otherAgent.halted() && otherAgent.pendingCount()==2,"same conversation ID but different Agent cannot resume");
        System.out.println("WindowHoldTest: "+checks+" checks passed");
    }
}
