package local.acp.diagnostics;

import com.intellij.openapi.components.PersistentStateComponentWithModificationTracker;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.components.StoragePathMacros;
import com.intellij.openapi.Disposable;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static local.acp.diagnostics.QueueSnapshot.*;

/** Project-local, independent of the current round. No task content or conversation IDs. */
@State(name="CodexQueueExecutionReport", storages=@Storage(StoragePathMacros.WORKSPACE_FILE))
public final class ProjectReportStore implements PersistentStateComponentWithModificationTracker<ProjectReportStore.Data>, Disposable {
    public static final class Data {
        public List<Entry> entries = new ArrayList<>();
        public long expiresAt, discardBefore;
    }
    public static final class Entry {
        public String key="", at="", agent="", outcome="", session="";
        public long number, millis=-1;
    }
    record Sample(UUID key, OffsetDateTime at, NativeAgent agent, long number, String outcome, long millis,String session) {
        Sample {session=ReportSession.canonical(session);}
    }
    private final Map<UUID,Sample> samples = new LinkedHashMap<>();
    private long revision;
    static final long WEEK = Duration.ofDays(7).toMillis();
    Clock clock = Clock.systemUTC();
    private long expiresAt, discardBefore, scheduledAt;
    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> timer;

    synchronized void activate(ScheduledExecutorService executor) {
        scheduler=executor;
        maintain(clock.millis());
    }
    private void maintain(long now) {
        if (expiresAt>0 && now>=expiresAt) {
            // Queue recovery has its own lifetime. Its checkpoints must not repopulate expired statistics.
            discardBefore=Math.max(discardBefore,expiresAt); samples.clear(); expiresAt=0; revision++;
        }
        // First observed call, or first use of a migrated rc5 cache without an access timestamp.
        if (!samples.isEmpty() && expiresAt==0) { expiresAt=now+WEEK; revision++; }
        schedule(now);
    }
    private void schedule(long now) {
        if (scheduler==null || scheduledAt==expiresAt) return;
        if (timer!=null) timer.cancel(false);
        long deadline=scheduledAt=expiresAt;
        timer=deadline==0 ? null : scheduler.schedule(()->onDeadline(deadline),Math.max(1,deadline-now),TimeUnit.MILLISECONDS);
    }
    private synchronized void onDeadline(long deadline) {
        if (scheduler==null || scheduledAt!=deadline) return;
        scheduledAt=0; timer=null; maintain(clock.millis());
    }
    @Override public synchronized void dispose(){scheduler=null;if(timer!=null)timer.cancel(false);timer=null;scheduledAt=0;}

    @Override public synchronized long getStateModificationCount() { return revision; }
    @Override public synchronized Data getState() {
        maintain(clock.millis());
        var result = new Data(); result.expiresAt=expiresAt; result.discardBefore=discardBefore;
        for (var s : samples.values()) {
            var e = new Entry(); e.key=s.key.toString(); e.at=s.at.toString(); e.agent=s.agent.id;
            e.number=s.number; e.outcome=s.outcome; e.millis=s.millis; e.session=s.session; result.entries.add(e);
        }
        return result;
    }
    @Override public synchronized void loadState(Data data) {
        samples.clear();
        expiresAt=data.expiresAt; discardBefore=data.discardBefore;
        if (data.entries != null) for (var e : data.entries) if (e != null) merge(e.key,e.at,e.agent,e.number,e.outcome,e.millis,e.session);
        revision++;
        if (scheduler!=null) maintain(clock.millis());
    }
    synchronized void observe(QueueSnapshot queue) {
        long now=clock.millis(); maintain(now);
        for (var e : queue.tasks) if (!PENDING.equals(e.disposition)) merge(e.reportId,e.submittedAt,e.reportAgent,e.id,e.disposition,e.elapsedMillis,e.reportSession);
        maintain(now);
    }
    synchronized List<Sample> samples() { maintain(clock.millis()); return List.copyOf(samples.values()); }
    /** Only explicit report actions renew the lease; polling, saves and project opens never do. */
    synchronized List<Sample> view() {
        long now=clock.millis(); maintain(now);
        if (!samples.isEmpty() && expiresAt!=now+WEEK) { expiresAt=now+WEEK;revision++;schedule(now); }
        return List.copyOf(samples.values());
    }

    private void merge(String key, String at, String agentId, long number, String outcome, long millis,String session) {
        // Old queue entries never had a timestamp/identity. Don't assign them to the upgrade day.
        if (key == null || key.isEmpty() || at == null || number < 1) return;
        NativeAgent agent = null;
        for (var a : NativeAgent.values()) if (a.id.equals(agentId)) agent=a;
        if (agent == null) return;
        UUID id; OffsetDateTime time;
        try { id=UUID.fromString(key); time=OffsetDateTime.parse(at); }
        catch (IllegalArgumentException | java.time.DateTimeException invalid) { return; }
        if (discardBefore>0 && time.toInstant().isBefore(Instant.ofEpochMilli(discardBefore))) return;
        var old = samples.get(id);
        // A restored checkpoint can be older than the report; never downgrade a terminal result.
        session=ReportSession.canonical(session);
        if (old != null && (!UNCERTAIN.equals(old.outcome) || old.agent!=agent || old.number!=number || !old.at.equals(time) || !old.session.equals(session))) return;
        if (!COMPLETED.equals(outcome) && !NATIVE_ERROR.equals(outcome)) outcome=UNCERTAIN;
        var fresh = new Sample(id,time,agent,number,outcome,Math.max(old==null?-1:old.millis,millis),session);
        if (!fresh.equals(old)) { samples.put(id,fresh); revision++; }
    }
}
