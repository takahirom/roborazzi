@file:OptIn(ExperimentalRoborazziApi::class)

package com.github.takahirom.roborazzi.sample

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.AccessibilityLegend
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziRule
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboGif
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureRoboLastImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.recordRoboVideo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel4, sdk = [35])
class AccessibilityLegendFailOnNoLabelTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @get:Rule
  val folder = TemporaryFolder()

  private val file by lazy { File(folder.root, "legend.png") }

  private fun options(
    taskType: RoborazziTaskType,
    captureType: RoborazziOptions.CaptureType =
      RoborazziOptions.CaptureType.AccessibilityLegend(failOnNoLabel = true),
  ) = RoborazziOptions(
    taskType = taskType,
    captureType = captureType,
    // Keeps the comparison images out of the module's screenshots.
    compareOptions = RoborazziOptions.CompareOptions(outputDirectoryPath = folder.root.path),
  )

  private fun capture(options: RoborazziOptions) =
    composeTestRule.onRoot().captureRoboImage(file = file, roborazziOptions = options)

  @Composable
  private fun ScreenWithoutLabels() {
    Column {
      Button(onClick = {}) { Text("Save") }
      Switch(checked = true, onCheckedChange = {})
    }
  }

  @Test
  fun recordSavesTheImageAndFailsWithTheNumbers() {
    composeTestRule.setContent { ScreenWithoutLabels() }

    val error = assertThrows(AssertionError::class.java) { capture(options(RoborazziTaskType.Record)) }

    val message = error.message.orEmpty()
    assertTrue(message, message.lines().any { it.startsWith("2. ⚠ NO LABEL · Switch") })
    assertFalse(message, message.contains("Save"))
    assertTrue(file.exists())
  }

  @Test
  fun recordSavesTheSameImageAsWithoutTheOption() {
    composeTestRule.setContent { ScreenWithoutLabels() }
    val withoutOption = File(folder.root, "without.png")

    composeTestRule.onRoot().captureRoboImage(
      file = withoutOption,
      roborazziOptions = options(
        RoborazziTaskType.Record,
        RoborazziOptions.CaptureType.AccessibilityLegend(),
      ),
    )
    assertThrows(AssertionError::class.java) { capture(options(RoborazziTaskType.Record)) }

    assertTrue(withoutOption.readBytes().contentEquals(file.readBytes()))
  }

  @Test
  fun compareAndVerifyFailWithAnUnchangedImage() {
    composeTestRule.setContent { ScreenWithoutLabels() }
    capture(options(RoborazziTaskType.Record, RoborazziOptions.CaptureType.AccessibilityLegend()))

    listOf(RoborazziTaskType.Compare, RoborazziTaskType.Verify).forEach { taskType ->
      val error = assertThrows(AssertionError::class.java) { capture(options(taskType)) }

      assertTrue(error.message, error.message.orEmpty().contains("2. ⚠ NO LABEL"))
    }
  }

  @Test
  fun verifyReportsAChangedImageAndTheMissingLabel() {
    composeTestRule.setContent { Text("Before") }
    capture(options(RoborazziTaskType.Record))
    composeTestRule.runOnUiThread {
      composeTestRule.activity.setContentView(
        View(composeTestRule.activity).apply { setOnClickListener {} },
        ViewGroup.LayoutParams(100, 100),
      )
    }
    composeTestRule.waitForIdle()

    val error = assertThrows(Throwable::class.java) {
      onView(isRoot()).captureRoboImage(file = file, roborazziOptions = options(RoborazziTaskType.Verify))
    }

    val trace = error.stackTraceToString()
    assertTrue(trace, trace.contains("is changed"))
    assertTrue(trace, trace.contains("1. ⚠ NO LABEL"))
  }

  @Test
  fun disabledDoesNotFail() {
    composeTestRule.setContent { ScreenWithoutLabels() }

    capture(options(RoborazziTaskType.None))

    assertFalse(file.exists())
  }

  @Test
  fun aLabeledScreenDoesNotFail() {
    composeTestRule.setContent { Button(onClick = {}) { Text("Save") } }

    capture(options(RoborazziTaskType.Record))

    assertTrue(file.exists())
  }

  @Test
  fun aClickableParentWithStopsInsideDoesNotFail() {
    composeTestRule.setContent {
      Box(Modifier.size(200.dp).clickable {}) { Button(onClick = {}) { Text("Save") } }
    }

    capture(options(RoborazziTaskType.Record))

    assertTrue(file.exists())
  }

  @Test
  fun aClickableElementTalkBackSkipsFails() {
    showViews { activity ->
      LinearLayout(activity).apply {
        setOnClickListener {}
        addView(
          View(activity).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES },
          LinearLayout.LayoutParams(100, 100),
        )
      }
    }

    val error = assertThrows(Throwable::class.java) {
      onView(isRoot()).captureRoboImage(file = file, roborazziOptions = options(RoborazziTaskType.Record))
    }

    val trace = error.stackTraceToString()
    assertTrue(trace, trace.contains("1. ⚠ NO LABEL"))
    assertTrue(trace, trace.contains("TalkBack skips it: needs its own label"))
    assertTrue(file.exists())
  }

  @Test
  fun aCaptureOfTheScreenFails() {
    showViews { activity -> View(activity).apply { setOnClickListener {} } }

    val error = assertThrows(AssertionError::class.java) {
      captureScreenRoboImage(file = file, roborazziOptions = options(RoborazziTaskType.Record))
    }

    assertTrue(error.message, error.message.orEmpty().contains("1. ⚠ NO LABEL"))
    assertTrue(file.exists())
  }

  @Test
  fun framesAreNotSupported() {
    composeTestRule.setContent { ScreenWithoutLabels() }
    val options = options(RoborazziTaskType.Record)

    listOf(
      { composeTestRule.onRoot().captureRoboGif(composeTestRule, file, options) {} },
      { onView(isRoot()).captureRoboGif(file, options) {} },
    ).forEach { captureGif ->
      val error = assertThrows(IllegalArgumentException::class.java) { captureGif() }

      assertTrue(error.message, error.message.orEmpty().contains("failOnNoLabel"))
    }
  }

  @Test
  fun theLastImageOfABlockAndAVideoAreNotSupported() {
    composeTestRule.setContent { ScreenWithoutLabels() }
    val options = options(RoborazziTaskType.Record)

    listOf(
      { onView(isRoot()).captureRoboLastImage(file, options) {} },
      { composeTestRule.onRoot().recordRoboVideo(composeRule = composeTestRule, file = File(folder.root, "video.png"), roborazziOptions = options) {} },
    ).forEach { captureFrames ->
      val error = assertThrows(IllegalArgumentException::class.java) { captureFrames() }

      assertTrue(error.message, error.message.orEmpty().contains("failOnNoLabel"))
    }
  }

  @Test
  fun aPaneIsNotCountedInTheNumbers() {
    composeTestRule.setContent {
      Column(Modifier.semantics { paneTitle = "Settings" }) { ScreenWithoutLabels() }
    }

    val error = assertThrows(AssertionError::class.java) { capture(options(RoborazziTaskType.Record)) }

    assertTrue(error.message, error.message.orEmpty().lines().any { it.startsWith("2. ⚠ NO LABEL") })
  }

  @Test
  fun theRuleKeepsTheFailureOfTheTest() {
    composeTestRule.setContent { ScreenWithoutLabels() }
    val failure = IllegalStateException("The test itself failed")

    val error = assertThrows(Throwable::class.java) { runWithLastImageRule { throw failure } }

    assertSame(failure, error)
    assertEquals(1, error.suppressed.size)
    assertTrue(error.suppressed.single().message.orEmpty().contains("2. ⚠ NO LABEL"))
  }

  @Suppress("DEPRECATION")
  @Test
  fun theRuleDoesNotSkipATestWhoseCaptureFails() {
    composeTestRule.setContent { ScreenWithoutLabels() }

    listOf<() -> Unit>(
      { assumeTrue("Not for this device", false) },
      { throw org.junit.internal.AssumptionViolatedException("Not for this device") },
    ).forEach { skip ->
      val error = assertThrows(Throwable::class.java) { runWithLastImageRule(test = skip) }

      assertTrue(error.toString(), error is AssertionError)
      assertTrue(error.message, error.message.orEmpty().contains("2. ⚠ NO LABEL"))
    }
  }

  @Test
  fun theRuleFailsAPassingTestWhoseCaptureFails() {
    composeTestRule.setContent { ScreenWithoutLabels() }

    val error = assertThrows(AssertionError::class.java) {
      runWithLastImageRule(onlyFail = false) {}
    }

    assertTrue(error.message, error.message.orEmpty().contains("2. ⚠ NO LABEL"))
  }

  private fun runWithLastImageRule(onlyFail: Boolean = true, test: () -> Unit) {
    val rule = RoborazziRule(
      composeRule = composeTestRule,
      captureRoot = composeTestRule.onRoot(),
      options = RoborazziRule.Options(
        captureType = RoborazziRule.CaptureType.LastImage(onlyFail = onlyFail),
        outputDirectoryPath = folder.root.path,
        roborazziOptions = options(RoborazziTaskType.Record),
      ),
    )
    val statement = object : Statement() {
      override fun evaluate() = test()
    }
    rule.apply(statement, Description.createTestDescription(javaClass, "test")).evaluate()
  }

  @Test
  fun withoutTheOptionItDoesNotFail() {
    composeTestRule.setContent { ScreenWithoutLabels() }

    capture(options(RoborazziTaskType.Record, RoborazziOptions.CaptureType.AccessibilityLegend()))

    assertTrue(file.exists())
    assertEquals(
      RoborazziOptions.CaptureType.AccessibilityLegend(),
      RoborazziOptions.CaptureType.AccessibilityLegend(failOnNoLabel = false),
    )
  }

  private fun showViews(content: (ComponentActivity) -> View) {
    composeTestRule.runOnUiThread {
      val activity = composeTestRule.activity
      activity.setContentView(content(activity), ViewGroup.LayoutParams(200, 200))
    }
    composeTestRule.waitForIdle()
  }
}
