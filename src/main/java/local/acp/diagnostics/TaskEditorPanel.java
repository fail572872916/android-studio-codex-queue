package local.acp.diagnostics;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.swing.*;

/** Separate editor so cancelling an edit never overwrites the new-task draft. */
final class TaskEditorPanel extends JPanel {
    final AttachmentTextArea instruction = new AttachmentTextArea(7, 36);
    final JButton chooseFiles = new JButton("添加文件…");
    final DraftAttachments attachments = new DraftAttachments(this::removeFile);
    final JLabel feedback = new JLabel();
    private List<Path> files;

    TaskEditorPanel(SerialQueueState.EditableTask task, Path chooserRoot, Path clipboardDirectory) {
        super(new BorderLayout(0, 8));
        files = List.copyOf(task.files());
        instruction.setLineWrap(true);
        instruction.setWrapStyleWord(true);
        instruction.setText(task.prompt());
        instruction.setCaretPosition(0);
        instruction.getAccessibleContext().setAccessibleName("编辑等待任务：任务说明");
        instruction.configurePaste(this::addFiles, this::notice, () -> clipboardDirectory);
        add(new JLabel("保存后保留原编号和顺序；原来的新建任务草稿不受影响。"), BorderLayout.NORTH);
        var scroll = new JScrollPane(instruction);
        scroll.setPreferredSize(new Dimension(440, 160));
        add(scroll);
        var lower = new JPanel(new BorderLayout(0, 6));
        lower.add(attachments, BorderLayout.NORTH);
        var paste = new JButton("粘贴");
        paste.setToolTipText(ClipboardImages.PASTE_HINT);
        paste.addActionListener(e -> { instruction.paste(); instruction.requestFocusInWindow(); });
        var buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING, 4, 0));
        buttons.add(chooseFiles); buttons.add(paste); lower.add(buttons, BorderLayout.WEST);
        lower.add(feedback, BorderLayout.SOUTH);
        add(lower, BorderLayout.SOUTH);
        feedback.putClientProperty("html.disable", true);
        feedback.setVisible(false);
        attachments.setEditable(true);
        renderFiles();
        chooseFiles.addActionListener(event -> {
            var chooser = new JFileChooser(chooserRoot == null ? null : chooserRoot.toFile());
            chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
            chooser.setMultiSelectionEnabled(true);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
                addFiles(Arrays.stream(chooser.getSelectedFiles()).map(java.io.File::toPath).toList());
        });
    }

    List<Path> files() { return files; }

    boolean addFiles(List<Path> added) {
        try {
            files = TaskFiles.merge(files, added);
            renderFiles();
            notice("");
            return true;
        } catch (IllegalArgumentException | SecurityException error) {
            notice(error instanceof SecurityException ? "无法读取所选文件。" : error.getMessage());
            return false;
        }
    }

    void removeFile(Path path) {
        files = files.stream().filter(p -> !p.equals(path)).toList();
        renderFiles();
        notice("");
    }

    void notice(String text) {
        feedback.setText(text);
        feedback.setVisible(text != null && !text.isBlank());
    }

    private void renderFiles() {
        attachments.showFiles(files);
        chooseFiles.setEnabled(files.size() < TaskFiles.MAX);
    }
}
