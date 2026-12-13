package com.github.takahirom.roborazzi.sample;

import android.graphics.HardwareRenderer;
import java.io.FileWriter;
import java.lang.reflect.Method;
import java.util.Random;
import org.robolectric.annotation.ClassName;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowNativeHardwareRenderer;
import org.robolectric.shadows.ShadowPausedSystemClock;

/**
 * EXP: keeps VSYNC on a fixed offset from Robolectric time WITHOUT copying the parent's logic.
 * It pre-subtracts the parent's per-call offset and then calls the parent, which adds it back
 * (plus the few microseconds between the two reads). VSYNC is floored to a whole millisecond
 * first, because HWUI animates in whole milliseconds (ns2ms), so that small error can't change
 * the animation time.
 */
@Implements(value = HardwareRenderer.class, minSdk = 29, callNativeMethodsByDefault = true)
public class PrecompVsyncHardwareRenderer extends ShadowNativeHardwareRenderer {
  private static long vsyncOffsetNanos = Long.MIN_VALUE;
  private static long lastUptimeNanos;
  private static long maxErrorNanos;
  private static final Random random = new Random();

  @Implementation
  protected int syncAndDrawFrame(@ClassName("android.graphics.FrameInfo") Object frameInfo) {
    try {
      delayIfRequested();
      Class<?> fi = frameInfo.getClass();
      long[] f = (long[]) fi.getField("frameInfo").get(frameInfo);
      int vsyncIdx = fi.getField("VSYNC").getInt(null);
      long vsync = f[vsyncIdx];
      long uptimeNanos = uptimeNanos();
      boolean mapped = vsync > 0 && vsync < Long.MAX_VALUE;
      if (mapped) {
        long target = vsync + vsyncOffset(uptimeNanos, System.nanoTime() - uptimeNanos);
        target -= target % 1_000_000L;
        // The parent adds (nanoTime - uptime) again; subtract our estimate of it.
        long hostOffsetEstimate = System.nanoTime() - uptimeNanos;
        f[vsyncIdx] = target - hostOffsetEstimate;
        trace(uptimeNanos, vsync, target, f, fi);
        long before = System.nanoTime();
        Method parent =
            ShadowNativeHardwareRenderer.class.getDeclaredMethod("syncAndDrawFrame", fi);
        parent.setAccessible(true);
        int result = (int) parent.invoke(this, frameInfo);
        recordError(before - (hostOffsetEstimate + uptimeNanos));
        f[vsyncIdx] = vsync;
        return result;
      }
      Method parent = ShadowNativeHardwareRenderer.class.getDeclaredMethod("syncAndDrawFrame", fi);
      parent.setAccessible(true);
      return (int) parent.invoke(this, frameInfo);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void trace(long up, long vsync, long target, long[] f, Class<?> fi) {
    String t = System.getProperty("exp.trace");
    if (t == null || t.isEmpty()) return;
    try (FileWriter w = new FileWriter(t, true)) {
      w.write("up=" + up + " vsync=" + vsync + " targetMs=" + target / 1_000_000 + " intended=" + f[fi.getField("INTENDED_VSYNC").getInt(null)] + " passed=" + f[fi.getField("VSYNC").getInt(null)] + "\n");
    } catch (Exception ignored) {
    }
  }

  private static long uptimeNanos() throws ReflectiveOperationException {
    Method m = ShadowPausedSystemClock.class.getDeclaredMethod("uptimeNanos");
    m.setAccessible(true);
    return (long) m.invoke(null);
  }

  private static synchronized long vsyncOffset(long uptimeNanos, long hostOffset) {
    if (vsyncOffsetNanos == Long.MIN_VALUE) {
      vsyncOffsetNanos = hostOffset + Long.getLong("exp.headroomNanos", 0L);
    } else if (uptimeNanos < lastUptimeNanos) {
      vsyncOffsetNanos += lastUptimeNanos - uptimeNanos + 100_000_000L;
    }
    lastUptimeNanos = uptimeNanos;
    return vsyncOffsetNanos;
  }

  static void delayForExperiment() { delayIfRequested(); }

  private static void delayIfRequested() {
    String range = System.getProperty("exp.delay");
    if (range == null || range.isEmpty()) return;
    String[] p = range.split("-");
    int lo = Integer.parseInt(p[0]);
    int hi = Integer.parseInt(p[1]);
    try {
      Thread.sleep(lo + random.nextInt(hi - lo + 1));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  // Lower bound of the error the parent adds: host time already elapsed before calling it.
  private static synchronized void recordError(long elapsedSinceEstimate) {
    if (elapsedSinceEstimate <= maxErrorNanos) return;
    maxErrorNanos = elapsedSinceEstimate;
    String log = System.getProperty("exp.log");
    if (log == null) return;
    try (FileWriter w = new FileWriter(log, true)) {
      w.write("used; new max pre-call error ns=" + maxErrorNanos + "\n");
    } catch (Exception ignored) {
    }
  }
}
