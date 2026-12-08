package local.acp.diagnostics;

import com.google.studiobot.agentsdk.conversations.ConversationEvent;
import com.google.studiobot.agentsdk.conversations.ConversationListener;
import com.google.studiobot.agentsdk.conversations.ConversationManager;
import com.google.studiobot.agentsdk.conversations.ConversationMetadata;
import com.google.studiobot.agentsdk.conversations.ConversationsState;
import com.google.studiobot.agentsdk.permissions.AgentProjectTrust;
import com.google.studiobot.controller.TrajectoryHostStateService;
import com.google.studiobot.ui.api.ChatInToolWindowResult;
import com.google.studiobot.ui.api.ChatInteractionService;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationInfo;
import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.openapi.wm.WindowManager;
import com.intellij.notification.Notification;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationType;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.Window;
import java.beans.PropertyChangeListener;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import kotlinx.coroutines.CompletableJob;
import kotlinx.coroutines.JobKt;

public final class DiagnosticToolWindowFactory implements ToolWindowFactory, DumbAware {
   static final String VERSION = "0.6.0-rc15";
   static final String NOTIFICATION_GROUP = "Codex Queue";
   private static final AtomicReference<ProjectRunAccess.Claim> PROJECT_OWNER = new AtomicReference<>();

   public void createToolWindowContent(Project var1, ToolWindow var2) {
      try {
         ProbePanel var3 = new ProbePanel(var1);
         Content var6 = ContentFactory.getInstance().createContent(var3, "", false);
         var6.setDisposer(var3);
         var6.setPreferredFocusableComponent(var3.input);
         var2.getContentManager().addContent(var6);
      } catch (RuntimeException | LinkageError var5) {
         JTextArea var4 = textArea();
         var4.setText("诊断面板无法加载。\n异常类型：" + var5.getClass().getName() + "\n请保留此信息并关闭测试实例。加载过程不自动提交任务。");
         var2.getContentManager().addContent(ContentFactory.getInstance().createContent(new JScrollPane(var4), "加载结果", false));
      }

   }

   private static JTextArea textArea() {
      JTextArea var0 = new JTextArea();
      var0.setEditable(false);
      var0.setLineWrap(false);
      var0.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
      return var0;
   }

   private static String safe(String var0) {
      if (var0 == null) {
         return "<none>";
      } else {
         StringBuilder var1 = new StringBuilder();
         var0.codePoints().limit(160L).forEach((var1x) -> var1.appendCodePoint(Character.isISOControl(var1x) ? 95 : var1x));
         return var1.toString();
      }
   }

   private static record Binding(long token, String id) {
   }
   private enum Preflight { MISSING_FILES }

   private static record SubmissionReply(String kind, String id, String detail) {
      static SubmissionReply from(Object var0, Throwable var1) {
         if (var1 != null) {
            return new SubmissionReply("exception", (String)null, DiagnosticToolWindowFactory.safe(var1.getClass().getName()));
         } else if (var0 == Preflight.MISSING_FILES) {
            return new SubmissionReply("missing_files", null, null);
         } else if (var0 instanceof ChatInToolWindowResult.Success) {
            ChatInToolWindowResult.Success var3 = (ChatInToolWindowResult.Success)var0;
            return new SubmissionReply("success", var3.getConversationId(), (String)null);
         } else if (var0 instanceof ChatInToolWindowResult.RequestNotSubmitted) {
            ChatInToolWindowResult.RequestNotSubmitted var2 = (ChatInToolWindowResult.RequestNotSubmitted)var0;
            return new SubmissionReply("rejected", (String)null, var2.getReason().name());
         } else {
            return new SubmissionReply("unknown", (String)null, var0 == null ? "null" : DiagnosticToolWindowFactory.safe(var0.getClass().getName()));
         }
      }
   }

   private static final class ProbePanel extends QueuePanelView implements Disposable {
      private final Project project;
      private final ObservationState observation = new ObservationState();
      private String hostSnapshot = "尚未启用，未读取 Agent 服务。";
      private String roomTitle;
      private boolean previewing, previewLostWindow;
      private final ProjectRunAccess access;
      private Window projectFrame;
      private final PropertyChangeListener windowWatcher = event -> onWindowChanged((Window)event.getNewValue());
      private SessionPinState sessionPin = new SessionPinState();
      private SerialQueueState queue = new SerialQueueState(new AtomicBoolean());
      private QueueNotificationState notificationState = new QueueNotificationState(queue);
      private boolean persistenceWritable = true;
      private boolean reportNeedsSync = true;
      private boolean endingRound;
      private String savedDraft = "";
      private List<java.nio.file.Path> savedDraftFiles = List.of();
      private boolean savedNotificationsEnabled = true;
      private boolean savedCompletionSoundEnabled = true;
      private final Timer timer;
      private final String build;
      private final String environment;
      private CompletableJob submissionOwner;
      private volatile SerialQueueState.Dispatch activeDispatch;
      private boolean haltRecorded;
      private long invocationTime;
      private boolean waitNoticeShown;
      private volatile Binding binding;
      private volatile boolean disposed;
      private ConversationManager listenedManager;
      private ConversationListener listener;
      private String lastStatus;
      private String lastNotice;

      ProbePanel(Project var1) {
         this.project = var1;
         this.access = new ProjectRunAccess(PROJECT_OWNER, var1.getName(), this::relinquishQueue);
         if(var1.getBasePath()!=null) chooserRoot=Path.of(var1.getBasePath());
         clipboardDirectory=Path.of(PathManager.getSystemPath(), "codex-queue", "clipboard", var1.getLocationHash());
         this.build = ApplicationInfo.getInstance().getBuild().asString();
         this.environment = "Codex 队列 " + VERSION + "\nIDE build: " + build + "\n隔离测试标记: " + System.getProperty("acp.diagnostics.isolated", "false") + "\n配置目录: " + PathManager.getConfigPath() + "\n缓存目录: " + PathManager.getSystemPath() + "\n插件目录: " + PathManager.getPluginsPath() + "\n日志目录: " + PathManager.getLogPath();
         this.timer=new Timer(2000,e->poll());timer.setCoalesce(true);
         restoreQueue();
         onDraftChanged(this::saveQueue);
         notifications.addActionListener(e->saveQueue());
         completionSound.addActionListener(e->saveQueue());
         previewSound.addActionListener(e->playCompletionSound());
         mode.addActionListener(e->modeAction());end.addActionListener(e->confirmEnd());
         addTask.addActionListener(e->addOne());batch.addActionListener(e->previewBatch());
         up.addActionListener(e->editPending(-1));down.addActionListener(e->editPending(1));remove.addActionListener(e->editPending(0));
         edit.addActionListener(e->editTask());
         detail.addActionListener(e->{var r=waiting.getSelectedValue();if(r!=null)showText("任务 #"+r.id(),queue.detail(r.id()),false);});
         diagnostics.addActionListener(e->showText("队列诊断 · "+VERSION,diagnosis(),true));
         copy.addActionListener(e->{CopyPasteManager.getInstance().setContents(new StringSelection(diagnosis()));notifyUser("诊断已复制。");});
         history.addActionListener(e->showText("本轮任务明细",queue.historyText(),false));
         projectReport.addActionListener(e->new ReportPanel(project.getService(ProjectReportStore.class),reportTitles(),sessionPin.locked()?ReportSession.key(sessionPin.target()):null).open(this));
         refreshTasks();
      }

      private java.util.Map<String,String> reportTitles(){
         var names=new java.util.HashMap<String,String>();
         try {
            var manager=project.getServiceIfCreated(ConversationManager.class);
            if(manager!=null && manager.getConversationsState().getValue() instanceof ConversationsState.Loaded loaded){
               for(var metadata:loaded.getConversations()){
                  String id=metadata.getId(), title=ReportSession.cleanTitle(metadata.getTitle());
                  if(id!=null&&!id.isBlank()&&!title.isEmpty()&&!title.contains(id))names.put(ReportSession.key(id),title);
               }
            }
         }catch(RuntimeException | LinkageError unavailable){/* Session codes remain usable without native titles. */}
         return names;
      }

      private void restoreQueue() {
         try {
            QueueSnapshot saved = project.getService(QueueWorkspaceState.class).getState();
            queue = SerialQueueState.restore(saved);
            restoreDraft(saved.draft, QueueSnapshot.paths(saved.draftFiles));
            notifications.setSelected(saved.notificationsEnabled);
            completionSound.setSelected(saved.completionSoundEnabled);
            notificationState = new QueueNotificationState(queue);
            if (queue.size() > 0 || !input.getText().isEmpty() || !draftFiles().isEmpty()) {
               notifyUser("已恢复 " + queue.pendingCount() + " 个等待项和草稿，需重新确认会话后启用。"
                     + (queue.uncertainCount() == 0 ? "" : "另有 " + queue.uncertainCount() + " 个任务结果待核对，见“更多 → 查看本轮任务”；不会自动重发。"));
               record("QUEUE_RESTORED | pending=" + queue.pendingCount() + " | uncertain=" + queue.uncertainCount());
            }
         } catch (RuntimeException | LinkageError error) {
            persistenceWritable = false;
            notifyUser("已保存的队列无法恢复，原记录已保留，本轮保存已停用。可在“更多 → 结束本轮”清空记录后重新开始。");
            record("QUEUE_RESTORE_FAILED | type=" + safe(error.getClass().getName()));
         }
      }

      private synchronized void saveQueue() {
         if (!persistenceWritable || disposed || project.isDisposed()) return;
         try {
            // Worker-side invocation checkpoints use the last EDT draft. Reading its document here
            // would invert the panel/document locks while a document listener waits for this panel.
            if (SwingUtilities.isEventDispatchThread()) {
               savedDraft = input.getText();
               savedDraftFiles = draftFiles();
               savedNotificationsEnabled = notifications.isSelected();
               savedCompletionSoundEnabled = completionSound.isSelected();
               end.setEnabled(!previewing && (access.enabled() || queue.size() > 0 || !savedDraft.isEmpty() || !savedDraftFiles.isEmpty()));
            }
            var state=queue.snapshot(savedDraft, savedDraftFiles, savedNotificationsEnabled, savedCompletionSoundEnabled);
            boolean changed=project.getService(QueueWorkspaceState.class).update(state);
            if (changed || reportNeedsSync) {
               try { project.getService(ProjectReportStore.class).observe(state); reportNeedsSync=false; }
               catch (RuntimeException | LinkageError error) {
                  record("REPORT_SAVE_FAILED | type=" + safe(error.getClass().getName())); reportNeedsSync=true;
               }
            }
         } catch (RuntimeException | LinkageError error) {
            persistenceWritable = false;
            record("QUEUE_SAVE_FAILED | type=" + safe(error.getClass().getName()));
            if (SwingUtilities.isEventDispatchThread()) notifyUser("本地保存失败，请保留任务内容；可在诊断中查看异常类型。");
         }
      }

      private void showNotification(QueueNotificationState.Notice notice) {
         if (endingRound || disposed || project.isDisposed()) return;
         notice.deliver(notifications.isSelected(), completionSound.isSelected(), () -> showBalloon(notice), this::playCompletionSound);
      }

      private void playCompletionSound() {
         try {
            Toolkit.getDefaultToolkit().beep();
         } catch (RuntimeException | java.awt.AWTError | LinkageError error) {
            record("COMPLETION_SOUND_FAILED | type=" + safe(error.getClass().getName()));
         }
      }

      private void showBalloon(QueueNotificationState.Notice notice) {
         try {
            new Notification(NOTIFICATION_GROUP, notice.title(), notice.message(),
                  notice.error() ? NotificationType.WARNING : NotificationType.INFORMATION)
                  .addAction(NotificationAction.createSimpleExpiring("查看队列", () -> QuickAddAction.openPanel(project, panel -> {})))
                  .notify(project);
         } catch (RuntimeException | LinkageError error) {
            record("NOTIFICATION_FAILED | type=" + safe(error.getClass().getName()));
         }
      }

      private String diagnosis(){return environment+"\n\n"+hostSnapshot+"\n"+pinSummary()+"\n\n"+queue.summary()+"\n\n观察事件（本机接收时间）:\n"+observation.text();}
      private boolean localEditAllowed(){return !disposed&&!project.isDisposed()&&!previewing&&!queue.halted()&&(!access.enabled()||projectAllowed());}
      private synchronized void addOne(){
         if(!localEditAllowed())return;int files=draftFiles().size();String refusal=stageDraft(queue);
         if(refusal!=null){notifyUser(refusal);return;} notifyUser("");
         record("QUEUE_ADD | count="+queue.size()+" | pending="+queue.pendingCount()+" | files="+files);refreshTasks();if(observation.isActive())poll();input.requestFocusInWindow();
      }
      private synchronized void modeAction(){
         if(disposed||project.isDisposed()||previewing)return;
         if(!access.enabled()){enableQueue();return;}
         if(queue.halted()||!observation.isActive()){confirmEnd();return;}
         if(!projectAllowed()){notifyUser("请先回到启用队列的原项目窗口。");return;}
         if(queue.paused()){String refusal=queue.resume(submissionGuard(),currentFocus());record(refusal==null?"QUEUE_RESUMED":"QUEUE_RESUME_REFUSED | "+refusal);notifyUser(refusal);}
         else{queue.pause();activeDispatch=queue.current();record("QUEUE_PAUSED | 已送出的任务继续运行");notifyUser("");}poll();
      }
      private boolean layoutOK() {
         return !Boolean.getBoolean("acp.diagnostics.isolated") || SingleSubmissionState.isolatedLayout(true,
               PathManager.getConfigPath(), PathManager.getSystemPath(), PathManager.getPluginsPath(),
               PathManager.getLogPath(), this.project.getBasePath());
      }

      private boolean projectAllowed() {
         return this.projectAuthorized() && this.currentFocus() == SerialQueueState.Focus.BOUND;
      }

      private boolean projectAuthorized() {
         return !this.disposed && !this.project.isDisposed() && this.access.enabled()
               && this.access.allows(this.project.getBasePath(), WindowManager.getInstance().getFrame(this.project)) && this.layoutOK();
      }

      private SerialQueueState.Focus currentFocus() {
         return this.focusOf(KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow());
      }

      private SerialQueueState.Focus focusOf(Window active) {
         return WindowScope.focus(active, this.projectFrame);
      }

      private void applyFocus(SerialQueueState.Focus focus) {
         if (this.queue.noteFocus(focus)) {
            if (SwingUtilities.isEventDispatchThread()) this.recordFocusHold();
            else SwingUtilities.invokeLater(() -> { if (!this.disposed) this.recordFocusHold(); });
         }
         this.activeDispatch = this.queue.current();
      }

      private void recordFocusHold() {
         this.record("WINDOW_HOLD | 原窗口未处于前台，暂缓发送；继续观察当前任务。");
      }

      private synchronized void onWindowChanged(Window active) {
         if (this.disposed) return;
         if (previewing && focusOf(active)==SerialQueueState.Focus.UNBOUND_WINDOW) previewLostWindow=true;
         if (this.access.enabled()) {this.applyFocus(this.focusOf(active));if (SwingUtilities.isEventDispatchThread())refreshTasks();}
      }

      private synchronized void enableQueue(){
         String path=project.getBasePath();Window f=WindowManager.getInstance().getFrame(project);
         if(!ProjectRunAccess.supportsBuild(build)||!layoutOK()||ProjectRunAccess.path(path)==null||f==null||WindowScope.focus(KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow(),f)!=SerialQueueState.Focus.BOUND||!AgentProjectTrust.INSTANCE.isAgentAllowed(project)){
            notifyUser("无法启用：请核对 IDE 版本、当前项目窗口和原生 Agent 的项目信任。");return;
         }
         var previous = PROJECT_OWNER.get();
         if(listener!=null){notifyUser("监听器未清理，请查看诊断并重新打开测试项目。");return;}
         projectFrame=f;previewing=true;previewLostWindow=false;notifyUser("");refreshTasks();
         KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("activeWindow",windowWatcher);
         boolean committed=false;
         try{
            // Read-only preflight; listeners cover a native turn ending or failing while the dialog is open.
            observation.start();lastStatus=null;lastNotice=null;poll();
            var before=readGuard(true);String why=SessionPinState.lockRefusal(before,false);
            if(why!=null){notifyUser(why);return;}
            timer.start();var ticket=new ActivationTicket(path,f,binding,listenedManager,before.currentId(),NativeAgent.from(before));
            queue.bindBeforeStart(ticket.id(),before.status());
            String title=roomTitle==null?"当前原生会话":roomTitle;
            Object[] keys={previous==null?"启用自动发送":"切换到此项目并启用","暂不开启"};
            String handoff=previous==null?"":"\n\n项目「"+safe(previous.projectName())+"」的自动发送将停止，等待项和草稿会保留。"
                  +"\n若有已发出的原生任务，它会继续运行，结果需在原会话核对，不会自动重发。";
            String recovery=queue.uncertainCount()==0?"":"\n\n恢复记录中有 "+queue.uncertainCount()+" 个已发出任务结果待核对，不会自动重发。请先核对原生会话记录。";
            int answer=JOptionPane.showOptionDialog(this,"项目："+path+"\nAgent："+ticket.agent().label+"\n会话："+title+"\n会话 ID："+ticket.id()+"\n报表代号："+ReportSession.label(ReportSession.key(ticket.id()),null)+"\n\n当前等待 "+queue.pendingCount()+" 项，确认后将依次发送。\n排空后，空闲时新加入的任务也会直接发送。"+handoff+recovery,previous==null?"在这个会话启用队列？":"切换自动发送项目？",JOptionPane.DEFAULT_OPTION,JOptionPane.QUESTION_MESSAGE,null,keys,keys[1]);
            if(answer!=0){notifyUser("未启用，暂存的任务已保留。");return;}
            if(disposed||project.isDisposed())return;
            var after=readGuard(true);why=ticket.refusal(project.getBasePath(),WindowManager.getInstance().getFrame(project),binding,listenedManager,after,previewLostWindow||currentFocus()==SerialQueueState.Focus.UNBOUND_WINDOW);
            if(why!=null){notifyUser("未启用："+why);return;}
            // Prepare the new session before asking the old project to stop. Dispatch still
            // requires real project access, and cannot run during this synchronous commit.
            why=sessionPin.lock(after,ticket.id(),ticket.agent(),queue.usedInProcess());
            if(why==null){var guard=readGuard(true);why=sessionPin.observe(guard)?sessionPin.invalidReason():queue.beginConfirmed(guard);}
            if(why!=null){notifyUser("未启用："+why);return;}
            if(WindowManager.getInstance().getFrame(project)!=f||!access.enable(build,ticket.path(),project.getBasePath(),f,
                  AgentProjectTrust.INSTANCE.isAgentAllowed(project),layoutOK(),previous)){
               notifyUser("未启用：项目条件或占用状态已改变，请重新确认。等待项已保留。");return;
            }
            committed=true;record("PROJECT_ENABLED | SESSION_PIN_LOCKED | QUEUE_ARMED | agent="+ticket.agent().id+" | conversation="+safe(ticket.id())+" | pending="+queue.pendingCount());
            if(previous!=null)notifyUser("已在此项目启用自动发送。");
         } catch(RuntimeException|LinkageError ex){notifyUser("无法启用，请查看诊断。");record("ENABLE_FAILED | "+safe(ex.getClass().getName()));}
         finally{
            previewing=false;
            if(!committed){releaseWatch();resetForReconfirmation();}
            refreshTasks();
         }
         if(committed){poll();input.requestFocusInWindow();}
      }
      private void releaseWatch(){
         KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("activeWindow",windowWatcher);
         access.disable();projectFrame=null;timer.stop();observation.stop();binding=null;String err=detachListener();
         if(err!=null)record("LISTENER_CLEANUP_FAILED | "+safe(err));
      }
      private synchronized void relinquishQueue(){
         if(!access.enabled())return;
         stopSubmission("自动发送已切换到另一项目");
         releaseWatch();
         resetForReconfirmation();
         hostSnapshot="已移交自动发送，未发送任务和草稿已保留。";
         record("PROJECT_HANDED_OFF | pending="+queue.pendingCount()+" | uncertain="+queue.uncertainCount());
         notifyUser("自动发送已切换到另一项目。任务和草稿已保留；在此继续前请重新确认会话。"
               +(queue.uncertainCount()==0?"":"请在原生会话核对已发出的任务。"));
         refreshTasks();
      }
      private void resetForReconfirmation(){
         if(queue.reserved()){
            queue=queue.forReconfirmation();
            notificationState=new QueueNotificationState(queue);
         }
         sessionPin=new SessionPinState();activeDispatch=null;invocationTime=0;waitNoticeShown=false;haltRecorded=false;roomTitle=null;lastStatus=null;
      }
      private synchronized void confirmEnd(){
         if(previewing)return;Object[] opts={"结束本轮","返回"};
         if(queue.running()&&!queue.paused()){queue.pause();activeDispatch=queue.current();record("QUEUE_PAUSED | 等待结束本轮确认");refreshTasks();}
         if(JOptionPane.showOptionDialog(this,"当前有 "+queue.pendingCount()+" 个等待项。结束本轮会清空已保存的队列、列表和输入草稿；已送出的原生任务继续运行。\n选择返回会保留草稿和列表，后续任务不会自动恢复发送。","结束本轮？",JOptionPane.DEFAULT_OPTION,JOptionPane.QUESTION_MESSAGE,null,opts,opts[1])!=0)return;
         input.setText("");clearDraftFiles();
         endingRound=true;
         try {
            invalidateSubmission("用户结束本轮");releaseWatch();queue=new SerialQueueState(new AtomicBoolean());notificationState=new QueueNotificationState(queue);persistenceWritable=true;sessionPin=new SessionPinState();activeDispatch=null;invocationTime=0;waitNoticeShown=false;haltRecorded=false;roomTitle=null;lastStatus=null;hostSnapshot="本轮已结束。";record("PROJECT_ENDED");notifyUser("已结束本轮，已保存的队列已清空。");
         } finally { endingRound=false; }
         refreshTasks();
      }
      private void previewBatch() {
         String var1 = this.input.getText();
         SerialQueueState.BatchPreview var2;
         synchronized(this) {
            if (!this.localEditAllowed() || !this.draftFiles().isEmpty()) {
               return;
            }

            var2 = this.queue.previewBatch(var1);
         }

         if (var2.refusal() != null) {
            JOptionPane.showMessageDialog(this, var2.refusal(), "未加入队列", 2);
         } else {
            List var3 = var2.prompts();
            JTextArea var4 = DiagnosticToolWindowFactory.textArea();
            var4.setRows(Math.min(10, var3.size()));
            var4.setColumns(42);

            for(int var5 = 0; var5 < var3.size(); ++var5) {
               if (var5 > 0) {
                  var4.append("\n");
               }

               var4.append(var5 + 1 + ". " + (String)var3.get(var5));
            }

            var4.setCaretPosition(0);
            String var13 = "预排 " + var3.size() + " 条";
            Object[] var6 = new Object[]{var13, "取消"};
            int var7 = JOptionPane.showOptionDialog(this, new Object[]{"请核对顺序。确认只加入等待列表，不启动或恢复发送。", new JScrollPane(var4)}, "批量预排 · " + var3.size() + " 条", -1, -1, (Icon)null, var6, var6[1]);
            if (var7 == 0) {
               String var8;
               synchronized(this) {
                  if (!this.localEditAllowed()) {
                     return;
                  }

                  var8 = var1.equals(this.input.getText()) && this.draftFiles().isEmpty() ? this.queue.stageBatch(var1) : "输入已变化，请重新预览。";
                  if (var8 == null) {
                     this.input.setText("");
                     int var10001 = var3.size();
                     this.record("QUEUE_BATCH_ADD | added=" + var10001 + " | pending=" + this.queue.pendingCount());
                     this.refreshTasks();
                  }
               }

               if (var8 != null) {
                  JOptionPane.showMessageDialog(this, var8, "未加入队列", 2);
               }

            }
         }
      }


      private String pinSummary() {
         return "项目启用: " + this.access.enabled() + "\n运行时锁定 ID: " + DiagnosticToolWindowFactory.safe(this.sessionPin.target())
               + "\n锁定 Agent: " + (sessionPin.agent()==null?"<none>":sessionPin.agent().id)
               + "\n有效锁定 ID: " + DiagnosticToolWindowFactory.safe(this.sessionPin.effectiveId())
               + "\n运行时锁定状态: " + (this.sessionPin.locked() ? "已锁定"
                     : this.sessionPin.invalidReason() == null ? "未锁定" : "已失效：" + this.sessionPin.invalidReason());
      }

      private void invalidatePin(String reason) {
         if (this.sessionPin.invalidate(reason)) {
            if (SwingUtilities.isEventDispatchThread()) {
               this.record("SESSION_PIN_INVALIDATED | " + reason);
            } else {
               SwingUtilities.invokeLater(() -> this.record("SESSION_PIN_INVALIDATED | " + reason));
            }
         }
      }

      private synchronized void stopObservation(String var1) {
         this.invalidateSubmission("观察已停止");
         this.binding = null;
         this.observation.stop();
         this.timer.stop();
         String var2 = this.detachListener();
         this.notifyUser(var2 == null ? var1 : "监听器清理失败，请查看诊断。");this.record(var1);
         if(var2!=null)this.record("LISTENER_CLEANUP_FAILED | "+safe(var2));hostSnapshot="观察已停止。";refreshTasks();
      }

      private synchronized void poll() {
         if (!this.disposed && !this.project.isDisposed()) {
            if (this.observation.isActive()) {
               try {
                  TrajectoryHostStateService var1 = (TrajectoryHostStateService)this.project.getServiceIfCreated(TrajectoryHostStateService.class);
                  ConversationManager var2 = (ConversationManager)this.project.getServiceIfCreated(ConversationManager.class);
                  if (var1 == null || var2 == null) {
                     this.bindTarget((String)null);
                     this.attachListener(var2);
                     this.showWaiting("原生 Agent 服务尚未初始化；请先打开原生 Agent 窗口。", "未读取会话状态");
                     return;
                  }

                  List var3 = var1.getState().getHosts().stream().filter((var0) -> "TOOL_WINDOW".equals(var0.getHostId())).filter((var0) -> var0.getConversationId() != null && !var0.getConversationId().isBlank()).toList();
                  if (var3.size() != 1) {
                     this.bindTarget((String)null);
                     this.attachListener(var2);
                     this.showWaiting("未找到唯一 TOOL_WINDOW 候选会话；请打开原生 Agent 窗口。", "候选数: " + var3.size());
                     return;
                  }

                  TrajectoryHostStateService.HostState var4 = (TrajectoryHostStateService.HostState)var3.getFirst();
                  String var5 = var4.getConversationId();
                  this.bindTarget(var5);
                  this.attachListener(var2);
                  ConversationsState var6 = (ConversationsState)var2.getConversationsState().getValue();
                  ConversationMetadata var7 = null;
                  if (var6 instanceof ConversationsState.Loaded) {
                     ConversationsState.Loaded var8 = (ConversationsState.Loaded)var6;
                     var7 = var8.getConversations().stream().filter((var1x) -> var5.equals(var1x.getId())).findFirst().orElse(null);
                  }

                  String var11 = var7 == null ? "UNKNOWN（未在已加载元数据中找到）" : var7.getStatus().name();
                  String var9 = var7 != null && var7.getAgentDescriptor() != null ? DiagnosticToolWindowFactory.safe(var7.getAgentDescriptor().getId()) : "UNKNOWN";
                  if (this.sessionPin.observe(this.submissionGuard())) {
                     this.record("SESSION_PIN_INVALIDATED | " + this.sessionPin.invalidReason());
                  }
                  this.queue.observe(this.submissionGuard(), System.nanoTime());
                  this.roomTitle = var7 == null || var7.getTitle()==null || var7.getTitle().isBlank()? null : safe(var7.getTitle());
                  this.hostSnapshot = "Host: TOOL_WINDOW（候选）\nIDE conversation ID: " + safe(var5) + "\nHost Agent ID: " + safe(var4.getAgentId()) + "\nMetadata Agent ID: " + var9 + "\nConversation status: " + var11 + "\nManager state: " + var6.getClass().getSimpleName();
                  if (!Objects.equals(this.lastStatus, var11)) {
                     this.lastStatus = var11;
                     this.record("STATUS " + var11 + " | conversation=" + DiagnosticToolWindowFactory.safe(var5));
                  }

                  this.maybeDispatch();
                  this.reportHalt();
                  this.refreshTasks();
                  if (this.queue.waitingForAcknowledgement() && this.invocationTime != 0L && !this.waitNoticeShown && System.nanoTime() - this.invocationTime > 30000000000L) {
                     this.waitNoticeShown = true;
                     this.record("提交已超过 30 秒，尚未同时确认 API 成功和主任务开始；继续等待，不补发。");
                  }

                  this.lastNotice = null;
               } catch (LinkageError | RuntimeException var10) {
                  this.record("读取失败：" + var10.getClass().getName() + "（不记录异常正文）");
                  this.stopObservation("读取失败，已停止观察；请复制诊断。");
               }

            }
         } else {
            this.dispose();
         }
      }

      private void bindTarget(String var1) {
         if (!Objects.equals(this.observation.target(), var1)) {
            if (this.sessionPin.locked() && !Objects.equals(this.sessionPin.target(), var1)) {
               this.invalidatePin("候选会话已切换或消失");
            }
            if (this.queue.reserved() && !Objects.equals(this.queue.target(), var1)) {
               this.invalidateSubmission("候选会话已切换或消失");
            }

            this.binding = null;
            this.observation.bind(var1);
            this.lastStatus = null;
            if (var1 != null) {
               this.binding = new Binding(this.observation.generation(), var1);
               this.record("候选绑定变更: " + DiagnosticToolWindowFactory.safe(var1));
            } else {
               this.record("候选绑定已清除。");
            }

         }
      }

      private void attachListener(ConversationManager var1) {
         if (this.listenedManager != var1) {
            if (this.listenedManager != null) this.invalidatePin("会话管理服务已更换");
            if (this.listenedManager != null && this.queue.running()) {
               this.invalidateSubmission("会话管理服务已更换");
            }

            if (this.detachListener() != null) {
               throw new IllegalStateException("Listener cleanup failed");
            } else if (var1 != null) {
               final long var2 = this.observation.generation();
               ConversationListener var4 = new ConversationListener() {
                  public void onUserQueryStarted(ConversationEvent.UserQueryStarted var1) {
                     Binding var2x = ProbePanel.this.binding;
                     if (ProbePanel.this.matches(var2x, var2, var1.getConversationId(), var1.isFromSubAgent())) {
                        ProbePanel.this.enqueue(var2x, ProbePanel.this.activeDispatch, var1.getConversationId(), true, false, "UserQueryStarted | trajectory=" + DiagnosticToolWindowFactory.safe(var1.getTrajectoryId()));
                     }
                  }

                  public void onUserQueryFinished(ConversationEvent.UserQueryFinished var1) {
                     Binding var2x = ProbePanel.this.binding;
                     if (ProbePanel.this.matches(var2x, var2, var1.getConversationId(), var1.isFromSubAgent())) {
                        Throwable var3 = var1.getError();
                        String var4 = var3 == null ? "no_error（不代表业务验收成功）" : (var3 instanceof CancellationException ? "cancelled" : "error_type=" + DiagnosticToolWindowFactory.safe(var3.getClass().getName()));
                        ProbePanel var10000 = ProbePanel.this;
                        SerialQueueState.Dispatch var10002 = ProbePanel.this.activeDispatch;
                        String var10003 = var1.getConversationId();
                        boolean var10005 = var3 != null;
                        String var10006 = DiagnosticToolWindowFactory.safe(var1.getTrajectoryId());
                        var10000.enqueue(var2x, var10002, var10003, false, var10005, "UserQueryFinished | trajectory=" + var10006 + " | " + var4 + " | READY 需单独核对");
                     }
                  }
               };
               this.listenedManager = var1;
               this.listener = var4;
               var1.addGlobalConversationListener(var4);
               this.record("生命周期监听器已注册（只处理候选会话的主任务开始/结束）。");
            }
         }
      }

      private boolean matches(Binding var1, long var2, String var4, boolean var5) {
         return !this.disposed && var1 != null && var1.token() == var2 && var1.id().equals(var4) && !var5;
      }

      private void enqueue(Binding var1, SerialQueueState.Dispatch var2, String var3, boolean var4, boolean var5, String var6) {
         long receivedAt = System.nanoTime();
         SwingUtilities.invokeLater(() -> {
            synchronized(this) {
               if (!this.disposed && this.binding == var1 && this.observation.accepts(var1.token(), var3, false)) {
                  if (var2 == null) {
                     this.queue.externalEvent(var3, var4, var5);
                  } else if (var4) {
                     this.queue.started(var2, var3, receivedAt);
                  } else {
                     this.queue.finished(var2, var3, var5, receivedAt);
                  }

                  this.record(var6 + " | conversation=" + DiagnosticToolWindowFactory.safe(var3) + " | task=" + (var2 == null ? "原生任务/未关联" : "#" + var2.id()));
                  this.reportHalt();
                  this.refreshTasks();
               }
            }
         });
      }

      private String detachListener() {
         if (this.listenedManager != null && this.listener != null) {
            try {
               this.listenedManager.removeGlobalConversationListener(this.listener);
               this.listenedManager = null;
               this.listener = null;
               return null;
            } catch (LinkageError | RuntimeException var2) {
               this.binding = null;
               this.observation.stop();
               this.timer.stop();
               return var2.getClass().getName();
            }
         } else {
            return null;
         }
      }

      private void showWaiting(String var1, String var2) {
         this.hostSnapshot=var2;this.roomTitle=null;this.refreshTasks();
         if (!Objects.equals(this.lastNotice, var1)) {
            this.lastNotice = var1;
            this.record(var1);
         }

      }

      private void record(String var1) {
         this.observation.append(var1);

      }

      private SingleSubmissionState.Guard submissionGuard() {
         return readGuard(projectAuthorized());
      }
      private SingleSubmissionState.Guard readGuard(boolean var1) {
         TrajectoryHostStateService var2 = (TrajectoryHostStateService)this.project.getServiceIfCreated(TrajectoryHostStateService.class);
         ConversationManager var3 = (ConversationManager)this.project.getServiceIfCreated(ConversationManager.class);
         String var4 = null;
         String var5 = null;
         String var6 = null;
         String var7 = null;
         if (var2 != null && var3 != null) {
            List var8 = var2.getState().getHosts().stream().filter((var0) -> "TOOL_WINDOW".equals(var0.getHostId())).toList();
            if (var8.size() == 1) {
               TrajectoryHostStateService.HostState var9 = (TrajectoryHostStateService.HostState)var8.getFirst();
               var4 = var9.getConversationId();
               var5 = var9.getAgentId();
               ConversationsState var10 = (ConversationsState)var3.getConversationsState().getValue();
               if (var10 instanceof ConversationsState.Loaded) {
                  ConversationsState.Loaded var11 = (ConversationsState.Loaded)var10;

                  for(ConversationMetadata var13 : var11.getConversations()) {
                     if (Objects.equals(var4, var13.getId())) {
                        var7 = var13.getStatus().name();
                        if (var13.getAgentDescriptor() != null) {
                           var6 = var13.getAgentDescriptor().getId();
                        }
                        break;
                     }
                  }
               }
            }
         }

         boolean var14 = !this.disposed && !this.project.isDisposed() && this.observation.isActive() && this.binding != null && Objects.equals(this.binding.id(), var4);
         return new SingleSubmissionState.Guard(var1, var14, ProjectRunAccess.supportsBuild(this.build), var3 != null && this.listenedManager == var3 && this.listener != null, this.sessionPin.effectiveId(), var4, var5, var6, var7, var1 && var14 && AgentProjectTrust.INSTANCE.isAgentAllowed(this.project));
      }

      private void refreshTasks(){
         showStats(queue.stats());
         rows(queue.rows());boolean running=queue.running(), halted=queue.halted()||(access.enabled()&&!observation.isActive());
         status.showDelivery(halted?QueueStyle.Delivery.STOPPED:running?(queue.paused()?QueueStyle.Delivery.PAUSED:queue.windowHold()?QueueStyle.Delivery.WINDOW_WAIT:QueueStyle.Delivery.ON):QueueStyle.Delivery.OFF);
         boolean bound=access.enabled()||previewing;String session=roomTitle!=null?roomTitle:(sessionPin.target()==null?null:"会话 "+sessionPin.target().substring(0,Math.min(8,sessionPin.target().length())));
         String label=bound&&session!=null?session:project.getName();room.setText((bound&&session!=null?"会话：":"项目：")+(label.length()>32?label.substring(0,32)+"…":label));room.setToolTipText(label);
         mode.setText(halted?"结束本轮…":running?(queue.paused()?"恢复发送":"暂停后续"):"启用队列…");mode.setEnabled(!disposed&&!previewing&&ProjectRunAccess.supportsBuild(build));
         var a=queue.current();String body=a!=null?a.prompt().strip().replaceAll("\\s+"," "):running&&"RUNNING".equals(lastStatus)?"原生会话中的当前任务":"当前没有队列任务执行";
         if(halted&&a!=null)body="已停止关联，请核对原生任务";current.setText(body.length()>64?body.substring(0,64)+"…":body);current.setToolTipText(a==null?null:"完整内容见 更多 → 查看本轮任务");
         String help=!ProjectRunAccess.supportsBuild(build)?"此 IDE build 不受支持。":halted?"已停止发送。原因："+Objects.toString(queue.haltReason(),"观察已停止"):queue.windowHold()?"回到原窗口后，原会话就绪会自动续发。":running?(queue.paused()?"加入后只暂存，恢复后再发送。":"按顺序自动发送；空闲时加入会直接执行。 "):"可先暂存任务；启用前不会发送。";hint.setText(help);hint.setToolTipText(help);
         setCompose(!disposed&&!halted&&!previewing,queue.size()<SerialQueueState.MAX_TASKS);
         setBatchAllowed(!disposed&&!previewing&&queue.canStageBatch());end.setEnabled(!disposed&&!previewing&&(access.enabled()||queue.size()>0||!input.getText().isEmpty()||!draftFiles().isEmpty()||!persistenceWritable));history.setEnabled(queue.size()>0);
         saveQueue();
         var notice=notificationState.poll(queue);if(notice!=null&&!previewing)showNotification(notice);
      }

      private synchronized void editTask() {
         if (!localEditAllowed()) return;
         var selected = waiting.getSelectedValue();
         if (selected == null) return;
         var task = queue.editable(selected.id());
         if (task == null) return;
         if (queue.running() && !queue.paused()) {
            queue.pause();
            activeDispatch = queue.current();
            record("QUEUE_PAUSED | 编辑等待项");
            notifyUser("编辑已暂停后续发送。保存或取消后，可点“恢复发送”继续。");
         }
         refreshTasks();
         var editor = new TaskEditorPanel(task, chooserRoot, clipboardDirectory);
         SwingUtilities.invokeLater(() -> editor.instruction.requestFocusInWindow());
         Object[] options = {"保存修改", "取消"};
         while (JOptionPane.showOptionDialog(this, editor, "编辑任务 #" + task.id(), JOptionPane.DEFAULT_OPTION,
               JOptionPane.PLAIN_MESSAGE, null, options, options[0]) == 0) {
            if (!localEditAllowed()) {
               notifyUser("队列状态已改变，未保存修改；请核对原生任务。");
               return;
            }
            String refusal = queue.update(task.id(), editor.instruction.getText(), editor.files());
            if (refusal != null) { editor.notice(refusal); continue; }
            record("QUEUE_EDIT | task=#" + task.id() + " | operation=update");
            refreshTasks();
            return;
         }
      }

      private synchronized void editPending(int var1) {
         if (!this.localEditAllowed()) return;
         SerialQueueState.Row var2 = this.waiting.getSelectedValue();
         if (var2 != null) {
            boolean var3 = var1 == 0 ? this.queue.delete(var2.id()) : this.queue.move(var2.id(), var1);
            if (var3) {
               long var10001 = var2.id();
               this.record("QUEUE_EDIT | task=#" + var10001 + " | operation=" + (var1 == 0 ? "delete" : (var1 < 0 ? "up" : "down")));
            }

            this.refreshTasks();
            if (this.observation.isActive()) {
               this.poll();
            }

         }
      }


      private void maybeDispatch() {
         var focus = this.currentFocus();
         this.applyFocus(focus);
         boolean held = this.queue.windowHold();
         SerialQueueState.Dispatch var1 = this.queue.takeNext(this.submissionGuard(), System.nanoTime(), focus);
         if (held && this.queue.running() && !this.queue.windowHold())
            this.record("WINDOW_RETURN_VERIFIED | 已核对原窗口、会话和 Agent；重新等待持续 READY。");
         this.activeDispatch = this.queue.current();
         if (this.activeDispatch == null) {
            this.invocationTime = 0L;
         }

         if (var1 != null) {
            Binding var2 = this.binding;
            this.activeDispatch = var1;
            CompletableJob var3 = SuspendCallBridge.owner();
            this.submissionOwner = var3;
            long dispatchId = var1.id();
            this.record("QUEUE_DISPATCH | task=#" + dispatchId + " | conversation=" + DiagnosticToolWindowFactory.safe(var1.target()));

            try {
               SuspendCallBridge.launch(var3, (var3x) -> {
                  JobKt.ensureActive(var3x.getContext());
                  if (!TaskFiles.available(var1.files())) return Preflight.MISSING_FILES;
                  ChatInteractionService var4 = (ChatInteractionService)this.project.getService(ChatInteractionService.class);
                  if (var4 == null) {
                     throw new IllegalStateException("Native submission service unavailable");
                  } else {
                     synchronized(this) {
                        JobKt.ensureActive(var3x.getContext());
                        String var6 = this.queue.dispatchRefusal(this.submissionGuard());
                        var finalFocus = this.currentFocus();
                        this.applyFocus(finalFocus);
                        if (finalFocus == SerialQueueState.Focus.BOUND && this.binding == var2 && var6 == null && this.queue.invoked(var1)) {
                           this.invocationTime = System.nanoTime();
                           this.waitNoticeShown = false;
                           this.saveQueue();
                           return TaskFiles.submit(var4,var1,var3x);
                        } else {
                           if(var6!=null && this.queue.accepts(var1)) this.queue.halt(var6);
                           throw new IllegalStateException("Final submission guard refused");
                        }
                     }
                  }
               }, (var4, var5x) -> {
                  SubmissionReply var6 = DiagnosticToolWindowFactory.SubmissionReply.from(var4, var5x);
                  SwingUtilities.invokeLater(() -> {
                     synchronized(this) {
                        var3.complete();
                        if (this.submissionOwner == var3) {
                           this.submissionOwner = null;
                        }

                        if (!this.disposed && this.binding == var2 && this.queue.accepts(var1) && this.observation.accepts(var2.token(), var2.id(), false)) {
                           if ("missing_files".equals(var6.kind())) {
                              if(this.queue.holdUnavailableFiles(var1)){
                                 this.activeDispatch=this.queue.current();this.record("QUEUE_FILE_HOLD | task=#"+var1.id()+" | API 未调用");this.notifyUser(TaskFiles.UNAVAILABLE);
                                 this.showNotification(new QueueNotificationState.Notice(true,"Codex 队列已暂停",TaskFiles.UNAVAILABLE));
                              }
                           } else if ("exception".equals(var6.kind())) {
                              this.queue.apiOther(var1, "异常类型=" + var6.detail() + "（不重试）");
                              String var10001 = var6.detail();
                              this.record("SUBMIT_API exception_type=" + var10001 + " | task=#" + var1.id() + " | 不重试");
                           } else if ("success".equals(var6.kind())) {
                              this.queue.apiSuccess(var1, var6.id());
                              String var8 = DiagnosticToolWindowFactory.safe(var6.id());
                              this.record("SUBMIT_API Success | returned_conversation=" + var8 + " | task=#" + var1.id() + " | 此返回不代表任务已开始或完成");
                           } else if ("rejected".equals(var6.kind())) {
                              this.queue.apiOther(var1, "RequestNotSubmitted: " + var6.detail());
                              String var9 = var6.detail();
                              this.record("SUBMIT_API RequestNotSubmitted | reason=" + var9 + " | task=#" + var1.id());
                           } else {
                              this.queue.apiOther(var1, "未知返回类型；不重试");
                              this.record("SUBMIT_API unknown_type=" + var6.detail());
                           }

                           this.poll();
                        }
                     }
                  });
               });
            } catch (LinkageError | RuntimeException var5) {
               this.invalidateSubmission("调度准备失败");
               this.record("调度异常类型：" + DiagnosticToolWindowFactory.safe(var5.getClass().getName()) + "；不重试");
            }

         }
      }

      private void reportHalt() {
         if (this.queue.halted() && !this.haltRecorded) {
            this.haltRecorded = true;
            this.record("QUEUE_HALTED | " + this.queue.haltReason() + " | 后续任务不会发送；不会重试");
            this.invalidateSubmission(this.queue.haltReason());
         }
      }

      private void invalidateSubmission(String var1) {
         this.stopSubmission(var1);
         if (SwingUtilities.isEventDispatchThread()) this.refreshTasks(); else SwingUtilities.invokeLater(this::refreshTasks);
      }

      private void stopSubmission(String reason) {
         this.invalidatePin(reason);
         this.queue.halt(reason);
         if (this.submissionOwner != null) {
            if (!this.queue.hasInvokedCurrent()) this.submissionOwner.cancel(new CancellationException("Queue scope closed"));
            this.submissionOwner = null;
         }
      }

      public synchronized void dispose() {
         if (!this.disposed) {
            this.saveQueue();
            this.disposed = true;
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("activeWindow", this.windowWatcher);
            this.access.disable(); this.projectFrame = null;
            this.invalidateSubmission("面板已关闭");
            this.binding = null;
            this.observation.stop();
            this.timer.stop();
            this.detachListener();
         }
      }
   }
}
