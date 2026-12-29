package com.github.takahirom.roborazzi

import android.graphics.Bitmap
import org.junit.Assert.assertThrows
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

  @Test
  fun verifyFailsForTransparentImageWithoutGolden() {
    val transparent = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888)

    assertThrows(AssertionError::class.java) {
      transparent.captureRoboImage(
        file = File(temporaryFolder.root, "image.png"),
        roborazziOptions = RoborazziOptions(
          taskType = RoborazziTaskType.Verify,
          compareOptions = RoborazziOptions.CompareOptions(
            outputDirectoryPath = temporaryFolder.root.absolutePath,
          ),
        )
      )
    }
  }
}
