package local.acp.diagnostics;

import java.awt.*;
import static local.acp.diagnostics.SerialQueueState.Focus.*;

// Uses real AWT owner chains on the local Windows JBR. None of these windows is shown.
public final class WindowOwnerTest {
    public static void main(String[] args) throws Exception {
        EventQueue.invokeAndWait(() -> {
            Frame original=new Frame(), other=new Frame();
            try {
                Dialog settings=new Dialog(original), nested=new Dialog(settings), foreign=new Dialog(other);
                if (WindowScope.focus(original,original)!=BOUND || WindowScope.focus(nested,original)!=BOUND
                    || WindowScope.focus(other,original)!=UNBOUND_WINDOW || WindowScope.focus(foreign,original)!=UNBOUND_WINDOW
                    || WindowScope.focus(null,original)!=NO_ACTIVE_WINDOW || WindowScope.focus(original,null)!=UNBOUND_WINDOW)
                    throw new AssertionError("wrong foreground window classification");
            } finally { original.dispose();other.dispose(); }
        });
        System.out.println("WindowOwnerTest: 6 checks passed");
    }
}
