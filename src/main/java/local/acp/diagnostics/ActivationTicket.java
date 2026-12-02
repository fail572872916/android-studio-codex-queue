package local.acp.diagnostics;

import java.util.Objects;

/** Bind the one confirmation to the project, frame, listener and conversation the user actually saw. */
record ActivationTicket(String path,Object frame,Object binding,Object manager,String id,NativeAgent agent) {
    String refusal(String nowPath,Object nowFrame,Object nowBinding,Object nowManager,SingleSubmissionState.Guard guard,boolean leftWindow){
        if(leftWindow||!Objects.equals(path,nowPath)||frame!=nowFrame)return "确认期间项目或窗口发生变化";
        if(binding==null||binding!=nowBinding||manager==null||manager!=nowManager||!Objects.equals(id,guard.currentId()))return "确认期间原生会话或监听器发生变化";
        if(agent==null || NativeAgent.from(guard)!=agent)return "确认期间 Agent 已改变";
        return SessionPinState.lockRefusal(guard,false);
    }
}
