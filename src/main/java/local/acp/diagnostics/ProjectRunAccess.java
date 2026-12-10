package local.acp.diagnostics;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

/** An opt-in belongs to this panel, this open project and its window. Nothing is persisted. */
final class ProjectRunAccess {
    static boolean supportsBuild(String build) {
        return "AI-262.10968.63.2623.17021952".equals(build) || "AI-262.10968.63.2623.17128235".equals(build);
    }
    // Each activation has its own identity, even if the same panel enables again.
    record Claim(ProjectRunAccess access, Path root, Object frame) {
        String projectName() { return access.projectName; }
    }

    private final AtomicReference<Claim> owner;
    private final String projectName;
    private final Runnable relinquish;

    ProjectRunAccess(AtomicReference<Claim> owner, String projectName, Runnable relinquish) {
        this.owner = owner;
        this.projectName = projectName;
        this.relinquish = relinquish;
    }

    static Path path(String value) {
        if (value == null || value.isBlank()) return null;
        try { var p = Path.of(value); return p.isAbsolute() ? p.normalize() : null; }
        catch (InvalidPathException e) { return null; }
    }

    // Enable/handoff runs on the EDT after the destination session has been revalidated and armed.
    boolean enable(String build, String confirmed, String current, Object currentFrame, boolean trusted,
                   boolean layoutOK, Claim confirmedOwner) {
        Path chosen = path(confirmed);
        if (!supportsBuild(build) || !trusted || !layoutOK || chosen == null || !chosen.equals(path(current))
                || currentFrame == null) return false;
        Claim previous = owner.get();
        if (previous != null) {
            if (previous != confirmedOwner || previous.access() == this) return false;
            previous.access().relinquish.run();
        }
        return owner.compareAndSet(null, new Claim(this, chosen, currentFrame));
    }

    boolean enabled() { return owns(owner.get()); }
    private boolean owns(Claim claim) { return claim != null && claim.access() == this; }
    boolean allows(String current, Object currentFrame) {
        Claim claim = owner.get();
        return owns(claim) && claim.frame() == currentFrame && claim.root().equals(path(current));
    }
    void disable() {
        Claim claim = owner.get();
        if (owns(claim)) owner.compareAndSet(claim, null);
    }
}
