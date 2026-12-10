package local.acp.diagnostics;

import javax.swing.*;
import java.awt.Container;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.concurrent.atomic.AtomicBoolean;
import static local.acp.diagnostics.SerialQueueState.Focus.*;

/** Boundaries shared by the new panel, its single confirmation, and the existing delivery loop. */
public final class QueueUxTest {
    static final String ID="native-existing", AGENT="codex-acp";
    static final long T=SerialQueueState.QUIET_NANOS;
    static int checks;
    static void check(boolean v,String why){if(!v)throw new AssertionError(why);checks++;}
    static SerialQueueState newQueue(){return new SerialQueueState(new AtomicBoolean());}
    static SingleSubmissionState.Guard g(String id,String status,String agent,boolean allowed,boolean trusted){return new SingleSubmissionState.Guard(allowed,true,true,true,ID,id,agent,agent,status,trusted);}
    static final SingleSubmissionState.Guard ready=g(ID,"READY",AGENT,true,true), busy=g(ID,"RUNNING",AGENT,true,true);
    static void confirmation(){
        Object frame=new Object(), manager=new Object(), binding=new String("same id and generation");
        var ticket=new ActivationTicket("sample",frame,binding,manager,ID,NativeAgent.CODEX);
        check(ticket.refusal("sample",frame,binding,manager,busy,false)==null,"can confirm behind an existing turn");
        check(ticket.refusal("other",frame,binding,manager,ready,false)!=null,"project changed");
        check(ticket.refusal("sample",new Object(),binding,manager,ready,false)!=null,"frame changed");
        check(ticket.refusal("sample",frame,new String("same id and generation"),manager,ready,false)!=null,"replacement binding after switch away/back rejected even if equal");
        check(ticket.refusal("sample",frame,binding,new Object(),ready,false)!=null,"listener's manager changed");
        check(ticket.refusal("sample",frame,binding,manager,g("other","READY",AGENT,true,true),false)!=null,"changed native ID");
        check(ticket.refusal("sample",frame,binding,manager,ready,true)!=null,"foreign window seen during confirmation");
        check(ticket.refusal("sample",frame,binding,manager,g(ID,"READY",AGENT,false,true),false)!=null,"project access lost");
        check(ticket.refusal("sample",frame,binding,manager,g(ID,"READY",AGENT,true,false),false)!=null,"trust lost");
        check(ticket.refusal("sample",frame,binding,manager,g(ID,"READY","other",true,true),false)!=null,"wrong native agent");
        var drafts=newQueue();drafts.add("B");drafts.bindBeforeStart(ID,"RUNNING");drafts.externalEvent(ID,false,false);
        check(drafts.takeNext(ready,0)==null && drafts.takeNext(ready,10*T)==null && drafts.pendingCount()==1 && !drafts.reserved(),"dismissed confirmation only retains a draft");
        check(drafts.beginConfirmed(ready)==null && drafts.takeNext(ready,11*T)==null && drafts.takeNext(ready,12*T).prompt().equals("B"),"native turn ended during confirmation, still wait for quiet");
        var failed=newQueue();failed.add("B");failed.bindBeforeStart(ID,"RUNNING");failed.externalEvent(ID,false,true);
        check(failed.beginConfirmed(ready)!=null && !failed.reserved() && failed.pendingCount()==1,"cancelled native turn during confirmation blocks dispatch");
    }
    static void liveAppend(){
        var q=newQueue();check(q.begin(ready)!=null && !q.usedInProcess(),"empty unconfirmed start rejected");
        check(q.beginConfirmed(ready)==null && q.takeNext(ready,0)==null && q.takeNext(ready,T)==null,"explicitly armed while empty");
        q.add("A");var a=q.takeNext(ready,2*T,BOUND);check(a!=null && q.invoked(a),"first live addition runs");q.apiSuccess(a,ID);q.started(a,ID);
        q.add("B");check(q.takeNext(busy,3*T,BOUND)==null && q.pendingCount()==1,"running A accepts B without sending it");
        check(q.noteFocus(UNBOUND_WINDOW) && q.current()==a,"switch preserves A");q.finished(a,ID,false);
        q.takeNext(ready,4*T,UNBOUND_WINDOW);check(q.takeNext(ready,5*T,UNBOUND_WINDOW)==null && q.current()==null && q.pendingCount()==1,"A completes while away");
        check(q.takeNext(ready,8*T,BOUND)==null && !q.windowHold(),"verified return starts a fresh quiet interval");
        check(q.takeNext(ready,9*T-1,BOUND)==null,"no immediate dispatch on return");
        var b=q.takeNext(ready,10*T,BOUND);check(b!=null && b.prompt().equals("B") && b.target().equals(ID) && q.invoked(b) && !q.invoked(b),"B invoked only once on original ID");
        q.apiSuccess(b,ID);q.started(b,ID);q.finished(b,ID,false);q.takeNext(ready,11*T);check(q.takeNext(ready,12*T)==null && q.current()==null && q.pendingCount()==0,"both tasks drained");
        q.add("C");var c=q.takeNext(ready,13*T);q.pause();check(!q.invoked(c) && q.takeNext(ready,15*T)==null && q.pendingCount()==1,"pause before stop confirmation returns unsent item, prevents dispatch while deciding");
    }
    static void layout(Container c){c.doLayout();for(var child:c.getComponents())if(child instanceof Container inner)layout(inner);}
    static void panel(){
        var p=new QueuePanelView();var q=newQueue();p.setCompose(true,true);p.rows(q.rows());
        check(p.remove.getParent().isVisible()&&!p.remove.isEnabled(),"pending actions remain visible but disabled without selection");
        p.addTask.addActionListener(e->{check(q.add(p.input.getText())==null,"UI submission accepted");p.input.setText("");p.rows(q.rows());});
        p.input.requestFocusInWindow();check(!p.addTask.isEnabled() && !q.reserved(),"focusing the empty composer does not arm it");
        int mod=System.getProperty("os.name","").startsWith("Mac")?InputEvent.META_DOWN_MASK:InputEvent.CTRL_DOWN_MASK;
        var enqueue=p.input.getInputMap().get(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,mod));var enter=p.input.getInputMap().get(KeyStroke.getKeyStroke("ENTER"));
        check(enqueue!=null && enter!=null && !enqueue.equals(enter),"plain Enter and platform enqueue accelerator are different");
        var shortcut=p.input.getActionMap().get(enqueue);p.input.setText(" \n ");shortcut.actionPerformed(null);check(q.size()==0,"blank shortcut ignored");
        p.input.setText("step one\nstep two");shortcut.actionPerformed(null);check(q.prompt(1).equals("step one\nstep two") && p.model.size()==1 && !q.reserved(),"multiline input preserved as one locally staged task");
        p.setCompose(true,false);p.input.setText("B");shortcut.actionPerformed(null);check(p.input.isEnabled()&&!p.addTask.isEnabled()&&q.size()==1,"editing cannot re-enable enqueue at capacity");
        p.setCompose(true,true);shortcut.actionPerformed(null);p.input.setText("C");p.addTask.doClick(0);
        p.waiting.setSelectedIndex(1);check(p.up.isEnabled()&&p.down.isEnabled()&&p.remove.isEnabled(),"only selected pending item has edit controls");
        q.move(2,-1);p.rows(q.rows());p.rows(q.rows());check(p.waiting.getSelectedValue().id()==2&&p.waiting.getSelectedIndex()==0&&!p.up.isEnabled(),"selection follows task after reorder and polling");
        q.delete(2);p.rows(q.rows());check(p.waiting.isSelectionEmpty()&&!p.remove.isEnabled()&&p.remove.getParent().isVisible(),"deletion cannot silently select another task and actions remain visible");
        p.mode.setText("启用队列…");p.current.setText("当前没有队列任务执行");p.setSize(340,520);layout(p);
        check(p.room.getHeight()>0&&p.pendingTitle.getHeight()>0&&p.current.getHeight()>0&&p.input.getWidth()>90&&p.waiting.getWidth()>90,"key controls have space at side-panel width");
        check(p.history.getParent() instanceof JPopupMenu && p.copy.getParent()==p.history.getParent(),"history and diagnostic controls off the main surface");
        p.notifications.setSelected(false);
        check(!p.completionSound.isEnabled() && !p.previewSound.isEnabled(),"master mute also disables sound controls");
        p.notifications.setSelected(true);
        check(p.previewSound.isEnabled(),"preview is available without arming the queue");
        p.completionSound.setSelected(false);
        check(p.notifications.isSelected() && !p.previewSound.isEnabled(),"visual notifications can stay enabled without sound");
    }
    public static void main(String[] args) throws Exception{confirmation();liveAppend();SwingUtilities.invokeAndWait(QueueUxTest::panel);System.out.println("QueueUxTest: "+checks+" checks passed");}
}
