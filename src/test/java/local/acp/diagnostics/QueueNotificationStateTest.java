package local.acp.diagnostics;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class QueueNotificationStateTest {
    private static int checks;
    private static final long T=SerialQueueState.QUIET_NANOS;
    private static void check(boolean value,String why){if(!value)throw new AssertionError(why);checks++;}
    private static SerialQueueState queue(){return new SerialQueueState(new AtomicBoolean());}
    private static void finish(SerialQueueState q,SerialQueueState.Dispatch d){q.invoked(d);q.apiSuccess(d,"chat");q.started(d,"chat");q.finished(d,"chat",false);}

    private static void delivery(QueueNotificationState.Notice notice, boolean notifications, boolean sound, int balloons, int beeps) {
        int[] count = {0, 0};
        notice.deliver(notifications, sound, () -> count[0]++, () -> count[1]++);
        check(count[0] == balloons && count[1] == beeps, "unexpected balloon or completion sound: " + notice.title());
    }

    private static void verify(SingleSubmissionState.Guard ready){
        var q=queue();var notifications=new QueueNotificationState(q);
        q.beginConfirmed(ready);q.takeNext(ready,0);q.takeNext(ready,T);
        check(notifications.poll(q)==null,"arming an empty queue does not report completion");
        q.add("private first prompt");var first=q.takeNext(ready,2*T);q.invoked(first);q.apiSuccess(first,"chat");
        check(notifications.poll(q)==null,"API success does not trigger completion");
        q.started(first,"chat");q.finished(first,"chat",false);q.takeNext(ready,3*T);
        check(notifications.poll(q)==null,"finish without a full quiet interval does not trigger completion");
        q.add("second");var second=q.takeNext(ready,4*T);
        check(notifications.poll(q)==null,"intermediate task completion does not notify while work remains");
        finish(q,second);q.takeNext(ready,5*T);q.takeNext(ready,6*T);
        var notice=notifications.poll(q);
        check(notice!=null&&!notice.error()&&notice.message().contains("2 个任务")&&!notice.message().contains("private"),
                "drain sends one aggregate notification without task text");
        delivery(notice,true,true,1,1);
        delivery(notice,true,false,1,0);
        delivery(notice,false,true,0,0);
        check(notifications.poll(q)==null&&notifications.poll(q)==null,"polling does not duplicate balloons");
        q.add("third");var third=q.takeNext(ready,7*T);finish(q,third);q.pause();q.takeNext(ready,8*T);q.takeNext(ready,9*T);
        notice=notifications.poll(q);
        check(notice!=null&&notice.message().contains("1 个任务")&&notice.message().contains("当前已暂停"),
                "appended round counts only newly completed tasks and reports the actual delivery mode");
        check(notifications.poll(q)==null,"consumed events stay consumed when notifications are muted then re-enabled");

        var restored=SerialQueueState.restore(q.snapshot("",List.of(),true,true));
        var recoveredNotifications=new QueueNotificationState(restored);
        restored.beginConfirmed(ready);restored.takeNext(ready,0);restored.takeNext(ready,T);
        check(recoveredNotifications.poll(restored)==null,"restored history does not produce a false completion notification");
        restored.halt("目标会话已改变");notice=recoveredNotifications.poll(restored);
        check(notice!=null&&notice.error()&&notice.message().contains("目标会话已改变"),"terminal stop reports its concrete cause");
        delivery(notice,true,true,1,0);
        check(recoveredNotifications.poll(restored)==null,"halt notification appears once");
        var paused=queue();paused.add("pending");paused.begin(ready);paused.pause();
        check(new QueueNotificationState(paused).poll(paused)==null,"ordinary pause with pending work does not claim completion");
    }

    public static void main(String[] args){
        for (var agent : NativeAgent.values())
            verify(new SingleSubmissionState.Guard(true,true,true,true,"chat","chat",agent.id,agent.id,"READY",true));
        System.out.println("QueueNotificationStateTest: "+checks+" checks passed (completion, deduplication, recovery and stop)");
    }
}
