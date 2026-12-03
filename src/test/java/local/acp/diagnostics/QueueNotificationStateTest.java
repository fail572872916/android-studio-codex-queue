package local.acp.diagnostics;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class QueueNotificationStateTest {
    private static int checks;
    private static final long T=SerialQueueState.QUIET_NANOS;
    private static final SingleSubmissionState.Guard READY=new SingleSubmissionState.Guard(
            true,true,true,true,"chat","chat","codex-acp","codex-acp","READY",true);
    private static void check(boolean value,String why){if(!value)throw new AssertionError(why);checks++;}
    private static SerialQueueState queue(){return new SerialQueueState(new AtomicBoolean());}
    private static void finish(SerialQueueState q,SerialQueueState.Dispatch d){q.invoked(d);q.apiSuccess(d,"chat");q.started(d,"chat");q.finished(d,"chat",false);}

    public static void main(String[] args){
        var q=queue();var notifications=new QueueNotificationState(q);
        q.beginConfirmed(READY);q.takeNext(READY,0);q.takeNext(READY,T);
        check(notifications.poll(q)==null,"arming an empty queue does not report completion");
        q.add("private first prompt");var first=q.takeNext(READY,2*T);q.invoked(first);q.apiSuccess(first,"chat");
        check(notifications.poll(q)==null,"API success does not trigger completion");
        q.started(first,"chat");q.finished(first,"chat",false);q.takeNext(READY,3*T);
        check(notifications.poll(q)==null,"finish without a full quiet interval does not trigger completion");
        q.add("second");var second=q.takeNext(READY,4*T);
        check(notifications.poll(q)==null,"intermediate task completion does not notify while work remains");
        finish(q,second);q.takeNext(READY,5*T);q.takeNext(READY,6*T);
        var notice=notifications.poll(q);
        check(notice!=null&&!notice.error()&&notice.message().contains("2 个任务")&&!notice.message().contains("private"),
                "drain sends one aggregate notification without task text");
        check(notifications.poll(q)==null&&notifications.poll(q)==null,"polling does not duplicate balloons");
        q.add("third");var third=q.takeNext(READY,7*T);finish(q,third);q.pause();q.takeNext(READY,8*T);q.takeNext(READY,9*T);
        notice=notifications.poll(q);
        check(notice!=null&&notice.message().contains("1 个任务")&&notice.message().contains("当前已暂停"),
                "appended round counts only newly completed tasks and reports the actual delivery mode");
        check(notifications.poll(q)==null,"consumed events stay consumed when notifications are muted then re-enabled");

        var restored=SerialQueueState.restore(q.snapshot("",List.of(),true));
        var recoveredNotifications=new QueueNotificationState(restored);
        restored.beginConfirmed(READY);restored.takeNext(READY,0);restored.takeNext(READY,T);
        check(recoveredNotifications.poll(restored)==null,"restored history does not produce a false completion notification");
        restored.halt("目标会话已改变");notice=recoveredNotifications.poll(restored);
        check(notice!=null&&notice.error()&&notice.message().contains("目标会话已改变"),"terminal stop reports its concrete cause");
        check(recoveredNotifications.poll(restored)==null,"halt notification appears once");
        var paused=queue();paused.add("pending");paused.begin(READY);paused.pause();
        check(new QueueNotificationState(paused).poll(paused)==null,"ordinary pause with pending work does not claim completion");
        System.out.println("QueueNotificationStateTest: "+checks+" checks passed (completion, deduplication, recovery and stop)");
    }
}
