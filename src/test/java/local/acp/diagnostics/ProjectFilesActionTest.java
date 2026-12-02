package local.acp.diagnostics;

import com.intellij.openapi.actionSystem.*;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.local.CoreLocalFileSystem;
import com.intellij.openapi.vfs.local.CoreLocalVirtualFile;
import javax.swing.SwingUtilities;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Real SDK data keys, local virtual files, and Swing draft, with deferred tool-window activation. */
public final class ProjectFilesActionTest {
    static int checks;
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);checks++;}
    static Project project(AtomicBoolean closed){return (Project)Proxy.newProxyInstance(Project.class.getClassLoader(),new Class[]{Project.class},(proxy,m,a)->{
        if(m.getName().equals("isDisposed"))return closed.get();throw new AssertionError("Draft action requested project service: "+m.getName());});}
    static void verify(List<Path> files,Path dir) throws Exception {
        var fs=new CoreLocalFileSystem();var vf=files.stream().map(fs::findFileByNioFile).toArray(VirtualFile[]::new);
        var closed=new AtomicBoolean();Project first=project(closed),second=project(new AtomicBoolean());
        var host=new AtomicReference<>(first);var sel=new AtomicReference<VirtualFile[]>(new VirtualFile[]{vf[1],vf[0]});
        DataContext context=key->CommonDataKeys.PROJECT.is(key)?host.get():CommonDataKeys.VIRTUAL_FILE_ARRAY.is(key)?sel.get():null;
        var callbacks=new ArrayList<Runnable>();var editor=new QueuePanelView();var other=new QueuePanelView();editor.setCompose(true,true);other.setCompose(true,true);
        var q=new SerialQueueState(new AtomicBoolean());q.add("already waiting");
        editor.addTask.addActionListener(e->{if(editor.stageDraft(q)!=null)throw new AssertionError("unexpected refusal");});
        editor.input.setText("比较这两个文件\n保留已有说明");String description=editor.input.getText();
        editor.addFiles(List.of(files.get(2)));other.input.setText("另一个项目");
        var action=new ProjectFilesAction((p,ready)->callbacks.add(()->ready.accept(p==first?editor:other)));
        var menu=new Presentation();action.updateMenu(context,menu);check(menu.isEnabled()&&menu.isVisible(),"multi-selection is offered");
        action.attachSelection(context);check(callbacks.size()==1&&editor.draftFiles().size()==1,"activate before editing");
        sel.get()[0]=vf[3];host.set(second);callbacks.remove(0).run();
        var expected=List.of(files.get(2),files.get(1),files.get(0));
        check(editor.draftFiles().equals(expected)&&editor.input.getText().equals(description),"use original selection, append and preserve multiline draft");
        check(other.input.getText().equals("另一个项目")&&other.draftFiles().isEmpty(),"no draft moved to newly focused project");
        check(q.pendingCount()==1&&!q.reserved(),"right-click neither enqueues nor enables sending");
        host.set(first);sel.set(new VirtualFile[]{vf[0]});action.attachSelection(context);callbacks.remove(0).run();check(editor.draftFiles().equals(expected),"right-click same file deduplicates");
        sel.set(new VirtualFile[]{vf[3],vf[4],vf[5],vf[6],vf[7],vf[8]});action.attachSelection(context);callbacks.remove(0).run();check(editor.draftFiles().equals(expected)&&editor.feedback.isVisible(),"combined selection over limit leaves draft intact");
        sel.set(new VirtualFile[]{vf[3]});action.attachSelection(context);Files.delete(files.get(3));callbacks.remove(0).run();check(editor.draftFiles().equals(expected)&&editor.input.getText().equals(description),"file removed during activation is not added");
        editor.addTask.doClick(0);check(q.pendingCount()==2&&q.prompt(2).equals(description)&&editor.draftFiles().isEmpty(),"explicit add produces precisely one new task");
        check(expected.stream().allMatch(p->q.detail(2).contains(p.toString())),"all files travel with that one task");
        var nonlocal=new CoreLocalVirtualFile(fs,files.get(8)){@Override public boolean isInLocalFileSystem(){return false;}};
        for(var invalid:List.of(new VirtualFile[0],new VirtualFile[]{vf[0],fs.findFileByNioFile(dir)},new VirtualFile[]{nonlocal})){sel.set(invalid);action.updateMenu(context,menu);action.attachSelection(context);check(!menu.isVisible()&&!menu.isEnabled()&&callbacks.isEmpty(),"empty, mixed or nonlocal selection cannot partially attach");}
        sel.set(vf);action.updateMenu(context,menu);action.attachSelection(context);check(menu.isVisible()&&!menu.isEnabled()&&callbacks.isEmpty(),"selection beyond max cannot trigger");
        sel.set(new VirtualFile[]{vf[8]});action.updateMenu(context,menu);check(menu.isVisible()&&menu.isEnabled(),"single file re-enables reused menu presentation");
        editor.setCompose(true,false);action.attachSelection(context);callbacks.remove(0).run();check(editor.draftFiles().isEmpty()&&editor.feedback.getText().contains("已满"),"full queue explains refusal");
        editor.setCompose(true,true);action.attachSelection(context);closed.set(true);callbacks.remove(0).run();action.updateMenu(context,menu);check(editor.draftFiles().isEmpty()&&!menu.isVisible(),"closing project cancels deferred draft edit");
    }
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory("codex-menu-");var files=new ArrayList<Path>();try{
            for(int i=0;i<9;i++)files.add(Files.writeString(dir.resolve("测试 "+i+".txt"),"fixture"));
            SwingUtilities.invokeAndWait(()->{try{verify(files,dir);}catch(Exception ex){throw new RuntimeException(ex);}});
            System.out.println("ProjectFilesActionTest: "+checks+" checks passed");
        }finally{for(var f:files)Files.deleteIfExists(f);Files.deleteIfExists(dir);}
    }
}
