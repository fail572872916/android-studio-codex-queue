package local.acp.diagnostics;

import java.util.concurrent.atomic.AtomicBoolean;

public final class BuiltInQueueTest {
    static final long T = SerialQueueState.QUIET_NANOS;
    static SingleSubmissionState.Guard g(String id, String host, String meta, String state) {
        return new SingleSubmissionState.Guard(true,true,true,true,"original",id,host,meta,state,true);
    }
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    public static void main(String[] args){
        for(var agent:NativeAgent.values()) {
            var ready=g("original",agent.id,agent.id,"READY"); var busy=g("original",agent.id,agent.id,"RUNNING");
            String other=(agent==NativeAgent.CODEX?NativeAgent.BUILT_IN:NativeAgent.CODEX).id;
            var changed=g("original",other,other,"READY"); var switched=g("other",agent.id,agent.id,"READY");
            var peer=new Object(); var ticket=new ActivationTicket("p",peer,peer,peer,"original",agent);
            check(ticket.refusal("p",peer,peer,peer,changed,false)!=null,"agent switch during confirmation");
            var pin=new SessionPinState();check(pin.lock(changed,"original",agent,false)!=null,"agent switch just before lock");
            check(pin.lock(ready,"original",agent,false)==null,"lock both agent and conversation");
            check(pin.observe(changed)&&!pin.locked(),"same ID with different agent invalidates pin");
            for(var guard:new SingleSubmissionState.Guard[]{ready,changed,switched,g("original",agent.id,other,"READY"),g("original",null,null,"READY")}) {
                var q=new SerialQueueState(new AtomicBoolean());q.add("A");check(q.begin(ready)==null,"begin");q.takeNext(ready,0);
                var a=q.takeNext(ready,T);check(a!=null&&q.invoked(a),"A submitted");q.apiSuccess(a,"original");q.started(a,"original");
                q.observe(busy,T+1);q.add("B");check(q.takeNext(ready,4*T)==null&&q.pendingCount()==1,"B held until finish");
                q.finished(a,"original",false);check(q.takeNext(ready,5*T)==null,"quiet period required");var b=q.takeNext(guard,6*T);
                if(guard==ready){check(b!=null&&b.target().equals("original")&&b.prompt().equals("B"),"same target delivers B");
                    check(q.dispatchRefusal(changed)!=null,"last check catches switch after B was reserved");q.halt("switch before invocation");}
                else check(b==null,"no dispatch on mismatch");
                check(q.halted()&&q.pendingCount()==1&&q.rows().getLast().pending()&&(q.current()==null||q.current()==a),"unsent B retained");
                check(q.takeNext(ready,9*T)==null,"switch back never replays B");
            }
        }
        System.out.println("BuiltInQueueTest: both agents, same-session ordering and target-change boundaries passed");
    }
}
