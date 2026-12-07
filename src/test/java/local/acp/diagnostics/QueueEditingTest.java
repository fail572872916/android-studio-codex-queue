package local.acp.diagnostics;

import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.*;

public final class QueueEditingTest {
    private static int checks;
    private static final long T = SerialQueueState.QUIET_NANOS;
    private static void check(boolean value, String why) { if (!value) throw new AssertionError(why); checks++; }

    private static void verify(Path first, Path second, SingleSubmissionState.Guard ready) {
        var q = new SerialQueueState(new AtomicBoolean());
        q.add("原始说明", List.of(first)); q.add("第二项"); q.move(2,-1);
        check(q.update(1,"修改后的说明\n第二行",List.of(second))==null, "pending task can change text and files");
        check(q.rows().stream().map(SerialQueueState.Row::id).toList().equals(List.of(2L,1L))
                && q.editable(1).files().equals(List.of(second)), "edit preserves task ID and execution position");
        String saved = q.detail(1);
        check(q.update(1," ",List.of())!=null && q.update(1,"x".repeat(16001),List.of())!=null
                && q.update(1,"oversize files",java.util.Collections.nCopies(9,first))!=null
                && saved.equals(q.detail(1)), "invalid edits leave original task intact");
        var full = new SerialQueueState(new AtomicBoolean());
        for (int i=0;i<SerialQueueState.MAX_TASKS;i++) full.add("item " + i);
        check(full.update(1,"edited at capacity",List.of())==null && full.size()==100, "editing does not need an extra queue slot");

        var composer = new QueuePanelView(); composer.setCompose(true,true);
        composer.input.setText("保留的新建任务草稿"); composer.addFiles(List.of(first));
        var edits = new AtomicInteger(); composer.onDraftChanged(edits::incrementAndGet);
        var editor = new TaskEditorPanel(q.editable(1), first.getParent(), null);
        editor.instruction.setText("尚未保存的编辑"); editor.removeFile(second); editor.addFiles(List.of(first));
        check(q.detail(1).equals(saved) && composer.input.getText().equals("保留的新建任务草稿")
                && composer.draftFiles().equals(List.of(first)), "cancelled editor never changes queue or independent composer draft");
        check(q.update(1,editor.instruction.getText(),editor.files())==null
                && q.editable(1).files().equals(List.of(first)), "saving editor applies text and selected references together");
        check(!editor.addFiles(List.of(first.getParent())) && editor.files().equals(List.of(first)), "invalid attachment addition is atomic");
        composer.input.append("\n新增"); composer.clearDraftFiles();
        check(edits.get()>=2, "text and attachment changes both trigger workspace saves");
        composer.rows(q.rows()); composer.waiting.setSelectedIndex(0);
        check(composer.edit.isEnabled(), "selected pending task exposes edit action");
        var invoked = new AtomicInteger(); composer.edit.addActionListener(e->invoked.incrementAndGet());
        composer.waiting.setSize(300,100);
        var bounds = composer.waiting.getCellBounds(0,0);
        composer.waiting.dispatchEvent(new MouseEvent(composer.waiting,MouseEvent.MOUSE_CLICKED,System.currentTimeMillis(),
                InputEvent.BUTTON1_DOWN_MASK, bounds.x+4,bounds.y+4,2,false,MouseEvent.BUTTON1));
        check(invoked.get()==1, "double-click edits the selected pending task");
        composer.setCompose(false,true);
        check(!composer.edit.isEnabled() && composer.detail.isEnabled(), "halted queue remains readable but cannot be edited");

        check(q.begin(ready)==null && q.takeNext(ready,0)==null, "arm edited queue");
        var active=q.takeNext(ready,T); q.invoked(active);
        check(q.update(active.id(),"cannot change active",List.of())!=null && q.editable(active.id())==null,
                "already dispatched tasks cannot be edited");
        q.apiSuccess(active,"chat");q.started(active,"chat");q.finished(active,"chat",false);
        q.takeNext(ready,2*T);var updated=q.takeNext(ready,3*T);
        check(updated.id()==1 && updated.prompt().equals("尚未保存的编辑") && updated.files().equals(List.of(first)),
                "dispatch uses the saved edit and its exact attachments");
        q.halt("test halt");
        check(q.update(1,"late edit",List.of())!=null, "state loss while an editor is open rejects its save");
    }

    public static void main(String[] args) throws Exception {
        var directory=Files.createTempDirectory("queue-editor-");
        Path first=Files.writeString(directory.resolve("第一份.txt"),"a"), second=Files.writeString(directory.resolve("第二份.txt"),"b");
        try {
            for (var agent : NativeAgent.values()) {
                var ready = new SingleSubmissionState.Guard(true,true,true,true,"chat","chat",agent.id,agent.id,"READY",true);
                SwingUtilities.invokeAndWait(()->verify(first,second,ready));
            }
        }
        finally { Files.deleteIfExists(first); Files.deleteIfExists(second); Files.deleteIfExists(directory); }
        System.out.println("QueueEditingTest: " + checks + " checks passed (pending edits, draft isolation and Swing actions)");
    }
}
