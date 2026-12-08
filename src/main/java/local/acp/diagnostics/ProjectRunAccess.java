package local.acp.diagnostics;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

/** An opt-in belongs to this panel, this open project and its window. Nothing is persisted. */
final class ProjectRunAccess {
    static boolean supportsBuild(String build) {
        return "AI-262.10968.63.2623.17021952".equals(build) || "AI-262.10968.63.2623.17128235".equals(build);
    }
    private final AtomicReference<ProjectRunAccess> owner;
    private Path root;
    private Object frame;

    ProjectRunAccess(AtomicReference<ProjectRunAccess> owner) { this.owner = owner; }

    static Path path(String value) {
        if (value == null || value.isBlank()) return null;
        try { var p = Path.of(value); return p.isAbsolute() ? p.normalize() : null; }
        catch (InvalidPathException e) { return null; }
    }

    boolean enable(String build, String confirmed, String current, Object currentFrame, boolean trusted, boolean layoutOK) {
        Path chosen = path(confirmed);
        if (!supportsBuild(build) || !trusted || !layoutOK || chosen == null || !chosen.equals(path(current))
                || currentFrame == null || !owner.compareAndSet(null, this)) return false;
        root = chosen;
        frame = currentFrame;
        return true;
    }

    boolean enabled() { return owner.get() == this; }
    boolean allows(String current, Object currentFrame) {
        return enabled() && frame == currentFrame && root.equals(path(current));
    }
    void disable() { owner.compareAndSet(this, null); frame = null; root = null; }
}
