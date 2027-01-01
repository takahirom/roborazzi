import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import io.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class CompareImageDesktopTest {
  @Test
  fun gridCompareImageIsResizedOnce() {
    val dir = Files.createTempDirectory("roborazzi-compare").toFile()
    val golden = File(dir, "box.png")
    capture(golden, Color.Red, RoborazziTaskType.Record, resizeScale = 0.5)
    capture(golden, Color.Blue, RoborazziTaskType.Compare, resizeScale = 0.5)

    val goldenImage = ImageIO.read(golden)
    val compareImage = ImageIO.read(File(dir, "box_compare.png"))
    assertEquals(50 to 50, goldenImage.width to goldenImage.height)
    // Three images and a 16dp margin on each side, all at half size.
    assertEquals(50 * 3 + 8 * 2 to 50 + 8 * 2, compareImage.width to compareImage.height)
  }

  @Test
  fun gridCompareImageIsWrittenWhenGridLinesAreCloserThanOnePixel() {
    val dir = Files.createTempDirectory("roborazzi-compare").toFile()
    val golden = File(dir, "box.png")
    capture(golden, Color.Red, RoborazziTaskType.Record, resizeScale = 0.2)
    capture(golden, Color.Blue, RoborazziTaskType.Compare, resizeScale = 0.2)

    val compareImage = ImageIO.read(File(dir, "box_compare.png"))
    assertEquals(20 * 3 + 3 * 2 to 20 + 3 * 2, compareImage.width to compareImage.height)
  }

  private fun capture(
    golden: File,
    color: Color,
    taskType: RoborazziTaskType,
    resizeScale: Double,
  ) =
    runDesktopComposeUiTest {
      setContent { Box(Modifier.testTag("box").size(100.dp).background(color)) }
      onNodeWithTag("box").captureRoboImage(
        file = golden,
        roborazziOptions = RoborazziOptions(
          taskType = taskType,
          compareOptions = RoborazziOptions.CompareOptions(outputDirectoryPath = golden.parent),
          recordOptions = RoborazziOptions.RecordOptions(resizeScale = resizeScale),
        ),
      )
    }
}
