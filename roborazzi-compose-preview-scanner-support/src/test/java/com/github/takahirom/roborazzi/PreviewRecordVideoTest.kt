package com.github.takahirom.roborazzi

import android.content.res.Configuration
import android.graphics.BitmapFactory
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview
import java.io.File

@Composable
private fun FadingBox(staticColor: Color = Color.Blue) {
  var target by remember { mutableStateOf(0f) }
  LaunchedEffect(Unit) { target = 1f }
  val alpha by animateFloatAsState(target)
  Column {
    // Static, so the very first frame already has something that is not the background.
    Box(Modifier.fillMaxWidth().height(50.dp).background(staticColor))
    Box(Modifier.fillMaxWidth().height(100.dp).alpha(alpha).background(Color.Red))
  }
}

@Composable
private fun BoxWithDialog() {
  Box(Modifier.size(100.dp).background(Color.Blue))
  Dialog(onDismissRequest = {}) {
    Box(Modifier.size(100.dp).background(Color.Yellow))
  }
}

@Composable
private fun PulsingBox() {
  val alpha by rememberInfiniteTransition().animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
  )
  Box(Modifier.fillMaxWidth().height(100.dp).alpha(alpha).background(Color.Red))
}

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewRecordVideoTest {
  @get:Rule
  val composeTestRule = createEmptyComposeRule()

  @get:Rule
  val tmp = TemporaryFolder()

  private val preview = previewOf(Color.Blue)

  private fun previewOf(staticColor: Color) = previewOf { FadingBox(staticColor) }

  private fun previewOf(content: @Composable () -> Unit) = object : ComposablePreview<AndroidPreviewInfo> {
    override val previewInfo = AndroidPreviewInfo(
      device = "", fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_NO,
      widthDp = -1, heightDp = -1,
    )
    override val previewIndex: Int? = null
    override val previewIndexDisplayName: String? = null
    override val otherAnnotationsInfo = null
    override val declaringClass = PreviewRecordVideoTest::class.java.name
    override val methodName = "FadingBox"
    override val methodParametersType = ""

    @Composable override fun invoke() = content()
  }

  private fun gifFrameCount(file: File): Int {
    // Each GIF frame starts with a Graphic Control Extension block (0x21 0xF9 0x04).
    val bytes = file.readBytes()
    return (0 until bytes.size - 2).count {
      bytes[it] == 0x21.toByte() && bytes[it + 1] == 0xF9.toByte() && bytes[it + 2] == 0x04.toByte()
    }
  }

  @Test
  fun recordsMultipleFramesAndRestoresQualifiers() {
    val before = RuntimeEnvironment.getQualifiers()
    val file = File(tmp.root, "preview.gif")
    val composeOptions = RoborazziComposeOptions()
    preview.recordRoboVideo(
      filePath = file.path,
      roborazziOptions = provideRoborazziContext().options.copy(
        taskType = RoborazziTaskType.Record
      ),
      roborazziComposeOptions = composeOptions,
      composeRule = composeTestRule,
    )
    assertTrue("video should be written", file.exists())
    val frames = gifFrameCount(file)
    assertTrue("expected an animation, got $frames frame(s)", frames > 1)
    assertEquals(before, RuntimeEnvironment.getQualifiers())
  }

  @Test
  fun anInfiniteAnimationIsRecordedUntilTheSettleTimeout() {
    val file = File(tmp.root, "infinite.gif")
    // Must not wait for the never-idle animation: recording stops at the settle timeout.
    previewOf { PulsingBox() }.recordRoboVideo(
      filePath = file.path,
      videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 500),
      roborazziOptions = provideRoborazziContext().options.copy(
        taskType = RoborazziTaskType.Record
      ),
      roborazziComposeOptions = RoborazziComposeOptions(),
      composeRule = composeTestRule,
    )
    // The frame at 0ms plus one per 100ms step until the 500ms timeout, as the frames keep changing.
    assertEquals(6, gifFrameCount(file))
  }

  @Test
  fun firstFrameContainsThePreview() {
    val file = File(tmp.root, "first.gif")
    preview.recordRoboVideo(
      filePath = file.path,
      videoOptions = RoboVideoOptions(settleTimeoutMillis = 0),
      roborazziOptions = provideRoborazziContext().options.copy(
        taskType = RoborazziTaskType.Record
      ),
      roborazziComposeOptions = RoborazziComposeOptions(),
      composeRule = composeTestRule,
    )
    // BitmapFactory decodes the first frame of a GIF.
    val first = BitmapFactory.decodeFile(file.path)
    // Only the preview is recorded, not the whole screen.
    assertTrue(
      "expected the preview view, got ${first.width}x${first.height}",
      first.height < RuntimeEnvironment.getApplication().resources.displayMetrics.heightPixels
    )
    assertNotEquals(
      "first frame should already show the preview, not the empty background",
      RoboVideoOptions().backgroundColor,
      first.getPixel(5, 5),
    )
  }

  @Test
  fun manualAdvanceRunsBeforeTheFirstFrame() {
    val file = File(tmp.root, "advanced.gif")
    preview.recordRoboVideo(
      filePath = file.path,
      videoOptions = RoboVideoOptions(settleTimeoutMillis = 0),
      roborazziOptions = provideRoborazziContext().options.copy(
        taskType = RoborazziTaskType.Record
      ),
      roborazziComposeOptions = RoborazziComposeOptions {
        manualAdvance(composeTestRule, advanceTimeMillis = 1000)
      },
      composeRule = composeTestRule,
    )
    // The fade-in finishes within 1000ms, so the red box is already opaque in the first frame.
    val first = BitmapFactory.decodeFile(file.path)
    val pixels = IntArray(first.width * first.height)
    first.getPixels(pixels, 0, first.width, 0, 0, first.width, first.height)
    // GIF quantization may shift a channel by one, so compare with a tolerance.
    val opaqueRed = pixels.count {
      android.graphics.Color.red(it) > 0xF0 &&
        android.graphics.Color.green(it) < 0x10 &&
        android.graphics.Color.blue(it) < 0x10
    }
    assertTrue("first frame should show the fully faded-in red box", opaqueRed > 0)
  }

  @Test
  fun framesWithADialogRecordTheWholeScreen() {
    val file = File(tmp.root, "dialog.gif")
    val dialogPreview = object : ComposablePreview<AndroidPreviewInfo> by preview {
      @Composable override fun invoke() = BoxWithDialog()
    }
    dialogPreview.recordRoboVideo(
      filePath = file.path,
      videoOptions = RoboVideoOptions(settleTimeoutMillis = 0),
      roborazziOptions = provideRoborazziContext().options.copy(
        taskType = RoborazziTaskType.Record
      ),
      roborazziComposeOptions = RoborazziComposeOptions(),
      composeRule = composeTestRule,
    )
    val first = BitmapFactory.decodeFile(file.path)
    // The dialog is in a separate window, so it shows up only when the whole screen is recorded.
    assertEquals(
      RuntimeEnvironment.getApplication().resources.displayMetrics.heightPixels,
      first.height,
    )
    val pixels = IntArray(first.width * first.height)
    first.getPixels(pixels, 0, first.width, 0, 0, first.width, first.height)
    val yellow = pixels.count {
      android.graphics.Color.red(it) > 0xF0 &&
        android.graphics.Color.green(it) > 0xF0 &&
        android.graphics.Color.blue(it) < 0x10
    }
    assertTrue("first frame should show the dialog", yellow > 0)
  }

  @Test
  fun verifyFailsOnlyWhenThePreviewVideoChanged() {
    // Both encoders and decoders run on this module's older kotlin-stdlib test runtime.
    for (extension in listOf("png", "gif")) {
      val directory = tmp.newFolder("verify-$extension")
      val golden = File(directory, "video.$extension")
      fun recordWith(taskType: RoborazziTaskType, staticColor: Color) =
        previewOf(staticColor).recordRoboVideo(
          filePath = golden.path,
          videoOptions = RoboVideoOptions(settleTimeoutMillis = 1000),
          roborazziOptions = provideRoborazziContext().options.copy(
            taskType = taskType,
            compareOptions = RoborazziOptions.CompareOptions(outputDirectoryPath = directory.path),
          ),
          roborazziComposeOptions = RoborazziComposeOptions(),
          composeRule = composeTestRule,
        )
      val compare = File(directory, "video_compare.$extension")
      val actual = File(directory, "video_actual.$extension")

      recordWith(RoborazziTaskType.Record, Color.Blue)
      val goldenBytes = golden.readBytes()
      recordWith(RoborazziTaskType.Verify, Color.Blue)
      assertFalse("an unchanged video must not write _compare", compare.exists())

      assertThrows(AssertionError::class.java) { recordWith(RoborazziTaskType.Verify, Color.Green) }
      assertTrue("a changed video must write _compare", compare.exists())
      assertTrue("a changed video must write _actual", actual.exists())
      assertTrue("verify must not touch the golden", goldenBytes.contentEquals(golden.readBytes()))
    }
  }
}
