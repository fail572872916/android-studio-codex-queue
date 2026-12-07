package local.acp.diagnostics;

import com.intellij.util.xmlb.XmlSerializer;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

public final class ReportCacheTest {
    private static final long T=Instant.parse("2026-12-01T00:00:00Z").toEpochMilli(), W=ProjectReportStore.WEEK;
    private static void at(ProjectReportStore s,long ms){s.clock=Clock.fixed(Instant.ofEpochMilli(ms),ZoneOffset.UTC);}
    private static QueueSnapshot.Entry entry(long ms){var e=new QueueSnapshot.Entry();e.id=1;e.disposition=QueueSnapshot.COMPLETED;e.reportId=UUID.randomUUID().toString();e.reportAgent=NativeAgent.CODEX.id;e.submittedAt=Instant.ofEpochMilli(ms).toString();return e;}
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static ProjectReportStore reopen(ProjectReportStore s,long ms){
        var xml=XmlSerializer.serialize(s.getState());var copy=new ProjectReportStore();at(copy,ms);
        copy.loadState(XmlSerializer.deserialize(xml,ProjectReportStore.Data.class));return copy;
    }
    static final class Scheduler extends ScheduledThreadPoolExecutor {
        Runnable callback;long delay;
        Scheduler(){super(1);setRemoveOnCancelPolicy(true);}
        @Override public ScheduledFuture<?> schedule(Runnable r,long delay,TimeUnit unit){
            this.callback=r;this.delay=unit.toMillis(delay);return super.schedule(()->{},1,TimeUnit.DAYS);
        }
    }
    public static void main(String[] args){
        var scheduler=new Scheduler();var store=new ProjectReportStore();var queue=new QueueSnapshot();queue.tasks.add(entry(T));
        try {
            at(store,T);store.activate(scheduler);store.observe(queue);var oldCallback=scheduler.callback;
            check(scheduler.delay==W,"first invocation arms timer even without a view");
            at(store,T+W-1);store.observe(queue);check(store.samples().size()==1&&store.getState().expiresAt==T+W,"background observation, snapshot reads and writes do not renew");
            var exported=new ExecutionReport(store.view(),null,null).csv(true);
            long deadline=T+2*W-1;at(store,T+W);oldCallback.run();
            check(store.samples().size()==1&&store.getState().expiresAt==deadline,"explicit report view renews; stale timer cannot clear");
            var reopened=reopen(store,deadline);reopened.activate(scheduler);check(reopened.view().isEmpty(),"expired closed project purged before a view can renew");
            at(store,deadline);long rev=store.getStateModificationCount();scheduler.callback.run();
            check(store.getStateModificationCount()>rev,"inactivity callback purges without polling or opening UI");
            check(store.getState().entries.isEmpty()&&exported.contains("Codex ACP"),"only the report cache expires");
            var after=reopen(store,deadline+1);after.observe(queue);check(after.samples().isEmpty(),"restored queue cannot resurrect expired records, even after reopening");
            queue.tasks.add(entry(deadline));after.observe(queue);check(after.samples().size()==1,"new invocation at cutoff starts fresh");
            var legacy=after.getState();legacy.expiresAt=0;var migrated=new ProjectReportStore();at(migrated,T+3*W);migrated.loadState(legacy);migrated.activate(scheduler);
            check(migrated.samples().size()==1&&migrated.getState().expiresAt==T+4*W,"rc5 history receives a single grace week");
            check(reopen(migrated,T+4*W).samples().isEmpty(),"restarting does not reset the migration grace period");
            migrated.dispose();after.dispose();reopened.dispose();
        }finally{store.dispose();scheduler.shutdownNow();}
        System.out.println("ReportCacheTest: expiry boundary, renewal, background timer, XML recovery, migration and stale checkpoints passed");
    }
}
