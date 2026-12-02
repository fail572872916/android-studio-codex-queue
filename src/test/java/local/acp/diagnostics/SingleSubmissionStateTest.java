package local.acp.diagnostics;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SingleSubmissionStateTest {
    private static int checks;
    private static SingleSubmissionState.Guard guard(boolean isolated, boolean active, boolean build,
            boolean listener, String expected, String current, String host, String agent,
            String status, boolean trusted) {
        return new SingleSubmissionState.Guard(isolated, active, build, listener, expected, current,
                host, agent, status, trusted);
    }
    private static final SingleSubmissionState.Guard GOOD = guard(true, true, true, true,
            "A", "A", "codex-acp", "codex-acp", "READY", true);

    public static void main(String[] args) {
        check(SingleSubmissionState.refusal(GOOD) == null, "valid isolated target permitted");
        var rejected = new SingleSubmissionState.Guard[] {
            guard(false,true,true,true,"A","A","codex-acp","codex-acp","READY",true),
            guard(true,false,true,true,"A","A","codex-acp","codex-acp","READY",true),
            guard(true,true,false,true,"A","A","codex-acp","codex-acp","READY",true),
            guard(true,true,true,false,"A","A","codex-acp","codex-acp","READY",true),
            guard(true,true,true,true,null,"A","codex-acp","codex-acp","READY",true),
            guard(true,true,true,true,"A","B","codex-acp","codex-acp","READY",true),
            guard(true,true,true,true,"A","A","other","codex-acp","READY",true),
            guard(true,true,true,true,"A","A","codex-acp","other","READY",true),
            guard(true,true,true,true,"A","A","codex-acp","codex-acp","RUNNING",true),
            guard(true,true,true,true,"A","A","codex-acp","codex-acp","READY",false)
        };
        for (var invalid : rejected) check(SingleSubmissionState.refusal(invalid) != null, "unsafe guard rejected");

        Path root = Path.of("run-test").toAbsolutePath();
        String config = root.resolve("config").toString(), system = root.resolve("system").toString();
        String plugins = root.resolve("plugins").toString(), log = root.resolve("log").toString();
        String project = root.resolve("sample-project").toString();
        check(SingleSubmissionState.isolatedLayout(true,config,system,plugins,log,project), "sibling sandbox paths accepted");
        check(!SingleSubmissionState.isolatedLayout(false,config,system,plugins,log,project), "marker alone is required");
        check(!SingleSubmissionState.isolatedLayout(true,config,system,plugins,log,root.resolve("real-project").toString()),
                "real project rejected inside sandbox");
        check(!SingleSubmissionState.isolatedLayout(true,config,system,plugins,root.resolveSibling("log").toString(),project),
                "outside log directory rejected");
        check(!SingleSubmissionState.isolatedLayout(true,config,system,plugins,log,null), "unknown project rejected");

        AtomicBoolean latch = new AtomicBoolean();
        var state = new SingleSubmissionState(latch);
        check(state.reserve(rejected[0]) != null && !latch.get(), "refused guard consumes no dispatch");
        check(state.reserve(GOOD) == null, "first permitted click reserves");
        check(state.reserve(GOOD) != null, "double click cannot dispatch twice");
        check(new SingleSubmissionState(latch).reserve(GOOD) != null, "new panel cannot reset process latch");
        state.started("A");
        check(state.summary().contains("主任务开始: false"), "events before API invocation do not correlate");
        state.invoked();
        state.apiSuccess("A");
        check(state.summary().contains("主任务开始: false"), "API Success is not a start event");
        state.started("B");
        check(state.summary().contains("主任务开始: false"), "other conversation excluded");
        state.started("A");
        state.status("A", "READY");
        check(state.summary().contains("结束后 READY: false"), "READY before finish is not completion");
        state.finished("A", false);
        check(state.summary().contains("结束后 READY: false"), "finish alone is not READY");
        state.status("B", "READY");
        check(state.summary().contains("结束后 READY: false"), "other target READY excluded");
        state.status("A", "READY");
        check(state.summary().contains("结束后 READY: true"), "post-finish READY accepted");
        state.started("A");
        check(state.summary().contains("事件歧义: true"), "second manual task flagged ambiguous");
        state.invalidate("switched");
        check(!state.accepts("A") && state.reserve(GOOD) != null, "switch disarms without rearming");

        var mismatch = new SingleSubmissionState(new AtomicBoolean());
        mismatch.reserve(GOOD); mismatch.invoked(); mismatch.apiSuccess("B");
        check(mismatch.summary().contains("事件歧义: true"), "wrong API target never counts as pass");
        var error = new SingleSubmissionState(new AtomicBoolean());
        error.reserve(GOOD); error.invoked(); error.started("A"); error.finished("A", true); error.status("A","READY");
        check(error.summary().contains("结束事件报告了错误或取消"), "READY does not erase error/cancellation");
        System.out.println("PASS: " + checks + " isolated submission guard/correlation checks");
    }

    private static void check(boolean condition, String explanation) {
        checks++;
        if (!condition) throw new AssertionError(explanation);
    }
}
