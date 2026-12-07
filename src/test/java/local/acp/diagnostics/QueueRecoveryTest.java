package local.acp.diagnostics;

import com.intellij.openapi.components.State;
import com.intellij.openapi.components.StoragePathMacros;
import com.intellij.util.xmlb.XmlSerializer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class QueueRecoveryTest {
    private static int checks;
    private static final long T = SerialQueueState.QUIET_NANOS;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    private static void invalid(QueueSnapshot snapshot, String message) {
        try { SerialQueueState.restore(snapshot); throw new AssertionError(message); }
        catch (IllegalArgumentException expected) { checks++; }
    }

    private static SerialQueueState queue() { return new SerialQueueState(new AtomicBoolean()); }

    private static SerialQueueState.Dispatch reserve(SerialQueueState queue, SingleSubmissionState.Guard ready) {
        check(queue.begin(ready) == null && queue.takeNext(ready, 0) == null, "explicit arm and quiet interval");
        var dispatch = queue.takeNext(ready, T);
        check(dispatch != null, "first task reserved");
        return dispatch;
    }

    private static void workspace(QueueSnapshot snapshot) {
        // Exercise the actual IDE XML serializer, not a test-only codec.
        var xml = XmlSerializer.serialize(snapshot);
        var decoded = XmlSerializer.deserialize(xml, QueueSnapshot.class);
        check(snapshot.equals(decoded), "workspace XML round trip preserves Unicode, order and all dispositions");
        var service = new QueueWorkspaceState();
        service.loadState(decoded);
        decoded.tasks.clear();
        check(service.getState().equals(snapshot), "loadState owns a defensive copy");
        var exported = service.getState();
        exported.tasks.getFirst().files.clear();
        exported.draftFiles.clear();
        check(service.getState().equals(snapshot), "background IDE saves cannot mutate live data");
        service.update(new QueueSnapshot());
        check(service.getState().tasks.isEmpty() && service.getState().draft.isEmpty(), "ending a round clears saved work");
        State annotation = QueueWorkspaceState.class.getAnnotation(State.class);
        check(annotation != null && annotation.storages()[0].value().equals(StoragePathMacros.WORKSPACE_FILE),
                "queue lives in the private workspace, not shared project settings");
    }

    private static void verify(SingleSubmissionState.Guard ready) throws Exception {
        Path file = Files.createTempFile("队列恢复 ", ".txt");
        try {
            var original = queue();
            original.add("第一项\n保留换行", List.of(file));
            original.add("第二项");
            original.add("第三项");
            original.move(3, -1);
            original.move(3, -1);
            var snapshot = original.snapshot("未完成的草稿\n第二行", List.of(file), true, false);
            workspace(snapshot);
            var restored = SerialQueueState.restore(snapshot);
            check(restored.rows().stream().map(SerialQueueState.Row::id).toList().equals(List.of(3L, 1L, 2L)), "pending execution order survives restart");
            check(!restored.reserved() && !restored.usedInProcess() && restored.paused(), "no conversation, owner or sending permission restored");
            check(restored.takeNext(ready, 0) == null && restored.takeNext(ready, 100*T) == null, "polling cannot auto-enable a recovered queue");
            check(snapshot.draft.equals("未完成的草稿\n第二行") && QueueSnapshot.paths(snapshot.draftFiles).equals(List.of(file))
                    && snapshot.notificationsEnabled && !snapshot.completionSoundEnabled, "silent completions can retain visual notices across saves");
            restored.delete(3);
            var deleted = SerialQueueState.restore(restored.snapshot("", List.of(), true, true));
            deleted.add("第四项");
            check(deleted.rows().getLast().id() == 4, "deleted IDs are not reused after recovery");

            var prepared = queue(); prepared.add("A", List.of(file)); prepared.add("B");
            var uninvoked = reserve(prepared, ready);
            var beforeCall = SerialQueueState.restore(prepared.snapshot("", List.of(), true, true));
            check(beforeCall.pendingCount() == 2 && beforeCall.rows().getFirst().id() == uninvoked.id()
                    && beforeCall.uncertainCount() == 0, "reserved but uninvoked task returns to the head exactly once");
            check(prepared.invoked(uninvoked), "native call checkpoint");
            var inFlight = prepared.snapshot("", List.of(), false, true);
            workspace(inFlight);
            var oldXml = XmlSerializer.serialize(inFlight);
            oldXml.getChildren("option").removeIf(option -> "completionSoundEnabled".equals(option.getAttributeValue("name")));
            var oldState = XmlSerializer.deserialize(oldXml, QueueSnapshot.class);
            check(!oldState.notificationsEnabled && oldState.completionSoundEnabled,
                    "rc2 workspaces keep their notification mute when the new option is absent");
            var afterCall = SerialQueueState.restore(inFlight);
            check(afterCall.pendingCount() == 1 && afterCall.uncertainCount() == 1
                    && afterCall.editable(uninvoked.id()) == null, "invoked task becomes an immutable uncertain record");
            check(afterCall.rows().getFirst().phase().contains("不会自动重发"), "uncertain state is visible in history");
            var next = reserve(afterCall, ready);
            check(next.id() == 2 && next.prompt().equals("B"), "fresh confirmation sends only genuinely pending B");
            afterCall.apiOther(uninvoked, "old callback");
            check(!afterCall.halted() && afterCall.current() == next, "old process callback cannot affect recovered queue");

            prepared.apiSuccess(uninvoked, "chat"); prepared.started(uninvoked, "chat"); prepared.finished(uninvoked, "chat", false);
            prepared.takeNext(ready, 2*T); prepared.takeNext(ready, 3*T);
            var done = SerialQueueState.restore(prepared.snapshot("", List.of(), true, true));
            check(done.completedCount() == 1 && done.pendingCount() == 1 && done.uncertainCount() == 0,
                    "completed A remains history; newly reserved but uninvoked B remains pending");

            var unknown = inFlight.copy(); unknown.tasks.getLast().disposition = "future-status";
            check(SerialQueueState.restore(unknown).uncertainCount() == 2 && SerialQueueState.restore(unknown).pendingCount() == 0,
                    "unknown disposition never silently retries");
            var missingDisposition = inFlight.copy(); missingDisposition.tasks.getLast().disposition = null;
            check(SerialQueueState.restore(missingDisposition).uncertainCount() == 2, "missing disposition is conservative");
            var bad = snapshot.copy(); bad.format++;
            invalid(bad, "unsupported format accepted");
            var store = new QueueWorkspaceState(); store.loadState(bad);
            check(store.getState().format == bad.format, "unsupported data can remain intact until explicitly discarded");
            bad = snapshot.copy(); bad.tasks.add(bad.tasks.getFirst().copy());
            invalid(bad, "duplicate IDs accepted");
            bad = snapshot.copy(); bad.tasks.getFirst().files = List.of("relative.txt");
            invalid(bad, "relative attachment accepted");
            bad = snapshot.copy(); bad.tasks.getFirst().prompt = " ";
            invalid(bad, "empty task accepted");
            bad = snapshot.copy(); bad.sequence = Long.MAX_VALUE;
            invalid(bad, "sequence overflow accepted");
            bad = snapshot.copy(); bad.draftFiles = null;
            invalid(bad, "invalid draft attachments accepted");
            Files.delete(file);
            var absent = SerialQueueState.restore(snapshot);
            check(absent.editable(1).files().equals(List.of(file)) && !TaskFiles.available(absent.editable(1).files()),
                    "missing files remain visible and will be held by submission preflight");
        } finally { Files.deleteIfExists(file); }
    }

    public static void main(String[] args) throws Exception {
        for (var agent : NativeAgent.values())
            verify(new SingleSubmissionState.Guard(true,true,true,true,"chat","chat",agent.id,agent.id,"READY",true));
        System.out.println("QueueRecoveryTest: " + checks + " checks passed (real workspace XML, restart, uncertainty and corruption)");
    }
}
