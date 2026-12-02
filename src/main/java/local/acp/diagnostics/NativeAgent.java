package local.acp.diagnostics;

enum NativeAgent {
    CODEX("codex-acp", "Codex ACP"), BUILT_IN("android-studio-agent-v2", "Built-in Agent");

    final String id, label;
    NativeAgent(String id, String label) { this.id = id; this.label = label; }

    static NativeAgent from(SingleSubmissionState.Guard g) {
        for (var agent : values())
            if (agent.id.equals(g.hostAgent()) && agent.id.equals(g.metadataAgent())) return agent;
        return null;
    }
}
