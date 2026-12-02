package local.acp.diagnostics;

import com.intellij.openapi.actionSystem.*;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindowManager;
import java.util.function.Consumer;

public final class QuickAddAction extends DumbAwareAction {
    public ActionUpdateThread getActionUpdateThread(){return ActionUpdateThread.BGT;}
    public void update(AnActionEvent e){e.getPresentation().setEnabled(e.getProject()!=null);}
    public void actionPerformed(AnActionEvent e){openPanel(e.getProject(),panel->panel.input.requestFocusInWindow());}

    // Always activate the tool window belonging to the originating project, including on first use.
    static void openPanel(Project p, Consumer<QueuePanelView> whenReady){
        if(p==null||p.isDisposed())return;
        var w=ToolWindowManager.getInstance(p).getToolWindow("Codex 队列");if(w!=null&&!w.isDisposed())w.activate(()->{
            if(p.isDisposed()||w.isDisposed())return;
            var c=w.getContentManager().getSelectedContent();if(c!=null && c.getComponent() instanceof QueuePanelView panel)whenReady.accept(panel);
        });
    }
}
