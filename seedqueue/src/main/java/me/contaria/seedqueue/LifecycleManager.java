package me.contaria.seedqueue;

import java.util.ArrayList;
import java.util.Map;
import java.util.Map.Entry;
import me.voidxwalker.worldpreview.WorldPreview;
import net.minecraft.client.Minecraft;
import me.contaria.seedqueue.*;
import me.contaria.seedqueue.queue.*;

import static me.contaria.seedqueue.SeedQueue.*;

/**
 * 生命周期：关服流程、退出看门狗与卡顿看门狗。
 */
public final class LifecycleManager {
   private LifecycleManager() {
   }

   /**
    * 关闭所有队列服务端并保存状态。
    */
   public static void shutdown() {
      /**
       * 退出看门狗：超时后强制结束 JVM。
       */
      startExitWatchdog();
      shuttingDown = true;
      boolean flag = Minecraft.getInstance().level != null;

      for (QueueEntry entry : flag ? new java.util.ArrayList<QueueEntry>() : new java.util.ArrayList<>(ENTRIES)) {
         if (!entry.selected && !entry.transferred && entry != liveEntry) {
            try {
               // 先 discard：它会置为 DISCARDED、唤醒 park 中的服务端线程，再 halt；
               // 反过来先 halt(false) 会一直等待仍在 park 的服务端线程，导致关机卡住。
               entry.parked = false;
               entry.discard();
            } catch (Throwable error) {
               LOGGER.warn("[seedqueue] failed to discard queued entry #{} during shutdown", entry.number, error);
            }
         }
      }

      if (liveEntry != null) {
         WorldPreview.deactivateExternal();
         liveEntry = null;
      }

      ENTRIES.clear();
      QueueExecutors.shutdown();
      startExitWatchdog();
      LOGGER.info("[seedqueue] shut down background queue");
   }
   /**
    * 退出看门狗：关机后若仍有线程存活则兜底结束 JVM。
    * 只剩空闲的第三方/原版线程池线程时不再刷 WARN 与堆栈，只记录一条 INFO。
    */
   static void startExitWatchdog() {
      if (!Boolean.parseBoolean(System.getProperty("seedqueue.exitWatchdog", "true"))) {
         return;
      }

      long value = Math.max(1000L, Long.getLong("seedqueue.exitWatchdogMs", 4000L));
      Thread thread = new Thread(() -> {
         try {
            Thread.sleep(value);
         } catch (InterruptedException interruptedException) {
            return;
         }

         java.util.List<Thread> critical = new java.util.ArrayList<>();
         java.util.List<Thread> idlePools = new java.util.ArrayList<>();
         java.util.Map<Thread, StackTraceElement[]> traces = Thread.getAllStackTraces();

         for (var entry : traces.entrySet()) {
            Thread candidate = entry.getKey();

            if (!candidate.isAlive() || candidate.isDaemon() || "DestroyJavaVM".equals(candidate.getName())) {
               continue;
            }

            if (isIdleWorkerPool(candidate, entry.getValue())) {
               idlePools.add(candidate);
            } else {
               critical.add(candidate);
            }
         }

         if (critical.isEmpty()) {
            // 给空闲线程池一点时间自行退出（例如 Sodium 正在停止 worker）
            try {
               Thread.sleep(2000L);
            } catch (InterruptedException ignored) {
               return;
            }

            java.util.List<Thread> stillIdle = new java.util.ArrayList<>();

            for (var entry : Thread.getAllStackTraces().entrySet()) {
               Thread candidate = entry.getKey();

               if (candidate.isAlive() && !candidate.isDaemon()
                  && !"DestroyJavaVM".equals(candidate.getName())
                  && isIdleWorkerPool(candidate, entry.getValue())) {
                  stillIdle.add(candidate);
               }
            }

            if (!stillIdle.isEmpty()) {
               LOGGER.info("[seedqueue] shutdown complete; only idle worker pools remain ({}), halting quietly", stillIdle.size());

               if (Boolean.parseBoolean(System.getProperty("seedqueue.exitWatchdogHalt", "true"))) {
                  Runtime.getRuntime().halt(0);
               }
            }

            return;
         }

         for (Thread candidate : critical) {
            LOGGER.warn("[seedqueue] still alive: {} ({})", candidate.getName(), candidate.getState());
            StackTraceElement[] elements = traces.get(candidate);

            if (elements != null) {
               for (int i = 0; i < Math.min(18, elements.length); i++) {
                  LOGGER.warn("[seedqueue]   at {}", elements[i]);
               }
            }
         }

         LOGGER.warn("[seedqueue] the client is still running {}ms after shutdown, halting the JVM", value);
         Runtime.getRuntime().halt(0);
      }, "SeedQueue exit watchdog");
      thread.setDaemon(true);
      thread.start();
   }
   /**
    * 判断线程是否只是空闲的线程池 worker（LinkedBlockingQueue.take / ForkJoinPool 等待任务）。
    */
   private static boolean isIdleWorkerPool(Thread thread, StackTraceElement[] stack) {
      String name = thread.getName();

      if (!name.startsWith("pool-") && !name.startsWith("ForkJoinPool")) {
         return false;
      }

      Thread.State state = thread.getState();

      if (state != Thread.State.WAITING && state != Thread.State.TIMED_WAITING) {
         return false;
      }

      for (StackTraceElement element : stack) {
         String className = element.getClassName();
         String methodName = element.getMethodName();

         if ("java.util.concurrent.LinkedBlockingQueue".equals(className) && "take".equals(methodName)) {
            return true;
         }

         if (className.startsWith("java.util.concurrent.ForkJoinPool")
            && ("awaitWork".equals(methodName) || "getTask".equals(methodName) || "managedBlock".equals(methodName))) {
            return true;
         }

         if ("java.util.concurrent.ThreadPoolExecutor".equals(className) && "getTask".equals(methodName)) {
            return true;
         }
      }

      return false;
   }
   /**
    * 运行期看门狗：检测卡顿并输出线程栈。
    */
   /**
    * 卡顿看门狗：客户端 tick 超过 8 秒没有推进时才输出线程栈，
    * 且 30 秒内最多输出一次；正常游玩时完全静默。
    */
   static void startWatchdog() {
      if (!Boolean.parseBoolean(System.getProperty("seedqueue.stallWatchdog", "true"))) {
         return;
      }

      Thread thread = new Thread(
         () -> {
            long lastReportAt = 0L;

            while (true) {
               try {
                  Thread.sleep(5000L);
               } catch (InterruptedException interruptedException) {
                  return;
               }

               long now = System.currentTimeMillis();
               long idle = now - lastClientTickAt;

               // lastClientTickAt 为 0 表示客户端还没开始 tick（启动阶段），不做判断。
               if (lastClientTickAt == 0L || idle < 8000L) {
                  continue;
               }

               if (now - lastReportAt < 30000L) {
                  continue;
               }

               lastReportAt = now;

               try {
                  java.util.Map<Thread, StackTraceElement[]> map = Thread.getAllStackTraces();
                  Thread renderThread = null;

                  for (Thread candidate : map.keySet()) {
                     if ("Render thread".equals(candidate.getName())) {
                        renderThread = candidate;
                        break;
                     }
                  }

                  LOGGER.warn("[seedqueue] client tick stalled for {}ms (render thread state={})", idle, renderThread == null ? "missing" : renderThread.getState());

                  if (renderThread != null) {
                     StringBuilder builder = new StringBuilder();

                     for (StackTraceElement element : map.get(renderThread)) {
                        builder.append("\n\tat ").append(element);
                     }

                     LOGGER.warn("[seedqueue] render thread stack:{}", builder);
                  }

                  for (var entry : map.entrySet()) {
                     if (entry.getKey().getName().startsWith("SeedQueue server")) {
                        StackTraceElement[] stack = entry.getValue();
                        LOGGER.warn(
                           "[seedqueue] watchdog: {} state={} top={}",
                           entry.getKey().getName(),
                           entry.getKey().getState(),
                           stack.length == 0 ? "n/a" : stack[0]
                        );
                     }
                  }
               } catch (Throwable error) {
                  LOGGER.warn("[seedqueue] watchdog failed", error);
               }
            }
         },
         "SeedQueue Watchdog"
      );
      thread.setDaemon(true);
      thread.setPriority(1);
      thread.start();
      LOGGER.info("[seedqueue] stall watchdog started");
   }
}
