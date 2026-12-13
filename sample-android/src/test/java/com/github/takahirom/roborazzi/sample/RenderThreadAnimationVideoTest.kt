package com.github.takahirom.roborazzi.sample

import android.os.Build
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.recordRoboVideo
import org.junit.AfterClass
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * A ripple animates on HWUI's RenderThread. Roborazzi makes the RenderThread follow Robolectric's
 * clock while recording, so recording the same ripple gives the same video every time.
 *
 * Each test records once and [assertRecordingsAreTheSame] compares them after all tests ran: a
 * ripple's sparkle depends on Robolectric's current time, which starts from the same value in every
 * test but not within one test. The second recording also starts after HWUI has already seen the
 * first one's frames, as in a test suite.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Below SDK 31, the recording shows no ripple, so there is nothing to compare.
@Config(sdk = [31, 34, 35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class RenderThreadAnimationVideoTest {
  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun recordRipple1() = record("ripple_1", rippleEnabled = true)

  @Test
  fun recordRipple2() = record("ripple_2", rippleEnabled = true)

  @Test
  fun recordWithoutRipple() = record("no_ripple", rippleEnabled = false)

  // Tests may save and restore system properties as strings (System.clearProperty casts to String).
  @Test
  fun recordingKeepsSystemPropertiesStrings() {
    record("properties", rippleEnabled = true)

    val nonStrings = System.getProperties().filterValues { it !is String }.keys
    assertEquals(emptySet<Any>(), nonStrings)
  }

  private fun record(name: String, rippleEnabled: Boolean) {
    composeTestRule.setContent { AnimatedBoxContent(rippleEnabled = rippleEnabled) }
    composeTestRule.onNodeWithTag("root")
      .recordRoboVideo(
        composeRule = composeTestRule,
        file = File(outputFolder.root, "${name}_${Build.VERSION.SDK_INT}.gif"),
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
      ) {
        clickTwice(composeTestRule)
      }
  }

  companion object {
    @get:ClassRule
    @JvmStatic
    val outputFolder = TemporaryFolder()

    @AfterClass
    @JvmStatic
    fun assertRecordingsAreTheSame() {
      for (sdk in listOf(31, 34, 35)) {
        val files = listOf("ripple_1", "ripple_2", "no_ripple")
          .map { File(outputFolder.root, "${it}_$sdk.gif") }
        // A filtered run (e.g. --tests '*recordRipple1') has nothing to compare.
        if (!files.all { it.exists() }) continue
        val (ripple1, ripple2, noRipple) = files.map { it.readBytes() }
        assertArrayEquals("SDK $sdk", ripple1, ripple2)
        // Otherwise this test would pass without a ripple in the recording.
        assertFalse("SDK $sdk", ripple1.contentEquals(noRipple))
      }
    }
  }
}
