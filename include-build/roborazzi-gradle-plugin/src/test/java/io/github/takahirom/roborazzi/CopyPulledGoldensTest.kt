package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziReportConst
import org.gradle.api.GradleException
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(InternalRoborazziApi::class)
class CopyPulledGoldensTest {
  @get:Rule
  val tmpDir: TemporaryFolder = TemporaryFolder.builder().assureDeletion().build()

  private val deviceOutputDir = "/sdcard/Android/media/app/additional_test_output/${RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH}"

  @Test
  fun clearingThePulledOutputDeletesTheRoborazziOutputOfEachDevice() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "home/top.png", byteArrayOf(1))
    val otherToolOutput = File(pulledDir, "droidsim - 17/other/out.txt").apply { parentFile.mkdirs(); writeText("x") }

    clearPulledRoborazziOutput(pulledDir)

    assertFalse(File(pulledDir, "droidsim - 17/roborazzi").exists())
    assertTrue(otherToolOutput.exists())
  }

  @Test
  fun clearingThePulledOutputDeletesALinkButNotWhatItPointsTo() {
    // Windows needs a privilege to create a link.
    org.junit.Assume.assumeFalse(System.getProperty("os.name").startsWith("Windows"))
    val pulledDir = tmpDir.newFolder("connected")
    val referenceImage = File(tmpDir.newFolder("goldens"), "top.png").apply { writeBytes(byteArrayOf(1)) }
    val roborazziDir = File(pulledDir, "droidsim - 17/roborazzi").apply { mkdirs() }
    val link = java.nio.file.Files.createSymbolicLink(File(roborazziDir, "outputs").toPath(), referenceImage.parentFile.toPath())
    val deviceLink = java.nio.file.Files.createSymbolicLink(File(pulledDir, "linked device").toPath(), File(pulledDir, "droidsim - 17").toPath())

    clearPulledRoborazziOutput(pulledDir)

    assertTrue(referenceImage.exists())
    assertFalse(java.nio.file.Files.exists(link, java.nio.file.LinkOption.NOFOLLOW_LINKS))
    assertTrue(java.nio.file.Files.isSymbolicLink(deviceLink))
  }

  @Test
  fun clearingThePulledOutputFailsWhenItCannotDeleteIt() {
    // A read-only directory keeps its files only from a user other than root, and not on Windows.
    org.junit.Assume.assumeFalse(System.getProperty("os.name").startsWith("Windows"))
    org.junit.Assume.assumeFalse(System.getProperty("user.name") == "root")
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(1))
    val outputs = File(pulledDir, "droidsim - 17/roborazzi/outputs")
    outputs.setWritable(false)
    try {
      kotlin.test.assertFailsWith<org.gradle.api.GradleException> { clearPulledRoborazziOutput(pulledDir) }
    } finally {
      outputs.setWritable(true)
    }
  }

  @Test
  fun clearingThePulledOutputFailsWhenItCannotListIt() {
    org.junit.Assume.assumeFalse(System.getProperty("os.name").startsWith("Windows"))
    org.junit.Assume.assumeFalse(System.getProperty("user.name") == "root")
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(1))
    for (dir in listOf(pulledDir, File(pulledDir, "droidsim - 17"))) {
      dir.setReadable(false)
      dir.setExecutable(false)
      try {
        kotlin.test.assertFailsWith<org.gradle.api.GradleException>(dir.path) { clearPulledRoborazziOutput(pulledDir) }
      } finally {
        dir.setReadable(true)
        dir.setExecutable(true)
      }
    }
  }

  @Test
  fun clearingThePulledOutputDoesNothingWhenNothingWasPulled() {
    clearPulledRoborazziOutput(File(tmpDir.root, "connected"))
  }

  @Test
  fun copiesARecordedGoldenIntoTheProjectWithItsPath() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "home/top.png", byteArrayOf(1))
    val referenceImageDir = File(tmpDir.root, "goldens")

    val copied = copyPulledGoldens(pulledDir, referenceImageDir, warn = {})

    assertEquals(listOf(File(referenceImageDir, "home/top.png")), copied)
    assertContentEquals(byteArrayOf(1), File(referenceImageDir, "home/top.png").readBytes())
  }

  @Test
  fun checksBeforeCopyingAPulledGolden() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "home/top.png", byteArrayOf(1))
    val referenceImageDir = File(tmpDir.root, "goldens")

    assertFailsWith<IllegalStateException> {
      copyPulledGoldens(pulledDir, referenceImageDir, warn = {}, beforeCopying = { error("separateOutputDirs is off") })
    }

    assertFalse(File(referenceImageDir, "home/top.png").exists())
  }

  @Test
  fun skipsTheCheckWhenNoGoldenWasPulled() {
    val pulledDir = tmpDir.newFolder("connected")

    val copied = copyPulledGoldens(
      pulledDir,
      File(tmpDir.root, "goldens"),
      warn = {},
      beforeCopying = { error("separateOutputDirs is off") },
    )

    assertEquals(emptyList(), copied)
  }

  @Test
  fun leavesAGoldenWithTheSameContentUntouched() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(1))
    val referenceImageDir = tmpDir.newFolder("goldens")
    val golden = File(referenceImageDir, "top.png").apply { writeBytes(byteArrayOf(1)); setLastModified(0) }

    val copied = copyPulledGoldens(pulledDir, referenceImageDir, warn = {})

    assertEquals(emptyList(), copied)
    assertEquals(0, golden.lastModified())
  }

  @Test
  fun copiesNeitherTheOtherImagesNorAGoldenOutsideTheImageDirectory() {
    val pulledDir = tmpDir.newFolder("connected")
    val deviceDir = File(pulledDir, "droidsim - 17")
    // A comparison image in the image directory that no result names as its golden.
    File(deviceDir, "${RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH}/top_compare.png")
      .apply { parentFile.mkdirs(); writeBytes(byteArrayOf(2)) }
    result(deviceDir, "1_files", "/data/user/0/app/files/golden/top.png")
    File(deviceDir, "golden/top.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(3)) }
    val referenceImageDir = File(tmpDir.root, "goldens")

    val copied = copyPulledGoldens(pulledDir, referenceImageDir, warn = {})

    assertEquals(emptyList(), copied)
    assertFalse(referenceImageDir.exists())
  }

  @Test
  fun copiesNoGoldenWhenDevicesRecordedDifferentOnes() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "Pixel 9 - 16", "a.png", byteArrayOf(1))
    pull(pulledDir, "Pixel 9 - 16", "top.png", byteArrayOf(1))
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(2))
    val referenceImageDir = tmpDir.newFolder("goldens")
    File(referenceImageDir, "top.png").writeBytes(byteArrayOf(9))

    val message = assertFailsWith<GradleException> {
      copyPulledGoldens(pulledDir, referenceImageDir, warn = {})
    }.message.orEmpty()

    listOf("top.png", "Pixel 9 - 16", "droidsim - 17").forEach { assertTrue(it in message, message) }
    assertContentEquals(byteArrayOf(9), File(referenceImageDir, "top.png").readBytes())
    // Nor is an image the devices agree on copied, so that a record is taken as a whole.
    assertFalse(File(referenceImageDir, "a.png").exists())
  }

  @Test
  fun copiesNoGoldenThatAnUnchangedResultOfAnotherDeviceContradicts() {
    // A record that also verifies: the reference image still fits one device, but not the other.
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "Pixel 9 - 16", "top.png", byteArrayOf(9), type = "unchanged")
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(2))
    val referenceImageDir = tmpDir.newFolder("goldens")
    File(referenceImageDir, "top.png").writeBytes(byteArrayOf(9))

    assertFailsWith<GradleException> { copyPulledGoldens(pulledDir, referenceImageDir, warn = {}) }

    assertContentEquals(byteArrayOf(9), File(referenceImageDir, "top.png").readBytes())
  }

  @Test
  fun copiesAGoldenThatDevicesRecordedAlike() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "Pixel 9 - 16", "top.png", byteArrayOf(1))
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(1))
    val referenceImageDir = File(tmpDir.root, "goldens")

    assertEquals(listOf(File(referenceImageDir, "top.png")), copyPulledGoldens(pulledDir, referenceImageDir, warn = {}))
  }

  @Test
  fun copiesNoGoldenAnUnchangedResultNames() {
    // In a compare, the golden on the device is the copy in the test APK, which may be older than
    // the project's.
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(1), type = "unchanged")
    val referenceImageDir = tmpDir.newFolder("goldens")
    File(referenceImageDir, "top.png").writeBytes(byteArrayOf(9))

    val copied = copyPulledGoldens(pulledDir, referenceImageDir, warn = {})

    assertEquals(emptyList(), copied)
    assertContentEquals(byteArrayOf(9), File(referenceImageDir, "top.png").readBytes())
  }

  @Test
  fun copiesAGoldenWhosePathHasCurrentDirectorySegments() {
    val pulledDir = tmpDir.newFolder("connected")
    val deviceDir = File(pulledDir, "droidsim - 17")
    File(deviceDir, "${RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH}/home/top.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
    result(deviceDir, "1_top", "$deviceOutputDir/./home/./top.png")
    val referenceImageDir = File(tmpDir.root, "goldens")

    val copied = copyPulledGoldens(pulledDir, referenceImageDir, warn = {})

    assertEquals(listOf(File(referenceImageDir, "home/top.png")), copied)
  }

  @Test
  fun copiesAGoldenWithAOneCharacterName() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "a", byteArrayOf(1))
    val referenceImageDir = File(tmpDir.root, "goldens")

    val copied = copyPulledGoldens(pulledDir, referenceImageDir, warn = {})

    assertEquals(listOf(File(referenceImageDir, "a")), copied)
  }

  @Test
  fun copiesNoGoldenThroughALinkedDeviceDirectory() {
    org.junit.Assume.assumeFalse(System.getProperty("os.name").startsWith("Windows"))
    val outside = tmpDir.newFolder("outside")
    pull(outside, "droidsim - 17", "top.png", byteArrayOf(1))
    val pulledDir = tmpDir.newFolder("connected")
    java.nio.file.Files.createSymbolicLink(File(pulledDir, "linked").toPath(), File(outside, "droidsim - 17").toPath())
    val referenceImageDir = File(tmpDir.root, "goldens")

    val copied = copyPulledGoldens(pulledDir, referenceImageDir, warn = {})

    assertEquals(emptyList(), copied)
  }

  @Test
  fun copiesNoGoldenWhosePathGoesUpOutOfTheImageDirectory() {
    val pulledDir = tmpDir.newFolder("connected")
    val deviceDir = File(pulledDir, "droidsim - 17")
    File(deviceDir, "${RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH}/other.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(2)) }
    File(deviceDir, "roborazzi/escape.png").writeBytes(byteArrayOf(1))
    result(deviceDir, "1_escape", "$deviceOutputDir/../escape.png")
    val referenceImageDir = File(tmpDir.root, "project/goldens")

    val copied = copyPulledGoldens(pulledDir, referenceImageDir, warn = {})

    assertEquals(emptyList(), copied)
    assertFalse(File(tmpDir.root, "project/escape.png").exists())
  }

  @Test
  fun warnsAboutAGoldenThatAgpLeavesOutOfTheAssets() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "_screens/top.png", byteArrayOf(1))
    val warnings = mutableListOf<String>()

    copyPulledGoldens(pulledDir, File(tmpDir.root, "goldens"), warn = warnings::add)

    assertEquals(1, warnings.size)
    assertTrue("_screens/top.png" in warnings.single(), warnings.single())
  }

  @Test
  fun copiesTheComparisonImagesWithTheirPaths() {
    val pulledDir = tmpDir.newFolder("connected")
    pullChanged(pulledDir, "droidsim - 17", "home/top", compare = 3, actual = 4)
    val outputDir = File(tmpDir.root, "compare")
    val warnings = mutableListOf<String>()

    copyPulledComparisonImages(pulledDir, outputDir, warnings::add)

    assertContentEquals(byteArrayOf(3), File(outputDir, "home/top_compare.png").readBytes())
    assertContentEquals(byteArrayOf(4), File(outputDir, "home/top_actual.png").readBytes())
    assertEquals(emptyList<String>(), warnings)
  }

  @Test
  fun warnsWhenDevicesWroteDifferentComparisonImages() {
    val pulledDir = tmpDir.newFolder("connected")
    pullChanged(pulledDir, "Pixel 9 - 16", "home/top", compare = 1, actual = 2)
    pullChanged(pulledDir, "droidsim - 17", "home/top", compare = 3, actual = 4)
    val outputDir = File(tmpDir.root, "compare")
    val warnings = mutableListOf<String>()

    copyPulledComparisonImages(pulledDir, outputDir, warnings::add)

    // Both images are of the same device.
    assertContentEquals(byteArrayOf(3), File(outputDir, "home/top_compare.png").readBytes())
    assertContentEquals(byteArrayOf(4), File(outputDir, "home/top_actual.png").readBytes())
    assertEquals(1, warnings.size, warnings.toString())
    assertTrue("home/top_compare.png" in warnings.single(), warnings.single())
  }

  @Test
  fun copiesNoReferenceImageAsAComparisonImageWhileRecording() {
    // A record with compare writes the actual image as the reference image.
    val pulledDir = tmpDir.newFolder("connected")
    pullChanged(pulledDir, "droidsim - 17", "top", compare = 1, actual = 2, actualName = "top")
    val outputDir = File(tmpDir.root, "compare")

    val copied = copyPulledComparisonImages(pulledDir, outputDir, warn = {})

    assertEquals(listOf(File(outputDir, "top_compare.png")), copied)
    assertFalse(File(outputDir, "top.png").exists())
  }

  @Test
  fun asksWhetherToCopyOnlyWhenThereIsAComparisonImage() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(1), type = "unchanged")
    val outputDir = File(tmpDir.root, "compare")

    assertEquals(emptyList(), copyPulledComparisonImages(pulledDir, outputDir, warn = {}, shouldCopy = { error("asked") }))

    pullChanged(pulledDir, "droidsim - 17", "home/top", compare = 1, actual = 2)
    assertEquals(emptyList(), copyPulledComparisonImages(pulledDir, outputDir, warn = {}, shouldCopy = { false }))
    assertFalse(outputDir.exists())
  }

  @Test
  fun copiesNoComparisonImageWhosePathGoesUpOutOfTheImageDirectory() {
    val pulledDir = tmpDir.newFolder("connected")
    pullChanged(pulledDir, "droidsim - 17", "../escape", compare = 1, actual = 2)
    val outputDir = File(tmpDir.root, "compare")

    assertEquals(emptyList(), copyPulledComparisonImages(pulledDir, outputDir, warn = {}))
    assertFalse(File(tmpDir.root, "escape_compare.png").exists())
  }

  @Test
  fun copiesNoComparisonImageThroughALinkedDirectoryOutOfTheOutputDirectory() {
    org.junit.Assume.assumeFalse(System.getProperty("os.name").startsWith("Windows"))
    val pulledDir = tmpDir.newFolder("connected")
    pullChanged(pulledDir, "droidsim - 17", "linked/top", compare = 1, actual = 2)
    val outside = tmpDir.newFolder("outside")
    val outputDir = tmpDir.newFolder("compare")
    java.nio.file.Files.createSymbolicLink(File(outputDir, "linked").toPath(), outside.toPath())

    assertEquals(emptyList(), copyPulledComparisonImages(pulledDir, outputDir, warn = {}))
    assertEquals(emptyList(), outside.list().orEmpty().toList())
  }

  private fun pullChanged(
    pulledDir: File,
    device: String,
    name: String,
    compare: Byte,
    actual: Byte,
    actualName: String = "${name}_actual",
  ) {
    val deviceDir = File(pulledDir, device)
    val imageDir = File(deviceDir, RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH).apply { mkdirs() }
    mapOf("${name}_compare" to compare, actualName to actual).forEach { (path, byte) ->
      File(imageDir, "$path.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(byte)) }
    }
    File(deviceDir, "${RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH}/changed.json").apply {
      parentFile.mkdirs()
      writeText(
        """{"golden_file_path":"$deviceOutputDir/$name.png","compare_file_path":"$deviceOutputDir/${name}_compare.png",""" +
          """"actual_file_path":"$deviceOutputDir/$actualName.png","timestamp":1,"diff_percentage":0.1,""" +
          """"ai_assertion_results":null,"context_data":{},"type":"changed"}"""
      )
    }
  }

  private fun pull(pulledDir: File, device: String, relativePath: String, content: ByteArray, type: String = "recorded") {
    val deviceDir = File(pulledDir, device)
    File(deviceDir, "${RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH}/$relativePath")
      .apply { parentFile.mkdirs(); writeBytes(content) }
    result(deviceDir, "1_" + relativePath.replace('/', '_'), "$deviceOutputDir/$relativePath", type)
  }

  private fun result(deviceDir: File, name: String, goldenPath: String, type: String = "recorded") {
    File(deviceDir, "${RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH}/$name.json").apply {
      parentFile.mkdirs()
      writeText("""{"golden_file_path":"$goldenPath","timestamp":1,"context_data":{},"type":"$type"}""")
    }
  }
}
