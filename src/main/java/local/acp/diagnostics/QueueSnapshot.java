package local.acp.diagnostics;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/** XML-serializable local data only. Session bindings and permission to send are never persisted. */
public final class QueueSnapshot {
    static final int FORMAT = 1;
    static final String PENDING = "pending", COMPLETED = "completed", UNCERTAIN = "uncertain", NATIVE_ERROR = "native-error";

    public int format = FORMAT;
    public long sequence;
    public String draft = "";
    public List<String> draftFiles = new ArrayList<>();
    public List<Entry> tasks = new ArrayList<>();
    public boolean notificationsEnabled = true;
    public boolean completionSoundEnabled = true;

    public static final class Entry {
        public long id;
        public String prompt = "";
        public List<String> files = new ArrayList<>();
        // Unknown or missing dispositions must never turn an already-sent request into a pending task.
        public String disposition = UNCERTAIN;
        public long elapsedMillis = -1; // Missing in older workspaces; zero is a valid observation.
        public String reportId = "", submittedAt = "", reportAgent = "", reportSession = "";

        public Entry() {}

        Entry(long id, String prompt, List<Path> files, String disposition) {
            this.id = id;
            this.prompt = prompt;
            this.files = new ArrayList<>(files.stream().map(Path::toString).toList());
            this.disposition = disposition;
        }

        Entry copy() {
            var result = new Entry();
            result.id = id;
            result.prompt = prompt;
            result.files = files == null ? null : new ArrayList<>(files);
            result.disposition = disposition;
            result.elapsedMillis = elapsedMillis;
            result.reportId = reportId; result.submittedAt = submittedAt; result.reportAgent = reportAgent; result.reportSession = reportSession;
            return result;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Entry e && id == e.id && Objects.equals(prompt, e.prompt)
                    && Objects.equals(files, e.files) && Objects.equals(disposition, e.disposition) && elapsedMillis == e.elapsedMillis
                    && Objects.equals(reportId,e.reportId) && Objects.equals(submittedAt,e.submittedAt) && Objects.equals(reportAgent,e.reportAgent) && Objects.equals(reportSession,e.reportSession);
        }

        @Override public int hashCode() { return Objects.hash(id, prompt, files, disposition, elapsedMillis, reportId, submittedAt, reportAgent, reportSession); }
    }

    QueueSnapshot copy() {
        var result = new QueueSnapshot();
        result.format = format;
        result.sequence = sequence;
        result.draft = draft;
        result.draftFiles = draftFiles == null ? null : new ArrayList<>(draftFiles);
        result.tasks = tasks == null ? null : new ArrayList<>();
        if (tasks != null) for (var entry : tasks) result.tasks.add(entry == null ? null : entry.copy());
        result.notificationsEnabled = notificationsEnabled;
        result.completionSoundEnabled = completionSoundEnabled;
        return result;
    }

    static List<Path> paths(List<String> values) {
        if (values == null || values.size() > TaskFiles.MAX) throw new IllegalArgumentException("附件记录无效");
        var paths = new LinkedHashSet<Path>();
        for (String value : values) {
            if (value == null || value.isBlank()) throw new IllegalArgumentException("附件路径为空");
            Path path = Path.of(value);
            if (!path.isAbsolute()) throw new IllegalArgumentException("附件路径不是本机绝对路径");
            paths.add(path.normalize());
        }
        // Missing files are retained so the user can remove them or restore the original files.
        return List.copyOf(paths);
    }

    @Override public boolean equals(Object other) {
        return other instanceof QueueSnapshot s && format == s.format && sequence == s.sequence
                && notificationsEnabled == s.notificationsEnabled && completionSoundEnabled == s.completionSoundEnabled && Objects.equals(draft, s.draft)
                && Objects.equals(draftFiles, s.draftFiles) && Objects.equals(tasks, s.tasks);
    }

    @Override public int hashCode() {
        return Objects.hash(format, sequence, draft, draftFiles, tasks, notificationsEnabled, completionSoundEnabled);
    }
}
