package local.acp.diagnostics;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

final class ObservationState {
   private static final int MAX_EVENTS = 200;
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
   private final Deque<String> events = new ArrayDeque<>();
   private long generation;
   private boolean active;
   private String target;

   long start() {
      ++this.generation;
      this.active = true;
      this.target = null;
      return this.generation;
   }

   void stop() {
      this.active = false;
      ++this.generation;
      this.target = null;
   }

   void bind(String var1) {
      this.target = var1;
   }

   boolean isActive() {
      return this.active;
   }

   long generation() {
      return this.generation;
   }

   String target() {
      return this.target;
   }

   boolean accepts(long var1, String var3, boolean var4) {
      return this.active && this.generation == var1 && this.target != null && Objects.equals(this.target, var3) && !var4;
   }

   void append(String var1) {
      if (this.events.size() == 200) {
         this.events.removeFirst();
      }

      Deque<String> var10000 = this.events;
      String var10001 = TIME.format(LocalTime.now());
      var10000.addLast(var10001 + "  " + var1);
   }

   String text() {
      return String.join("\n", this.events);
   }

   int size() {
      return this.events.size();
   }
}
