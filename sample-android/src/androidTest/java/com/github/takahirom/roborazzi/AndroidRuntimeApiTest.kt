package com.github.takahirom.roborazzi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import java.io.File

private const val RED = 0xffff0000.toInt()

private fun assertRed(width: Int, height: Int, image: Bitmap) {
  assertEquals(width to height, image.width to image.height)
  assertEquals(RED, image.getPixel(width / 2, height / 2))
}

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidRuntimeViewTest {
  @get:Rule
  val composeRule = createAndroidComposeRule<ComponentActivity>()

  private fun showRedView(): View {
    lateinit var view: View
    composeRule.runOnUiThread {
      view = View(composeRule.activity).apply { id = View.generateViewId(); setBackgroundColor(RED) }
      composeRule.activity.setContentView(FrameLayout(composeRule.activity).apply { addView(view, 60, 40) })
    }
    composeRule.waitForIdle()
    return view
  }

  @Test
  fun viewFoundWithEspresso() {
    val view = showRedView()
    assertRed(60, 40, recorded { onView(withId(view.id)).captureRoboImage(it, record) })
  }

  @Test
  fun attachedView() {
    val view = showRedView()
    assertRed(60, 40, recorded { view.captureRoboImage(it, record) })
  }

  @Test
  fun bitmap() {
    val bitmap = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(RED) }
    assertRed(60, 40, recorded { bitmap.captureRoboImage(it, record) })
  }

  @Test
  fun resized() {
    val view = showRedView()
    val half = record.copy(recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))
    assertRed(30, 20, recorded { view.captureRoboImage(it, half) })
  }
}

/** Fails unless the test left a red image at [path] in the output directory. Has to be outside the [RoborazziRule]. */
@OptIn(ExperimentalRoborazziApi::class)
class RedImageRule(private val path: String) : ExternalResource() {
  private val file = File(roborazziSystemPropertyOutputDirectory(), path)

  override fun after() {
    if (!roborazziSystemPropertyTaskType().isEnabled()) return
    val image = requireNotNull(BitmapFactory.decodeFile(file.path)) { "No image in $file" }
    assertEquals(RED, image.getPixel(image.width / 2, image.height / 2))
  }
}

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidRuntimeRuleTest {
  @get:Rule(order = 0)
  val image = RedImageRule("rule/com.github.takahirom.roborazzi.AndroidRuntimeRuleTest.outputDirectory.png")

  @get:Rule(order = 1)
  val composeRule = createAndroidComposeRule<ComponentActivity>()

  @get:Rule(order = 2)
  val roborazziRule = RoborazziRule(
    RoborazziRule.Options(outputDirectoryPath = roborazziSystemPropertyOutputDirectory() + "/rule")
  )

  @Test
  fun outputDirectory() {
    composeRule.setContent { Box(Modifier.size(40.dp).background(Color.Red)) }
    composeRule.onRoot().captureRoboImage()
  }
}

@RunWith(AndroidJUnit4::class)
class AndroidRuntimeRuleLastImageTest {
  @get:Rule(order = 0)
  val image = RedImageRule("com.github.takahirom.roborazzi.AndroidRuntimeRuleLastImageTest.lastImage.png")

  @get:Rule(order = 1)
  val composeRule = createAndroidComposeRule<ComponentActivity>()

  @get:Rule(order = 2)
  val roborazziRule = RoborazziRule(
    composeRule, composeRule.onRoot(), RoborazziRule.Options(RoborazziRule.CaptureType.LastImage())
  )

  @Test
  fun lastImage() = composeRule.setContent { Box(Modifier.size(40.dp).background(Color.Red)) }
}

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidRuntimeUnsupportedApiTest {
  @get:Rule
  val composeRule = createAndroidComposeRule<ComponentActivity>()

  private val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "unsupported.gif")

  private fun assertUnsupported(capture: () -> Unit) {
    composeRule.setContent { Box(Modifier.size(40.dp)) }
    assertThrows(UnsupportedOperationException::class.java, capture)
  }

  @Test
  fun composeGif() = assertUnsupported { composeRule.onRoot().captureRoboGif(composeRule, file, record) {} }

  @Test
  fun viewGif() = assertUnsupported { onView(isRoot()).captureRoboGif(file, record) {} }

  @Test
  fun lastImage() = assertUnsupported { onView(isRoot()).captureRoboLastImage(file, record) {} }

  @Test
  fun allImage() = assertUnsupported { onView(isRoot()).captureRoboAllImage({ file }, record) {} }

  @Test
  fun video() = assertUnsupported {
    composeRule.onRoot().recordRoboVideo(composeRule, file, roborazziOptions = record) {}
  }

  @Test
  fun screenVideo() = assertUnsupported { recordScreenRoboVideo(composeRule, file, roborazziOptions = record) {} }
}
