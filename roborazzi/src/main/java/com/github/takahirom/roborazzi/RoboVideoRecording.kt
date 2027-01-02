package com.github.takahirom.roborazzi

import android.os.SystemClock
import androidx.compose.ui.test.MainTestClock
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * Set once the Robolectric [org.robolectric.shadows.ShadowLooper] class is found to be missing so
 * that [idleMainLooperFor] stops attempting (and logging) on every subsequent frame.
 */
private var mainLooperIdlingUnavailable = false

/**
 * Advances the Robolectric main Looper's virtual clock by [stepMillis]. Delayed work on the main
 * Looper, such as `Handler.postDelayed`, only runs when that clock advances, and
 * [androidx.compose.ui.test.MainTestClock.advanceTimeBy] does not advance it.
 *
 * No-op when Robolectric is not on the classpath; the failure is logged once (via
 * [roborazziDebugLog]) and no further attempts are made.
 */
internal fun idleMainLooperFor(stepMillis: Long) {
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
 * In `runComposeUiTest { }`, pass the test instead of a rule:
 * `recordRoboVideo(composeUiTest = this)`.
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
 * [captureRoboImage]. In `runComposeUiTest { }`, pass the test instead of a rule:
 * `recordScreenRoboVideo(composeUiTest = this)`.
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
 * Runs [body] while Robolectric's Choreographer uses a frame delay of 1ms instead of 15ms. An
 * unpaused Choreographer moves the clock by the frame delay for every frame that is requested, on
 * top of the time the recording advances. With 15ms, a screen that redraws runs its clock
 * 45ms or more ahead per video frame, which [UptimePace] can't make up for in a 17ms step.
 */
private inline fun <T> withShortestFrameDelay(body: () -> T): T {
  // Reading the frame delay in LEGACY throws.
  val hasFrameDelay = try {
    ShadowLooper.looperMode() != LooperMode.Mode.LEGACY
  } catch (e: NoClassDefFoundError) {
    // Not running on Robolectric, as in idleMainLooperFor().
    false
  }
  if (!hasFrameDelay) return body()
  val originalFrameDelay = ShadowChoreographer.getFrameDelay()
  ShadowChoreographer.setFrameDelay(Duration.ofMillis(1))
  try {
    return body()
  } finally {
    ShadowChoreographer.setFrameDelay(originalFrameDelay)
  }
}

/**
 * Advances [SystemClock.uptimeMillis] to where the video is, rather than by a duration: running a
 * frame, or capturing one, moves that clock too, and the extra time would add up.
 */
private class UptimePace(private var targetMillis: Long) {
  fun advanceBy(millis: Long) {
    val now = SystemClock.uptimeMillis()
    // Something, such as a View animator that runs to its end at once, moved the clock far ahead.
    // Go on from there: waiting for the video to catch up would stop the clock. The limit doesn't
    // depend on the step, as the last step of a delay() can be as short as 1ms.
    if (now - targetMillis >= FAR_AHEAD_MILLIS) targetMillis = now
    targetMillis += millis
    // Not when the clock is already there: idling runs frames, which would move it further ahead.
    if (targetMillis > now) idleMainLooperFor(targetMillis - now)
  }

  private companion object {
    /** More than the frames of a busy screen move the clock, which is a few milliseconds. */
    const val FAR_AHEAD_MILLIS = 50L
  }
}

/**
 * Adapts a Compose test environment running under Robolectric to the shared recording loop. A
 * JUnit4 [ComposeTestRule] and a [androidx.compose.ui.test.ComposeUiTest] share the same Android
 * test environment, so both pass their [mainClock] and `waitForIdle` here.
 */
@OptIn(InternalRoborazziApi::class)
private class ComposeMainClockRoboVideoClock(
  private val mainClock: MainTestClock,
  private val waitForIdle: () -> Unit,
  private val renderThreadClock: RenderThreadClock,
) : RoboVideoClock {
  // Starts at the first step, so that time the setup block takes isn't taken off that step.
  private val uptimePace by lazy { UptimePace(SystemClock.uptimeMillis()) }

  override fun <T> withManualClock(body: () -> T): T {
    val wasAutoAdvance = mainClock.autoAdvance
    waitForIdle()
    mainClock.autoAdvance = false
    try {
      // Inside the try so a failed start restores the Compose clock; before setup and frame 0.
      renderThreadClock.start()
      try {
        return withShortestFrameDelay(body)
      } finally {
        renderThreadClock.stop()
      }
    } finally {
      mainClock.autoAdvance = wasAutoAdvance
      waitForIdle()
    }
  }

  override fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit) {
    // Created here at the first step, so that time the hook below takes counts as part of it.
    val uptimePace = uptimePace
    // Apply state changes made since the last step (e.g. a state written in the block) first, so
    // the frames they schedule fall within this step rather than after it.
    waitForIdle()
    val remainingMillis =
      callOnAdvanceTime(stepMillis, onAdvanceTime, currentTimeMillis = { mainClock.currentTime })
    // Advance the two clocks in turns of 1ms. Code can wait on one and read the other: touch-robot
    // suspends with delay(), which follows the Compose clock here, and then places the finger by
    // SystemClock. If one clock moved by a whole step first, it would place it once per video frame.
    //
    // Advance by exactly one frame step, as on Desktop. Without ignoreFrameDuration the clock
    // rounds each advance up to a multiple of the 16ms frame duration, so 1ms would become 16ms.
    val alreadyAdvancedMillis = stepMillis - remainingMillis
    for (elapsedMillis in 1..stepMillis) {
      if (elapsedMillis > alreadyAdvancedMillis) {
        mainClock.advanceTimeBy(1, ignoreFrameDuration = true)
      }
      uptimePace.advanceBy(1)
    }
    // When the hook advanced the whole step: advanceTimeBy runs the work due at the end of the
    // step, which the scheduler's own advanceTimeBy in the hook leaves for runCurrent().
    if (remainingMillis == 0L) mainClock.advanceTimeBy(0, ignoreFrameDuration = true)
    waitForIdle()
  }
}

private fun recordVideo(
  composeRule: ComposeTestRule,
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  setup: () -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit,
  rootComponentForFrame: () -> RoboComponent,
) = recordVideoWithComposeMainClock(
  mainClock = composeRule.mainClock,
  waitForIdle = composeRule::waitForIdle,
  file = file,
  videoOptions = videoOptions,
  roborazziOptions = roborazziOptions,
  setup = setup,
  block = block,
  rootComponentForFrame = rootComponentForFrame,
)

/**
 * Shared entry for the [ComposeTestRule] overloads here and the
 * [androidx.compose.ui.test.ComposeUiTest] overloads, which live in their own file so that they
 * don't refer to `ui-test-junit4` types. Callers supply the Compose [mainClock] and [waitForIdle]
 * of their test environment, and [rootComponentForFrame], which produces the [RoboComponent] to
 * capture for each frame (a single Compose node vs. all screen window roots).
 */
@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
internal fun recordVideoWithComposeMainClock(
  mainClock: MainTestClock,
  waitForIdle: () -> Unit,
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  setup: () -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit,
  rootComponentForFrame: () -> RoboComponent,
) = recordVideoWithClock(
  clockFactory = { renderThreadClock ->
    ComposeMainClockRoboVideoClock(mainClock, waitForIdle, renderThreadClock)
  },
  file = file,
  videoOptions = videoOptions,
  roborazziOptions = roborazziOptions,
  setup = setup,
  block = block,
  rootComponentForFrame = rootComponentForFrame,
)
