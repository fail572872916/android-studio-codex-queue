package local.acp.diagnostics;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import kotlin.ResultKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.coroutines.intrinsics.IntrinsicsKt;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CompletableJob;
import kotlinx.coroutines.CoroutineScopeKt;
import kotlinx.coroutines.CoroutineStart;
import kotlinx.coroutines.Dispatchers;
import kotlinx.coroutines.Job;
import kotlinx.coroutines.JobKt;

final class SuspendCallBridge {
   static CompletableJob owner() {
      return JobKt.Job((Job)null);
   }

   static void launch(CompletableJob var0, Call var1, BiConsumer<Object, Throwable> var2) {
      BuildersKt.launch(CoroutineScopeKt.CoroutineScope(var0.plus(Dispatchers.getDefault())), EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT, (var2x, var3) -> {
         final AtomicBoolean var4 = new AtomicBoolean();
         Continuation<Object> var5 = new Continuation<>() {
            public CoroutineContext getContext() {
               return var3.getContext();
            }

            public void resumeWith(Object var1) {
               if (var4.compareAndSet(false, true)) {
                  try {
                     SuspendCallBridge.deliver(var1, var2);
                  } finally {
                     var3.resumeWith(Unit.INSTANCE);
                  }

               }
            }
         };

         try {
            JobKt.ensureActive(var3.getContext());
            Object var6 = var1.invoke(var5);
            if (var6 == IntrinsicsKt.getCOROUTINE_SUSPENDED()) {
               return var6;
            }

            if (var4.compareAndSet(false, true)) {
               deliver(var6, var2);
            }
         } catch (Throwable var7) {
            if (var4.compareAndSet(false, true)) {
               var2.accept((Object)null, var7);
            }
         }

         return Unit.INSTANCE;
      });
   }

   private static void deliver(Object var0, BiConsumer<Object, Throwable> var1) {
      Throwable var2 = null;

      try {
         ResultKt.throwOnFailure(var0);
      } catch (Throwable var4) {
         var2 = var4;
      }

      var1.accept(var2 == null ? var0 : null, var2);
   }

   @FunctionalInterface
   interface Call {
      Object invoke(Continuation<Object> var1);
   }
}
