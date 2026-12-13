package com.github.takahirom.roborazzi.sample

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.recordRoboVideo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** EXP: is remapping VSYNC only while recording enough? Click inside vs before the recording. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class GateExpTest {
  @get:Rule
  val composeTestRule = createComposeRule()

  private fun content() {
    composeTestRule.setContent {
      var expanded by remember { mutableStateOf(false) }
      val boxSize by animateDpAsState(if (expanded) 200.dp else 50.dp, tween(300), label = "size")
      Column(Modifier.testTag("root")) {
        Button(onClick = { expanded = !expanded }, modifier = Modifier.testTag("toggle")) { Text("toggle") }
        Box(Modifier.size(boxSize).background(Color.Red))
      }
    }
  }

  private fun record(name: String, block: com.github.takahirom.roborazzi.RoboVideoRecorderScope.() -> Unit) {
    val gate = !java.lang.Boolean.getBoolean("exp.vsyncOff")
    if (gate) SpyVsyncHardwareRenderer.startRecording()
    try {
      composeTestRule.onNodeWithTag("root").recordRoboVideo(
        composeRule = composeTestRule,
        filePath = "${System.getProperty("exp.out")}/$name.png",
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      ) {
        block()
        // Backstop; a frame whose rewrite fails already threw while it was drawn.
        if (gate) SpyVsyncHardwareRenderer.checkRecording()
      }
    } finally {
      if (gate) SpyVsyncHardwareRenderer.stopRecording()
    }
  }

  @Test
  fun clickInside() {
    content()
    record("inside") {
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(300)
    }
  }

  @Test
  fun clickBefore() {
    content()
    composeTestRule.onNodeWithTag("toggle").performClick()
    record("before") {
      delay(300)
    }
  }

  @Test
  fun clickBeforeWithIdle() {
    content()
    composeTestRule.onNodeWithTag("toggle").performClick()
    composeTestRule.mainClock.advanceTimeBy(100)
    record("before_idle") {
      delay(300)
    }
  }

  /** Not recording: must keep working on every Robolectric version. */
  @Test
  fun stillImageWithoutRecording() {
    content()
    composeTestRule.onNodeWithTag("toggle").performClick()
    composeTestRule.onNodeWithTag("root").captureRoboImage(
      filePath = "${System.getProperty("exp.out")}/still.png",
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    )
  }

  /** C2 probe: after a recording, does a new ripple still animate? a and b should differ. */
  @Test
  fun stillsAfterRecording() {
    content()
    record("after_rec") {
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(300)
    }
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("toggle").performClick()
    composeTestRule.mainClock.advanceTimeBy(48)
    composeTestRule.onNodeWithTag("root").captureRoboImage(
      filePath = "${System.getProperty("exp.out")}/after_a.png",
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    )
    Thread.sleep(500)
    composeTestRule.mainClock.advanceTimeBy(96)
    composeTestRule.onNodeWithTag("root").captureRoboImage(
      filePath = "${System.getProperty("exp.out")}/after_b.png",
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    )
  }

  /** SDK < 35 has no nForceDrawNextFrame; also a second sandbox in the same JVM. */
  @Test
  @Config(sdk = [33])
  fun clickInsideSdk33() {
    content()
    record("inside33") {
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(300)
    }
  }

  /** Control for stillsAfterRecording: same clicks and captures, no recording. */
  @Test
  fun stillsWithoutRecording() {
    content()
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("toggle").performClick()
    composeTestRule.mainClock.advanceTimeBy(48)
    composeTestRule.onNodeWithTag("root").captureRoboImage(
      filePath = "${System.getProperty("exp.out")}/norec_a.png",
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    )
    Thread.sleep(500)
    composeTestRule.mainClock.advanceTimeBy(96)
    composeTestRule.onNodeWithTag("root").captureRoboImage(
      filePath = "${System.getProperty("exp.out")}/norec_b.png",
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    )
  }

  /** C2 probe: a recording without any click, then the first click + one capture. */
  @Test
  fun clickAfterRecordingWithoutClick() {
    content()
    record("norecclick_rec") { delay(300) }
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("toggle").performClick()
    composeTestRule.mainClock.advanceTimeBy(48)
    composeTestRule.onNodeWithTag("root").captureRoboImage(
      filePath = "${System.getProperty("exp.out")}/norecclick_a.png",
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    )
  }

  /** C2 probe: like stillsAfterRecording, but 1.5s of host time before the second click. */
  @Test
  fun stillsAfterRecordingLongGap() {
    content()
    record("gap_rec") {
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(300)
    }
    Thread.sleep(1500)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("toggle").performClick()
    composeTestRule.mainClock.advanceTimeBy(48)
    composeTestRule.onNodeWithTag("root").captureRoboImage(
      filePath = "${System.getProperty("exp.out")}/gap_a.png",
      roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
    )
  }

  /** M4 probe: frames 1ms apart on SDK 33, where HWUI drops frames < 2ms apart as AlreadyDrawn. */
  @Test
  @Config(sdk = [33])
  fun closeFramesSdk33() {
    content()
    record("close33") {
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(1)
      delay(1)
      delay(1)
      delay(300)
    }
  }

  private fun sameVsyncFrames(name: String) {
    content()
    record(name) {
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(100)
      // Extra captures at the same Robolectric time: same VSYNC as the recorder's last frame.
      composeTestRule.onNodeWithTag("root").captureRoboImage(
        filePath = "${System.getProperty("exp.out")}/${name}_x1.png",
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      )
      composeTestRule.onNodeWithTag("root").captureRoboImage(
        filePath = "${System.getProperty("exp.out")}/${name}_x2.png",
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      )
      delay(300)
    }
  }

  @Test
  @Config(sdk = [33])
  fun sameVsyncSdk33() = sameVsyncFrames("same33")

  @Test
  fun sameVsyncSdk35() = sameVsyncFrames("same35")

  private fun dialogContent() {
    composeTestRule.setContent {
      Column(Modifier.testTag("root")) {
        Text("behind")
        Box(Modifier.size(50.dp).background(Color.Blue))
      }
      androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
        var expanded by remember { mutableStateOf(false) }
        val boxSize by animateDpAsState(if (expanded) 120.dp else 30.dp, tween(300), label = "d")
        Column(Modifier.testTag("dialogRoot").background(Color.White)) {
          Button(onClick = { expanded = !expanded }, modifier = Modifier.testTag("dialogToggle")) { Text("d") }
          Box(Modifier.size(boxSize).background(Color.Red))
        }
      }
    }
  }

  private fun recordTag(tag: String, name: String, block: com.github.takahirom.roborazzi.RoboVideoRecorderScope.() -> Unit) {
    val gate = !java.lang.Boolean.getBoolean("exp.vsyncOff")
    if (gate) SpyVsyncHardwareRenderer.startRecording()
    try {
      composeTestRule.onNodeWithTag(tag).recordRoboVideo(
        composeRule = composeTestRule,
        filePath = "${System.getProperty("exp.out")}/$name.png",
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      ) {
        block()
        if (gate) SpyVsyncHardwareRenderer.checkRecording()
      }
    } finally {
      if (gate) SpyVsyncHardwareRenderer.stopRecording()
    }
  }

  /** A second window (dialog) is open while the window behind it is recorded. */
  @Test
  fun recordBehindDialog() {
    dialogContent()
    recordTag("root", "dlg_behind") {
      composeTestRule.onNodeWithTag("dialogToggle").performClick()
      delay(300)
    }
  }

  /** The dialog window itself is recorded, with a ripple in it. */
  @Test
  fun recordDialog() {
    dialogContent()
    recordTag("dialogRoot", "dlg_self") {
      composeTestRule.onNodeWithTag("dialogToggle").performClick()
      delay(300)
    }
  }
}
