package local.acp.diagnostics;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

final class FixedQueueState {
   static final long QUIET_NANOS = 2000000000L;
   private final AtomicBoolean processLatch;
   private final List<Task> tasks = List.of(new Task("C"), new Task("D"));
   private String target;
   private int next;
   private Task active;
   private Dispatch dispatch;
   private boolean halted;
   private String reason;

   FixedQueueState(AtomicBoolean var1) {
      this.processLatch = var1;
   }

   boolean reserved() {
      return this.target != null;
   }

   boolean usedInProcess() {
      return this.processLatch.get();
   }

   String target() {
      return this.target;
   }

   boolean halted() {
      return this.halted;
   }

   String haltReason() {
      return this.reason;
   }

   boolean complete() {
      return this.reserved() && !this.halted && this.next == this.tasks.size() && this.active == null;
   }

   boolean running() {
      return this.reserved() && !this.halted && !this.complete();
   }

   boolean accepts(Dispatch var1) {
      return !this.halted && var1 != null && var1 == this.dispatch && this.active != null;
   }

   String begin(SingleSubmissionState.Guard var1) {
      String var2 = SingleSubmissionState.refusal(var1);
      if (var2 != null) {
         return var2;
      } else if (!this.processLatch.compareAndSet(false, true)) {
         return "本 IDE 进程已启动过固定队列；不会重试";
      } else {
         this.target = var1.currentId();
         return null;
      }
   }

   void observe(SingleSubmissionState.Guard var1, long var2) {
      if (this.running()) {
         SingleSubmissionState.Guard var4 = new SingleSubmissionState.Guard(var1.projectEnabled(), var1.observing(), var1.correctBuild(), var1.listenerAttached(), var1.expectedId(), var1.currentId(), var1.hostAgent(), var1.metadataAgent(), "READY", var1.trusted());
         String var5 = SingleSubmissionState.refusal(var4);
         if (var5 == null && Objects.equals(this.target, var1.currentId())) {
            if (this.active != null) {
               if ("READY".equals(var1.status()) && this.active.apiSuccess && this.active.started && this.active.finished) {
                  if (!this.active.readySeen) {
                     this.active.readySeen = true;
                     this.active.readySince = var2;
                     this.active.phase = "已结束，核对持续 READY";
                  }

               } else {
                  this.active.readySeen = false;
               }
            }
         } else {
            this.halt(var5 == null ? "目标会话已改变" : var5);
         }
      }
   }

   Dispatch takeNext(SingleSubmissionState.Guard var1, long var2) {
      if (!this.running()) {
         return null;
      } else {
         this.observe(var1, var2);
         if (this.halted) {
            return null;
         } else {
            if (this.active != null) {
               if (!this.active.readySeen || var2 - this.active.readySince < 2000000000L) {
                  return null;
               }

               this.active.done = true;
               this.active.phase = "生命周期完成（回复标记待核对）";
               this.active = null;
               this.dispatch = null;
            }

            if (this.next == this.tasks.size()) {
               return null;
            } else {
               String var4 = SingleSubmissionState.refusal(var1);
               if (var4 != null) {
                  this.halt(var4);
                  return null;
               } else {
                  this.active = (Task)this.tasks.get(this.next++);
                  this.active.phase = "提交准备中";
                  this.dispatch = new Dispatch((long)this.next, this.target, this.active.name, this.active.prompt, this.active.marker);
                  return this.dispatch;
               }
            }
         }
      }
   }

   boolean invoked(Dispatch var1) {
      if (this.accepts(var1) && !this.active.invoked) {
         this.active.invoked = true;
         this.active.phase = "已调用，等待主任务";
         this.active.api = "等待返回";
         return true;
      } else {
         return false;
      }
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
      if (this.accepts(var1) && Objects.equals(this.target, var2)) {
         if (this.active.invoked && !this.active.started && !this.active.finished) {
            this.active.started = true;
            this.active.phase = "执行中";
            this.active.readySeen = false;
         } else {
            this.halt("主任务开始事件重复或顺序异常");
         }
      }
   }

   void finished(Dispatch var1, String var2, boolean var3) {
      if (this.accepts(var1) && Objects.equals(this.target, var2)) {
         if (this.active.invoked && this.active.started && !this.active.finished && !var3) {
            this.active.finished = true;
            this.active.readySeen = false;
            this.active.phase = "已结束，等待 API Success 及 READY";
         } else {
            this.halt(var3 ? "主任务报告错误或取消" : "主任务结束事件重复或顺序异常");
         }
      }
   }

   void halt(String var1) {
      if (this.reserved() && !this.halted && !this.complete()) {
         this.halted = true;
         this.reason = var1;
         if (this.active != null) {
            this.active.phase = "已停止关联；请核对原生任务";
         }

         for(int var2 = this.next; var2 < this.tasks.size(); ++var2) {
            ((Task)this.tasks.get(var2)).phase = "已阻止发送";
         }

      }
   }

   String summary() {
      StringBuilder var1 = (new StringBuilder("固定队列目标: ")).append(this.target == null ? "未锁定" : this.target).append("\n队列状态: ").append(this.halted ? "已停止：" + this.reason : (this.complete() ? "两条生命周期完成；请核对原生 C_DONE、D_DONE 标记" : (this.reserved() ? "运行中" : "尚未启动")));

      for(Task var3 : this.tasks) {
         var1.append("\n任务 ").append(var3.name).append(": ").append(var3.phase).append(" | API=").append(var3.api).append(" | 开始=").append(var3.started).append(" | 结束=").append(var3.finished).append(" | 持续 READY=").append(var3.done);
      }

      return var1.toString();
   }

   static record Dispatch(long token, String target, String name, String prompt, String marker) {
   }

   private static final class Task {
      final String name;
      final String marker;
      final String prompt;
      String phase = "等待中";
      String api = "未调用";
      boolean invoked;
      boolean apiSuccess;
      boolean started;
      boolean finished;
      boolean done;
      long readySince;
      boolean readySeen;

      Task(String var1) {
         this.name = var1;
         this.marker = "ACP_QUEUE_TEST_" + var1 + "_DONE";
         this.prompt = "只读取当前隔离测试项目根目录的 README.txt，用一句话概括内容，最后输出 " + this.marker + "。不要修改任何文件，不要运行终端命令。";
      }
   }
}
