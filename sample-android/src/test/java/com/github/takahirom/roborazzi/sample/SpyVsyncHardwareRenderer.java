package com.github.takahirom.roborazzi.sample;

import static org.robolectric.util.reflector.Reflector.reflector;

import android.graphics.HardwareRenderer;
import android.os.Build;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ClassName;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNativeHardwareRenderer;
import org.robolectric.shadows.ShadowPausedSystemClock;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;
import org.robolectric.util.reflector.WithType;

/**
 * EXP: rewrites the VSYNC that HWUI sees so RenderThread animations follow Robolectric's clock while
 * a video is recorded.
 *
 * <p>HWUI keeps one process-wide "latest vsync" and ignores any VSYNC that is not newer than it
 * (TimeLord::vsyncReceived). So every value handed to native must keep increasing across
 * recordings, tests and sandboxes:
 *
 * <ul>
 *   <li>Before the first recording of the process: Robolectric's implementation, untouched.
 *   <li>While recording: Robolectric time plus an offset chosen at the start of the recording. The
 *       offset puts the first frame {@link #MARGIN_NANOS} above anything HWUI has seen and above
 *       host time, and is a whole number of milliseconds, so animations started inside the
 *       recording see the same millisecond deltas every run. Animations started before the
 *       recording jump ahead by at least the margin, so they are finished.
 *   <li>After a recording: Robolectric's host-time VSYNC plus a constant shift that keeps it above
 *       the last recorded VSYNC. Host-rate animation, as Robolectric does, just shifted.
 * </ul>
 */
@Implements(value = HardwareRenderer.class, minSdk = 29, callNativeMethodsByDefault = true)
public class SpyVsyncHardwareRenderer extends ShadowNativeHardwareRenderer {
  /** Far enough that host time never catches up with a recording (HWUI then snaps to host time). */
  static final long MARGIN_NANOS = 3_600_000_000_000L;
  /** HWUI's CanvasContext drops a frame as AlreadyDrawn when its vsync is this close to the last. */
  private static final long ALREADY_DRAWN_NANOS = 2_000_000L;
  private static final long MS = 1_000_000L;
  private static final boolean BREAK_NATIVE = Boolean.getBoolean("exp.breakNative");

  /**
   * State that must match HWUI's process-wide RenderThread, so it is shared by all Robolectric
   * sandboxes (each sandbox loads its own copy of this class). A long[] is a bootstrap class, so
   * every sandbox sees the same instance. Guarded by synchronizing on it.
   * [0] highest VSYNC handed to native, [1] shift applied after a recording, [2] recorded (0/1).
   */
  private static final long[] HWUI = hwuiState();

  private static final int HIGH = 0;
  private static final int SHIFT = 1;
  private static final int RECORDED = 2;

  @RealObject private HardwareRenderer real;

  private static volatile boolean active;
  private static long recordingOffset;
  private static final AtomicInteger eligibleWhileActive = new AtomicInteger();
  private static final AtomicInteger mappedWhileActive = new AtomicInteger();
  private static final ThreadLocal<Pending> pending = new ThreadLocal<>();
  private static Support support;

  private static final class Pending {
    final long[] array;
    final HardwareRenderer renderer;
    final long robolectricVsync;
    /** Set by nSyncAndDrawFrame once HWUI drew this frame with the rewritten VSYNC. */
    boolean mapped;

    Pending(long[] array, HardwareRenderer renderer, long robolectricVsync) {
      this.array = array;
      this.renderer = renderer;
      this.robolectricVsync = robolectricVsync;
    }
  }

  private static long[] hwuiState() {
    synchronized (System.getProperties()) {
      Object o = System.getProperties().get("roborazzi.exp.hwuiVsyncState");
      if (!(o instanceof long[])) {
        o = new long[3];
        System.getProperties().put("roborazzi.exp.hwuiVsyncState", o);
      }
      return (long[]) o;
    }
  }

  /** What this Robolectric offers for recording. missing is null when everything is there. */
  static final class Support {
    final Method parentSync; // Robolectric 4.17+; null on older versions, where the real method is stock
    final Method uptimeNanos;
    final Method nativeBinding; // SDK 35+
    /** The stock shadow's own nSyncAndDrawFrame when it applies to this SDK; this class hides it. */
    final Method parentNative;
    final Field frameInfoField;
    final int vsyncIndex;
    final String missing;

    Support(Method parentSync, Method uptimeNanos, Method nativeBinding, Method parentNative, Field frameInfoField, int vsyncIndex, String missing) {
      this.parentSync = parentSync;
      this.uptimeNanos = uptimeNanos;
      this.nativeBinding = nativeBinding;
      this.parentNative = parentNative;
      this.frameInfoField = frameInfoField;
      this.vsyncIndex = vsyncIndex;
      this.missing = missing;
    }
  }

  /**
   * Whether Robolectric's shadow has a shape this class can wrap transparently. Called by the shadow
   * picker; when false the picker returns Robolectric's shadow and none of this code runs.
   */
  static boolean shapeSupported() {
    if (Boolean.getBoolean("exp.breakShape")) { log("shape supported=false (exp.breakShape)"); return false; }
    try {
      Support s = support();
      // Robolectric 4.17+ has syncAndDrawFrame(FrameInfo) in this shape; before 4.17 it has neither
      // method. Anything else is a shape this class does not know.
      boolean ok = s.missing == null
          && (s.parentSync != null || !hasMethodNamed("syncAndDrawFrame", "adjustFrameInfoTimes"));
      log("shape supported=" + ok + " missing=" + s.missing);
      return ok;
    } catch (Throwable t) {
      log("shape check failed: " + t);
      return false;
    }
  }

  /** 4.17+: the stock shadow's syncAndDrawFrame(FrameInfo). */
  private static Method findParentSync(Class<?> frameInfoClass) {
    for (Method m : ShadowNativeHardwareRenderer.class.getDeclaredMethods()) {
      if (m.getName().equals("syncAndDrawFrame")
          && m.getParameterCount() == 1
          && m.getParameterTypes()[0].isAssignableFrom(frameInfoClass)
          && m.getReturnType() == int.class) {
        m.setAccessible(true);
        return m;
      }
    }
    return null;
  }

  /**
   * Whether this class really is HardwareRenderer's shadow in this sandbox. The picker may choose it
   * while a test overrides it (@Config(shadows = ...)) or picks another one; then no frame would go
   * through this class, and only the end-of-block backstop would notice, after frames were captured.
   */
  private static boolean isActiveShadow() {
    HardwareRenderer probe = new HardwareRenderer();
    try {
      Object shadow = org.robolectric.shadow.api.Shadow.extract(probe);
      boolean ok = shadow instanceof SpyVsyncHardwareRenderer;
      log("active shadow=" + (shadow == null ? null : shadow.getClass().getName()));
      return ok;
    } finally {
      probe.destroy();
    }
  }

  /** The stock shadow's static nSyncAndDrawFrame, if its @Implementation covers this SDK. */
  private static Method findParentNative() {
    try {
      Method m = ShadowNativeHardwareRenderer.class.getDeclaredMethod("nSyncAndDrawFrame", long.class, long[].class, int.class);
      Implementation impl = m.getAnnotation(Implementation.class);
      int api = RuntimeEnvironment.getApiLevel();
      if (impl == null || api < impl.minSdk() || (impl.maxSdk() != -1 && api > impl.maxSdk())) return null;
      m.setAccessible(true);
      return m;
    } catch (NoSuchMethodException e) {
      return null;
    }
  }

  /** Before 4.17 the stock shadow has none of these; any of them in another shape is unknown. */
  private static boolean hasMethodNamed(String... names) {
    for (Method m : ShadowNativeHardwareRenderer.class.getDeclaredMethods()) {
      for (String n : names) {
        if (m.getName().equals(n)) return true;
      }
    }
    return false;
  }

  static synchronized Support support() {
    if (support != null) return support;
    StringBuilder missing = new StringBuilder();
    Method parentSync = null, uptime = null, binding = null;
    Field fi = null;
    int vsync = -1;
    try {
      Class<?> frameInfoClass = Class.forName("android.graphics.FrameInfo");
      fi = frameInfoClass.getDeclaredField("frameInfo");
      fi.setAccessible(true);
      Field v = frameInfoClass.getDeclaredField("VSYNC");
      v.setAccessible(true);
      vsync = v.getInt(null);
      parentSync = findParentSync(frameInfoClass);
    } catch (ReflectiveOperationException e) {
      missing.append("android.graphics.FrameInfo fields: ").append(e).append("; ");
    }
    try {
      uptime = ShadowPausedSystemClock.class.getDeclaredMethod("uptimeNanos");
      uptime.setAccessible(true);
    } catch (NoSuchMethodException e) {
      missing.append("ShadowPausedSystemClock.uptimeNanos(); ");
    }
    Method parentNative = findParentNative();
    if (parentNative == null) {
      // The stock shadow does not handle nSyncAndDrawFrame on this SDK: the real native is called.
      try {
        binding = HardwareRenderer.class.getDeclaredMethod("$$robo$$nSyncAndDrawFrame$nativeBinding", long.class, long[].class, int.class);
        binding.setAccessible(true);
      } catch (NoSuchMethodException e) {
        missing.append("neither the stock nSyncAndDrawFrame nor HardwareRenderer.$$robo$$nSyncAndDrawFrame$nativeBinding; ");
      }
    }
    support = new Support(parentSync, uptime, binding, parentNative, fi, vsync, missing.length() == 0 ? null : missing.toString());
    log("support missing=" + support.missing + " parentSync=" + (parentSync != null));
    return support;
  }

  /** Start of a recording. Fails, so only recording users fail, when the rewrite isn't possible. */
  public static synchronized void startRecording() {
    Support s = support();
    if (!shapeSupported() || !isActiveShadow()) {
      // The picker made the same check, so this class is not the HardwareRenderer shadow: fail
      // before the first frame is captured, so no recording is written.
      throw new IllegalStateException("Video recording cannot make RenderThread animations deterministic on this Robolectric version: " + (s.missing != null ? "missing " + s.missing : "Roborazzi's HardwareRenderer shadow is not active (unknown shape of Robolectric's shadow, or another shadow is configured).") + " Set exp.vsyncOff=true to use Robolectric's implementation.");
    }
    String mode = String.valueOf(ShadowLooper.looperMode());
    if (!mode.equals("PAUSED") && !mode.equals("INSTRUMENTATION_TEST")) {
      throw new IllegalStateException("Video recording needs a paused looper; LooperMode is " + mode);
    }
    if (active) {
      throw new IllegalStateException("A recording is already active");
    }
    long uptime = robolectricUptimeNanos();
    synchronized (HWUI) {
      long floor = Math.max(HWUI[HIGH], System.nanoTime()) + MARGIN_NANOS;
      recordingOffset = ceilMs(floor - uptime);
      HWUI[RECORDED] = 1;
    }
    eligibleWhileActive.set(0);
    mappedWhileActive.set(0);
    active = true;
  }

  /**
   * Backstop at the end of the block. A frame whose rewrite did not take effect already failed in
   * syncAndDrawFrame; this catches recordings where no frame went through this shadow at all.
   */
  public static void checkRecording() {
    int eligible = eligibleWhileActive.get();
    int mapped = mappedWhileActive.get();
    log("recording eligible=" + eligible + " mapped=" + mapped);
    if (eligible == 0) {
      throw new IllegalStateException("No frame drawn during the video recording went through Roborazzi's HardwareRenderer shadow on this Robolectric version. Set exp.vsyncOff=true to use Robolectric's implementation.");
    }
    if (mapped != eligible) {
      throw new IllegalStateException("Video recording drew " + eligible + " frames but the VSYNC rewrite took effect on " + mapped + " of them on this Robolectric version. Set exp.vsyncOff=true to use Robolectric's implementation.");
    }
  }

  /** End of a recording. Later frames keep host-rate time, shifted above the recorded VSYNCs. */
  public static synchronized void stopRecording() {
    if (!active) return;
    active = false;
    synchronized (HWUI) {
      HWUI[SHIFT] = Math.max(HWUI[SHIFT], ceilMs(HWUI[HIGH] + ALREADY_DRAWN_NANOS - System.nanoTime()));
    }
  }

  /** Called from the ShadowProvider reset after each test: a recording never outlives its test. */
  static void resetAfterTest() {
    if (active) {
      log("recording left active by a test; stopping it");
      stopRecording();
    }
  }

  @Implementation
  protected int syncAndDrawFrame(@ClassName("android.graphics.FrameInfo") Object frameInfo) {
    Support s = support();
    if (!active || s.missing != null) {
      return original(s, frameInfo);
    }
    long[] f;
    try {
      f = (long[]) s.frameInfoField.get(frameInfo);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
    long rv = f[s.vsyncIndex];
    if (rv <= 0 || rv == Long.MAX_VALUE) {
      return original(s, frameInfo);
    }
    eligibleWhileActive.incrementAndGet();
    Pending p = new Pending(f, real, rv);
    pending.set(p);
    int result;
    try {
      result = original(s, frameInfo);
    } finally {
      pending.remove();
    }
    if (!p.mapped) {
      // Fail at this frame, before it is captured: frame 0 is drawn first, so a Robolectric where
      // the rewrite never works leaves no recording behind.
      throw new IllegalStateException("Video recording drew a frame whose VSYNC rewrite did not take effect (sync result " + result + ") on this Robolectric version. Set exp.vsyncOff=true to use Robolectric's implementation.");
    }
    return result;
  }

  /** Robolectric's own implementation: the parent shadow's method on 4.17+, else the real one. */
  private int original(Support s, Object frameInfo) {
    if (s.parentSync == null) {
      return reflector(DirectRef.class, real).syncAndDrawFrame(frameInfo);
    }
    try {
      return (int) s.parentSync.invoke(this, frameInfo);
    } catch (InvocationTargetException e) {
      throw sneaky(e.getCause());
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  @Implementation
  protected static int nSyncAndDrawFrame(long nativeProxy, long[] frameInfo, int size) {
    Support s = support();
    if (s.missing != null || s.vsyncIndex < 0 || s.vsyncIndex >= frameInfo.length) {
      return callNative(nativeProxy, frameInfo, size);
    }
    int v = s.vsyncIndex;
    long given = frameInfo[v];
    if (given <= 0 || given == Long.MAX_VALUE) {
      return callNative(nativeProxy, frameInfo, size);
    }
    Pending p = pending.get();
    if (BREAK_NATIVE) p = null; // EXP: simulates a Robolectric where this hook no longer sees the array
    boolean recordingFrame = active && p != null && p.array == frameInfo;
    long passed;
    boolean force = false;
    synchronized (HWUI) {
      if (recordingFrame) {
        passed = p.robolectricVsync + recordingOffset;
      } else if (HWUI[RECORDED] != 0) {
        passed = given + HWUI[SHIFT];
      } else {
        // Never recorded in this process: exactly Robolectric's behaviour.
        HWUI[HIGH] = Math.max(HWUI[HIGH], given);
        passed = given;
      }
      if (recordingFrame) {
        long high = HWUI[HIGH];
        boolean canForce = RuntimeEnvironment.getApiLevel() >= Build.VERSION_CODES.VANILLA_ICE_CREAM;
        long min = canForce ? high : high + ALREADY_DRAWN_NANOS;
        if (passed < min) {
          // Keep recorded time monotonic. Without nForceDrawNextFrame (SDK < 35) step 2ms so HWUI
          // draws it instead of dropping it as AlreadyDrawn.
          long bump = ceilMs(min - passed);
          recordingOffset += bump;
          passed += bump;
        }
        force = canForce && passed - high < ALREADY_DRAWN_NANOS;
        HWUI[HIGH] = Math.max(high, passed);
      } else if (HWUI[RECORDED] != 0) {
        // After a recording: Robolectric's frame, shifted by a constant. Only a VSYNC below what
        // HWUI has seen raises the shift (once per jump, e.g. the first frame after a recording on
        // Robolectric < 4.17, whose VSYNC is Robolectric time, not host time); HWUI would ignore it
        // and time would stop. Equal or close VSYNCs are left to Robolectric's own handling, as
        // without a recording.
        if (passed < HWUI[HIGH]) {
          long bump = ceilMs(HWUI[HIGH] + ALREADY_DRAWN_NANOS - passed);
          HWUI[SHIFT] += bump;
          passed += bump;
        }
        HWUI[HIGH] = Math.max(HWUI[HIGH], passed);
      }
    }
    if (force) {
      reflector(InstanceRef.class, p.renderer).forceDrawNextFrame();
    }
    int result;
    if (passed == given) {
      result = callNative(nativeProxy, frameInfo, size);
    } else {
      frameInfo[v] = passed;
      try {
        result = callNative(nativeProxy, frameInfo, size);
      } finally {
        frameInfo[v] = given;
      }
    }
    // Mapped = HWUI got the rewritten VSYNC. A dropped frame is not counted against it: HWUI also
    // drops frames for reasons the rewrite cannot cause (no surface, nothing to draw), as stock does.
    if (recordingFrame) {
      p.mapped = true;
      mappedWhileActive.incrementAndGet();
    }
    if (Boolean.getBoolean("exp.traceFrames")) log("frame rec=" + recordingFrame + " given=" + given + " passed=" + passed + " force=" + force + " result=" + result + " dropped=" + ((result & HardwareRenderer.SYNC_FRAME_DROPPED) != 0) + " host=" + System.nanoTime() + " p=" + (p != null) + " api=" + RuntimeEnvironment.getApiLevel());
    return result;
  }

  /** What would run without this class: the stock shadow's static method, else the real native. */
  private static int callNative(long nativeProxy, long[] frameInfo, int size) {
    Support s = support();
    Method target = s.parentNative != null ? s.parentNative : s.nativeBinding;
    if (target == null) throw new IllegalStateException("No nSyncAndDrawFrame to call: " + s.missing);
    try {
      return (int) target.invoke(null, nativeProxy, frameInfo, size);
    } catch (InvocationTargetException e) {
      throw sneaky(e.getCause());
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  private static long robolectricUptimeNanos() {
    try {
      return (long) support().uptimeNanos.invoke(null);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  private static long ceilMs(long nanos) {
    return Math.floorDiv(nanos + MS - 1, MS) * MS;
  }

  private static RuntimeException sneaky(Throwable t) {
    if (t instanceof RuntimeException) throw (RuntimeException) t;
    if (t instanceof Error) throw (Error) t;
    throw new IllegalStateException(t);
  }

  /** Trace used by VirtualVsyncHardwareRenderer; writes only when exp.trace is set. */
  static void t(String msg) {
    String trace = System.getProperty("exp.trace");
    if (trace == null || trace.isEmpty()) return;
    try (java.io.FileWriter w = new java.io.FileWriter(trace, true)) {
      w.write(msg + "\n");
    } catch (java.io.IOException ignored) {
      // EXP diagnostics only
    }
  }

  /** EXP diagnostics: only when exp.log is set; never fails a test. */
  static void log(String msg) {
    String path = System.getProperty("exp.log");
    if (path == null || path.isEmpty()) return;
    try (java.io.FileWriter w = new java.io.FileWriter(path + ".spy", true)) {
      w.write(msg + "\n");
    } catch (java.io.IOException ignored) {
      // EXP diagnostics only
    }
  }

  @ForType(HardwareRenderer.class)
  interface InstanceRef {
    void forceDrawNextFrame();
  }

  @ForType(HardwareRenderer.class)
  interface DirectRef {
    @Direct
    int syncAndDrawFrame(@WithType("android.graphics.FrameInfo") Object frameInfo);
  }
}
