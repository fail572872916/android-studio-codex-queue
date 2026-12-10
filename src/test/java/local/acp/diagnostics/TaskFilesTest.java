package local.acp.diagnostics;

import com.google.studiobot.ui.api.*;
import com.google.studiobot.host.trajectory.ChatInteractionServiceImpl;
import com.google.studiobot.agentsdk.conversations.ConversationManager;
import com.google.studiobot.controller.TrajectoryRequestEventBus;
import com.google.studiobot.agentsdk.trajectory.UserQueryStep.UserQueryPayload.Reference;
import com.google.studiobot.agentsdk.acp.BaseAcpSessionHandler;
import com.agentclientprotocol.client.ClientSession;
import com.agentclientprotocol.model.ContentBlock;
import com.intellij.openapi.project.Project;
import kotlin.Pair;
import kotlin.coroutines.*;
import javax.swing.*;
import javax.imageio.ImageIO;
import java.awt.Component;
import java.awt.Container;
import java.awt.datatransfer.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TaskFilesTest {
    static int checks;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    static final String ID="existing-chat-1", PROMPT="比较这两份文件。\n只描述差异。";
    static final SingleSubmissionState.Guard READY=new SingleSubmissionState.Guard(true,true,true,true,ID,ID,"codex-acp","codex-acp","READY",true);
    static final long T=SerialQueueState.QUIET_NANOS;
    static final Continuation<Object> CONT=new Continuation<>(){public CoroutineContext getContext(){return EmptyCoroutineContext.INSTANCE;}public void resumeWith(Object x){throw new AssertionError("no live call expected");}};
    static <T> T proxy(Class<T> type,InvocationHandler h){return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class[]{type},h));}
    static <T extends Component> List<T> children(Container root,Class<T> type){var out=new ArrayList<T>();for(var c:root.getComponents()){if(type.isInstance(c))out.add(type.cast(c));if(c instanceof Container child)out.addAll(children(child,type));}return out;}
    static JButton removeButton(QueuePanelView v,Path path){return children(v.attachments,JButton.class).stream().filter(b->("移除草稿附件："+path).equals(b.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();}
    static void layout(Container p){p.doLayout();for(var c:p.getComponents())if(c instanceof Container child)layout(child);}
    static void overflow(List<Path> files){
        var v=new QueuePanelView();v.setCompose(true,true);v.input.setText(PROMPT);check(v.addFiles(files),"add eight including duplicate basenames");
        var names=children(v.attachments,JLabel.class).stream().map(JLabel::getText).toList();
        check(names.size()==2&&new HashSet<>(names).size()==2&&names.stream().allMatch(s->s.endsWith("Main.kt")),"two visible same-name attachments identify their directories");
        check(v.attachments.more.getText().equals("+6"),"overflow communicates exact hidden count");
        int compactHeight=v.attachments.getPreferredSize().height;v.attachments.more.doClick(0);
        check(children(v.attachments,JLabel.class).size()==8&&v.attachments.getPreferredSize().height<=compactHeight*2+4,"expanded list exposes every file without taking more than two rows");
        v.attachments.setSize(240,v.attachments.getPreferredSize().height);layout(v.attachments);
        var sc=children(v.attachments,JScrollPane.class).get(0);var last=removeButton(v,files.get(7));
        var rect=SwingUtilities.convertRectangle(last.getParent(),last.getBounds(),sc.getViewport().getView());
        check(rect.width>0&&rect.x>=0&&rect.x+rect.width<=sc.getViewport().getExtentSize().width&&sc.getVerticalScrollBar().isVisible(),"last remove control fits within narrow viewport horizontally even for long names");
        v.setCompose(false,true);last.doClick(0);check(v.draftFiles().equals(files),"locked draft cannot detach a file");v.setCompose(true,true);
        removeButton(v,files.get(1)).doClick(0);check(v.draftFiles().size()==7&&v.draftFiles().contains(files.get(0))&&!v.draftFiles().contains(files.get(1))&&Files.exists(files.get(1)),"same-name removal drops only chosen reference, never the original file");
        removeButton(v,files.get(7)).doClick(0);v.attachments.more.doClick(0);
        var q=new SerialQueueState(new AtomicBoolean());check(v.stageDraft(q)==null&&q.pendingCount()==1&&q.prompt(1).equals(PROMPT)&&!q.detail(1).contains(files.get(7).toString())&&!q.detail(1).contains(files.get(1).toString())&&q.detail(1).contains(files.get(6).toString()),"hidden references survive collapse and only remaining files accompany the original text");
        check(!v.attachments.isVisible()&&v.addFiles(files)&&v.attachments.more.getText().equals("+6"),"next draft starts collapsed");
    }
    static Transferable fileCopy(List<Path> files){return new Transferable(){
        public DataFlavor[] getTransferDataFlavors(){return new DataFlavor[]{DataFlavor.stringFlavor,DataFlavor.javaFileListFlavor};}
        public boolean isDataFlavorSupported(DataFlavor f){return List.of(getTransferDataFlavors()).contains(f);}
        public Object getTransferData(DataFlavor f)throws UnsupportedFlavorException{if(f.equals(DataFlavor.stringFlavor))return "unwanted text flavor";if(f.equals(DataFlavor.javaFileListFlavor))return files.stream().map(Path::toFile).toList();throw new UnsupportedFlavorException(f);}
    };}
    static void composer(List<Path> paths,SerialQueueState q){
        var v=new QueuePanelView();v.setCompose(true,true);v.setBatchAllowed(true);
        var tr=v.input.getTransferHandler();var fs=new TransferHandler.TransferSupport(v.input,fileCopy(paths));
        check(tr.canImport(fs)&&tr.importData(fs),"file paste accepted");
        check(v.draftFiles().equals(paths)&&v.input.getText().isEmpty()&&q.size()==0&&!v.addTask.isEnabled(),"pasting Explorer files alone neither pastes paths as text nor enqueues");
        check(v.stageDraft(q)!=null&&v.draftFiles().size()==2,"rejected empty instruction retains all attachments");
        check(!v.batch.isEnabled()&&v.batch.getToolTipText()!=null,"attachments cannot be split across tasks by bulk add");
        check(tr.importData(v.input,new StringSelection(PROMPT))&&v.input.getText().equals(PROMPT),"ordinary multiline paste still fills the same draft");
        check(tr.importData(v.input,fileCopy(paths))&&v.draftFiles().equals(paths)&&v.input.getText().equals(PROMPT),"repeated paste via legacy action deduplicates and retains description");
        check(!v.addFiles(List.of(paths.get(0).getParent()))&&v.draftFiles().equals(paths),"directory refused atomically");
        removeButton(v,paths.get(1)).doClick(0);check(v.draftFiles().equals(List.of(paths.get(0)))&&v.input.getText().equals(PROMPT),"remove only selected file");
        check(v.addFiles(List.of(paths.get(1)))&&v.draftFiles().equals(paths),"chooser and paste merge into same selection");
        check(v.stageDraft(q)==null&&v.input.getText().isEmpty()&&v.draftFiles().isEmpty()&&v.batch.isEnabled(),"successful add clears this one draft");
        v.input.setText("只回复收到");check(v.stageDraft(q)==null&&q.size()==2&&!q.reserved(),"next plain draft is independent");
        v.rows(q.rows());check(v.model.get(0).preview().contains("2 个文件")&&!v.model.get(1).preview().contains("个文件"),"attachment count belongs to correct waiting row");
        check(q.detail(1).contains(PROMPT)&&paths.stream().allMatch(p->q.detail(1).contains(p.toString()))&&!q.detail(2).contains("附件"),"only first task detail includes full paths");
        check(!q.summary().contains(paths.get(0).getFileName().toString())&&!q.summary().contains(PROMPT),"diagnostics redact description and attachments");
    }
    static Transferable screenshot(BufferedImage pixels) {
        return new Transferable() {
            public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.imageFlavor}; }
            public boolean isDataFlavorSupported(DataFlavor flavor) { return DataFlavor.imageFlavor.equals(flavor); }
            public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor);
                return pixels;
            }
        };
    }
    static void clipboardImages(Path directory, List<Path> files) throws Exception {
        var pixels = new BufferedImage(12, 9, BufferedImage.TYPE_INT_ARGB);
        int original = 0x80C715BC;
        pixels.setRGB(6, 4, original);
        var image = screenshot(pixels);
        var clipboard = new java.util.concurrent.atomic.AtomicReference<Transferable>(image);
        var input = new AttachmentTextArea(2, 20) {
            @Override Transferable readClipboard() { return clipboard.get(); }
        };
        var attached = new ArrayList<Path>();
        input.configurePaste(attached::addAll, s -> {}, () -> directory);
        var provider = new java.util.concurrent.atomic.AtomicReference<com.intellij.ide.PasteProvider>();
        input.uiDataSnapshot(proxy(com.intellij.openapi.actionSystem.DataSink.class, (p,m,a) -> {
            if (a[0] == com.intellij.openapi.actionSystem.PlatformDataKeys.PASTE_PROVIDER) provider.set((com.intellij.ide.PasteProvider)a[1]);
            return null;
        }));
        var ctx = com.intellij.openapi.actionSystem.DataContext.EMPTY_CONTEXT;
        check(provider.get().isPasteEnabled(ctx), "IDE Paste is enabled for the focused attachment field");
        provider.get().performPaste(ctx);
        check(attached.size()==1 && ImageIO.read(attached.getFirst().toFile()).getRGB(6,4)==original, "IDE paste provider attaches the image exactly once");
        ClipboardImages.discard(attached.getFirst());
        clipboard.set(new StringSelection("replacement"));
        input.setText("old"); input.selectAll();
        var key = KeyStroke.getKeyStroke(System.getProperty("os.name", "").startsWith("Mac") ? "meta V" : "ctrl V");
        input.getActionMap().get(input.getInputMap().get(key)).actionPerformed(new java.awt.event.ActionEvent(input,0,"paste"));
        check(input.getText().equals("replacement") && attached.size()==1, "focused platform shortcut pastes text at the selection exactly once");
        input.setEnabled(false); clipboard.set(image); provider.get().performPaste(ctx);
        check(!provider.get().isPasteEnabled(ctx) && attached.size()==1, "disabled draft refuses IDE paste");
        var queue = new SerialQueueState(new AtomicBoolean());
        var view = new QueuePanelView();
        view.clipboardDirectory = directory;
        view.setCompose(true, true);
        view.input.setText(PROMPT);
        var handler = view.input.getTransferHandler();
        var support = new TransferHandler.TransferSupport(view.input, image);
        check(handler.canImport(support) && handler.importData(support), "image-only clipboard is accepted by the new-task composer");
        Path first = view.draftFiles().getFirst();
        check(view.input.getText().equals(PROMPT) && queue.size() == 0 && view.stageDraft(queue) == null,
                "pasting an image preserves the instruction and only enqueues on request");

        pixels.setRGB(6, 4, 0xFF227788);
        var restored = SerialQueueState.restore(queue.snapshot("", List.of(), true, true));
        var editor = new TaskEditorPanel(restored.editable(1), directory.getParent(), directory);
        check(editor.instruction.getTransferHandler().importData(editor.instruction, image), "editing a waiting task accepts clipboard image via Swing paste");
        Path second = editor.files().getLast();
        check(!first.equals(second) && ImageIO.read(first.toFile()).getRGB(6, 4) == original &&
                ImageIO.read(second.toFile()).getRGB(6, 4) == 0xFF227788,
                "separate pastes preserve each original pixel snapshot, including alpha, after queue restore");
        check(restored.update(1, editor.instruction.getText(), editor.files()) == null &&
                restored.editable(1).files().equals(List.of(first, second)), "saving the edit keeps both PNG attachments on the original task");
        check(view.addFiles(files) && !handler.importData(view.input, image) && view.draftFiles().equals(files),
                "a ninth attachment is rejected without changing the draft");
        try (var cached = Files.list(directory)) {
            check(cached.count() == 2, "a rejected paste leaves no extra cached file");
        }
        sdkPayload(restored.editable(1).files());
    }
    static void sdkPayload(List<Path> paths)throws Exception{
        // Real host reference formatter and real ACP block encoder; no IDE window, Agent or network.
        Project project=proxy(Project.class,(p,m,a)->{
            if(m.getName().equals("getService")&&a[0]==ConversationManager.class)return proxy(ConversationManager.class,(o,k,v)->{throw new AssertionError(k);});
            if(m.getName().equals("getService")&&a[0]==TrajectoryRequestEventBus.class)return new TrajectoryRequestEventBus((Project)p);
            throw new AssertionError(m);
        });
        var impl=new ChatInteractionServiceImpl(project,EmptyCoroutineContext.INSTANCE,s->null,c->null);
        var append=impl.getClass().getDeclaredMethod("addFileReferenceToQuery",String.class,Path.class);append.setAccessible(true);
        var refs=new ArrayList<Reference>();String text=PROMPT;
        for(Path p:paths){var pair=(Pair<?,?>)append.invoke(impl,text,p);text=(String)pair.getFirst();var ref=(Reference)pair.getSecond();refs.add(ref);
            check(ref.getCategory().name().equals("FILES")&&ref.getDetailedName().equals(p.toString())&&text.substring(ref.getTextRangeStart(),ref.getTextRangeEnd()).equals(ref.getShortName()),"native host builds a FILES mention with exact full path");}
        // The absolute-path, no-blob branch of this build's synchronous formatter needs no session/handler services.
        var encode=BaseAcpSessionHandler.class.getDeclaredMethod("buildContentBlocks$suspendImpl",BaseAcpSessionHandler.class,String.class,List.class,List.class,ClientSession.class,Continuation.class);
        encode.setAccessible(true);var blocks=(List<?>)encode.invoke(null,null,text,List.of(),refs,null,CONT);
        check(blocks.size()==1+paths.size()&&blocks.get(0) instanceof ContentBlock.Text t&&t.getText().startsWith(PROMPT),"native ACP message has one instruction plus both attachments");
        for(int i=0;i<paths.size();i++){var b=(ContentBlock.ResourceLink)blocks.get(i+1);check(Path.of(java.net.URI.create(b.getUri())).equals(paths.get(i)),"resource URI round-trips including Chinese names and spaces");}
    }
    static void dispatch(List<Path> paths,SerialQueueState q)throws Exception{
        check(q.move(2,-1)&&q.begin(READY)==null&&q.takeNext(READY,0)==null,"reorder and arm");
        var calls=new ArrayList<String>();var svc=proxy(ChatInteractionService.class,(o,m,a)->{
            calls.add(m.getName());boolean with=m.getName().equals("submitQueryInToolWindow");
            check(a[3] instanceof ConversationTarget.Existing e&&e.getConversationId().equals(ID),"native request targets locked existing conversation");
            check(a[0].equals(with?PROMPT:"只回复收到")&&a[2].equals(with?paths:List.of())&&((List<?>)a[1]).isEmpty(),"one native call carries exactly its own text and files");return Boolean.TRUE;});
        var plain=q.takeNext(READY,T);check(plain.id()==2&&plain.files().isEmpty()&&q.invoked(plain),"reordered plain task has no inherited attachments");TaskFiles.submit(svc,plain,CONT);
        q.apiSuccess(plain,ID);q.started(plain,ID);q.finished(plain,ID,false);q.takeNext(READY,2*T);
        var item=q.takeNext(READY,3*T);check(item.id()==1&&item.files().equals(paths),"attachment task retains order and paths after reorder");
        var last=paths.get(1);Files.delete(last);check(!TaskFiles.available(item.files())&&q.holdUnavailableFiles(item)&&q.paused()&&!q.hasInvokedCurrent()&&q.pendingCount()==1,"missing file pauses before native invocation and puts whole item back");
        Files.writeString(last,"restored");check(q.takeNext(READY,4*T)==null&&q.takeNext(READY,9*T)==null&&calls.size()==1,"restoring file alone cannot dispatch");
        check(q.resume(READY)==null&&q.takeNext(READY,10*T)==null,"explicit resume preserves quiet interval");item=q.takeNext(READY,11*T);
        check(item.files().equals(paths)&&TaskFiles.available(item.files())&&q.invoked(item)&&!q.invoked(item),"restored task invokes once with original selection");TaskFiles.submit(svc,item,CONT);
        check(calls.equals(List.of("submitQueryWithPayloadsInToolWindow","submitQueryInToolWindow")),"two items produce exactly two native requests");
    }
    static void previews(Path dir,List<Path> files)throws Exception{
        Path png=dir.resolve("preview.PNG"), invalid=dir.resolve("broken.jpg");
        try {
            ImageIO.write(new BufferedImage(600,300,BufferedImage.TYPE_INT_ARGB),"png",png.toFile());
            Files.writeString(invalid,"invalid image");check(AttachmentThumbnail.read(invalid)==null,"invalid image is not decoded");
            var ready=new java.util.concurrent.CountDownLatch(2);var draft=new QueuePanelView[1];
            SwingUtilities.invokeAndWait(()->{
                var v=draft[0]=new QueuePanelView();v.setCompose(true,true);v.addFiles(files);v.addFiles(List.of(png));
                var editor=new TaskEditorPanel(new SerialQueueState.EditableTask(1,"inspect",List.of(png)),dir,dir);
                for(var attachments:List.of(v.attachments,editor.attachments)){
                    var label=children(attachments,JButton.class).stream().filter(l->("打开图片："+png).equals(l.getToolTipText())).findFirst().orElseThrow();
                    label.addPropertyChangeListener("icon",e->{var icon=(Icon)e.getNewValue();if(icon.getIconWidth()==72&&icon.getIconHeight()==36)ready.countDown();});
                }
            });
            check(ready.await(8,java.util.concurrent.TimeUnit.SECONDS),"new draft (third attachment) and task editor both render the scaled preview");
            SwingUtilities.invokeAndWait(()->{
                var opened=new ArrayList<Path>();var removed=new ArrayList<Path>();
                var panel=new DraftAttachments(removed::add,opened::add);
                panel.setEditable(true);panel.showFiles(List.of(png));
                var open=children(panel,JButton.class).stream().filter(b->("打开图片："+png).equals(b.getToolTipText())).findFirst().orElseThrow();
                open.doClick(0);check(opened.equals(List.of(png))&&removed.isEmpty(),"image button opens the exact attachment without removing it");
                panel.setEditable(false);open.doClick(0);
                check(opened.size()==2&&removed.isEmpty(),"image remains openable when editing is disabled");
                panel.setEditable(true);children(panel,JButton.class).stream().filter(b->("从草稿移除："+png).equals(b.getToolTipText())).findFirst().orElseThrow().doClick(0);
                check(removed.equals(List.of(png))&&opened.size()==2,"remove button does not open image");
            });
            SwingUtilities.invokeAndWait(()->{removeButton(draft[0],png).doClick(0);check(draft[0].draftFiles().equals(files)&&Files.exists(png),"preview removal preserves original file and other attachments");});
        } finally {Files.deleteIfExists(png);Files.deleteIfExists(invalid);}
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("acp-files-test");var created=new ArrayList<Path>();
        try{for(int i=0;i<TaskFiles.MAX+1;i++)created.add(Files.writeString(dir.resolve("对照 "+i+".txt"),"fixture "+i));
            var paths=List.copyOf(created.subList(0,2));var max=TaskFiles.merge(List.of(),created.subList(0,8));try{TaskFiles.merge(max,created.subList(8,9));throw new AssertionError("over limit accepted");}catch(IllegalArgumentException expected){check(max.size()==8,"ninth file cannot alter selection");}
            var same=new ArrayList<Path>();try{for(String parent:List.of("main","test")){Path folder=Files.createDirectory(dir.resolve(parent));same.add(folder);same.add(Files.writeString(folder.resolve("Main.kt"),"fixture"));}var longFile=Files.writeString(dir.resolve("a-very-long-filename-that-will-not-fit-in-a-narrow-tool-window.txt"),"fixture");same.add(longFile);var eight=new ArrayList<Path>(List.of(same.get(1),same.get(3)));eight.addAll(created.subList(0,5));eight.add(longFile);SwingUtilities.invokeAndWait(()->overflow(eight));}finally{for(int i=same.size()-1;i>=0;i--)Files.deleteIfExists(same.get(i));}
            previews(dir,paths);
            var q=new SerialQueueState(new AtomicBoolean());SwingUtilities.invokeAndWait(()->composer(paths,q));dispatch(paths,q);sdkPayload(paths);
            Path clipboard = Files.createDirectory(dir.resolve("clipboard"));
            try {
                SwingUtilities.invokeAndWait(() -> {
                    try { clipboardImages(clipboard, max); }
                    catch (Exception error) { throw new AssertionError(error); }
                });
            } finally {
                try (var cached = Files.list(clipboard)) {
                    for (var image : cached.toList()) Files.deleteIfExists(image);
                }
                Files.delete(clipboard);
            }
            System.out.println("TaskFilesTest: "+checks+" checks passed (composer, queue, native reference and ACP encoding)");
        }finally{for(var p:created)Files.deleteIfExists(p);Files.deleteIfExists(dir);}
    }
}
