package com.github.takahirom.roborazzi.sample;

import static org.robolectric.util.reflector.Reflector.reflector;

import android.graphics.HardwareRenderer;
import android.os.Build;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ClassName;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowNativeHardwareRenderer;
import org.robolectric.shadows.ShadowPausedSystemClock;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;
import org.robolectric.util.reflector.WithType;

/** EXP: replaces syncAndDrawFrame so VSYNC follows Robolectric's clock. Compiles against android.jar. */
@Implements(value = HardwareRenderer.class, minSdk = 29, callNativeMethodsByDefault = true)
public class VirtualVsyncHardwareRenderer extends ShadowNativeHardwareRenderer {
  private static boolean MARKED;
  @RealObject private HardwareRenderer real;

  private static long vsyncOffsetNanos = Long.MIN_VALUE;
  private static long lastUptimeNanos;
  private static long lastMappedVsync;
  private static final java.util.Random NS_RANDOM = new java.util.Random();

  @Implementation
  protected int syncAndDrawFrame(@ClassName("android.graphics.FrameInfo") Object frameInfo) {
    PrecompVsyncHardwareRenderer.delayForExperiment();
    if (!MARKED) { MARKED = true; try (java.io.FileWriter w = new java.io.FileWriter(System.getProperty("exp.log") + ".provider", true)) { w.write("virtual shadow used\n"); } catch (java.io.IOException e) { throw new RuntimeException(e); } }
    try {
      Class<?> fi = frameInfo.getClass();
      long[] f = (long[]) field(fi, "frameInfo").get(frameInfo);
      int vsyncIdx = field(fi, "VSYNC").getInt(null);
      String[] names = {
        "INTENDED_VSYNC", "VSYNC", "HANDLE_INPUT_START", "ANIMATION_START",
        "PERFORM_TRAVERSALS_START", "DRAW_START", "FRAME_DEADLINE", "FRAME_START_TIME"
      };
      int[] idx = new int[names.length];
      for (int i = 0; i < names.length; i++) {
        try {
          idx[i] = field(fi, names[i]).getInt(null);
        } catch (NoSuchFieldException e) {
          idx[i] = -1;
        }
      }
      long uptimeNanos = robolectricUptimeNanos();
      long offset = System.nanoTime() - uptimeNanos;
      long vsync = f[vsyncIdx];
      adjust(f, idx, offset);
      boolean forceDraw = false;
      if (vsync > 0 && vsync < Long.MAX_VALUE) {
        long mapped = vsync + vsyncOffset(uptimeNanos, offset);
        if (Boolean.getBoolean("exp.ns")) {
          mapped -= mapped % 1_000_000L;
          mapped += NS_RANDOM.nextInt(2001);
        }
        f[vsyncIdx] = mapped;
        forceDraw = sameVsync(mapped);
        SpyVsyncHardwareRenderer.t("full rv=" + vsync + " host=" + (vsync + offset) + " mapped=" + mapped + " same=" + forceDraw);
      }
      if (forceDraw) {
        reflector(Ref.class, real).forceDrawNextFrame();
      }
      int result = reflector(Ref.class, real).syncAndDrawFrame(frameInfo);
      SpyVsyncHardwareRenderer.t("result=" + result);
      adjust(f, idx, -offset);
      f[vsyncIdx] = vsync;
      return result;
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  private static long robolectricUptimeNanos() throws ReflectiveOperationException {
    Method m = ShadowPausedSystemClock.class.getDeclaredMethod("uptimeNanos");
    m.setAccessible(true);
    return (long) m.invoke(null);
  }

  private static synchronized boolean sameVsync(long mapped) {
    if (RuntimeEnvironment.getApiLevel() < Build.VERSION_CODES.VANILLA_ICE_CREAM) return false;
    boolean same = lastMappedVsync != 0 && Math.abs(mapped - lastMappedVsync) < 2_000_000L;
    lastMappedVsync = mapped;
    return same;
  }

  private static synchronized long vsyncOffset(long uptimeNanos, long hostOffset) {
    if (vsyncOffsetNanos == Long.MIN_VALUE) {
      vsyncOffsetNanos = hostOffset;
    } else if (uptimeNanos < lastUptimeNanos) {
      vsyncOffsetNanos += lastUptimeNanos - uptimeNanos + 100_000_000L;
    }
    lastUptimeNanos = uptimeNanos;
    return vsyncOffsetNanos;
  }

  private static java.lang.reflect.Field field(Class<?> c, String name) throws NoSuchFieldException {
    java.lang.reflect.Field f = c.getDeclaredField(name);
    f.setAccessible(true);
    return f;
  }

  private static void adjust(long[] f, int[] idx, long offset) {
    for (int i : idx) {
      if (i >= 0 && i < f.length && f[i] > 0 && f[i] < Long.MAX_VALUE) f[i] += offset;
    }
  }

  @ForType(HardwareRenderer.class)
  interface Ref {
    @Direct
    int syncAndDrawFrame(@WithType("android.graphics.FrameInfo") Object frameInfo);

    void forceDrawNextFrame();

    @Direct
    void registerAnimatingRenderNode(android.graphics.RenderNode node);

    @Direct
    void registerVectorDrawableAnimator(@WithType("android.view.NativeVectorDrawableAnimator") Object animator);
  }

  @Implementation
  protected void registerAnimatingRenderNode(android.graphics.RenderNode node) {
    logRtAnimator("node");
    reflector(Ref.class, real).registerAnimatingRenderNode(node);
  }

  @Implementation
  protected void registerVectorDrawableAnimator(@ClassName("android.view.NativeVectorDrawableAnimator") Object animator) {
    logRtAnimator("avd");
    reflector(Ref.class, real).registerVectorDrawableAnimator(animator);
  }

  private static void logRtAnimator(String kind) {
    String test = "?";
    String origin = "?";
    for (StackTraceElement e : new Throwable().getStackTrace()) {
      String c = e.getClassName();
      if (test.equals("?") && c.startsWith("com.github.takahirom.roborazzi.sample.") && c.endsWith("Test")) test = c + "." + e.getMethodName();
      if (origin.equals("?") && (c.contains("Ripple") || c.contains("VectorDrawable") || c.contains("AnimatedImage"))) origin = c;
    }
    try (java.io.FileWriter w = new java.io.FileWriter(System.getProperty("exp.log") + ".rtanim", true)) {
      w.write(kind + " test=" + test + " origin=" + origin + "\n");
    } catch (java.io.IOException e) {
      throw new RuntimeException(e);
    }
  }
}
