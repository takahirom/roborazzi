package io.github.takahirom.roborazzi

import com.dropbox.differ.ImageComparator
import com.github.takahirom.roborazzi.CaptureResult
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.ImageIoFormat
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoboCanvas
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.processOutputImageAndReport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(InternalRoborazziApi::class, ExperimentalRoborazziApi::class)
class ProcessOutputImageAndReportTest {

  @get:Rule
  val temporaryFolder = TemporaryFolder()

  /**
   * A canvas that writes a real (empty) file when saved so that the golden file
   * exists on disk after a recording task saves the actual image to it.
   */
  private class FakeRoboCanvas(
    private val pixelDifferences: Int = 100,
    private val onSave: () -> Unit = {},
  ) : RoboCanvas {
    override val croppedWidth: Int = 100
    override val croppedHeight: Int = 100
    override val width: Int = 100
    override val height: Int = 100

    override fun save(
      path: String,
      resizeScale: Double,
      contextData: Map<String, Any>,
      imageIoFormat: ImageIoFormat,
    ) {
      onSave()
      File(path).apply { parentFile?.mkdirs() }.writeText("fake image")
    }

    override fun differ(
      other: RoboCanvas,
      resizeScale: Double,
      imageComparator: ImageComparator
    ): ImageComparator.ComparisonResult {
      // Report a difference so the result is treated as changed rather than unchanged.
      return ImageComparator.ComparisonResult(
        pixelDifferences = pixelDifferences,
        pixelCount = 100,
        width = 100,
        height = 100,
      )
    }

    override fun release() {}
  }

  @Test
  fun reservedCompareSuffixIsRejected() {
    val exception = assertThrows(IllegalArgumentException::class.java) {
      processOutputImageAndReport(
        newRoboCanvas = FakeRoboCanvas(),
        goldenFile = File("golden_compare.png"),
        roborazziOptions = RoborazziOptions(),
        emptyCanvasFactory = { _, _, _, _ -> error("emptyCanvasFactory should not be reached") },
        canvasFactoryFromFile = { _, _ -> error("canvasFactoryFromFile should not be reached") },
        comparisonCanvasFactory = { _, _, _, _ -> error("comparisonCanvasFactory should not be reached") },
      )
    }
    assertTrue(
      "message should mention the reserved suffix",
      exception.message?.contains("_compare") == true,
    )
  }

  @Test
  fun reservedActualSuffixIsRejected() {
    assertThrows(IllegalArgumentException::class.java) {
      processOutputImageAndReport(
        newRoboCanvas = FakeRoboCanvas(),
        goldenFile = File("golden_actual.png"),
        roborazziOptions = RoborazziOptions(),
        emptyCanvasFactory = { _, _, _, _ -> error("emptyCanvasFactory should not be reached") },
        canvasFactoryFromFile = { _, _ -> error("canvasFactoryFromFile should not be reached") },
        comparisonCanvasFactory = { _, _, _, _ -> error("comparisonCanvasFactory should not be reached") },
      )
    }
  }

  @Test
  fun whenGoldenFileDoesNotExistInRecordingTaskResultShouldBeAdded() {
    val goldenFile = File(temporaryFolder.root, "golden.png")
    assertTrue("golden file must not exist before the test", !goldenFile.exists())

    var reportedResult: CaptureResult? = null
    val roborazziOptions = RoborazziOptions(
      taskType = RoborazziTaskType.CompareAndRecord,
      compareOptions = RoborazziOptions.CompareOptions(
        outputDirectoryPath = temporaryFolder.root.absolutePath,
      ),
      reportOptions = RoborazziOptions.ReportOptions(
        captureResultReporter = object : RoborazziOptions.CaptureResultReporter {
          override fun report(
            captureResult: CaptureResult,
            roborazziTaskType: RoborazziTaskType
          ) {
            reportedResult = captureResult
          }
        }
      )
    )

    processOutputImageAndReport(
      newRoboCanvas = FakeRoboCanvas(),
      goldenFile = goldenFile,
      roborazziOptions = roborazziOptions,
      emptyCanvasFactory = { _, _, _, _ -> FakeRoboCanvas() },
      canvasFactoryFromFile = { _, _ -> FakeRoboCanvas() },
      comparisonCanvasFactory = { _, _, _, _ -> FakeRoboCanvas() },
    )

    assertTrue(
      "Expected CaptureResult.Added for a brand-new golden but was ${reportedResult?.let { it::class.simpleName }}",
      reportedResult is CaptureResult.Added
    )
  }

  @Test
  fun whenRuleOverridesOutputDirectoryComparisonImageShouldMirrorPackageSubtreeUnderSeparateCompareDir() {
    // A RoborazziRule can override the output directory. With a *Dir naming
    // strategy and a SEPARATE compare output directory, the golden's package
    // subtree must still be mirrored under the compare directory; falling back
    // to the flat leaf name would let same-named classes in different packages
    // overwrite each other's _compare image.
    val previousNamingStrategy = System.getProperty("roborazzi.record.namingStrategy")
    val ruleOutputDir = temporaryFolder.newFolder("rule_output")
    val compareDir = temporaryFolder.newFolder("compare_output")
    try {
      System.setProperty(
        "roborazzi.record.namingStrategy",
        "testNestedPackageDirAndClassAndMethod"
      )
      com.github.takahirom.roborazzi.provideRoborazziContext()
        .setRuleOverrideOutputDirectory(ruleOutputDir.absolutePath)
      val goldenFile = File(ruleOutputDir, "com/example/pkga/FooTest.test.png")
      goldenFile.parentFile.mkdirs()
      goldenFile.writeText("fake golden")

      processOutputImageAndReport(
        newRoboCanvas = FakeRoboCanvas(),
        goldenFile = goldenFile,
        roborazziOptions = RoborazziOptions(
          taskType = RoborazziTaskType.Compare,
          compareOptions = RoborazziOptions.CompareOptions(
            outputDirectoryPath = compareDir.absolutePath,
          ),
          reportOptions = RoborazziOptions.ReportOptions(
            captureResultReporter = object : RoborazziOptions.CaptureResultReporter {
              override fun report(
                captureResult: CaptureResult,
                roborazziTaskType: RoborazziTaskType
              ) {
              }
            }
          )
        ),
        emptyCanvasFactory = { _, _, _, _ -> FakeRoboCanvas() },
        canvasFactoryFromFile = { _, _ -> FakeRoboCanvas() },
        comparisonCanvasFactory = { _, _, _, _ -> FakeRoboCanvas() },
      )

      val mirrored = File(compareDir, "com/example/pkga/FooTest.test_compare.png")
      val flat = File(compareDir, "FooTest.test_compare.png")
      assertTrue(
        "Expected the _compare image to mirror the golden's package subtree at " +
          "${mirrored.path}, but it was not written there" +
          if (flat.exists()) " (it was written flat at ${flat.path})" else "",
        mirrored.exists()
      )
      assertFalse(
        "The _compare image must not be written flat at ${flat.path}",
        flat.exists()
      )
    } finally {
      if (previousNamingStrategy == null) {
        System.clearProperty("roborazzi.record.namingStrategy")
      } else {
        System.setProperty("roborazzi.record.namingStrategy", previousNamingStrategy)
      }
      com.github.takahirom.roborazzi.provideRoborazziContext()
        .clearRuleOverrideOutputDirectory()
    }
  }

  private fun recordWithSkip(
    goldenFile: File,
    newCanvas: RoboCanvas,
    goldenCanvas: () -> RoboCanvas,
  ): CaptureResult? {
    var reported: CaptureResult? = null
    val previous = System.getProperty("roborazzi.record.skipIdenticalGolden")
    System.setProperty("roborazzi.record.skipIdenticalGolden", "true")
    try {
      processOutputImageAndReport(
        newRoboCanvas = newCanvas,
        goldenFile = goldenFile,
        roborazziOptions = RoborazziOptions(
          taskType = RoborazziTaskType.Record,
          reportOptions = RoborazziOptions.ReportOptions(
            captureResultReporter = object : RoborazziOptions.CaptureResultReporter {
              override fun report(captureResult: CaptureResult, roborazziTaskType: RoborazziTaskType) {
                reported = captureResult
              }
            }
          )
        ),
        emptyCanvasFactory = { _, _, _, _ -> error("emptyCanvasFactory should not be reached") },
        canvasFactoryFromFile = { _, _ -> goldenCanvas() },
        comparisonCanvasFactory = { _, _, _, _ -> error("comparisonCanvasFactory should not be reached") },
      )
    } finally {
      if (previous == null) System.clearProperty("roborazzi.record.skipIdenticalGolden")
      else System.setProperty("roborazzi.record.skipIdenticalGolden", previous)
    }
    return reported
  }

  @Test
  fun recordSkipsWritingWhenPixelsAreIdenticalToTheGolden() {
    val goldenFile = File(temporaryFolder.root, "golden.png").apply { writeText("existing golden") }
    var saved = false

    val result = recordWithSkip(
      goldenFile = goldenFile,
      newCanvas = FakeRoboCanvas(pixelDifferences = 0, onSave = { saved = true }),
      goldenCanvas = { FakeRoboCanvas() },
    )

    assertFalse("An identical capture must not re-encode the golden", saved)
    assertTrue("existing golden" == goldenFile.readText())
    assertTrue(result is CaptureResult.Recorded)
  }

  @Test
  fun recordWritesWhenPixelsDifferFromTheGolden() {
    val goldenFile = File(temporaryFolder.root, "golden.png").apply { writeText("existing golden") }
    var saved = false

    val result = recordWithSkip(
      goldenFile = goldenFile,
      newCanvas = FakeRoboCanvas(pixelDifferences = 1, onSave = { saved = true }),
      goldenCanvas = { FakeRoboCanvas() },
    )

    assertTrue("A changed capture must be written", saved)
    assertTrue(result is CaptureResult.Recorded)
  }

  @Test
  fun recordWritesWithoutLoadingWhenTheGoldenDoesNotExist() {
    val goldenFile = File(temporaryFolder.root, "golden.png")
    var saved = false
    var loaded = false

    recordWithSkip(
      goldenFile = goldenFile,
      newCanvas = FakeRoboCanvas(pixelDifferences = 0, onSave = { saved = true }),
      goldenCanvas = {
        loaded = true
        FakeRoboCanvas()
      },
    )

    // Checked here, not by throwing from the factory, because a failure to load the golden is
    // caught and treated as "not identical".
    assertFalse("A missing golden must not be loaded", loaded)
    assertTrue(saved)
  }
}
