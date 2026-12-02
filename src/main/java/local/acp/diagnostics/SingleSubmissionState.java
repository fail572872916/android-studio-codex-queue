package local.acp.diagnostics;

import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

final class SingleSubmissionState {
   private final AtomicBoolean processLatch;
   private String target;
   private boolean invoked;
   private boolean invalid;
   private boolean started;
   private boolean finished;
   private boolean readyAfterFinish;
   private boolean ambiguous;
   private boolean finishError;
   private String api = "未调用";
   private String notice = "尚未测试";

   SingleSubmissionState(AtomicBoolean var1) {
      this.processLatch = var1;
   }

   static boolean isolatedLayout(boolean var0, String var1, String var2, String var3, String var4, String var5) {
      if (var0 && var5 != null) {
         try {
            Path var6 = Path.of(var1).toAbsolutePath().normalize();
            Path var7 = var6.getParent();
            return var7 != null && var7.getFileName() != null && var7.getFileName().toString().startsWith("run-") && var6.equals(var7.resolve("config")) && Path.of(var2).toAbsolutePath().normalize().equals(var7.resolve("system")) && Path.of(var3).toAbsolutePath().normalize().equals(var7.resolve("plugins")) && Path.of(var4).toAbsolutePath().normalize().equals(var7.resolve("log")) && Path.of(var5).toAbsolutePath().normalize().equals(var7.resolve("sample-project"));
         } catch (RuntimeException var8) {
            return false;
         }
      } else {
         return false;
      }
   }

   static String refusal(Guard var0) {
      if (!var0.correctBuild()) {
         return "IDE 版本不匹配";
      } else if (!var0.projectEnabled()) {
         return "此项目未启用，或项目窗口已改变";
      } else if (var0.observing() && var0.listenerAttached()) {
         if (var0.expectedId() != null && !var0.expectedId().isBlank()) {
            if (!Objects.equals(var0.expectedId(), var0.currentId())) {
               return "当前候选不是锁定的已有会话";
            } else if ("codex-acp".equals(var0.hostAgent()) && "codex-acp".equals(var0.metadataAgent())) {
               if (!"READY".equals(var0.status())) {
                  return "目标会话尚未 READY";
               } else {
                  return !var0.trusted() ? "项目尚未允许原生 Agent 运行" : null;
               }
            } else {
               return "宿主与元数据必须同时指向 codex-acp";
            }
         } else {
            return "请先锁定当前原生 Codex 会话";
         }
      } else {
         return "请先开始观察并注册生命周期监听器";
      }
   }

   String reserve(Guard var1) {
      String var2 = refusal(var1);
      if (var2 != null) {
         return var2;
      } else if (!this.processLatch.compareAndSet(false, true)) {
         return "本 IDE 进程的单次测试机会已使用；不会重试";
      } else {
         this.target = var1.currentId();
         this.notice = "已锁定目标，等待最后检查；不会自动重试";
         return null;
      }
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

   boolean wasInvoked() {
      return this.invoked;
   }

   boolean accepts(String var1) {
      return this.invoked && !this.invalid && Objects.equals(this.target, var1);
   }

   void invoked() {
      this.invoked = true;
      this.api = "等待 API 返回";
      this.notice = "等待原生任务开始；请勿同时手动发送消息";
   }

   void apiSuccess(String var1) {
      if (!this.invalid) {
         if (!Objects.equals(this.target, var1)) {
            this.ambiguous = true;
            this.api = "Success，但返回 ID 不匹配";
            this.notice = "结果存在歧义；不会重试";
         } else {
            this.api = "Success（仅代表提交入口返回，不代表任务完成）";
         }

      }
   }

   void apiOther(String var1) {
      if (!this.invalid) {
         this.api = var1;
         this.notice = "请核对原生会话；不会重试";
      }

   }

   void started(String var1) {
      if (this.accepts(var1)) {
         if (this.started) {
            this.ambiguous = true;
         }

         this.started = true;
      }
   }

   void finished(String var1, boolean var2) {
      if (this.accepts(var1)) {
         if (!this.started || this.finished) {
            this.ambiguous = true;
         }

         this.finished = true;
         this.finishError = var2;
         this.notice = "已观察结束，等待随后采样到 READY";
      }
   }

   void status(String var1, String var2) {
      if (this.accepts(var1) && this.finished && "READY".equals(var2)) {
         this.readyAfterFinish = true;
         this.notice = this.ambiguous ? "事件存在歧义，请核对原生记录" : (this.finishError ? "已回到 READY，但结束事件报告了错误或取消" : "已观察开始、无错误结束及随后 READY；请核对原生 B_DONE 标记");
      }

   }

   void invalidate(String var1) {
      if (this.reserved() && !this.invalid) {
         this.invalid = true;
         this.notice = var1 + "；本次结果停止关联，不会重试";
      }
   }

   String summary() {
      String var10000 = this.target == null ? "未锁定" : this.target;
      return "单次测试目标: " + var10000 + "\nAPI: " + this.api + "\n主任务开始: " + this.started + " | 结束: " + this.finished + " | 结束后 READY: " + this.readyAfterFinish + "\n事件歧义: " + this.ambiguous + " | 已解除关联: " + this.invalid + "\n单次测试状态: " + this.notice;
   }

   static record Guard(boolean projectEnabled, boolean observing, boolean correctBuild, boolean listenerAttached, String expectedId, String currentId, String hostAgent, String metadataAgent, String status, boolean trusted) {
   }
}
