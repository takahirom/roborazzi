import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import io.github.takahirom.roborazzi.recordRoboVideo
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Composable
private fun FadingContent(staticColor: Color = Color.Blue) {
  var target by remember { mutableStateOf(0f) }
  LaunchedEffect(Unit) { target = 1f }
  val alpha by animateFloatAsState(target)
  Box(Modifier.width(400.dp).height(400.dp)) {
    Column(Modifier.testTag("preview").width(120.dp)) {
      // Static, so the very first frame already shows something that is not the background.
      Box(Modifier.width(120.dp).height(50.dp).background(staticColor))
      Box(Modifier.width(120.dp).height(100.dp).alpha(alpha).background(Color.Red))
    }
  }
}

@Composable
private fun PulsingBox() {
  val alpha by rememberInfiniteTransition().animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
  )
  Box(Modifier.testTag("preview").width(100.dp).height(100.dp).alpha(alpha).background(Color.Red))
}

@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class RecordVideoDesktopTest {
  private val record = RoborazziOptions(taskType = RoborazziTaskType.Record)

  @Test
  fun recordsThePreviewBoundsFromTheFirstFrame() {
    val file = File(createTempDirectory().toFile(), "preview.gif")
    runDesktopComposeUiTest {
      onNodeWithTag("preview").recordRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(settleTimeoutMillis = 1000),
        roborazziOptions = record,
        setup = { setContent { FadingContent() } },
      )
    }
    assertTrue(file.exists(), "video should be written")
    val reader = ImageIO.getImageReadersByFormatName("gif").next()
    ImageIO.createImageInputStream(file).use { input ->
      reader.setInput(input)
      assertTrue(reader.getNumImages(true) > 1, "expected an animation")
      val first = reader.read(0)
      // Only the preview node is recorded, not the whole root.
      assertEquals(120, first.width)
      assertEquals(150, first.height)
      assertEquals(
        Color.Blue.toArgb(), first.getRGB(5, 5),
        "first frame should already show the blue box",
      )
    }
  }

  /** The receiver form released in 1.82.0 is deprecated but records the same video. */
  @Suppress("DEPRECATION")
  @Test
  fun theDeprecatedReceiverFormRecordsTheSameVideo() {
    val directory = createTempDirectory().toFile()
    val viaNode = File(directory, "node.gif")
    val viaReceiver = File(directory, "receiver.gif")
    runDesktopComposeUiTest {
      onNodeWithTag("preview").recordRoboVideo(
        composeUiTest = this,
        file = viaNode,
        videoOptions = RoboVideoOptions(settleTimeoutMillis = 1000),
        roborazziOptions = record,
        setup = { setContent { FadingContent() } },
      )
    }
    runDesktopComposeUiTest {
      recordRoboVideo(
        file = viaReceiver,
        videoOptions = RoboVideoOptions(settleTimeoutMillis = 1000),
        roborazziOptions = record,
        node = { onNodeWithTag("preview") },
        setup = { setContent { FadingContent() } },
      )
    }
    assertTrue(
      viaNode.readBytes().contentEquals(viaReceiver.readBytes()),
      "the deprecated form must record the same video",
    )
  }

  @Test
  fun anInfiniteAnimationIsRecordedUntilTheSettleTimeout() {
    val file = File(createTempDirectory().toFile(), "infinite.gif")
    // Must not wait for the never-idle animation: recording stops at the settle timeout.
    runDesktopComposeUiTest {
      onNodeWithTag("preview").recordRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 500),
        roborazziOptions = record,
        setup = { setContent { PulsingBox() } },
      )
    }
    val reader = ImageIO.getImageReadersByFormatName("gif").next()
    ImageIO.createImageInputStream(file).use { input ->
      reader.setInput(input)
      // The frame at 0ms plus one per 100ms step until the 500ms timeout, as the frames keep
      // changing.
      assertEquals(6, reader.getNumImages(true))
    }
  }

  @Test
  fun onAdvanceTimeRunsAfterEachFrameAndBeforeTheMainClockMoves() {
    // The main clock time, relative to the start of the recording, at each hook call.
    val events = mutableListOf<String>()
    val file = File(createTempDirectory().toFile(), "on_advance_time.gif")
    runDesktopComposeUiTest {
      var startMillis = 0L
      onNodeWithTag("preview").recordRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(
          fps = 10,
          settleTimeoutMillis = 500,
          onAdvanceTime = { stepMillis ->
            events += "hook ${mainClock.currentTime - startMillis} step $stepMillis"
          },
        ),
        roborazziOptions = record,
        setup = {
          setContent { PulsingBox() }
          startMillis = mainClock.currentTime
        },
      )
    }
    // The never-idle animation keeps the recording going until the 500ms settle timeout. The clock
    // has not moved yet when the hook runs, and a frame is captured at 0, 100, ..., 500.
    assertEquals((0..4).map { step -> "hook ${step * 100} step 100" }, events)
    val reader = ImageIO.getImageReadersByFormatName("gif").next()
    ImageIO.createImageInputStream(file).use { input ->
      reader.setInput(input)
      assertEquals(6, reader.getNumImages(true))
    }
  }

  @Test
  fun settlingAtShortFrameStepsRecordsTheWholeAnimation() {
    val file = File(createTempDirectory().toFile(), "short-steps.gif")
    runDesktopComposeUiTest {
      onNodeWithTag("preview").recordRoboVideo(
        composeUiTest = this,
        file = file,
        // 20ms steps are shorter than the three frames an animation takes to show its first change.
        videoOptions = RoboVideoOptions(fps = 50, settleTimeoutMillis = 1000),
        roborazziOptions = record,
        setup = { setContent { FadingContent() } },
      )
    }
    val reader = ImageIO.getImageReadersByFormatName("gif").next()
    ImageIO.createImageInputStream(file).use { input ->
      reader.setInput(input)
      val frames = reader.getNumImages(true)
      // The fade must be recorded, not cut off at the first unchanged frame.
      assertTrue(frames >= 8, "recorded $frames frames")
    }
  }

  @Test
  fun verifyFailsOnlyWhenTheVideoChanged() {
    val directory = createTempDirectory().toFile()
    val golden = File(directory, "video.png")
    fun recordWith(taskType: RoborazziTaskType, staticColor: Color) = runDesktopComposeUiTest {
      onNodeWithTag("preview").recordRoboVideo(
        composeUiTest = this,
        file = golden,
        videoOptions = RoboVideoOptions(settleTimeoutMillis = 1000),
        roborazziOptions = RoborazziOptions(
          taskType = taskType,
          compareOptions = RoborazziOptions.CompareOptions(outputDirectoryPath = directory.path),
        ),
        setup = { setContent { FadingContent(staticColor) } },
      )
    }
    val compare = File(directory, "video_compare.png")
    val actual = File(directory, "video_actual.png")

    recordWith(RoborazziTaskType.Record, Color.Blue)
    val goldenBytes = golden.readBytes()
    recordWith(RoborazziTaskType.Verify, Color.Blue)
    assertFalse(compare.exists(), "an unchanged video must not write _compare")

    assertFailsWith<AssertionError> { recordWith(RoborazziTaskType.Verify, Color.Green) }
    assertTrue(compare.exists(), "a changed video must write _compare")
    assertTrue(actual.exists(), "a changed video must write _actual")
    assertTrue(goldenBytes.contentEquals(golden.readBytes()), "verify must not touch the golden")
  }
}
