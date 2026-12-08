package local.acp.diagnostics;

import java.util.ArrayList;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

final class SerialQueueState {
   static final long QUIET_NANOS = 2000000000L;
   static final int MAX_TASKS = 100;
   static final int MAX_PROMPT = 16000;
   private final AtomicBoolean owner;
   private final List<Task> tasks = new ArrayList<>();
   private final List<Task> pending = new ArrayList<>();
   private long sequence;
   private String target;
   private NativeAgent agent;
   private String reason;
   private boolean halted;
   private boolean paused;
   private boolean windowHold;
   private boolean readySeen;
   private boolean externalBusy;
   private boolean externalStartSeen;
   private boolean externalFinishSeen;
   private String stagedTarget;
   private boolean stagedBusy;
   private boolean stagedError;
   private long readySince;
   private Task active;
   private Dispatch dispatch;

   SerialQueueState(AtomicBoolean var1) {
      this.owner = var1;
   }

   boolean reserved() {
      return this.target != null;
   }

   boolean usedInProcess() {
      return this.owner.get();
   }

   boolean running() {
      return this.reserved() && !this.halted;
   }

   boolean halted() {
      return this.halted;
   }

   boolean paused() {
      return this.paused;
   }

   boolean windowHold() { return this.windowHold && running(); }

   String target() {
      return this.target;
   }

   String haltReason() {
      return this.reason;
   }

   int pendingCount() {
      return this.pending.size();
   }

   int size() {
      return this.tasks.size();
   }

   Dispatch current() {
      return this.dispatch;
   }

   // Native A can start or finish between locking its conversation, adding B and pressing Start.
   void bindBeforeStart(String id, String status) {
      if (this.reserved()) return;
      this.stagedTarget = id;
      this.stagedBusy = "RUNNING".equals(status);
      this.stagedError = false;
   }

   boolean hasInvokedCurrent() { return this.active != null && this.active.invoked; }

   // A slow native turn is normal. Only warn about missing submission/start evidence.
   boolean waitingForAcknowledgement() {
      return running() && hasInvokedCurrent() && !(this.active.apiSuccess && this.active.started);
   }

   boolean accepts(Dispatch var1) {
      return this.running() && var1 != null && var1 == this.dispatch;
   }

   static String environmentRefusal(SingleSubmissionState.Guard var0) {
      SingleSubmissionState.Guard var1 = new SingleSubmissionState.Guard(var0.projectEnabled(), var0.observing(), var0.correctBuild(), var0.listenerAttached(), var0.expectedId(), var0.currentId(), var0.hostAgent(), var0.metadataAgent(), "READY", var0.trusted());
      return SingleSubmissionState.refusal(var1);
   }

   static String armRefusal(SingleSubmissionState.Guard var0) {
      String var1 = environmentRefusal(var0);
      if (var1 != null) {
         return var1;
      } else {
         return !"READY".equals(var0.status()) && !"RUNNING".equals(var0.status()) ? "目标会话须为 READY 或 RUNNING" : null;
      }
   }

   String add(String var1) {
      return add(var1,List.of());
   }

   String add(String var1,List<Path> files) {
      if (this.halted) {
         return "本轮已终止；结束本轮后可重新启用项目";
      } else if (var1 != null && !var1.isBlank()) {
         if (var1.length() > 16000) {
            return "单条任务最多 16000 个字符";
         } else if (this.tasks.size() >= 100) {
            return "本次面板最多保留 100 条任务";
         } else {
            if(files.size()>TaskFiles.MAX)return "每条任务最多可附 8 个文件";
            this.append(var1.strip(),files);
            return null;
         }
      } else {
         return "请输入任务内容";
      }
   }

   record EditableTask(long id, String prompt, List<Path> files) {
      EditableTask { files = List.copyOf(files); }
   }

   EditableTask editable(long id) {
      Task task = findPending(id);
      return task == null ? null : new EditableTask(task.id, task.prompt, task.files);
   }

   String update(long id, String prompt, List<Path> files) {
      Task old = findPending(id);
      if (halted || old == null) return "只能编辑尚未发送的等待项";
      if (prompt == null || prompt.isBlank()) return "请输入任务内容";
      if (prompt.length() > MAX_PROMPT) return "单条任务最多 16000 个字符";
      if (files.size() > TaskFiles.MAX) return "每条任务最多可附 8 个文件";
      Task replacement = new Task(id, prompt.strip(), files);
      tasks.set(tasks.indexOf(old), replacement);
      pending.set(pending.indexOf(old), replacement);
      return null;
   }

   int completedCount() { return (int) tasks.stream().filter(t -> t.done).count(); }
   record Stats(int waiting, int processing, int completed, int abnormal, int uncertain) {
      int total() { return waiting + processing + completed + abnormal + uncertain; }
   }

   Stats stats() {
      int waiting = pending.size() + (active != null && !active.invoked ? 1 : 0);
      int processing = running() && hasInvokedCurrent() ? 1 : 0;
      int completed = completedCount();
      int abnormal = (int) tasks.stream().filter(t -> t.nativeError).count();
      return new Stats(waiting, processing, completed, abnormal, size() - waiting - processing - completed - abnormal);
   }

   int uncertainCount() { return stats().uncertain(); }

   QueueSnapshot snapshot(String draft, List<Path> draftFiles, boolean notificationsEnabled, boolean completionSoundEnabled) {
      var snapshot = new QueueSnapshot();
      snapshot.sequence = sequence;
      snapshot.draft = draft;
      snapshot.draftFiles.addAll(draftFiles.stream().map(Path::toString).toList());
      snapshot.notificationsEnabled = notificationsEnabled;
      snapshot.completionSoundEnabled = completionSoundEnabled;
      for (Task task : tasks) {
         if (!pending.contains(task) && !(task == active && !task.invoked)) {
            var entry = new QueueSnapshot.Entry(task.id, task.prompt, task.files,
                  task.done ? QueueSnapshot.COMPLETED : task.nativeError ? QueueSnapshot.NATIVE_ERROR : QueueSnapshot.UNCERTAIN);
            entry.elapsedMillis = task.elapsedMillis;
            entry.reportId = task.reportId; entry.submittedAt = task.submittedAt; entry.reportAgent = task.reportAgent; entry.reportSession = task.reportSession;
            snapshot.tasks.add(entry);
         }
      }
      if (active != null && !active.invoked)
         snapshot.tasks.add(new QueueSnapshot.Entry(active.id, active.prompt, active.files, QueueSnapshot.PENDING));
      for (Task task : pending)
         snapshot.tasks.add(new QueueSnapshot.Entry(task.id, task.prompt, task.files, QueueSnapshot.PENDING));
      return snapshot;
   }

   static SerialQueueState restore(QueueSnapshot snapshot) {
      if (snapshot.format != QueueSnapshot.FORMAT) throw new IllegalArgumentException("队列记录版本不受支持");
      if (snapshot.tasks == null || snapshot.tasks.size() > MAX_TASKS || snapshot.sequence < 0
            || snapshot.sequence > Long.MAX_VALUE - MAX_TASKS) throw new IllegalArgumentException("任务记录无效");
      QueueSnapshot.paths(snapshot.draftFiles);
      var result = new SerialQueueState(new AtomicBoolean());
      result.sequence = snapshot.sequence;
      var ids = new java.util.HashSet<Long>();
      for (var entry : snapshot.tasks) {
         if (entry == null || entry.id <= 0 || entry.id > Long.MAX_VALUE - MAX_TASKS || !ids.add(entry.id)
               || entry.prompt == null || entry.prompt.isBlank() || entry.prompt.length() > MAX_PROMPT)
            throw new IllegalArgumentException("任务内容或编号无效");
         Task task = new Task(entry.id, entry.prompt, QueueSnapshot.paths(entry.files));
         result.tasks.add(task);
         result.sequence = Math.max(result.sequence, entry.id);
         if (QueueSnapshot.PENDING.equals(entry.disposition)) {
            result.pending.add(task);
         } else if (QueueSnapshot.COMPLETED.equals(entry.disposition)) {
            task.done = true;
            task.phase = "上次已完成（请核对原生结果）";
         } else if (QueueSnapshot.NATIVE_ERROR.equals(entry.disposition)) {
            task.nativeError = true;
            task.phase = "原生任务报错或取消";
         } else {
            task.phase = "结果待核对（不会自动重发）";
         }
         if (!QueueSnapshot.PENDING.equals(entry.disposition)) task.elapsedMillis = Math.max(-1, entry.elapsedMillis);
         task.reportId = entry.reportId; task.submittedAt = entry.submittedAt; task.reportAgent = entry.reportAgent; task.reportSession = entry.reportSession;
      }
      result.paused = true;
      return result;
   }

   // The persistence format already distinguishes undispatched work from an invoked task.
   // Keep task history/attachments while discarding the old runtime pin and dispatch token.
   SerialQueueState forReconfirmation() {
      return restore(snapshot("", List.of(), true, true));
   }

   private void append(String var1) {
      append(var1,List.of());
   }
   private void append(String var1,List<Path> files) {
      Task var2 = new Task(++this.sequence, var1,files);
      this.tasks.add(var2);
      this.pending.add(var2);
   }

   boolean canStageBatch() {
      return !this.halted && (!this.reserved() || this.paused) && this.size() < 100;
   }

   BatchPreview previewBatch(String var1) {
      if (this.halted) {
         return new BatchPreview(List.of(), "队列已终止，不能预排。");
      } else if (this.reserved() && !this.paused) {
         return new BatchPreview(List.of(), "请先暂停后续发送，再批量预排。");
      } else {
         ArrayList<String> var2 = new ArrayList<>();
         Iterator var3 = ((String)Objects.requireNonNullElse(var1, "")).lines().iterator();

         for(int var4 = 1; var3.hasNext(); ++var4) {
            String var5 = (String)var3.next();
            if (!var5.isBlank()) {
               if (var5.length() > 16000) {
                  return new BatchPreview(List.of(), "第 " + var4 + " 行超过 16000 字符，未加入任何任务。");
               }

               if (var2.size() >= 100 - this.size()) {
                  return new BatchPreview(List.of(), "面板最多保留 100 条，目前还可加入 " + (100 - this.size()) + " 条。未加入任何任务。");
               }

               var2.add(var5.strip());
            }
         }

         return var2.isEmpty() ? new BatchPreview(List.of(), "请输入至少一行任务内容。") : new BatchPreview(List.copyOf(var2), (String)null);
      }
   }

   String stageBatch(String var1) {
      BatchPreview var2 = this.previewBatch(var1);
      if (var2.refusal() != null) {
         return var2.refusal();
      } else {
         var2.prompts().forEach(this::append);
         return null;
      }
   }

   boolean delete(long var1) {
      Task var3 = this.findPending(var1);
      if (var3 != null && !this.halted) {
         this.pending.remove(var3);
         this.tasks.remove(var3);
         return true;
      } else {
         return false;
      }
   }

   boolean move(long var1, int var3) {
      Task var4 = this.findPending(var1);
      if (var4 != null && !this.halted && (var3 == -1 || var3 == 1)) {
         int var5 = this.pending.indexOf(var4);
         int var6 = var5 + var3;
         if (var6 >= 0 && var6 < this.pending.size()) {
            this.pending.remove(var5);
            this.pending.add(var6, var4);
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private Task findPending(long var1) {
      return this.pending.stream().filter((var2) -> var2.id == var1).findFirst().orElse(null);
   }

   String begin(SingleSubmissionState.Guard var1) {
      return begin(var1, false);
   }

   // The confirmation explicitly covers automatic delivery of future additions to an empty queue.
   String beginConfirmed(SingleSubmissionState.Guard guard) { return begin(guard,true); }

   private String begin(SingleSubmissionState.Guard var1, boolean allowEmpty) {
      String var2 = armRefusal(var1);
      if (var2 != null) {
         return var2;
      } else if (this.reserved()) {
         return "此面板已启动队列";
      } else if (this.stagedTarget != null && (!this.stagedTarget.equals(var1.currentId()) || this.stagedError)) {
         return "锁定后原生任务报错、取消或会话改变；请结束本轮并核对原生结果";
      } else if (this.pending.isEmpty() && !allowEmpty) {
         return "请先加入任务";
      } else if (!this.owner.compareAndSet(false, true)) {
         return "本轮队列已启动，不能重复启动";
      } else {
         this.target = var1.currentId();
         this.agent = NativeAgent.from(var1);
         this.externalBusy = this.stagedBusy || "RUNNING".equals(var1.status());
         this.paused = false;
         return null;
      }
   }

   void pause() {
      if (this.running()) {
         this.paused = true;
         this.windowHold = false; // An explicit pause takes precedence even during a focus transition.
         this.returnUnsent();
         this.readySeen = false;
      }
   }

   enum Focus { BOUND, NO_ACTIVE_WINDOW, UNBOUND_WINDOW }

   // Never disassociate an invoked task on focus change: its callbacks still belong here.
   // A reservation whose native call has NOT happened can safely go back to the head.
   private void returnUnsent() {
      if (this.active != null && !this.active.invoked) {
         this.active.phase = "等待中";
         this.pending.addFirst(this.active);
         this.active = null;
         this.dispatch = null;
         this.readySeen = false;
      }
   }

   boolean noteFocus(Focus focus) {
      if (!running() || paused || focus == Focus.BOUND || windowHold) return false;
      windowHold = true;
      returnUnsent();
      return true;
   }

   String resume(SingleSubmissionState.Guard var1) {
      return resume(var1, Focus.BOUND);
   }

   String resume(SingleSubmissionState.Guard var1, Focus focus) {
      if (focus != Focus.BOUND) return "请回到最初启用队列的项目窗口恢复发送";
      if (this.running() && this.paused) {
         String var2 = targetRefusal(var1);
         if (var2 == null) var2 = armRefusal(var1);
         if (var2 == null && Objects.equals(this.target, var1.currentId())) {
            this.paused = false;
            this.windowHold = false;
            this.readySeen = false;
            if (this.active == null && "RUNNING".equals(var1.status())) {
               this.externalBusy = true;
            }

            return null;
         } else {
            this.halt(var2 == null ? "目标会话已改变" : var2);
            return this.reason;
         }
      } else {
         return "队列当前不能恢复";
      }
   }

   void observe(SingleSubmissionState.Guard var1, long var2) {
      if (this.running()) {
         String var4 = targetRefusal(var1);
         if (var4 == null && Objects.equals(this.target, var1.currentId())) {
            boolean var5 = "READY".equals(var1.status()) && !this.externalBusy && (this.active == null || this.active.apiSuccess && this.active.started && this.active.finished);
            if (!var5) {
               this.readySeen = false;
            } else {
               if (!this.readySeen) {
                  this.readySeen = true;
                  this.readySince = var2;
               }

            }
         } else {
            this.halt(var4 == null ? "目标会话已改变" : var4);
         }
      }
   }

   Dispatch takeNext(SingleSubmissionState.Guard var1, long var2) {
      return takeNext(var1, var2, Focus.BOUND);
   }

   String targetRefusal(SingleSubmissionState.Guard guard) {
      if (!Objects.equals(target, guard.currentId()) || agent == null || NativeAgent.from(guard) != agent)
         return "锁定的会话或 Agent 已改变，等待项保留";
      return environmentRefusal(guard);
   }

   String dispatchRefusal(SingleSubmissionState.Guard guard) {
      String why = targetRefusal(guard);
      return why != null ? why : SingleSubmissionState.refusal(guard);
   }

   Dispatch takeNext(SingleSubmissionState.Guard var1, long var2, Focus focus) {
      noteFocus(focus);
      this.observe(var1, var2);
      // observe() checks the pinned target and native lifecycle even in the background.
      // Do not credit any background READY time toward the first foreground dispatch.
      if (windowHold() && focus == Focus.BOUND && readySeen) {
         windowHold = false;
         readySince = var2;
      }
      if (this.running() && this.readySeen && var2 - this.readySince >= QUIET_NANOS) {
         if (this.active != null) {
            this.active.done = true;
            this.active.phase = "生命周期完成（请核对原生结果）";
            this.active = null;
            this.dispatch = null;
         }

         if (focus == Focus.BOUND && !this.paused && !this.pending.isEmpty()) {
            String var4 = SingleSubmissionState.refusal(var1);
            if (var4 != null) {
               this.halt(var4);
               return null;
            } else {
               this.active = (Task)this.pending.removeFirst();
               this.active.phase = "提交准备中";
               this.dispatch = new Dispatch(this.active.id, this.target, this.active.prompt,this.active.files);
               this.readySeen = false;
               return this.dispatch;
            }
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   boolean invoked(Dispatch var1) {
      if (this.accepts(var1) && !this.paused && !this.windowHold && !this.active.invoked) {
         this.active.invoked = true;
         this.active.reportId = java.util.UUID.randomUUID().toString();
         this.active.submittedAt = java.time.OffsetDateTime.now().format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME);
         this.active.reportAgent = agent.id;
         this.active.reportSession = ReportSession.key(var1.target());
         this.active.phase = "已调用，等待主任务";
         this.active.api = "等待返回";
         return true;
      } else {
         return false;
      }
   }

   boolean holdUnavailableFiles(Dispatch d){
      if(!accepts(d)||hasInvokedCurrent())return false;
      pause();return true;
   }

   void apiSuccess(Dispatch var1, String var2) {
      if (this.accepts(var1)) {
         if (this.active.invoked && !this.active.apiSuccess && Objects.equals(this.target, var2)) {
            this.active.apiSuccess = true;
            this.active.api = "Success（不代表任务完成）";
         } else {
            this.halt("API 返回异常、重复或会话 ID 不符");
         }
      }
   }

   void apiOther(Dispatch var1, String var2) {
      if (this.accepts(var1)) {
         this.active.api = var2;
         this.halt("提交返回未明确成功；不补发");
      }
   }

   void started(Dispatch var1, String var2) {
      started(var1, var2, System.nanoTime());
   }

   void started(Dispatch var1, String var2, long receivedAt) {
      if (this.accepts(var1) && Objects.equals(this.target, var2)) {
         if (this.active.invoked && !this.active.started && !this.active.finished) {
            this.active.started = true;
            this.active.startedAtNanos = receivedAt;
            this.active.phase = "执行中";
            this.readySeen = false;
         } else {
            this.halt("主任务开始事件重复或顺序异常");
         }
      }
   }

   void finished(Dispatch var1, String var2, boolean var3) {
      finished(var1, var2, var3, System.nanoTime());
   }

   void finished(Dispatch var1, String var2, boolean var3, long receivedAt) {
      if (this.accepts(var1) && Objects.equals(this.target, var2)) {
         if (this.active.invoked && this.active.started && !this.active.finished) {
            this.active.finished = true;
            long elapsed = receivedAt - this.active.startedAtNanos;
            if (elapsed >= 0) this.active.elapsedMillis = elapsed / 1_000_000;
            if (var3) {
               this.active.nativeError = true;
               this.halt("主任务报告错误或取消");
               return;
            }
            this.active.phase = "已结束，等待 API Success 及持续 READY";
            this.readySeen = false;
         } else {
            this.halt(var3 ? "主任务报告错误或取消" : "主任务结束事件重复或顺序异常");
         }
      }
   }

   void externalEvent(String var1, boolean var2, boolean var3) {
      if (!this.reserved() && var1 != null && var1.equals(this.stagedTarget)) {
         this.stagedBusy = var2;
         this.stagedError |= var3;
         return;
      }
      if (this.running() && Objects.equals(this.target, var1)) {
         this.readySeen = false;
         if (this.active != null || var3 || var2 && this.externalStartSeen || !var2 && this.externalFinishSeen) {
            this.halt(var3 ? "原生主任务报告错误或取消" : "原生主任务事件存在歧义");
         } else {
            if (var2) {
               this.externalBusy = true;
               this.externalStartSeen = true;
               this.externalFinishSeen = false;
            } else {
               this.externalBusy = false;
               this.externalStartSeen = false;
               this.externalFinishSeen = true;
            }

         }
      }
   }

   void halt(String var1) {
      if (this.reserved() && !this.halted) {
         this.returnUnsent();
         this.halted = true;
         this.reason = var1;
         if (this.active != null) {
            this.active.phase = this.active.nativeError ? "原生任务报错或取消" : "已停止关联；请核对原生任务";
         }

         this.pending.forEach((var0) -> var0.phase = "已阻止发送");
      }
   }

   List<Row> rows() {
      ArrayList<Row> var1 = new ArrayList<>();

      for(Task var3 : this.tasks) {
         if (!this.pending.contains(var3)) {
            var1.add(this.row(var3, false));
         }
      }

      for(Task var5 : this.pending) {
         var1.add(this.row(var5, true));
      }

      return List.copyOf(var1);
   }

   private Row row(Task var1, boolean var2) {
      String var3 = var1.prompt.replaceAll("\\s+", " ");
      if (var3.length() > 70) {
         var3 = var3.substring(0, 70) + "…";
      }

      return new Row(var1.id, (var1.files.isEmpty()?"":"["+var1.files.size()+" 个文件] ")+var3, var1.phase, var2);
   }

   String prompt(long var1) {
      return (String)this.tasks.stream().filter((var2) -> var2.id == var1).map((var0) -> var0.prompt).findFirst().orElse("");
   }

   String detail(long id){
      for(var t:tasks)if(t.id==id){var s=new StringBuilder(t.prompt);if(!t.files.isEmpty()){s.append("\n\n附件：");for(var p:t.files)s.append('\n').append(p);}return s.toString();}return "";
   }

   String historyText() {
      var out = new StringBuilder();
      for (Row row : rows()) {
         Task task = tasks.stream().filter(t -> t.id == row.id()).findFirst().orElseThrow();
         out.append('#').append(row.id()).append("  ").append(row.phase());
         if (task.elapsedMillis >= 0) out.append("  ·  用时 ").append(ExecutionReport.duration(task.elapsedMillis));
         out.append('\n').append(detail(row.id())).append("\n\n");
      }
      return out.isEmpty() ? "本轮还没有任务。" : out.toString().stripTrailing();
   }

   String summary() {
      StringBuilder var1 = (new StringBuilder("可编辑队列目标: ")).append(this.target == null ? "未锁定" : this.target).append("\n队列状态: ").append(this.halted ? "已终止：" + this.reason : (!this.reserved() ? "尚未启动" : (this.paused ? "已暂停后续发送" : windowHold() ? "等待原窗口和会话就绪" : (this.active != null ? "执行中" : (this.externalBusy ? "等待原生当前任务结束" : (this.pending.isEmpty() ? "已排空，等待追加" : "等待持续 READY")))))).append("\n等待项: ").append(this.pending.size()).append(" | 任务正文不包含在复制诊断中");

      for(Row var3 : this.rows()) {
         Task var4 = (Task)this.tasks.stream().filter((var1x) -> var1x.id == var3.id()).findFirst().orElseThrow();
         var1.append("\n任务 #").append(var4.id).append(": ").append(var4.phase).append(" | API=").append(var4.api).append(" | 开始=").append(var4.started).append(" | 结束=").append(var4.finished).append(" | 持续 READY=").append(var4.done);
      }

      return var1.toString();
   }

   static record Dispatch(long id, String target, String prompt,List<Path> files) {
      Dispatch{files=List.copyOf(files);}
   }

   static record BatchPreview(List<String> prompts, String refusal) {
   }

   static record Row(long id, String preview, String phase, boolean pending) {
      public String toString() {
         return "#" + this.id + "  [" + this.phase + "]  " + this.preview;
      }
   }

   private static final class Task {
      final long id;
      final String prompt;
      final List<Path> files;
      String phase = "等待中";
      String api = "未调用";
      boolean invoked;
      boolean apiSuccess;
      boolean started;
      boolean finished;
      boolean done;
      boolean nativeError;
      long startedAtNanos;
      long elapsedMillis = -1;
      String reportId = "", submittedAt = "", reportAgent = "", reportSession = "";

      Task(long var1, String var3,List<Path> files) {
         this.id = var1;
         this.prompt = var3;
         this.files = List.copyOf(files);
      }
   }
}
