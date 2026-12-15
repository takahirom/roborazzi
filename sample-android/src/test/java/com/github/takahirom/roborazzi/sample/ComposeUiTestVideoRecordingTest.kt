package com.github.takahirom.roborazzi.sample

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoboVideoRecorderScope
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.recordRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideoAfterSetup
import com.github.takahirom.roborazzi.roborazziSystemPropertyOutputDirectory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalRoborazziApi::class)
private val record = RoborazziOptions(taskType = RoborazziTaskType.Record)

@OptIn(ExperimentalRoborazziApi::class)
internal fun RoboVideoRecorderScope.clickToggleTwice(provider: SemanticsNodeInteractionsProvider) {
  provider.onNodeWithTag("toggle").performClick()
  delay(300)
  provider.onNodeWithTag("toggle").performClick()
  delay(300)
}

/**
 * The ComposeUiTest overloads (runComposeUiTest, no JUnit4 rule) record the same video as the
 * ComposeTestRule overloads.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class ComposeUiTestVideoRecordingTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  /**
   * Runs [body] with a ComposeTestRule set up by hand, so the ComposeTestRule and ComposeUiTest
   * overloads can run in one test.
   */
  private fun withComposeRule(body: (ComposeContentTestRule) -> Unit) {
    val rule = createComposeRule()
    rule.apply(
      object : Statement() {
        override fun evaluate() = body(rule)
      },
      Description.createTestDescription(javaClass, "composeRule")
    ).evaluate()
  }

  @Test
  fun nodeRecordingIsTheSameAsWithAComposeTestRule() {
    val a = temporaryFolder.newFile("a.gif")
    withComposeRule { rule ->
      rule.setContent { AnimatedBoxContent() }
      rule.onNodeWithTag("root").recordRoboVideo(
        composeRule = rule,
        file = a,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(rule) }
    }
    val b = temporaryFolder.newFile("b.gif")
    runComposeUiTest {
      setContent { AnimatedBoxContent() }
      onNodeWithTag("root").recordRoboVideo(
        composeUiTest = this,
        file = b,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(this@runComposeUiTest) }
    }
    assertTrue("the recording has several distinct frames", distinctFrames(b) > 1)
    assertArrayEquals(a.readBytes(), b.readBytes())
  }

  /** The same shape as the runComposeUiTest example in docs/topics/gif_and_video.md. */
  @Test
  fun nodeRecordingWithSetupAsInTheDocs() = runComposeUiTest {
    val file = temporaryFolder.newFile("docs.gif")
    onNodeWithTag("root").recordRoboVideo(
      composeUiTest = this,
      file = file,
      videoOptions = RoboVideoOptions(fps = 10),
      roborazziOptions = record,
      setup = { setContent { AnimatedBoxContent() } },
    ) {
      onNodeWithTag("toggle").performClick()
      delay(300)
    }
    assertTrue("the box grows over several frames", distinctFrames(file) > 2)
  }

  @Test
  fun screenRecordingIsTheSameAsWithAComposeTestRule() {
    val a = temporaryFolder.newFile("a.gif")
    withComposeRule { rule ->
      rule.setContent { AnimatedBoxContent() }
      recordScreenRoboVideo(
        composeRule = rule,
        file = a,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(rule) }
    }
    val b = temporaryFolder.newFile("b.gif")
    runComposeUiTest {
      setContent { AnimatedBoxContent() }
      recordScreenRoboVideo(
        composeUiTest = this,
        file = b,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(this@runComposeUiTest) }
    }
    assertTrue("the recording has several distinct frames", distinctFrames(b) > 1)
    assertArrayEquals(a.readBytes(), b.readBytes())
  }

  /**
   * With setup, the ComposeUiTest screen overload records entrance animations like
   * recordScreenRoboVideoAfterSetup does with a ComposeTestRule.
   */
  @OptIn(InternalRoborazziApi::class)
  @Test
  fun screenRecordingWithSetupIsTheSameAsAfterSetupWithAComposeTestRule() {
    val a = temporaryFolder.newFile("a.gif")
    withComposeRule { rule ->
      recordScreenRoboVideoAfterSetup(
        composeRule = rule,
        file = a,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
        setup = { rule.setContent { EntranceAnimationContent() } },
      ) { delay(100) }
    }
    val b = temporaryFolder.newFile("b.gif")
    runComposeUiTest {
      recordScreenRoboVideo(
        composeUiTest = this,
        file = b,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
        setup = { setContent { EntranceAnimationContent() } },
      ) { delay(100) }
    }
    val frames = gifFrames(b)
    assertTrue(
      "the entrance animation is recorded from its start",
      frames.first().pixels.toList() != frames.last().pixels.toList()
    )
    assertArrayEquals(a.readBytes(), b.readBytes())
  }

  /** Like Desktop, block can be omitted: the recording then runs until the UI settles. */
  @Test
  fun recordingWithoutBlockRecordsTheEntranceAnimationStartedInSetup() {
    val node = temporaryFolder.newFile("node.gif")
    val screen = temporaryFolder.newFile("screen.gif")
    runComposeUiTest {
      onRoot().recordRoboVideo(
        composeUiTest = this,
        file = node,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
        setup = { setContent { EntranceAnimationContent() } },
      )
    }
    runComposeUiTest {
      recordScreenRoboVideo(
        composeUiTest = this,
        file = screen,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
        setup = { setContent { EntranceAnimationContent() } },
      )
    }
    listOf(node, screen).forEach { file ->
      val frames = gifFrames(file)
      assertTrue(
        "${file.name}: the recording runs while the entrance animation moves",
        frames.first().pixels.toList() != frames.last().pixels.toList()
      )
    }
  }

  @Test
  fun recordingWithoutFilePathIsNamedAfterTheTest() {
    val expected = File(
      roborazziSystemPropertyOutputDirectory(),
      "${this::class.qualifiedName}.recordingWithoutFilePathIsNamedAfterTheTest.gif"
    )
    expected.delete()
    runComposeUiTest {
      setContent { AnimatedBoxContent() }
      onRoot().recordRoboVideo(
        composeUiTest = this,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(this@runComposeUiTest) }
    }
    assertTrue("$expected was not written", expected.exists())
  }

  @Test
  fun setupRunsWithThePausedClockBeforeTheFirstFrame() {
    val file = temporaryFolder.newFile("setup.gif")
    val events = mutableListOf<String>()
    var autoAdvanceInSetup: Boolean? = null
    runComposeUiTest {
      onRoot().recordRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
        roborazziOptions = record,
        setup = {
          events += "setup"
          autoAdvanceInSetup = mainClock.autoAdvance
          setContent { Box(Modifier.size(50.dp).background(Color.Blue)) }
        },
      ) {
        events += "block"
        delay(200)
      }
    }
    assertEquals(listOf("setup", "block"), events)
    assertEquals(false, autoAdvanceInSetup)
    val frames = gifFrames(file)
    // Frame 0 is captured after setup, then one frame per 100ms step of the block: setup itself
    // adds no frame.
    assertEquals(3, frames.size)
    // The content installed by setup is already in frame 0.
    frames.forEachIndexed { index, frame ->
      val (r, _, b) = frame.rgbAt(frame.width / 2, frame.height / 2)
      assertTrue("frame $index is not blue: r=$r b=$b", b > 0xF0 && r < 0x10)
    }
  }

  /**
   * Characterizes the shared recording loop (the ComposeTestRule overloads and Desktop use it
   * too): frame 0 is captured right after setup without a clock step, so a state change that needs
   * a recomposition shows from frame 1.
   */
  @Test
  fun stateWrittenInSetupShowsFromTheSecondFrame() {
    val file = temporaryFolder.newFile("setup_state.gif")
    var color by mutableStateOf(Color.Red)
    runComposeUiTest {
      setContent { Box(Modifier.size(50.dp).background(color)) }
      onRoot().recordRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
        roborazziOptions = record,
        setup = { color = Color.Blue },
      ) { delay(100) }
    }
    val colors = gifFrames(file).map { frame ->
      val (r, _, b) = frame.rgbAt(frame.width / 2, frame.height / 2)
      if (r > 0xF0 && b < 0x10) "red" else if (b > 0xF0 && r < 0x10) "blue" else "other"
    }
    assertEquals(listOf("red", "blue"), colors)
  }

  /**
   * A state written in setup before setContent is read by the first composition, so frame 0
   * already shows it.
   */
  @Test
  fun stateWrittenInSetupBeforeSetContentShowsFromTheFirstFrame() {
    val file = temporaryFolder.newFile("setup_state_before_content.gif")
    var color by mutableStateOf(Color.Red)
    runComposeUiTest {
      onRoot().recordRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
        roborazziOptions = record,
        setup = {
          color = Color.Blue
          setContent { Box(Modifier.size(50.dp).background(color)) }
        },
      ) { delay(100) }
    }
    val colors = gifFrames(file).map { frame ->
      val (r, _, b) = frame.rgbAt(frame.width / 2, frame.height / 2)
      if (r > 0xF0 && b < 0x10) "red" else if (b > 0xF0 && r < 0x10) "blue" else "other"
    }
    assertEquals(listOf("blue", "blue"), colors)
  }

  /** A state written in setup after setContent is applied by recomposition, from frame 1. */
  @Test
  fun stateWrittenInSetupAfterSetContentShowsFromTheSecondFrame() {
    val file = temporaryFolder.newFile("setup_state_after_content.gif")
    var color by mutableStateOf(Color.Red)
    runComposeUiTest {
      onRoot().recordRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10, settleTimeoutMillis = 0),
        roborazziOptions = record,
        setup = {
          setContent { Box(Modifier.size(50.dp).background(color)) }
          color = Color.Blue
        },
      ) { delay(100) }
    }
    val colors = gifFrames(file).map { frame ->
      val (r, _, b) = frame.rgbAt(frame.width / 2, frame.height / 2)
      if (r > 0xF0 && b < 0x10) "red" else if (b > 0xF0 && r < 0x10) "blue" else "other"
    }
    assertEquals(listOf("red", "blue"), colors)
  }

  @Test
  fun onAdvanceTimeRunsAfterEachFrameAndBeforeTheMainClockMoves() {
    // What happened, in order, with the main clock time relative to the start of the recording.
    val events = mutableListOf<String>()
    runComposeUiTest {
      setContent { Box(Modifier.size(50.dp).background(Color.Red)) }
      val startMillis = mainClock.currentTime
      recordRoboVideo(
        file = temporaryFolder.newFile("on_advance_time_order.gif"),
        videoOptions = RoboVideoOptions(
          fps = 10,
          settleTimeoutMillis = 0,
          onAdvanceTime = { stepMillis ->
            events += "hook ${mainClock.currentTime - startMillis} step $stepMillis"
          },
        ),
        roborazziOptions = record,
        // node is resolved once for every frame.
        node = {
          events += "capture ${mainClock.currentTime - startMillis}"
          onRoot()
        },
      ) { delay(200) }
    }
    assertEquals(
      listOf(
        "capture 0",
        "hook 0 step 100",
        "capture 100",
        "hook 100 step 100",
        "capture 200",
      ),
      events,
    )
  }

  @Test
  fun filePathOverloadWritesTheSameVideoAsTheFileOverload() {
    val viaFile = temporaryFolder.newFile("file.gif")
    val viaPath = File(temporaryFolder.root, "path.gif")
    var round by mutableStateOf(0)
    runComposeUiTest {
      setContent { key(round) { AnimatedBoxContent() } }
      onNodeWithTag("root").recordRoboVideo(
        composeUiTest = this,
        file = viaFile,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(this@runComposeUiTest) }
      round = 1
      onNodeWithTag("root").recordRoboVideo(
        composeUiTest = this,
        filePath = viaPath.absolutePath,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(this@runComposeUiTest) }
    }
    assertTrue("$viaPath was not written", viaPath.exists())
    assertArrayEquals(viaFile.readBytes(), viaPath.readBytes())
  }

  @Test
  fun screenFilePathOverloadWritesAVideo() {
    val viaPath = File(temporaryFolder.root, "screen_path.gif")
    runComposeUiTest {
      setContent { AnimatedBoxContent() }
      recordScreenRoboVideo(
        composeUiTest = this,
        filePath = viaPath.absolutePath,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(this@runComposeUiTest) }
    }
    assertTrue("the recording has several distinct frames", distinctFrames(viaPath) > 1)
  }

  @Test
  fun disabledTaskRunsNeitherSetupNorBlock() {
    val file = File(temporaryFolder.root, "disabled.gif")
    var ran = false
    runComposeUiTest {
      setContent { AnimatedBoxContent() }
      onRoot().recordRoboVideo(
        composeUiTest = this,
        file = file,
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.None),
        setup = { ran = true },
      ) { ran = true }
    }
    assertFalse(ran)
    assertFalse(file.exists())
  }

  @Test
  fun verifyFailsOnlyWhenTheVideoChanged() {
    val directory = temporaryFolder.newFolder("verify")
    val golden = File(directory, "video.gif")
    fun ComposeUiTest.recordWith(taskType: RoborazziTaskType, staticColor: Color) =
      onRoot().recordRoboVideo(
        composeUiTest = this,
        file = golden,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = RoborazziOptions(
          taskType = taskType,
          compareOptions = RoborazziOptions.CompareOptions(outputDirectoryPath = directory.path),
        ),
        setup = { setContent { Box(Modifier.size(50.dp).background(staticColor)) } },
      ) { delay(200) }
    val compare = File(directory, "video_compare.gif")
    val actual = File(directory, "video_actual.gif")

    runComposeUiTest { recordWith(RoborazziTaskType.Record, Color.Blue) }
    val goldenBytes = golden.readBytes()
    runComposeUiTest { recordWith(RoborazziTaskType.Verify, Color.Blue) }
    assertFalse("an unchanged video must not write _compare", compare.exists())

    assertThrows(AssertionError::class.java) {
      runComposeUiTest { recordWith(RoborazziTaskType.Verify, Color.Green) }
    }
    assertTrue("a changed video must write _compare", compare.exists())
    assertTrue("a changed video must write _actual", actual.exists())
    assertArrayEquals("verify must not touch the golden", goldenBytes, golden.readBytes())
  }
}

/** A box that grows from 50dp to 200dp as soon as it enters the composition. */
@Composable
internal fun EntranceAnimationContent() {
  val size = remember { Animatable(50f) }
  LaunchedEffect(Unit) { size.animateTo(200f, tween(300)) }
  Box(Modifier.size(size.value.dp).background(Color.Red))
}

internal fun distinctFrames(file: File): Int = gifFrames(file).map { it.pixels.toList() }.distinct().size

/** A decoded GIF frame. AWT is not on the Android compile classpath, so ImageIO is used reflectively. */
internal class DecodedFrame(val width: Int, val height: Int, val pixels: IntArray) {
  fun rgbAt(x: Int, y: Int): Triple<Int, Int, Int> {
    val p = pixels[y * width + x]
    return Triple((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
  }
}

internal fun gifFrames(file: File): List<DecodedFrame> {
  val imageIO = Class.forName("javax.imageio.ImageIO")
  val reader = (imageIO.getMethod("getImageReadersByFormatName", String::class.java)
    .invoke(null, "gif") as Iterator<*>).next()!!
  val input = imageIO.getMethod("createImageInputStream", Any::class.java).invoke(null, file)!!
  val readerClass = Class.forName("javax.imageio.ImageReader")
  readerClass.getMethod("setInput", Any::class.java).invoke(reader, input)
  val count = readerClass.getMethod("getNumImages", Boolean::class.javaPrimitiveType)
    .invoke(reader, true) as Int
  val read = readerClass.getMethod("read", Int::class.javaPrimitiveType)
  val imageClass = Class.forName("java.awt.image.BufferedImage")
  val int = Int::class.javaPrimitiveType
  val getRGB = imageClass.getMethod("getRGB", int, int, int, int, IntArray::class.java, int, int)
  try {
    return (0 until count).map { index ->
      val image = read.invoke(reader, index)
      val w = imageClass.getMethod("getWidth").invoke(image) as Int
      val h = imageClass.getMethod("getHeight").invoke(image) as Int
      val pixels = IntArray(w * h)
      getRGB.invoke(image, 0, 0, w, h, pixels, 0, w)
      DecodedFrame(w, h, pixels)
    }
  } finally {
    readerClass.getMethod("dispose").invoke(reader)
    (input as java.io.Closeable).close()
  }
}
