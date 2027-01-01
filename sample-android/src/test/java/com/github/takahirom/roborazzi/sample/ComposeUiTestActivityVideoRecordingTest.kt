package com.github.takahirom.roborazzi.sample

import android.animation.ObjectAnimator
import android.app.Application
import android.content.ComponentName
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runAndroidComposeUiTest
import androidx.compose.ui.test.runEmptyComposeUiTest
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.recordScreenRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideoAfterSetup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalRoborazziApi::class)
private val record = RoborazziOptions(taskType = RoborazziTaskType.Record)

/** An Activity that sets its Compose content in onCreate, as an app's Activity does. */
class AnimatedComposeActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContent { AnimatedBoxContent() }
  }
}

/** An Activity whose content animates as soon as it is shown. */
class EntranceAnimationActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContent { EntranceAnimationContent() }
  }
}

/**
 * An Activity with classic Views and a ComposeView: a green label, a blue square that a View
 * animator moves to the right, a classic Button (with its ripple) that starts that animator, and
 * the Compose [AnimatedBoxContent].
 */
class ViewAndComposeActivity : ComponentActivity() {
  private lateinit var mover: View
  var buttonClicks = 0

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val density = resources.displayMetrics.density
    fun dp(value: Int) = (value * density).toInt()
    mover = View(this).apply { setBackgroundColor(AndroidColor.BLUE) }
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(AndroidColor.WHITE)
      addView(TextView(this@ViewAndComposeActivity).apply {
        text = "classic view"
        setBackgroundColor(AndroidColor.GREEN)
      }, LinearLayout.LayoutParams(MATCH_PARENT, dp(40)))
      addView(FrameLayout(this@ViewAndComposeActivity).apply {
        addView(mover, FrameLayout.LayoutParams(dp(40), dp(40)))
      }, LinearLayout.LayoutParams(MATCH_PARENT, dp(40)))
      addView(Button(this@ViewAndComposeActivity).apply {
        text = "classic button"
        setOnClickListener {
          buttonClicks++
          moveRight()
        }
      })
      addView(ComposeView(this@ViewAndComposeActivity).apply {
        setContent { AnimatedBoxContent() }
      })
    }
    setContentView(root)
  }

  private fun moveRight() {
    ObjectAnimator.ofFloat(mover, View.TRANSLATION_X, 0f, 200 * resources.displayMetrics.density)
      .setDuration(300)
      .start()
  }
}

/**
 * Records Activities that contain Compose with the ComposeUiTest overloads
 * (runAndroidComposeUiTest / runEmptyComposeUiTest).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.NexusOne)
class ComposeUiTestActivityVideoRecordingTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  @Before
  fun registerActivities() {
    val app: Application = ApplicationProvider.getApplicationContext()
    listOf(
      AnimatedComposeActivity::class.java,
      EntranceAnimationActivity::class.java,
      ViewAndComposeActivity::class.java,
    ).forEach {
      Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, it))
    }
  }

  @Test(timeout = 120_000)
  fun componentActivityRecordingIsTheSameEveryTime() {
    fun recordOnce(name: String): File {
      val file = temporaryFolder.newFile(name)
      runAndroidComposeUiTest<ComponentActivity> {
        setContent { AnimatedBoxContent() }
        recordScreenRoboVideo(
          composeUiTest = this,
          file = file,
          videoOptions = RoboVideoOptions(fps = 10),
          roborazziOptions = record,
        ) { clickToggleTwice(this@runAndroidComposeUiTest) }
      }
      return file
    }
    val first = recordOnce("first.gif")
    val second = recordOnce("second.gif")
    assertTrue("the recording has several distinct frames", distinctFrames(first) > 1)
    assertArrayEquals(first.readBytes(), second.readBytes())
  }

  @Test(timeout = 120_000)
  fun activityWithContentSetInOnCreateIsTheSameAsWithAComposeTestRule() {
    val viaRule = temporaryFolder.newFile("rule.gif")
    val rule = createAndroidComposeRule<AnimatedComposeActivity>()
    rule.runWith {
      recordScreenRoboVideo(
        composeRule = rule,
        file = viaRule,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(rule) }
    }
    val viaComposeUiTest = temporaryFolder.newFile("compose_ui_test.gif")
    runAndroidComposeUiTest<AnimatedComposeActivity> {
      recordScreenRoboVideo(
        composeUiTest = this,
        file = viaComposeUiTest,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(this@runAndroidComposeUiTest) }
    }
    assertTrue("the recording has several distinct frames", distinctFrames(viaComposeUiTest) > 1)
    assertArrayEquals(viaRule.readBytes(), viaComposeUiTest.readBytes())
  }

  /**
   * To record an Activity's entrance animation, launch the Activity in setup of a test without an
   * Activity (runEmptyComposeUiTest), as with createEmptyComposeRule.
   */
  @OptIn(InternalRoborazziApi::class)
  @Test(timeout = 120_000)
  fun activityLaunchedInSetupHasItsEntranceRecordedAsWithAnEmptyComposeTestRule() {
    val viaRule = temporaryFolder.newFile("rule.gif")
    val rule = createEmptyComposeRule()
    rule.runWith {
      var scenario: ActivityScenario<EntranceAnimationActivity>? = null
      try {
        recordScreenRoboVideoAfterSetup(
          composeRule = rule,
          file = viaRule,
          videoOptions = RoboVideoOptions(fps = 10),
          roborazziOptions = record,
          setup = { scenario = ActivityScenario.launch(EntranceAnimationActivity::class.java) },
        ) { delay(100) }
      } finally {
        scenario?.close()
      }
    }
    val viaComposeUiTest = temporaryFolder.newFile("compose_ui_test.gif")
    recordEntranceWithRunEmptyComposeUiTest(viaComposeUiTest)
    val redPixels = gifFrames(viaComposeUiTest).map { it.count(::isRed) }
    assertTrue("frame 0 shows the first composition: $redPixels", redPixels.first() > 0)
    assertTrue("the entrance animation is recorded: $redPixels", redPixels.last() > redPixels.first())
    assertArrayEquals(viaRule.readBytes(), viaComposeUiTest.readBytes())
  }

  /** The same shape as the entrance example in docs/topics/gif_and_video.md. */
  private fun recordEntranceWithRunEmptyComposeUiTest(file: File) = runEmptyComposeUiTest {
    var scenario: ActivityScenario<EntranceAnimationActivity>? = null
    try {
      recordScreenRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
        setup = { scenario = ActivityScenario.launch(EntranceAnimationActivity::class.java) },
      ) { delay(100) }
    } finally {
      scenario?.close()
    }
  }

  /**
   * runAndroidComposeUiTest launches the Activity before the test body, so its entrance animation
   * has finished by frame 0, as with createAndroidComposeRule.
   */
  @Test(timeout = 120_000)
  fun activityOfRunAndroidComposeUiTestHasFinishedItsEntranceByTheFirstFrame() {
    val viaRule = temporaryFolder.newFile("rule.gif")
    val rule = createAndroidComposeRule<EntranceAnimationActivity>()
    rule.runWith {
      recordScreenRoboVideo(
        composeRule = rule,
        file = viaRule,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { delay(100) }
    }
    val viaComposeUiTest = temporaryFolder.newFile("compose_ui_test.gif")
    runAndroidComposeUiTest<EntranceAnimationActivity> {
      recordScreenRoboVideo(
        composeUiTest = this,
        file = viaComposeUiTest,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { delay(100) }
    }
    val entrance = temporaryFolder.newFile("entrance.gif")
    recordEntranceWithRunEmptyComposeUiTest(entrance)
    val redPixels = gifFrames(viaComposeUiTest).map { it.count(::isRed) }
    val finalRedPixels = gifFrames(entrance).last().count(::isRed)
    assertEquals(
      "every frame shows the end of the entrance animation: $redPixels",
      listOf(finalRedPixels),
      redPixels.distinct()
    )
    assertArrayEquals(viaRule.readBytes(), viaComposeUiTest.readBytes())
  }

  /**
   * In an Activity that mixes classic Views and a ComposeView, the Compose content animates across
   * frames and the Views are in every frame.
   */
  @Test(timeout = 120_000)
  fun viewsAndComposeViewInOneActivityAreRecorded() {
    val file = temporaryFolder.newFile("mixed.gif")
    runAndroidComposeUiTest<ViewAndComposeActivity> {
      recordScreenRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) { clickToggleTwice(this@runAndroidComposeUiTest) }
    }
    val frames = gifFrames(file)
    val redPixels = frames.map { it.count(::isRed) }
    assertTrue("the Compose box animates: $redPixels", redPixels.distinct().size > 2)
    frames.forEachIndexed { index, frame ->
      assertTrue("frame $index has the classic green label", frame.count(::isGreen) > 1000)
      assertTrue("frame $index has the classic blue square", frame.count(::isBlue) > 1000)
    }
  }

  /**
   * Espresso and Compose clicks both work while an Activity is recorded, and an Espresso click
   * doesn't skip a running Compose animation.
   */
  @Test(timeout = 120_000)
  fun espressoAndComposeClicksWorkWhileRecording() {
    val file = temporaryFolder.newFile("clicks.gif")
    runAndroidComposeUiTest<ViewAndComposeActivity> {
      recordScreenRoboVideo(
        composeUiTest = this,
        file = file,
        videoOptions = RoboVideoOptions(fps = 10),
        roborazziOptions = record,
      ) {
        onNodeWithTag("toggle").performClick()
        delay(100)
        // While the Compose box is still growing.
        onView(withText("classic button")).perform(click())
        delay(300)
      }
      assertEquals(1, activity!!.buttonClicks)
    }
    val frames = gifFrames(file)
    val blueLeft = frames.map { it.leftmost(::isBlue) }
    val redPixels = frames.map { it.count(::isRed) }
    assertTrue("the Espresso click moves the square: $blueLeft", blueLeft.last() > blueLeft.first())
    assertTrue("the Compose click grows the box: $redPixels", redPixels.last() > redPixels.first())
    // The View animator jumps to its end at the next frame with Robolectric's default (not paused)
    // Choreographer, so the first frame where the square has moved is the first frame after the
    // Espresso click. The box is still growing there: the click didn't fast-forward the 300ms
    // Compose animation.
    val firstAfterClick = blueLeft.indexOfFirst { it != blueLeft.first() }
    assertTrue("a frame before the Espresso click: $blueLeft", firstAfterClick > 0)
    val beforeClick = redPixels[firstAfterClick - 1]
    val afterClick = redPixels[firstAfterClick]
    assertTrue(
      "the box is mid-animation after the Espresso click: $redPixels (click before frame $firstAfterClick)",
      beforeClick < afterClick && afterClick < redPixels.last()
    )
  }
}

/** Runs [body] inside this rule, so a rule and the ComposeUiTest functions can run in one test. */
private fun TestRule.runWith(body: () -> Unit) {
  apply(
    object : Statement() {
      override fun evaluate() = body()
    },
    Description.createTestDescription(ComposeUiTestActivityVideoRecordingTest::class.java, "rule")
  ).evaluate()
}

private fun isRed(r: Int, g: Int, b: Int) = r > 0xF0 && g < 0x20 && b < 0x20
private fun isGreen(r: Int, g: Int, b: Int) = g > 0xF0 && r < 0x20 && b < 0x20
private fun isBlue(r: Int, g: Int, b: Int) = b > 0xF0 && r < 0x20 && g < 0x20

private fun DecodedFrame.count(predicate: (Int, Int, Int) -> Boolean): Int =
  pixels.count { p -> predicate((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF) }

/** The smallest x of a pixel matching [predicate], or -1. */
private fun DecodedFrame.leftmost(predicate: (Int, Int, Int) -> Boolean): Int {
  var min = -1
  for (i in pixels.indices) {
    val p = pixels[i]
    if (predicate((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)) {
      val x = i % width
      if (min == -1 || x < min) min = x
    }
  }
  return min
}
