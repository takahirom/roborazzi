package com.github.takahirom.roborazzi

import android.graphics.Bitmap
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MissingGoldenTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  private val transparentImage = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888)

  @Test
  fun transparentImageWithoutGoldenIsAdded() {
    val results = mutableListOf<CaptureResult>()

    capture(
      taskType = RoborazziTaskType.Compare,
      reportOptions = RoborazziOptions.ReportOptions(
        captureResultReporter = object : RoborazziOptions.CaptureResultReporter {
          override fun report(
            captureResult: CaptureResult,
            roborazziTaskType: RoborazziTaskType
          ) {
            results += captureResult
          }
        }
      )
    )

    assertTrue("Expected Added but was $results", results.single() is CaptureResult.Added)
  }

  @Test
  fun verifyFailsForTransparentImageWithoutGolden() {
    val error = assertThrows(AssertionError::class.java) {
      capture(RoborazziTaskType.Verify)
    }

    assertTrue("Unexpected failure: $error", error.message.orEmpty().contains("was not found"))
  }

  private fun capture(
    taskType: RoborazziTaskType,
    reportOptions: RoborazziOptions.ReportOptions = RoborazziOptions.ReportOptions(),
  ) {
    transparentImage.captureRoboImage(
      file = File(temporaryFolder.root, "image.png"),
      roborazziOptions = RoborazziOptions(
        taskType = taskType,
        compareOptions = RoborazziOptions.CompareOptions(
          outputDirectoryPath = temporaryFolder.root.absolutePath,
        ),
        reportOptions = reportOptions,
      )
    )
  }
}
