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
 * Records [node] (the whole root by default) as a video (an animated image) with a fixed frame
 * rate, the Desktop counterpart of the Android `recordRoboVideo`. Only the bounds of [node] are
 * captured, so the output shows the content itself, like [captureRoboImage] does.
 *
 * The output format is chosen by the file extension: `.gif` (256 colors; the default) or `.png`
 * (a lossless, full-color APNG).
 *
 * The Compose main clock is paused while recording. [setup] runs with the clock paused and before
 * the first frame, so install the content there (`setContent { ... }`) to record its entrance
 * animations. [block] runs next; call `delay()` in it to advance virtual time. Recording then
 * continues until the UI settles (see [RoboVideoOptions.settleTimeoutMillis]).
 *
 * In compare/verify mode the recording is compared with the golden video frame by frame. When a
 * frame differs, a `_compare` video (golden and actual side by side, with a header and a timeline
 * strip marking the changed frames) and the actual video are written, and verify fails. This is a
 * no-op when the Roborazzi task is disabled.
 */
@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.recordRoboVideo(
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  node: ComposeUiTest.() -> SemanticsNodeInteraction = { onRoot() },
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  recordRoboVideo(
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    node = node,
    setup = setup,
    block = block,
  )
}

@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class, InternalRoborazziApi::class)
fun ComposeUiTest.recordRoboVideo(
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  node: ComposeUiTest.() -> SemanticsNodeInteraction = { onRoot() },
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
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
