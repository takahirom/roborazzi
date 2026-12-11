package com.github.takahirom.roborazzi

import android.content.Context
import android.os.SystemClock
import android.util.TypedValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Set once the Robolectric [org.robolectric.shadows.ShadowLooper] class is found to be missing so
 * that [idleMainLooperFor] stops attempting (and logging) on every subsequent frame.
 */
private var mainLooperIdlingUnavailable = false

/**
 * Advances the Robolectric main Looper's virtual clock by [stepMillis] in lockstep with the
 * Compose main clock. Coroutine `delay()` calls made from a `LaunchedEffect` (e.g. suspend-based
 * input-gesture drivers) are scheduled on the AndroidUiDispatcher, which is backed by the main
 * Looper's message queue. Under Robolectric's PAUSED looper those delayed messages only run when
 * the Looper's clock advances, and [androidx.compose.ui.test.MainTestClock.advanceTimeBy] does not
 * advance it. Idling the Looper here lets such coroutines make progress while frames are recorded.
 *
 * No-op when Robolectric is not on the classpath; the failure is logged once (via
 * [roborazziDebugLog]) and no further attempts are made.
 */
private fun idleMainLooperFor(stepMillis: Long) {
  if (mainLooperIdlingUnavailable) return
  try {
    org.robolectric.shadows.ShadowLooper.shadowMainLooper()
      .idleFor(stepMillis, TimeUnit.MILLISECONDS)
  } catch (e: NoClassDefFoundError) {
    mainLooperIdlingUnavailable = true
    roborazziDebugLog {
      "Robolectric ShadowLooper is unavailable; skipping main looper idling while recording: $e"
    }
  }
}

/**
 * Records this node as a video (an animated image) with a fixed frame rate, so that the
 * output plays back the UI in real time. This is useful for creating recordings of the UI's
 * evolution -- animations, transitions and other time-driven changes -- that designers can review.
 *
 * The output format is chosen by the [filePath]/[file] extension: `.gif` produces a GIF (256
 * colors; the default) and `.png` produces a lossless, full-color APNG (Animated PNG). Prefer
 * `.png` when color fidelity matters. Only these animated-image formats are supported for now;
 * the "video" name was chosen so real video formats (e.g. mp4) can be added without renaming.
 *
 * Unlike [captureRoboGif], which only records visually distinct states with a fixed 1-second
 * delay, this API pauses the Compose main clock and drives it frame by frame while recording,
 * so intermediate animation frames are captured with faithful timing.
 *
 * ```kotlin
 * composeTestRule.onNodeWithTag("box").recordRoboVideo(
 *   composeRule = composeTestRule,
 *   filePath = "build/outputs/roborazzi/video.gif",
 *   videoOptions = RoboVideoOptions(fps = 10),
 * ) {
 *   composeTestRule.onNodeWithTag("toggle").performClick()
 *   delay(300)
 * }
 * ```
 *
 * After [block] returns, recording continues until the UI settles (see
 * [RoboVideoOptions.settleTimeoutMillis]), so a block that only performs a click still
 * records the whole animation the click starts.
 *
 * In compare/verify mode the recording is compared with the golden video frame by frame. When a
 * frame differs, a `_compare` video (golden and actual side by side, with a header and a timeline
 * strip marking the changed frames) and the actual video are written, and verify fails. When the
 * Roborazzi task is disabled, this function is a no-op: [block] is not executed.
 */
@ExperimentalRoborazziApi
fun SemanticsNodeInteraction.recordRoboVideo(
  composeRule: ComposeTestRule,
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  block: RoboVideoRecorderScope.() -> Unit
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordRoboVideo(
    composeRule = composeRule,
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    block = block
  )
}

@ExperimentalRoborazziApi
fun SemanticsNodeInteraction.recordRoboVideo(
  composeRule: ComposeTestRule,
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  block: RoboVideoRecorderScope.() -> Unit
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordVideo(
    composeRule = composeRule,
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    block = block,
  ) {
    // Re-fetch the node each frame so the capture reflects the current animation state.
    RoboComponent.Compose(
      node = fetchSemanticsNode("roborazzi can't find component"),
      roborazziOptions = roborazziOptions
    )
  }
}

/**
 * Records the whole screen (all window roots) as a video (an animated image) with a fixed
 * frame rate, so that the output plays back the UI in real time. This is the screen-level
 * counterpart of [recordRoboVideo], mirroring how [captureScreenRoboImage] relates to
 * [captureRoboImage].
 *
 * Prefer this over the node-scoped [recordRoboVideo] for two reasons:
 *
 * 1. **Stable, device-sized viewport.** Every frame captures the entire device screen, so all
 * frames have identical dimensions. This matches what designers expect from a screen recording.
 * A node-scoped recording, by contrast, is cropped to the node, so its dimensions change as the
 * node animates (grows/shrinks).
 * 2. **Captures window overlays.** Overlays drawn at the window root -- such as gesture
 * visualizations (e.g. touch/tap indicators) or dialogs added mid-recording -- live on separate
 * window roots and are invisible to a node-scoped capture. Capturing all window roots per frame
 * includes them.
 *
 * The output format is chosen by the [filePath]/[file] extension: `.gif` produces a GIF (256
 * colors; the default) and `.png` produces a lossless, full-color APNG (Animated PNG). Prefer
 * `.png` when color fidelity matters. Only these animated-image formats are supported for now;
 * the "video" name was chosen so real video formats (e.g. mp4) can be added without renaming.
 *
 * ```kotlin
 * recordScreenRoboVideo(
 *   composeRule = composeTestRule,
 *   filePath = "build/outputs/roborazzi/video.gif",
 *   videoOptions = RoboVideoOptions(fps = 10),
 * ) {
 *   composeTestRule.onNodeWithTag("toggle").performClick()
 *   delay(300)
 * }
 * ```
 *
 * After [block] returns, recording continues until the UI settles (see
 * [RoboVideoOptions.settleTimeoutMillis]), so a block that only performs a click still
 * records the whole animation the click starts.
 *
 * In compare/verify mode the recording is compared with the golden video frame by frame. When a
 * frame differs, a `_compare` video (golden and actual side by side, with a header and a timeline
 * strip marking the changed frames) and the actual video are written, and verify fails. When the
 * Roborazzi task is disabled, this function is a no-op: [block] is not executed.
 */
@ExperimentalRoborazziApi
fun recordScreenRoboVideo(
  composeRule: ComposeTestRule,
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  block: RoboVideoRecorderScope.() -> Unit
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordScreenRoboVideo(
    composeRule = composeRule,
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    block = block
  )
}

@ExperimentalRoborazziApi
fun recordScreenRoboVideo(
  composeRule: ComposeTestRule,
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  block: RoboVideoRecorderScope.() -> Unit
) {
  recordScreenRoboVideoAfterSetup(
    composeRule = composeRule,
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    setup = {},
    block = block,
  )
}

/**
 * [recordScreenRoboVideo] with a [setup] that runs with the Compose clock already paused and
 * before the first frame is captured. Use it to install the content to record so it is visible in
 * frame 0. It has its own name (and no default for [setup]) so the shipped
 * [recordScreenRoboVideo] signatures stay untouched.
 */
@InternalRoborazziApi
@OptIn(ExperimentalRoborazziApi::class)
fun recordScreenRoboVideoAfterSetup(
  composeRule: ComposeTestRule,
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  setup: () -> Unit,
  block: RoboVideoRecorderScope.() -> Unit,
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordVideo(
    composeRule = composeRule,
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    setup = setup,
    block = block,
  ) {
    // Idle the main Looper so windows added mid-recording (e.g. dialogs, or a gesture overlay
    // attached on a posted message) are laid out before we enumerate the roots. The recorder loop
    // already calls composeRule.waitForIdle() each step; this drains the pending Looper messages
    // that create/lay out those windows. (We deliberately avoid Espresso.onIdle() here, which can
    // interact badly with the paused Compose clock.)
    idleMainLooperFor(0)
    // Re-fetch the window roots each frame so windows added mid-recording (e.g. dialogs) are
    // included in the capture.
    RoboComponent.Screen(
      rootsOrderByDepth = fetchRobolectricWindowRoots(),
      roborazziOptions = roborazziOptions
    )
  }
}

/**
 * Like [recordScreenRoboVideoAfterSetup], but records only the view returned by [viewProvider]
 * (resolved again for every frame), so the video shows the same bounds as a still captured of that
 * view.
 *
 * As with a still captured through [captureScreenIfMultipleWindows], a frame taken while another
 * window (for example a dialog) is open records all window roots instead, so the dialog is not
 * missing from the video. Only those frames are larger; the others keep the bounds of the view.
 */
@InternalRoborazziApi
@OptIn(ExperimentalRoborazziApi::class)
fun recordViewRoboVideoAfterSetup(
  composeRule: ComposeTestRule,
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  setup: () -> Unit,
  viewProvider: () -> android.view.View,
  block: RoboVideoRecorderScope.() -> Unit,
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordVideo(
    composeRule = composeRule,
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    setup = setup,
    block = block,
  ) {
    idleMainLooperFor(0)
    val roots = fetchRobolectricWindowRoots()
    if (roots.size > 1) {
      RoboComponent.Screen(rootsOrderByDepth = roots, roborazziOptions = roborazziOptions)
    } else {
      RoboComponent.View(view = viewProvider(), roborazziOptions = roborazziOptions)
    }
  }
}


/**
 * Adapts a JUnit4 [ComposeTestRule] running under Robolectric to the shared recording loop.
 */
@OptIn(InternalRoborazziApi::class)
private class ComposeRuleRoboVideoClock(private val composeRule: ComposeTestRule) : RoboVideoClock {
  /**
   * The main Looper time (SystemClock.uptimeMillis) that the Compose main clock corresponds to:
   * the Looper time when recording started plus every step advanced since.
   *
   * Each [ComposeTestRule.waitForIdle] also moves the Looper clock: Robolectric's Choreographer
   * advances it by its frame delay (15ms by default) whenever a frame is posted, sometimes several
   * times. Idling by the step alone would let the Looper clock run ahead of the Compose clock
   * (about 1.45x at 10fps), so `Handler.postDelayed` and View animators would run faster than
   * Compose animations in the video. Idling only up to this target keeps the two in step.
   */
  private var looperTargetMillis = SystemClock.uptimeMillis()

  override fun <T> withManualClock(body: () -> T): T {
    val mainClock = composeRule.mainClock
    val wasAutoAdvance = mainClock.autoAdvance
    composeRule.waitForIdle()
    mainClock.autoAdvance = false
    looperTargetMillis = SystemClock.uptimeMillis()
    try {
      return body()
    } finally {
      mainClock.autoAdvance = wasAutoAdvance
      composeRule.waitForIdle()
    }
  }

  override fun advanceBy(stepMillis: Long) {
    // Apply state changes made since the last step (e.g. a state written in the block) first, so
    // the frames they schedule fall within this step rather than after it.
    composeRule.waitForIdle()
    // Advance by exactly one frame step, as on Desktop. Without ignoreFrameDuration the clock
    // rounds each step up to a multiple of the 16ms frame duration (100ms becomes 112ms at 10fps).
    composeRule.mainClock.advanceTimeBy(stepMillis, ignoreFrameDuration = true)
    looperTargetMillis += stepMillis
    // The waitForIdle calls may already have moved the Looper clock part of the way (or, for steps
    // shorter than a few frame delays, past the target), so idle only for what is left.
    idleMainLooperFor((looperTargetMillis - SystemClock.uptimeMillis()).coerceAtLeast(0))
    composeRule.waitForIdle()
  }
}

/**
 * Shared entry for [recordRoboVideo] and [recordScreenRoboVideo]. The only difference between
 * the two is [rootComponentForFrame], which produces the [RoboComponent] to capture for each
 * frame (a single Compose node vs. all screen window roots).
 */
@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
private fun recordVideo(
  composeRule: ComposeTestRule,
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  setup: () -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit,
  rootComponentForFrame: () -> RoboComponent,
) {
  recordRoboVideoToFile(
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    clock = ComposeRuleRoboVideoClock(composeRule),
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
        onCanvas = onCanvas
      )
    },
    block = block,
  )
}
