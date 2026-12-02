package local.acp.diagnostics;

import com.intellij.openapi.actionSystem.*;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;

import java.nio.file.FileSystems;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Project-tree action. It edits the draft only, even if automatic delivery is enabled. */
public final class ProjectFilesAction extends DumbAwareAction {
    private final BiConsumer<Project, Consumer<QueuePanelView>> open;
    public ProjectFilesAction() { this(QuickAddAction::openPanel); }
    ProjectFilesAction(BiConsumer<Project, Consumer<QueuePanelView>> open) { this.open = open; }

    @Override public ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.BGT; }

    private static boolean localFiles(VirtualFile[] selected) {
        if (selected == null || selected.length == 0 || selected.length > TaskFiles.MAX) return false;
        for (var f : selected) {
            if (f == null || !f.isValid() || !f.isInLocalFileSystem() || f.isDirectory()) return false;
        }
        return true;
    }

    @Override public void update(AnActionEvent event) {
        updateMenu(event.getDataContext(), event.getPresentation());
    }
    void updateMenu(DataContext context, Presentation menu) {
        var project = context.getData(CommonDataKeys.PROJECT);
        var selected = context.getData(CommonDataKeys.VIRTUAL_FILE_ARRAY);
        if (project != null && !project.isDisposed() && selected != null && selected.length > TaskFiles.MAX) {
            menu.setVisible(true);
            menu.setEnabled(false);
            menu.setDescription("每条任务最多可附 " + TaskFiles.MAX + " 个文件。");
        } else {
            menu.setEnabledAndVisible(project != null && !project.isDisposed() && localFiles(selected));
            menu.setDescription("把所选文件带入当前项目的任务草稿，继续填写说明。");
        }
    }

    @Override public void actionPerformed(AnActionEvent event) {
        attachSelection(event.getDataContext());
    }
    void attachSelection(DataContext context) {
        var project = context.getData(CommonDataKeys.PROJECT);
        if (project == null || project.isDisposed()) return;
        var selected = context.getData(CommonDataKeys.VIRTUAL_FILE_ARRAY);
        if (!localFiles(selected)) return;
        // Activation can change the selection or focused project; never read the event in its callback.
        var paths = new ArrayList<Path>(selected.length);
        try {
            for (var f : selected) {
                Path path = f.toNioPath();
                if (!path.isAbsolute() || path.getFileSystem() != FileSystems.getDefault()) return;
                paths.add(path);
            }
        } catch (UnsupportedOperationException | InvalidPathException | SecurityException ex) { return; }
        List<Path> snapshot = List.copyOf(paths);
        open.accept(project, panel -> {
            if (project.isDisposed()) return;
            panel.addFiles(snapshot);
            if (panel.input.isEnabled()) panel.input.requestFocusInWindow();
        });
    }
}
