package com.github.takahirom.roborazzi;

import static org.robolectric.util.reflector.Reflector.reflector;

import android.graphics.HardwareRenderer;
import android.os.Build;
import android.os.SystemClock;
import java.util.concurrent.Callable;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ClassName;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNativeHardwareRenderer;
import org.robolectric.shadows.ShadowPausedSystemClock;
import org.robolectric.shadows.ShadowView;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;
import org.robolectric.util.reflector.WithType;

/**
 * Robolectric's native HardwareRenderer shadow, except that while a video is recorded the VSYNC
 * handed to HWUI follows Robolectric's clock instead of host time. RenderThread animations, such as
 * ripples, then show the same frames every run.
 *
 * <p>HWUI keeps one process-wide "latest vsync" and ignores any VSYNC that is not newer than it
 * (TimeLord::vsyncReceived). So every value handed to native keeps increasing across recordings,
 * tests and sandboxes:
 *
 * <ul>
 *   <li>Before the first recording of the process: Robolectric's implementation, untouched.
 *   <li>While recording: Robolectric time plus an offset chosen at the start of the recording. The
 *       offset puts the first frame {@link #MARGIN_NANOS} above anything HWUI has seen and above
 *       host time, and is a whole number of milliseconds, so animations started inside the
 *       recording see the same millisecond deltas every run. Animations started before the
 *       recording jump ahead by at least the margin, so they are finished.
 *   <li>After a recording: Robolectric's VSYNC plus a shift that keeps it above the last recorded
 *       VSYNC. On Robolectric 4.17+, whose VSYNC is host time, animation keeps the host's rate. Before
 *       4.17, whose VSYNC is Robolectric time, HWUI no longer snaps to host time (it is ahead), so
 *       animation follows Robolectric's clock.
 * </ul>
 *
 * <p>Used only through {@link RoboVideoShadowProvider}, which picks Robolectric's own shadow when
 * this class does not recognise it, or when {@link #ENABLED_PROPERTY} is {@code false}.
 */
@InternalRoborazziApi
@Implements(value = HardwareRenderer.class, minSdk = 29, callNativeMethodsByDefault = true)
public class RoboVideoHardwareRendererShadow extends ShadowNativeHardwareRenderer {
  /** {@code false} picks Robolectric's own HardwareRenderer shadow, so none of this code runs. */
  static final String ENABLED_PROPERTY = "roborazzi.video.syncRenderThreadClock";

  /** Far enough that host time never catches up with a recording (HWUI then snaps to host time). */
  static final long MARGIN_NANOS = 3_600_000_000_000L;
  /** HWUI's CanvasContext drops a frame as AlreadyDrawn when its vsync is this close to the last. */
  private static final long ALREADY_DRAWN_NANOS = 2_000_000L;
  private static final long MS = 1_000_000L;

  /**
   * State that must match HWUI's process-wide RenderThread, so it is shared by all Robolectric
   * sandboxes (each sandbox loads its own copy of this class): see {@link RoboVideoHwuiState}.
   * Guarded by synchronizing on it.
   * [0] highest VSYNC handed to native, [1] shift applied after a recording, [2] recorded (0/1).
   */
  private static final long[] HWUI = hwuiState();

  private static final int HIGH = 0;
  private static final int SHIFT = 1;
  private static final int RECORDED = 2;

  @RealObject private HardwareRenderer real;

  // Per sandbox: a recording belongs to one test, and resetAfterTest() ends it with the test.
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
    /** Set by nSyncAndDrawFrame once the rewritten VSYNC reached HWUI. */
    boolean mapped;

    Pending(long[] array, HardwareRenderer renderer, long robolectricVsync) {
      this.array = array;
      this.renderer = renderer;
      this.robolectricVsync = robolectricVsync;
    }
  }

  private static long[] hwuiState() {
    // Each sandbox loads its own copy of Roborazzi, but they share the loaders above it. Use the copy
    // of the outermost loader that knows the class, so every sandbox in this JVM sees the same array.
    // Outside a sandbox that is this class's own loader.
    long[] state = null;
    for (ClassLoader loader = RoboVideoHardwareRendererShadow.class.getClassLoader();
        loader != null;
        loader = loader.getParent()) {
      try {
        Field field =
            Class.forName(RoboVideoHwuiState.class.getName(), true, loader).getDeclaredField("STATE");
        field.setAccessible(true);
        state = (long[]) field.get(null);
      } catch (ClassNotFoundException | NoClassDefFoundError e) {
        // This loader and its parents do not know Roborazzi.
        break;
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }
    if (state == null) {
      throw new IllegalStateException("No loader has " + RoboVideoHwuiState.class.getName());
    }
    return state;
  }

  /** What this Robolectric offers. missing is null when everything is there. */
  static final class Support {
    final Method parentSync; // Robolectric 4.17+; null on older versions, where the real method is stock
    final Method uptimeNanos; // null before Robolectric 4.15
    final Method nativeBinding; // used when the stock shadow does not handle nSyncAndDrawFrame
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

  static boolean isEnabled() {
    return !"false".equalsIgnoreCase(System.getProperty(ENABLED_PROPERTY, "true"));
  }

  /**
   * Whether Robolectric's shadow has a shape this class can wrap transparently. Called by the shadow
   * picker; when false the picker returns Robolectric's shadow and none of this code runs.
   */
  static boolean shapeSupported() {
    try {
      Support s = support();
      // Robolectric 4.17+ has syncAndDrawFrame(FrameInfo) in this shape; before 4.17 it has neither
      // method. Anything else is a shape this class does not know.
      return s.missing == null
          && (s.parentSync != null || !hasMethodNamed("syncAndDrawFrame", "adjustFrameInfoTimes"));
    } catch (Throwable t) {
      return false;
    }
  }

  /**
   * Whether frames drawn in this test go through HWUI's RenderThread, so a recording needs this
   * class. They don't with legacy graphics, below SDK 29, or when Robolectric captures screenshots
   * in software; recordings there keep working as they did, without this class.
   */
  static boolean isNeededForRecording() {
    return isEnabled()
        && RuntimeEnvironment.getApiLevel() >= Build.VERSION_CODES.Q
        && ShadowView.useRealGraphics()
        && "hardware".equalsIgnoreCase(System.getProperty("robolectric.pixelCopyRenderMode", "hardware"));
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
   * Whether this class really is HardwareRenderer's shadow in this sandbox. A test may override it
   * (@Config(shadows = ...)); then no frame would go through this class.
   */
  private static boolean isActiveShadow() {
    HardwareRenderer probe = new HardwareRenderer();
    try {
      return Shadow.extract(probe) instanceof RoboVideoHardwareRendererShadow;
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
      // Before Robolectric 4.15: robolectricUptimeNanos() falls back to the millisecond clock.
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
    return support;
  }

  private static IllegalStateException unsupported(String reason) {
    return new IllegalStateException(
        "Roborazzi cannot make RenderThread animations (such as ripples) repeat in this video on this Robolectric version: "
            + reason
            + ". Set the Gradle property " + ENABLED_PROPERTY + "=false to record with Robolectric's own"
            + " HardwareRenderer; then RenderThread animations may differ on every run.");
  }

  /**
   * Start of a recording. Fails, so that only recordings fail, when the rewrite isn't possible; it
   * runs before the first frame is captured, so no file is written.
   */
  static synchronized void startRecording() {
    Support s = support();
    if (s.missing != null) {
      throw unsupported("missing " + s.missing);
    }
    if (!shapeSupported() || !isActiveShadow()) {
      throw unsupported("Roborazzi's HardwareRenderer shadow is not active (an unknown shape of Robolectric's shadow, or another shadow is configured)");
    }
    String mode = String.valueOf(ShadowLooper.looperMode());
    if (!mode.equals("PAUSED") && !mode.equals("INSTRUMENTATION_TEST")) {
      throw unsupported("the looper mode is " + mode + ", not PAUSED");
    }
    if (active) {
      throw new IllegalStateException("Another video recording is already active");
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
   * Called for each captured frame before it is kept. A frame whose rewrite did not take effect
   * already failed in syncAndDrawFrame; this catches recordings where no frame went through this
   * shadow at all. Frame 0 is checked first, so such a recording fails before any frame is kept.
   */
  static void checkRecordedFrame(Callable<View> capturedWindow) {
    int eligible = eligibleWhileActive.get();
    int mapped = mappedWhileActive.get();
    if (eligible == 0) {
      // Robolectric draws this frame without HWUI (e.g. before 4.14, software is its default), so no
      // RenderThread animation is in it.
      if (!robolectricCapturesThroughHwui(capturedWindow)) return;
      throw unsupported("no frame drawn during the recording went through Roborazzi's HardwareRenderer shadow");
    }
    if (mapped != eligible) {
      throw unsupported("the recording drew " + eligible + " frames but the VSYNC rewrite took effect on " + mapped + " of them");
    }
  }

  /** End of a recording. Later frames keep host-rate time, shifted above the recorded VSYNCs. */
  /** Asks Robolectric whether it captures the window with HWUI, as its PixelCopy shadow does. */
  private static boolean robolectricCapturesThroughHwui(Callable<View> capturedWindow) {
    Method canTakeScreenshot;
    try {
      canTakeScreenshot =
          Class.forName("org.robolectric.shadows.HardwareRenderingScreenshot")
              .getDeclaredMethod("canTakeScreenshot", View.class);
      canTakeScreenshot.setAccessible(true);
    } catch (ReflectiveOperationException e) {
      // Before Robolectric 4.12, which only draws in software.
      return false;
    }
    try {
      View window = capturedWindow.call();
      // Without a window to ask about, assume HWUI, so the recording fails instead of differing.
      return window == null || (boolean) canTakeScreenshot.invoke(null, window);
    } catch (Exception e) {
      throw sneaky(e);
    }
  }

  static synchronized void stopRecording() {
    if (!active) return;
    active = false;
    synchronized (HWUI) {
      HWUI[SHIFT] = Math.max(HWUI[SHIFT], ceilMs(HWUI[HIGH] + ALREADY_DRAWN_NANOS - System.nanoTime()));
    }
  }

  /** Called from the ShadowProvider reset after each test: a recording never outlives its test. */
  static void resetAfterTest() {
    stopRecording();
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
      throw unsupported("a frame was drawn without the VSYNC rewrite (sync result " + result + ")");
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
    Method uptimeNanos = support().uptimeNanos;
    if (uptimeNanos == null) return SystemClock.uptimeMillis() * 1_000_000L;
    try {
      return (long) uptimeNanos.invoke(null);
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
