package io.github.takahirom.roborazzi

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.AwtRoboCanvas
import com.github.takahirom.roborazzi.DefaultFileNameGenerator
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoClock
import com.github.takahirom.roborazzi.callOnAdvanceTime
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoboVideoRecorderScope
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.fileWithRecordFilePathStrategy
import com.github.takahirom.roborazzi.provideRoborazziContext
import com.github.takahirom.roborazzi.recordRoboVideoToFile
import java.awt.image.BufferedImage
import java.io.File

/**
 * Records this node as a video (an animated image) with a fixed frame rate, driving the clock of
 * [composeUiTest] (`this` in `runDesktopComposeUiTest { }`). This has the same shape as the Android
 * `recordRoboVideo` for `runComposeUiTest`. Only the bounds of the node are captured, so the output
 * shows the content itself, like [captureRoboImage] does.
 *
 * The output format is chosen by the file extension: `.gif` (256 colors; the default) or `.png`
 * (a lossless, full-color APNG).
 *
 * The Compose main clock is paused while recording. [setup] runs with the clock paused and before
 * the first frame, so install the content there (`setContent { ... }`) to record its entrance
 * animations. [block] runs next; call `delay()` in it to advance virtual time; it can be omitted to
 * record only what [setup] starts. Recording then continues until the UI settles (see
 * [RoboVideoOptions.settleTimeoutMillis]). The node is looked up again for every frame, so it can
 * be taken before [setup] installs the content: `onRoot()` records the whole root.
 *
 * ```kotlin
 * runDesktopComposeUiTest {
 *   onRoot().recordRoboVideo(
 *     composeUiTest = this,
 *     filePath = "build/outputs/roborazzi/video.gif",
 *     setup = { setContent { MyScreen() } },
 *   ) {
 *     onNodeWithTag("toggle").performClick()
 *     delay(300)
 *   }
 * }
 * ```
 *
 * In compare/verify mode the recording is compared with the golden video frame by frame. When a
 * frame differs, a `_compare` video (golden and actual side by side, with a header and a timeline
 * strip marking the changed frames) and the actual video are written, and verify fails. This is a
 * no-op when the Roborazzi task is disabled.
 */
@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
fun SemanticsNodeInteraction.recordRoboVideo(
  composeUiTest: ComposeUiTest,
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  recordRoboVideo(
    composeUiTest = composeUiTest,
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    setup = setup,
    block = block,
  )
}

@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
fun SemanticsNodeInteraction.recordRoboVideo(
  composeUiTest: ComposeUiTest,
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  val node = this
  composeUiTest.recordNodeRoboVideo(
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    node = { node },
    setup = setup,
    block = block,
  )
}

private const val RECEIVER_FORM_DEPRECATION =
  "Call recordRoboVideo on the node and pass the test, as on Android: " +
    "onRoot().recordRoboVideo(composeUiTest = this, ...). The node is looked up again for " +
    "every frame, so it can be taken before setup."

@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
@Deprecated(RECEIVER_FORM_DEPRECATION)
fun ComposeUiTest.recordRoboVideo(
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  node: ComposeUiTest.() -> SemanticsNodeInteraction = { onRoot() },
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  recordNodeRoboVideo(
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    node = node,
    setup = setup,
    block = block,
  )
}

@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
@Deprecated(RECEIVER_FORM_DEPRECATION)
fun ComposeUiTest.recordRoboVideo(
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  node: ComposeUiTest.() -> SemanticsNodeInteraction = { onRoot() },
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  recordNodeRoboVideo(
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    node = node,
    setup = setup,
    block = block,
  )
}

@OptIn(ExperimentalTestApi::class, InternalRoborazziApi::class)
private fun ComposeUiTest.recordNodeRoboVideo(
  file: File,
  videoOptions: RoboVideoOptions,
  roborazziOptions: RoborazziOptions,
  node: ComposeUiTest.() -> SemanticsNodeInteraction,
  setup: ComposeUiTest.() -> Unit,
  block: RoboVideoRecorderScope.() -> Unit,
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  val test = this
  recordRoboVideoToFile(
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    clock = ComposeUiTestRoboVideoClock(test),
    oneDpPx = with(test.density) { 1.dp.toPx() } *
      roborazziOptions.recordOptions.resizeScale.toFloat(),
    setup = { test.setup() },
    captureFrame = { onCanvas ->
      // Re-resolve the node every frame so the capture follows its current bounds.
      val awtImage = test.node().captureToImage().toAwtImage()
      val canvas = AwtRoboCanvas(
        width = awtImage.width,
        height = awtImage.height,
        filled = true,
        bufferedImageType = BufferedImage.TYPE_INT_ARGB
      )
      canvas.drawImage(awtImage)
      onCanvas(canvas)
    },
    block = block,
  )
}

/** Adapts a [ComposeUiTest] to the shared recording loop. */
@OptIn(ExperimentalTestApi::class, InternalRoborazziApi::class)
private class ComposeUiTestRoboVideoClock(private val test: ComposeUiTest) : RoboVideoClock {
  override fun <T> withManualClock(body: () -> T): T {
    val mainClock = test.mainClock
    val wasAutoAdvance = mainClock.autoAdvance
    test.waitForIdle()
    mainClock.autoAdvance = false
    try {
      return body()
    } finally {
      mainClock.autoAdvance = wasAutoAdvance
      test.waitForIdle()
    }
  }

  override fun advanceBy(stepMillis: Long) = advanceBy(stepMillis, onAdvanceTime = {})

  override fun advanceBy(stepMillis: Long, onAdvanceTime: (stepMillis: Long) -> Unit) {
    val remainingMillis = callOnAdvanceTime(
      stepMillis,
      onAdvanceTime,
      currentTimeMillis = { test.mainClock.currentTime },
    )
    // Also when nothing remains: advanceTimeBy runs the work due at the end of the step, which the
    // scheduler's own advanceTimeBy in the hook leaves for runCurrent().
    test.mainClock.advanceTimeBy(remainingMillis, ignoreFrameDuration = true)
    test.waitForIdle()
  }
}
