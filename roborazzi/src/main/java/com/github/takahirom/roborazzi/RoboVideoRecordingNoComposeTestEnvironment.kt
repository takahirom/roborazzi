package com.github.takahirom.roborazzi

import android.content.Context
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Choreographer
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.util.concurrent.TimeUnit

// This file must not refer to Compose: tests of View-only apps, which may not have Compose on the
// classpath, call the functions here.

/**
 * Records the whole screen (all window roots) of a test that has no Compose test environment.
 * Compose content in an ordinary Activity, for example one launched with `ActivityScenario`, can
 * be recorded, as well as classic Views and their animators. In a test that has a
 * `ComposeTestRule` or uses `runComposeUiTest { }`, pass that instead of
 * [NoComposeTestEnvironment].
 *
 * ```kotlin
 * ActivityScenario.launch(MainActivity::class.java).use { scenario ->
 *   recordScreenRoboVideo(
 *     environment = NoComposeTestEnvironment,
 *     filePath = "build/outputs/roborazzi/video.gif",
 *   ) {
 *     scenario.onActivity { it.findViewById<View>(R.id.button).performClick() }
 *     delay(300)
 *   }
 * }
 * ```
 *
 * The recording advances Robolectric's main Looper frame by frame, with Robolectric's Choreographer
 * paused ([ShadowChoreographer.setPaused]) until it ends. It needs Robolectric with
 * `LooperMode.Mode.PAUSED`, and fails when Compose content on the screen is not confirmed to follow
 * the main Looper, instead of recording it frozen. If your app's own work moves the clock past the
 * end of a frame, the video plays that part faster than real time.
 *
 * The output format and the compare/verify behavior are the same as for a recording with a Compose
 * test environment. So is the settling after [block], but it counts the Choreographer's frames
 * instead of 16ms ones. When the Roborazzi task is disabled, this function is a no-op: [block] is
 * not executed.
 */
@ExperimentalRoborazziApi
fun recordScreenRoboVideo(
  environment: NoComposeTestEnvironment,
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  block: RoboVideoRecorderScope.() -> Unit
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordScreenRoboVideo(
    environment = environment,
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    block = block
  )
}

@ExperimentalRoborazziApi
fun recordScreenRoboVideo(
  @Suppress("UNUSED_PARAMETER") environment: NoComposeTestEnvironment,
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  block: RoboVideoRecorderScope.() -> Unit
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordVideoWithMainLooper(file, videoOptions, roborazziOptions, block) { windows ->
    RoboComponent.Screen(rootsOrderByDepth = windows, roborazziOptions = roborazziOptions)
  }
}

/**
 * Records this View as a video in a test that has no Compose test environment. The View has to be in
 * a window, such as that of an Activity, when the recording starts. It may contain
 * Compose content, such as a `ComposeView` in an ordinary Activity. Like [captureRoboImage] on a
 * View, it records only this View, not dialogs or other windows; use [recordScreenRoboVideo] to
 * include them. See [recordScreenRoboVideo] for how the recording works.
 *
 * ```kotlin
 * view.recordRoboVideo(NoComposeTestEnvironment) {
 *   view.findViewById<View>(R.id.icon).animate().translationX(100f)
 *   delay(300)
 * }
 * ```
 */
@ExperimentalRoborazziApi
fun View.recordRoboVideo(
  environment: NoComposeTestEnvironment,
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  block: RoboVideoRecorderScope.() -> Unit
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordRoboVideo(
    environment = environment,
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    block = block
  )
}

@ExperimentalRoborazziApi
fun View.recordRoboVideo(
  @Suppress("UNUSED_PARAMETER") environment: NoComposeTestEnvironment,
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  block: RoboVideoRecorderScope.() -> Unit
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  val view = this
  check(view.isAttachedToWindow) {
    "Recording a video of a View needs it to be in a window, but $view is not attached to one. " +
      "Add it to an Activity first, for example with setContentView."
  }
  recordVideoWithMainLooper(file, videoOptions, roborazziOptions, block, capturedViews = { listOf(view) }) {
    RoboComponent.View(view = view, roborazziOptions = roborazziOptions)
  }
}

@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
private fun recordVideoWithMainLooper(
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  block: RoboVideoRecorderScope.() -> Unit,
  capturedViews: () -> List<View> = ::windowRoots,
  rootComponentForFrame: (windows: List<androidx.test.espresso.Root>) -> RoboComponent,
) {
  check(Build.FINGERPRINT == "robolectric") {
    "Recording a video with NoComposeTestEnvironment needs Robolectric, because it advances " +
      "Robolectric's main Looper clock. Build.FINGERPRINT is \"${Build.FINGERPRINT}\"."
  }
  check(ShadowLooper.looperMode() == LooperMode.Mode.PAUSED) {
    "Recording a video with NoComposeTestEnvironment needs LooperMode.Mode.PAUSED, but the looper " +
      "mode is ${ShadowLooper.looperMode()}."
  }
  check(Looper.myLooper() == Looper.getMainLooper()) {
    "Recording a video with NoComposeTestEnvironment has to be called on the main thread, because " +
      "it runs the main Looper, but it was called on \"${Thread.currentThread().name}\"."
  }
  // Before the clock is touched: with the Choreographer paused, a Compose test environment can
  // wait forever for a frame.
  checkMainLooperDrivesContent(fetchRobolectricWindowRoots())
  recordVideoWithClock(
    clockFactory = ::MainLooperRoboVideoClock,
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    block = block,
    capturedViews = capturedViews,
  ) {
    // Again for each frame: the block can add windows and content.
    val windows = fetchRobolectricWindowRoots()
    checkMainLooperDrivesContent(windows)
    rootComponentForFrame(windows)
  }
}

private fun checkMainLooperDrivesContent(windows: List<androidx.test.espresso.Root>) {
  try {
    Class.forName("androidx.compose.ui.platform.ViewRootForTest")
  } catch (e: ClassNotFoundException) {
    return // Without Compose on the classpath there is no Compose content.
  }
  checkMainLooperDrivesComposeContent(windows.map { it.decorView })
}

/** Drives only Robolectric's main Looper: View animators, Choreographer frames and Compose content. */
@OptIn(InternalRoborazziApi::class)
private class MainLooperRoboVideoClock(
  private val renderThreadClock: RenderThreadClock,
) : RoboVideoClock {
  /** Rounded up: the delay can have a fraction of a millisecond. */
  private val frameMillis: Long
    get() = ShadowChoreographer.getFrameDelay().plusNanos(999_999).toMillis()

  /**
   * Counted, because the time doesn't tell: one jump of the clock runs only one frame however far
   * it goes, and work that moves the clock can use up a step.
   */
  override var framesRun: Long = 0
    private set

  private val frameCounter = object : Choreographer.FrameCallback {
    override fun doFrame(frameTimeNanos: Long) {
      framesRun++
      Choreographer.getInstance().postFrameCallback(this)
    }
  }

  override fun <T> withManualClock(body: () -> T): T {
    // Robolectric's Choreographer is not paused by default: a requested frame moves the clock and
    // runs at once. A running animation then plays to its end within one idle(), and an infinite
    // one never lets idle() return. So pause it before the first idle(), and don't idle after
    // restoring it. When paused, a frame waits until the clock reaches it.
    val wasPaused = ShadowChoreographer.isPaused()
    ShadowChoreographer.setPaused(true)
    try {
      runFirstFrames()
      renderThreadClock.start()
      try {
        Choreographer.getInstance().postFrameCallback(frameCounter)
        return body()
      } finally {
        Choreographer.getInstance().removeFrameCallback(frameCounter)
        renderThreadClock.stop()
      }
    } finally {
      ShadowChoreographer.setPaused(wasPaused)
      if (!wasPaused) {
        // A frame requested while paused still waits for the clock, and the Choreographer requests
        // no other one until it runs. Reach it, so animations go on when the test idles next.
        ShadowSystemClock.advanceBy(ShadowChoreographer.getFrameDelay())
      }
    }
  }

  /**
   * Runs the frames that lay out content set just before the recording, so it is visible in frame
   * 0 even when the test had already paused the Choreographer: one for the content, one for a
   * window that the first one opened.
   */
  private fun runFirstFrames() {
    var frameRan = false
    val callback = Choreographer.FrameCallback { frameRan = true }
    Choreographer.getInstance().postFrameCallback(callback)
    try {
      ShadowLooper.shadowMainLooper().idle()
      idleUntil(SystemClock.uptimeMillis() + 2 * frameMillis)
    } finally {
      Choreographer.getInstance().removeFrameCallback(callback)
    }
    check(frameRan) {
      "No Choreographer frame ran while the clock advanced by two frames (frame delay " +
        "${ShadowChoreographer.getFrameDelay()}), so the video would show a frozen screen. " +
        "Robolectric runs the frames of a paused Choreographer from a listener in " +
        "ShadowPausedSystemClock.staticListeners. If your test setup clears that list (a workaround " +
        "for robolectric/robolectric#9709, fixed in Robolectric 4.15), remove that."
    }
  }

  override fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit) {
    val deadline = SystemClock.uptimeMillis() + stepMillis
    // Run what the block posted first, so it falls within this step.
    ShadowLooper.shadowMainLooper().idle()
    callOnAdvanceTime(
      stepMillis,
      onAdvanceTime,
      currentTimeMillis = { SystemClock.uptimeMillis() }
    )
    // The hook may have moved only the clock, even to the deadline. Run what is due by now.
    ShadowLooper.shadowMainLooper().idle()
    idleUntil(deadline)
  }

  /**
   * A frame runs when the clock is moved to or past its time, at the time the clock then has, and
   * only then requests the next one. Advance by 1ms at a time, so every frame runs on time (up to
   * 1ms late if the frame delay has a fraction of a millisecond). Work that runs meanwhile, and
   * onAdvanceTime, may move the clock too, so go on until a deadline, not for a duration.
   *
   * Work that moves the clock past the deadline makes this step longer than its frame is shown.
   * Don't shorten the next step for it: a step that doesn't advance looks like a settled UI, and
   * the recording would end before later changes.
   */
  private fun idleUntil(deadline: Long) {
    while (SystemClock.uptimeMillis() < deadline) {
      ShadowLooper.shadowMainLooper().idleFor(1, TimeUnit.MILLISECONDS)
    }
  }
}

/**
 * Shared entry for all Android recording overloads. They differ only in the clock ([clockFactory])
 * and in [rootComponentForFrame], which produces the [RoboComponent] to capture for each frame (a
 * single Compose node or View vs. all screen window roots).
 */
@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
internal fun recordVideoWithClock(
  clockFactory: (RenderThreadClock) -> RoboVideoClock,
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  setup: () -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit,
  capturedViews: () -> List<View> = ::windowRoots,
  rootComponentForFrame: () -> RoboComponent,
) {
  requireAwtRuntime("Recording a video")
  roborazziOptions.requireNoFailOnNoLabelForFrames()
  val renderThreadClock = RenderThreadClock.forThisRecording(roborazziOptions)
  recordRoboVideoToFile(
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    clock = clockFactory(renderThreadClock),
    oneDpPx = TypedValue.applyDimension(
      TypedValue.COMPLEX_UNIT_DIP,
      1f,
      ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics
    ) * roborazziOptions.recordOptions.resizeScale.toFloat(),
    setup = setup,
    captureFrame = { onCanvas ->
      capture(
        rootComponent = rootComponentForFrame(),
        roborazziOptions = roborazziOptions,
        onCanvas = { canvas ->
          // Before the frame is kept, so a recording the clock can't fix keeps no frame.
          try {
            renderThreadClock.checkFrame(capturedViews)
          } catch (e: Throwable) {
            canvas.release()
            throw e
          }
          onCanvas(canvas.requireAwtRoboCanvas("Recording a video"))
        }
      )
    },
    block = block,
  )
}
