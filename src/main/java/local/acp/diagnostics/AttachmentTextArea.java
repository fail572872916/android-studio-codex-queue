package local.acp.diagnostics;

import com.intellij.ide.PasteProvider;
import com.intellij.openapi.actionSystem.*;
import javax.swing.*;
import javax.swing.text.DefaultEditorKit;
import java.awt.Toolkit;
import java.awt.datatransfer.Transferable;
import java.awt.event.*;
import java.nio.file.Path;
import java.util.List;
import java.util.function.*;

/** The IDE Paste action and the focused Swing shortcut must reach the same attachment importer. */
class AttachmentTextArea extends JTextArea implements UiDataProvider, PasteProvider {
    private Consumer<String> notice;

    AttachmentTextArea(int rows, int columns) { super(rows, columns); }

    void configurePaste(Predicate<List<Path>> add, Consumer<String> feedback, Supplier<Path> directory) {
        notice = feedback;
        setToolTipText(ClipboardImages.PASTE_HINT);
        setTransferHandler(new FilePasteHandler(getTransferHandler(), add, feedback, directory));
        var action = new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { paste(); }
        };
        int menuMask = System.getProperty("os.name", "").startsWith("Mac") ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
        getActionMap().put(DefaultEditorKit.pasteAction, action);
        var key = KeyStroke.getKeyStroke(KeyEvent.VK_V, menuMask);
        getInputMap().put(key, DefaultEditorKit.pasteAction);
        // The host's editor-paste shortcut can take precedence over Swing and $Paste.
        // A component-local IDE action takes precedence only while this text area has focus.
        if (com.intellij.openapi.application.ApplicationManager.getApplication() != null) {
            new com.intellij.openapi.project.DumbAwareAction("粘贴") {
                { setEnabledInModalContext(true); }
                @Override public void actionPerformed(AnActionEvent event) { paste(); }
                @Override public ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.EDT; }
                @Override public void update(AnActionEvent event) { event.getPresentation().setEnabled(isFocusOwner() && isEnabled() && isEditable()); }
            }.registerCustomShortcutSet(new CustomShortcutSet(key), this);
        }
    }

    Transferable readClipboard() { return Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null); }

    @Override public void paste() {
        if (notice == null) { super.paste(); return; }
        if (!isEnabled() || !isEditable()) return;
        try {
            var data = readClipboard();
            var handler = getTransferHandler();
            if (data == null || !handler.canImport(this, data.getTransferDataFlavors())) {
                notice.accept("剪贴板中没有可粘贴的文字、图片或文件。");
                return;
            }
            handler.importData(this, data);
        } catch (IllegalStateException | SecurityException ex) {
            notice.accept("暂时无法读取系统剪贴板，请再试一次。");
        }
    }

    @Override public void uiDataSnapshot(DataSink sink) { sink.set(PlatformDataKeys.PASTE_PROVIDER, this); }
    @Override public ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.EDT; }
    @Override public boolean isPastePossible(DataContext context) { return isEnabled() && isEditable(); }
    @Override public boolean isPasteEnabled(DataContext context) { return isPastePossible(context); }
    @Override public void performPaste(DataContext context) { paste(); }
}
