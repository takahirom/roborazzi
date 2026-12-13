package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.CaptureResult
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalRoborazziApi::class)
class GenerateRoborazziReportTaskTest {
  @get:Rule
  val tmpDir: TemporaryFolder = TemporaryFolder.builder().assureDeletion().build()

  @Test
  fun writesAReportThatLinksToEveryImageOfTheResults() {
    val imageDir = tmpDir.newFolder("device-storage", "out")
    val resultDir = tmpDir.newFolder("device-storage", "results")
    val changedCompare = File(imageDir, "changed_compare.png").apply { writeBytes(byteArrayOf(1)) }
    val recordedGolden = File(imageDir, "recorded.png").apply { writeBytes(byteArrayOf(1)) }
    File(resultDir, "1_changed.json").writeText(
      """{"compare_file_path":"${changedCompare.path}","golden_file_path":"${imageDir.path}/changed.png","actual_file_path":"${imageDir.path}/changed_actual.png","timestamp":1,"diff_percentage":0.01,"context_data":{},"type":"changed"}"""
    )
    File(resultDir, "2_recorded.json").writeText(
      """{"golden_file_path":"${recordedGolden.path}","timestamp":2,"context_data":{},"type":"recorded"}"""
    )
    File(resultDir, "notes.txt").writeText("not a result")
    val reportDir = File(tmpDir.root, "project/build/reports/roborazzi-generated")

    task(resultDir, reportDir).generate()

    val html = File(reportDir, "index.html").readText()
    val imageSources = Regex("""<img[^>]* src="([^"]+)"""").findAll(html).map { it.groupValues[1] }.toList()
    assertEquals(2, imageSources.size, html)
    imageSources.forEach { src ->
      assertTrue(File(reportDir, src).isFile, "The report links to $src, which does not exist")
    }
    assertTrue(File(reportDir, "assets/materialize.min.js").isFile)
    assertTrue("Changed images (1)" in html)
    assertTrue("Recorded images (1)" in html)
  }

  @Test
  fun failsWhenTheResultDirHasNoResults() {
    val resultDir = tmpDir.newFolder("empty-results")

    val error = assertFailsWith<GradleException> {
      task(resultDir, tmpDir.newFolder("report")).generate()
    }

    assertTrue("no result JSON files" in error.message.orEmpty(), error.message)
  }

  @Test
  fun failsWhenAResultHasARelativeImagePath() {
    val resultDir = tmpDir.newFolder("results")
    File(resultDir, "1_recorded.json").writeText(
      """{"golden_file_path":"build/outputs/roborazzi/a.png","timestamp":1,"context_data":{},"type":"recorded"}"""
    )

    val error = assertFailsWith<GradleException> {
      task(resultDir, tmpDir.newFolder("report")).generate()
    }

    assertTrue("absolute image paths" in error.message.orEmpty(), error.message)
  }

  @Test
  fun resolvesARelativeResultDirAgainstTheProjectDirectory() {
    val projectDir = tmpDir.newFolder("project")

    val task = task(projectDir, resultDirPath = "device-results", reportDir = tmpDir.newFolder("report"))

    assertEquals(File(projectDir, "device-results").canonicalFile, task.resultDir.get().asFile.canonicalFile)
  }

  @Test
  fun namesTheFileWhenAJsonFileIsNotAResult() {
    val resultDir = tmpDir.newFolder("results")
    val summary = File(resultDir, "results-summary.json").apply { writeText("""{"summary":{}}""") }

    val error = assertFailsWith<GradleException> {
      task(resultDir, tmpDir.newFolder("report")).generate()
    }

    assertTrue(summary.path in error.message.orEmpty(), error.message)
  }

  @Test
  fun countsOnlyTheShownImageAsUnreadable() {
    val outDir = tmpDir.newFolder("out")
    val actual = File(outDir, "screen_actual.png").apply { writeBytes(byteArrayOf(1)) }
    val resultDir = tmpDir.newFolder("results")
    // A new screen in a compare run: the golden does not exist yet, and the report shows the actual image.
    File(resultDir, "1_added.json").writeText(
      """{"golden_file_path":"${outDir.path}/screen.png","actual_file_path":"${actual.path}","compare_file_path":"${outDir.path}/screen_compare.png","timestamp":1,"context_data":{},"type":"added"}"""
    )
    // A result whose image stayed on a device.
    File(resultDir, "2_recorded.json").writeText(
      """{"golden_file_path":"/sdcard/golden/other.png","timestamp":2,"context_data":{},"type":"recorded"}"""
    )
    val results = resultDir.listFiles()!!.sorted().map { CaptureResult.fromJsonFile(it.path) }

    assertEquals(listOf("/sdcard/golden/other.png"), unreadableReportImages(results))
  }

  @Test
  fun readsOnlyTheTopLevelOfTheResultDir() {
    val resultDir = tmpDir.newFolder("results")
    File(resultDir, "sidecars").mkdirs()
    File(resultDir, "sidecars/screen.uitree.json").writeText("""{"nodes":[]}""")

    val error = assertFailsWith<GradleException> {
      task(resultDir, tmpDir.newFolder("report")).generate()
    }

    assertTrue("no result JSON files" in error.message.orEmpty(), error.message)
  }

  @Test
  fun rejectsABlankResultDir() {
    val error = assertFails {
      task(tmpDir.newFolder(), resultDirPath = " ", reportDir = tmpDir.newFolder("report"))
    }

    val messages = generateSequence(error) { it.cause }.map { it.message.orEmpty() }.toList()
    assertTrue(messages.any { "--result-dir is blank" in it }, messages.toString())
  }

  private fun task(resultDir: File, reportDir: File): GenerateRoborazziReportTask =
    task(tmpDir.newFolder(), resultDir.path, reportDir)

  private fun task(projectDir: File, resultDirPath: String, reportDir: File): GenerateRoborazziReportTask {
    val project = ProjectBuilder.builder().withProjectDir(projectDir).build()
    return project.tasks.register("generateRoborazziReport", GenerateRoborazziReportTask::class.java) {
      it.setResultDirPath(resultDirPath)
      it.reportDir.set(reportDir)
    }.get()
  }
}
