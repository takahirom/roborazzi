package com.github.takahirom.roborazzi

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

private const val BLUE = 0xff0000ff.toInt()
private const val RED = 0xffff0000.toInt()

private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

/** Reports to the app's storage: the images are there too, so the report could not show them. */
@OptIn(ExperimentalRoborazziApi::class)
private val outOfTheReport = RoborazziOptions.ReportOptions(
  captureResultReporter = object : RoborazziOptions.CaptureResultReporter {
    override fun report(captureResult: CaptureResult, roborazziTaskType: RoborazziTaskType) {
      val resultDirectory = System.getProperty("roborazzi.result.dir")
      System.setProperty("roborazzi.result.dir", File(instrumentation.targetContext.cacheDir, "results").path + "/")
      try {
        RoborazziOptions.CaptureResultReporter().report(captureResult, roborazziTaskType)
      } finally {
        if (resultDirectory == null) System.clearProperty("roborazzi.result.dir")
        else System.setProperty("roborazzi.result.dir", resultDirectory)
      }
    }
  }
)

@OptIn(ExperimentalRoborazziApi::class)
internal val record = RoborazziOptions(taskType = RoborazziTaskType.Record, reportOptions = outOfTheReport)

/** Records to the app's storage and returns the image, whatever the task type of the build is. */
internal fun recorded(capture: (File) -> Unit): Bitmap {
  val file = File.createTempFile("capture", ".png", instrumentation.targetContext.cacheDir)
  capture(file)
  return requireNotNull(BitmapFactory.decodeFile(file.path)) { "No image in $file" }
}

private fun Bitmap.center() = getPixel(width / 2, height / 2)

/** Run with -Proborazzi.androidRuntime.experimental.enabled=true, for example `recordRoborazziDebugAndroidTest`. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidRuntimeScreenTest {
  @get:Rule
  val composeRule = createAndroidComposeRule<ComponentActivity>()

  private lateinit var dialogView: View

  private fun showRedDialogOnBlue(gravity: Int = Gravity.CENTER) = composeRule.setContent {
    Box(Modifier.fillMaxSize().background(Color.Blue))
    Dialog(onDismissRequest = {}) {
      dialogView = LocalView.current
      (dialogView.parent as DialogWindowProvider).window.setGravity(gravity)
      Box(Modifier.size(100.dp).background(Color.Red))
    }
  }

  @Test
  fun node() {
    composeRule.setContent { Box(Modifier.size(40.dp).background(Color.Blue)) }
    composeRule.onRoot().captureRoboImage()
  }

  @Test
  fun screen() {
    composeRule.setContent { Box(Modifier.fillMaxSize().background(Color.Blue)) }
    val image = recorded { captureScreenRoboImage(it, record) }
    assertEquals(composeRule.activity.window.decorView.width, image.width)
    assertEquals(BLUE, image.center())
  }

  @Test
  fun screenHasTheDialogWhereItIs() {
    // The window manager puts it below the status bar, not at the top of the screen
    showRedDialogOnBlue(Gravity.TOP)
    val image = recorded { captureScreenRoboImage(it, record) }
    val onScreen = IntArray(2).also(dialogView::getLocationOnScreen)
    val x = onScreen[0] + dialogView.width / 2
    assertEquals(RED, image.getPixel(x, onScreen[1]))
    assertEquals(RED, image.getPixel(x, onScreen[1] + dialogView.height - 1))
    val above = image.getPixel(x, onScreen[1] - 1)
    assertTrue("The dialog dims the blue behind it", above != RED && above != BLUE && above and 0xff > 0)
  }

  @Test(timeout = 10_000)
  fun fetchImageOfAViewThatIsNotInAWindow() {
    val view = View(composeRule.activity).apply {
      setBackgroundColor(RED)
      layout(0, 0, 20, 20)
    }
    assertEquals(RED, view.fetchImage(RoborazziOptions.RecordOptions())!!.center())
  }

  /** A popup has no android.view.Window, and only a GPU can draw a hardware bitmap. */
  @SdkSuppress(minSdkVersion = 29)
  @Test
  fun popupWithAHardwareBitmap() {
    val red = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(RED) }
      .copy(Bitmap.Config.HARDWARE, false)
    composeRule.setContent {
      Box(Modifier.fillMaxSize().background(Color.Blue)) {
        Popup(Alignment.Center) { Image(red.asImageBitmap(), contentDescription = null) }
      }
    }
    composeRule.waitForIdle()

    assertEquals(RED, recorded { captureScreenRoboImage(it, record) }.center())
  }

  /** The shadow is outside the popup's view, in the margin its window surface has for it. */
  @SdkSuppress(minSdkVersion = 29)
  @Test
  fun popupHasItsShadowAndIsWhereItIs() {
    lateinit var popupView: View
    composeRule.setContent {
      Box(Modifier.fillMaxSize().background(Color.Blue)) {
        Popup(Alignment.Center) {
          popupView = LocalView.current
          Box(Modifier.shadow(8.dp).size(100.dp).background(Color.Red))
        }
      }
    }
    composeRule.waitForIdle()

    // The device crop leaves a screen that is not round as it is.
    val options = record.copy(recordOptions = RoborazziOptions.RecordOptions(applyDeviceCrop = true))
    val image = recorded { captureScreenRoboImage(it, options) }
    val (left, top) = IntArray(2).also(popupView::getLocationOnScreen)
    val right = left + popupView.width
    val bottom = top + popupView.height
    // A GPU may round a color by one.
    fun isRed(x: Int, y: Int) = image.getPixel(x, y).let { it ushr 16 >= 0xfffe && it and 0xffff <= 0x0101 }
    assertEquals(listOf(true, true), listOf(isRed(left, top), isRed(right - 1, bottom - 1)))
    assertEquals(listOf(false, false), listOf(isRed(left - 1, top), isRed(right, bottom - 1)))
    val below = image.getPixel((left + right) / 2, bottom)
    assertTrue("The shadow darkens the blue: ${Integer.toHexString(below)}", below != BLUE && below ushr 16 == 0xff00 && below and 0xff > 0)
    assertEquals(BLUE, image.getPixel(0, image.height / 2))
  }

  @Test
  fun dialogNodeCapturesTheScreen() {
    showRedDialogOnBlue()
    val image = recorded { composeRule.onNode(isDialog()).captureRoboImage(it, record) }
    assertEquals(composeRule.activity.window.decorView.width, image.width)
    assertEquals(RED, image.center())
  }

  @Test
  fun screenLeavesOutAStoppedActivity() {
    composeRule.setContent { Box(Modifier.fillMaxSize().background(Color.Blue)) }
    val first = composeRule.activity
    val second = instrumentation.startActivitySync(
      Intent(first, ComponentActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
    )
    try {
      instrumentation.runOnMainSync {
        second.setContentView(TextView(second).apply { setBackgroundColor(RED) })
      }
      composeRule.waitUntil(10_000) { !first.window.decorView.isShown }
      assertEquals(RED, recorded { captureScreenRoboImage(it, record) }.center())
    } finally {
      instrumentation.runOnMainSync { second.finish() }
    }
  }

  @Test
  fun viewWithoutAParent() {
    val view = TextView(composeRule.activity).apply {
      text = "Hello"
      setBackgroundColor(RED)
    }
    assertEquals(RED, recorded { view.captureRoboImage(it, record) }.getPixel(0, 0))
  }
}

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidRuntimeComposableTest {
  @Test
  fun composable() = captureRoboImage { Box(Modifier.size(40.dp).background(Color.Red)) }

  @Test
  fun composableOnly() {
    val image = recorded {
      captureRoboImage(it, record) { Box(Modifier.size(40.dp).background(Color.Red)) }
    }
    assertEquals(image.width, image.height)
    assertEquals(RED, image.getPixel(0, 0))
  }

  @Test
  fun background() {
    val options = RoborazziComposeOptions {
      background(showBackground = true, backgroundColor = 0xff0000ff)
    }
    assertEquals(BLUE, recorded { captureRoboImage(it, record, options) { Box(Modifier.size(40.dp)) } }.center())
  }

  @Test
  fun inspectionMode() {
    val image = recorded {
      captureRoboImage(it, record, RoborazziComposeOptions { inspectionMode(true) }) {
        Box(Modifier.size(40.dp).background(if (LocalInspectionMode.current) Color.Red else Color.Blue))
      }
    }
    assertEquals(RED, image.center())
  }

  @Test
  fun composableWithADialog() {
    val image = recorded {
      captureRoboImage(it, record) {
        Box(Modifier.fillMaxSize().background(Color.Blue))
        Dialog(onDismissRequest = {}) { Box(Modifier.size(100.dp).background(Color.Red)) }
      }
    }
    assertEquals(RED, image.center())
  }

  @Test
  fun aDifferenceFailsTheTest() {
    val file = File.createTempFile("capture", ".png", instrumentation.targetContext.cacheDir)
    captureRoboImage(file, record) { Box(Modifier.size(40.dp).background(Color.Red)) }
    val verify = RoborazziOptions(
      taskType = RoborazziTaskType.Verify,
      reportOptions = outOfTheReport,
      // Keeps the comparison images of this expected failure out of the build's output
      compareOptions = RoborazziOptions.CompareOptions(outputDirectoryPath = file.parent!!),
    )
    val error = assertThrows(AssertionError::class.java) {
      captureRoboImage(file, verify) {
        Box(Modifier.size(40.dp).background(Color.Blue))
      }
    }
    assertTrue("$error", error.message.orEmpty().contains("is changed"))
  }

  @Test
  fun optionsThatNeedRobolectricFail() {
    fun assertFails(option: String, configure: RoborazziComposeOptions.Builder.() -> Unit) {
      val error = assertThrows(UnsupportedOperationException::class.java) {
        recorded { captureRoboImage(it, record, RoborazziComposeOptions(configure)) {} }
      }
      assertTrue("$error", error.message.orEmpty().contains(option))
    }
    assertFails("RoborazziComposeSizeOption") { size(100, 100) }
    assertFails("RoborazziComposeLocaleOption") { locale("ja") }
    assertFails("RoborazziComposeFontScaleOption") { fontScale(2f) }
    assertFails("RoborazziComposeUiModeOption") { uiMode(android.content.res.Configuration.UI_MODE_NIGHT_YES) }
    assertFails("RoborazziComposeActivityThemeOption") { activityTheme(android.R.style.Theme_Material) }
  }
}
