package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziReportConst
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
  fun warnsWhenDevicesRecordedDifferentGoldens() {
    val pulledDir = tmpDir.newFolder("connected")
    pull(pulledDir, "Pixel 9 - 16", "top.png", byteArrayOf(1))
    pull(pulledDir, "droidsim - 17", "top.png", byteArrayOf(2))
    val warnings = mutableListOf<String>()

    copyPulledGoldens(pulledDir, File(tmpDir.root, "goldens"), warn = warnings::add)

    assertEquals(1, warnings.size)
    assertTrue("top.png" in warnings.single(), warnings.single())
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
