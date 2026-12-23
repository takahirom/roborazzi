package com.github.takahirom.roborazzi;

import android.graphics.HardwareRenderer;
import android.os.Build;
import android.os.SystemClock;
import android.view.SurfaceView;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNativeHardwareRenderer;
import org.robolectric.shadows.ShadowPausedSystemClock;
import org.robolectric.shadows.ShadowView;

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
 * <p>Only the static nSyncAndDrawFrame is replaced. Robolectric can leave a HardwareRenderer
 * subclass (ThreadedRenderer) with the shadow of an earlier test after a test configures another
 * HardwareRenderer shadow; an instance method here would then fail with a ClassCastException in
 * tests that never record, and a static method is not affected.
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

  // Per sandbox: a recording belongs to one test, and resetAfterTest() ends it with the test.
  private static volatile boolean active;
  private static long recordingOffset;
  private static final AtomicInteger mappedWhileActive = new AtomicInteger();
  private static Support support;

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
    final Method uptimeNanos; // null before Robolectric 4.15
    final Method nativeBinding; // used when the stock shadow does not handle nSyncAndDrawFrame
    /** The stock shadow's own nSyncAndDrawFrame when it applies to this SDK; this class hides it. */
    final Method parentNative;
    /** HardwareRenderer.nForceDrawNextFrame, used from SDK 35, where HWUI implements it. */
    final Method forceDrawNextFrame;
    final int vsyncIndex;
    final String missing;

    Support(Method uptimeNanos, Method nativeBinding, Method parentNative, Method forceDrawNextFrame, int vsyncIndex, String missing) {
      this.uptimeNanos = uptimeNanos;
      this.nativeBinding = nativeBinding;
      this.parentNative = parentNative;
      this.forceDrawNextFrame = forceDrawNextFrame;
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
      return support().missing == null;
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

  static synchronized Support support() {
    if (support != null) return support;
    StringBuilder missing = new StringBuilder();
    Method uptime = null, binding = null, force = null;
    int vsync = -1;
    try {
      Field v = Class.forName("android.graphics.FrameInfo").getDeclaredField("VSYNC");
      v.setAccessible(true);
      vsync = v.getInt(null);
    } catch (ReflectiveOperationException e) {
      missing.append("android.graphics.FrameInfo.VSYNC: ").append(e).append("; ");
    }
    if (RuntimeEnvironment.getApiLevel() >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
      try {
        force = HardwareRenderer.class.getDeclaredMethod("nForceDrawNextFrame", long.class);
        force.setAccessible(true);
      } catch (NoSuchMethodException e) {
        missing.append("HardwareRenderer.nForceDrawNextFrame; ");
      }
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
    support = new Support(uptime, binding, parentNative, force, vsync, missing.length() == 0 ? null : missing.toString());
    return support;
  }

  private static IllegalStateException unsupported(String reason) {
    return new IllegalStateException(
        "Roborazzi cannot make RenderThread animations (such as ripples) repeat in this video on this Robolectric version: "
            + reason
            + ". Set the Gradle property (or, without the Roborazzi Gradle plugin, the system property) "
            + ENABLED_PROPERTY + "=false to record with Robolectric's own"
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
    long uptime = robolectricUptimeNanos(s);
    synchronized (HWUI) {
      long floor = Math.max(HWUI[HIGH], System.nanoTime()) + MARGIN_NANOS;
      recordingOffset = ceilMs(floor - uptime);
      HWUI[RECORDED] = 1;
    }
    mappedWhileActive.set(0);
    active = true;
  }

  /**
   * Called for each captured frame before it is kept, to catch recordings where no frame went
   * through this shadow. Frame 0 is checked first, so such a recording fails before any frame is
   * kept.
   */
  static void checkRecordedFrame(Callable<List<View>> capturedViews) {
    if (mappedWhileActive.get() != 0) return;
    // Robolectric draws this frame without HWUI (e.g. before 4.14, software is its default), so no
    // RenderThread animation is in it.
    if (!robolectricCapturesThroughHwui(capturedViews)) return;
    throw unsupported("no frame drawn during the recording went through Roborazzi's HardwareRenderer shadow");
  }

  /**
   * Whether Roborazzi copies the pixels of the window or surface that shows the view. It draws a
   * view whose root is not the decor view of a Window, such as a PopupWindow's, in software.
   */
  private static boolean isCapturedWithPixelCopy(View view) {
    if (view instanceof SurfaceView) return true;
    try {
      view.getRootView().getClass().getDeclaredField("mWindow");
      return true;
    } catch (NoSuchFieldException e) {
      return false;
    }
  }

  /** Asks Robolectric whether it captures any of the views with HWUI, as its PixelCopy shadow does. */
  private static boolean robolectricCapturesThroughHwui(Callable<List<View>> capturedViews) {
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
      List<View> views = capturedViews.call();
      // Without a view to ask about, assume HWUI, so the recording fails instead of differing.
      if (views.isEmpty()) return true;
      for (View view : views) {
        if (isCapturedWithPixelCopy(view)
            && (boolean) canTakeScreenshot.invoke(null, view.getRootView())) {
          return true;
        }
      }
      return false;
    } catch (Exception e) {
      throw sneaky(e);
    }
  }

  /** End of a recording. Later frames keep host-rate time, shifted above the recorded VSYNCs. */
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
    boolean recordingFrame = active;
    // Read before taking HWUI: nothing under HWUI may wait for this class's monitor, which
    // stopRecording() holds while it takes HWUI.
    long uptime = recordingFrame ? robolectricUptimeNanos(s) : 0;
    long passed;
    boolean force = false;
    synchronized (HWUI) {
      if (recordingFrame) {
        // Robolectric's clock when the frame is synced, not the given VSYNC: Robolectric 4.17+ has
        // already moved that to host time. Robolectric's looper is paused while the frame is drawn,
        // so this is the same every run. It can be up to a frame later than the frame's VSYNC when
        // Choreographer runs a frame late.
        passed = uptime + recordingOffset;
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
      forceDrawNextFrame(s, nativeProxy);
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
    // Counts frames that HWUI got with the rewritten VSYNC, so checkRecordedFrame can tell that the
    // recording went through this shadow.
    if (recordingFrame) {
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

  private static void forceDrawNextFrame(Support s, long nativeProxy) {
    try {
      s.forceDrawNextFrame.invoke(null, nativeProxy);
    } catch (InvocationTargetException e) {
      throw sneaky(e.getCause());
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  private static long robolectricUptimeNanos(Support s) {
    Method uptimeNanos = s.uptimeNanos;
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
}
