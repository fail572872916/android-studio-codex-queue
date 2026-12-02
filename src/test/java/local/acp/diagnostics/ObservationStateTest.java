package local.acp.diagnostics;

/** Focuses on stale callbacks, target filtering and bounded retention without launching an IDE. */
public final class ObservationStateTest {
    public static void main(String[] args) {
        ObservationState state = new ObservationState();
        long first = state.start();
        state.bind("A");
        check(state.accepts(first, "A", false), "current main task is accepted");
        check(!state.accepts(first, "B", false), "other conversations are excluded");
        check(!state.accepts(first, "A", true), "subagent tasks are excluded");
        state.bind("B");
        check(!state.accepts(first, "A", false), "old target is excluded after switch");
        state.bind(null);
        check(!state.accepts(first, "B", false), "unknown target accepts nothing");
        state.bind("A");
        state.stop();
        check(!state.accepts(first, "A", false), "stop rejects callbacks");
        long second = state.start();
        state.bind("A");
        check(!state.accepts(first, "A", false), "restart rejects old listener generation");
        check(state.accepts(second, "A", false), "new generation is accepted");
        for (int i = 0; i < 205; i++) state.append("event-" + i);
        check(state.size() == 200, "event retention is bounded");
        check(!state.text().contains("  event-4\n"), "oldest records are evicted");
        check(state.text().contains("  event-204"), "latest record is retained");
        System.out.println("PASS: 12 observation lifecycle/filter/retention checks");
    }

    private static void check(boolean condition, String explanation) {
        if (!condition) throw new AssertionError(explanation);
    }
}
