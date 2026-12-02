package local.acp.diagnostics;

import java.awt.Window;
import static local.acp.diagnostics.SerialQueueState.Focus;

/** AWT also reports null while windows activate. Neither null nor a foreign frame proves project closure. */
final class WindowScope {
    private WindowScope() {}
    static Focus focus(Window active, Window projectFrame) {
        if (active == null) return Focus.NO_ACTIVE_WINDOW;
        for (Window w = active; w != null; w = w.getOwner()) if (w == projectFrame) return Focus.BOUND;
        return Focus.UNBOUND_WINDOW;
    }
}
