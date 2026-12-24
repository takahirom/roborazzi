package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.CaptureResult
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziReportConst
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalRoborazziApi::class, InternalRoborazziApi::class)
class GenerateRoborazziAndroidTestReportTaskTest {
  @get:Rule
  val tmpDir: TemporaryFolder = TemporaryFolder.builder().assureDeletion().build()

  @Test
  fun reportsTheResultsOfEveryDeviceWithThePulledImages() {
    val pulledDir = tmpDir.newFolder("connected")
    // The device names its own storage, so the paths in the results point nowhere on this machine.
    pulledResult(pulledDir, "Pixel 9 - 16", "compose", "/sdcard/Android/media/app/additional_test_output")
    pulledResult(pulledDir, "droidsim - 17", "view", "/Users/me/.apksim/run/x/sdcard/Android/media/app/additional_test_output")
    val reportDir = File(tmpDir.root, "report")

    task(pulledDir, reportDir).generate()

    val html = File(reportDir, "index.html").readText()
    val imageSources = Regex("""<img[^>]* src="([^"]+)"""").findAll(html).map { it.groupValues[1] }.toSet()
    assertEquals(2, imageSources.size, html)
    imageSources.forEach { src ->
      assertTrue(File(reportDir, src).isFile, "The report links to $src, which does not exist")
    }
  }

  @Test
  fun linksToTheProjectsCopiesOfTheImages() {
    val pulledDir = tmpDir.newFolder("connected")
    pulledOutput(pulledDir, "droidsim - 17", "home/changed", type = "changed", content = 1)
    pulledOutput(pulledDir, "droidsim - 17", "same", type = "unchanged", content = 2)
    val referenceImageDir = tmpDir.newFolder("goldens")
    val comparisonImageDir = tmpDir.newFolder("comparisons")
    val changed = projectImage(comparisonImageDir, "home/changed_compare.png", 1)
    val same = projectImage(referenceImageDir, "same.png", 2)

    val html = report(pulledDir, referenceImageDir, comparisonImageDir)

    assertEquals(setOf(changed, same), html.images)
    // One device needs no name.
    assertFalse("droidsim" in html.text, html.text)
  }

  @Test
  fun linksToThePulledCopyWhenTheProjectsDiffersOrIsMissing() {
    val pulledDir = tmpDir.newFolder("connected")
    val changed = pulledOutput(pulledDir, "droidsim - 17", "changed", type = "changed", content = 1)
    val recorded = pulledOutput(pulledDir, "droidsim - 17", "recorded", type = "recorded", content = 2)
    val referenceImageDir = tmpDir.newFolder("goldens")
    val comparisonImageDir = tmpDir.newFolder("comparisons")
    projectImage(comparisonImageDir, "changed_compare.png", 9)

    val html = report(pulledDir, referenceImageDir, comparisonImageDir)

    assertEquals(setOf(changed, recorded), html.images)
  }

  @Test
  fun showsWhatEachDeviceProducedWithItsNameWhenSeveralShareAPath() {
    val pulledDir = tmpDir.newFolder("connected")
    val pixel = pulledOutput(pulledDir, "Pixel 9 - 16", "top", type = "changed", content = 1)
    pulledOutput(pulledDir, "droidsim - 17", "top", type = "changed", content = 2)
    val comparisonImageDir = tmpDir.newFolder("comparisons")
    val kept = projectImage(comparisonImageDir, "top_compare.png", 2)

    val html = report(pulledDir, tmpDir.newFolder("goldens"), comparisonImageDir)

    assertEquals(setOf(pixel, kept), html.images)
    listOf("Pixel 9 - 16", "droidsim - 17").forEach { assertTrue("<h6>$it</h6>" in html.text, html.text) }
  }

  @Test
  fun doesNothingWhenNoDeviceWroteResults() {
    val reportDir = File(tmpDir.root, "report")

    task(File(tmpDir.root, "never-pulled"), reportDir).generate()

    assertFalse(reportDir.exists())
  }

  @Test
  fun removesTheReportOfAnEarlierRunWhenThisRunHasNoResults() {
    val pulledDir = tmpDir.newFolder("connected")
    File(pulledDir, "Pixel 9 - 16/other-output").mkdirs()
    val reportDir = tmpDir.newFolder("report")
    File(reportDir, "index.html").writeText("old")

    task(pulledDir, reportDir).generate()

    assertFalse(reportDir.exists())
  }

  @Test
  fun removesTheReportOfAnEarlierRunWhenAResultCannotBeRead() {
    val pulledDir = tmpDir.newFolder("connected")
    File(pulledDir, "Pixel 9 - 16/${RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH}/a.json")
      .apply { parentFile.mkdirs(); writeText("{") }
    val reportDir = tmpDir.newFolder("report")
    File(reportDir, "index.html").writeText("old")

    assertFailsWith<GradleException> { task(pulledDir, reportDir).generate() }

    assertFalse(reportDir.exists())
  }

  @Test
  fun failsWhenTheReportOfAnEarlierRunCannotBeRemoved() {
    val reportDir = tmpDir.newFolder("report")
    val oldReport = File(reportDir, "index.html").apply { writeText("old") }
    // A file cannot be deleted from a directory that is not writable.
    reportDir.setWritable(false)
    try {
      assumeFalse("This user can write to any directory", Files.isWritable(reportDir.toPath()))

      assertFailsWith<GradleException> { task(File(tmpDir.root, "never-pulled"), reportDir).generate() }

      assertTrue(oldReport.exists())
    } finally {
      reportDir.setWritable(true)
    }
  }

  @Test
  fun pointsOnlyThePulledImagesAtTheirCopies() {
    val deviceDir = tmpDir.newFolder("Pixel 9 - 16")
    val pulled = File(deviceDir, "roborazzi/out/a_compare.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
    val changed = CaptureResult.Changed(
      compareFile = "/sdcard/x/additional_test_output/roborazzi/out/a_compare.png",
      goldenFile = "/data/user/0/app/files/golden/a.png",
      actualFile = "/sdcard/x/additional_test_output/roborazzi/out/a_actual.png",
      timestampNs = 1,
      diffPercentage = null,
      aiAssertionResults = null,
      contextData = emptyMap(),
    )

    val result = changed.withImagesPulledInto(deviceDir)

    assertEquals(changed.copy(compareFile = pulled.path), result)
  }

  @Test
  fun doesNotMatchAFileOfAnotherDirectoryByItsNameAlone() {
    val deviceDir = tmpDir.newFolder("device")
    File(deviceDir, "a.png").writeBytes(byteArrayOf(1))

    assertNull(pulledCopy("/data/user/0/app/files/golden/a.png", deviceDir))
  }

  private class Report(val text: String, val images: Set<File>)

  private fun report(pulledDir: File, referenceImageDir: File, comparisonImageDir: File): Report {
    val reportDir = File(tmpDir.root, "report")
    task(pulledDir, reportDir).apply {
      this.referenceImageDir.set(referenceImageDir)
      this.comparisonImageDir.set(comparisonImageDir)
    }.generate()
    val html = File(reportDir, "index.html").readText()
    val images = Regex("""<img[^>]* src="([^"]+)"""").findAll(html)
      .map { File(reportDir, it.groupValues[1]).canonicalFile }
      .toSet()
    return Report(html, images)
  }

  private fun projectImage(dir: File, path: String, content: Byte): File =
    File(dir, path).apply { parentFile.mkdirs(); writeBytes(byteArrayOf(content)) }.canonicalFile

  /** Writes a pulled result named [name] and returns the image the report shows for it. */
  private fun pulledOutput(pulledDir: File, device: String, name: String, type: String, content: Byte): File {
    val deviceDir = File(pulledDir, device)
    val devicePath = "/sdcard/Android/media/app/additional_test_output/${RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH}/$name"
    val comparison = if (type == "changed") {
      """"compare_file_path":"${devicePath}_compare.png","actual_file_path":"${devicePath}_actual.png",""" +
        """"diff_percentage":0.1,"ai_assertion_results":null,"""
    } else {
      ""
    }
    File(deviceDir, "${RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH}/${name.replace('/', '_')}.json").apply {
      parentFile.mkdirs()
      writeText("""{"golden_file_path":"$devicePath.png",$comparison"timestamp":1,"context_data":{},"type":"$type"}""")
    }
    val suffix = if (type == "changed") "_compare" else ""
    return projectImage(File(deviceDir, RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH), "$name$suffix.png", content)
  }

  private fun pulledResult(pulledDir: File, device: String, name: String, deviceOutputDir: String) {
    val deviceDir = File(pulledDir, device)
    File(deviceDir, "roborazzi/out/$name.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }
    File(deviceDir, "${RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH}/1_$name.json").apply {
      parentFile.mkdirs()
      writeText("""{"golden_file_path":"$deviceOutputDir/roborazzi/out/$name.png","timestamp":1,"context_data":{},"type":"recorded"}""")
    }
  }

  private fun task(pulledDir: File, reportDir: File): GenerateRoborazziAndroidTestReportTask {
    val project = ProjectBuilder.builder().withProjectDir(tmpDir.newFolder()).build()
    return project.tasks.register("generateRoborazziDebugAndroidTestReport", GenerateRoborazziAndroidTestReportTask::class.java) {
      it.additionalTestOutputDir.set(pulledDir)
      it.reportDir.set(reportDir)
    }.get()
  }
}
