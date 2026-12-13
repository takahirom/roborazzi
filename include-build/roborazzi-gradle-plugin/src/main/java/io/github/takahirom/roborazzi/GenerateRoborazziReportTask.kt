package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.CaptureResult
import com.github.takahirom.roborazzi.CaptureResults
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.ProjectLayout
import org.gradle.api.model.ObjectFactory
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.api.tasks.options.Option
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject

/**
 * Builds the HTML report from a directory of Roborazzi result JSON files that
 * a Gradle test task did not produce, such as the results of tests that ran on
 * an Android runtime (a device or an emulator).
 *
 * The report links to the images by the paths written in the JSON files, so
 * those paths must be absolute and readable from the machine running Gradle.
 * The task reports every JSON file directly in [resultDir]: point the tests at a fresh
 * results directory, or clear it, before each run.
 */
@ExperimentalRoborazziApi
@UntrackedTask(because = "The images the report links to are outside the task's inputs")
abstract class GenerateRoborazziReportTask @Inject constructor(
  objects: ObjectFactory,
  private val layout: ProjectLayout,
) : DefaultTask() {
  /** The directory that holds the result JSON files. */
  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  @get:Optional
  val resultDir: DirectoryProperty = objects.directoryProperty()

  /** The directory to write index.html and its assets into. */
  @get:OutputDirectory
  val reportDir: DirectoryProperty = objects.directoryProperty()

  /**
   * Sets [resultDir]; a relative path is resolved against the directory of the
   * project that owns this task, so name the task with its project path, such as
   * `:app:generateRoborazziReport`.
   */
  @Option(
    option = "result-dir",
    description = "The directory that holds the result JSON files, absolute or relative to this project's directory"
  )
  fun setResultDirPath(path: String) {
    if (path.isBlank()) {
      throw GradleException("Roborazzi: --result-dir is blank; pass the directory that holds the result JSON files")
    }
    resultDir.set(layout.projectDirectory.dir(path))
  }

  @TaskAction
  fun generate() {
    if (!resultDir.isPresent) {
      throw GradleException("Roborazzi: set resultDir, or pass --result-dir, to generate a report")
    }
    val resultDirFile = resultDir.get().asFile
    // Results are written flat; subdirectories may hold other JSON files, such as UI tree sidecars.
    val jsonFiles = resultDir.get().asFileTree.matching { it.include("*.json") }.files.sorted()
    if (jsonFiles.isEmpty()) {
      throw GradleException("Roborazzi: no result JSON files in $resultDirFile")
    }
    val results = jsonFiles.map { jsonFile ->
      val result = try {
        CaptureResult.fromJsonFile(jsonFile.path)
      } catch (e: Exception) {
        throw GradleException("Roborazzi: $jsonFile could not be read as a Roborazzi result JSON file", e)
      }
      // The report shows one image per result: the comparison, the new image or the golden.
      val image = File(result.reportFile)
      if (!image.isAbsolute) {
        throw GradleException(
          "Roborazzi: the report needs absolute image paths, but $jsonFile has $image"
        )
      }
      result
    }.sortedBy(CaptureResult::goldenFile)
    val unreadableImages = unreadableReportImages(results)
    if (unreadableImages.isNotEmpty()) {
      logger.warn(
        "Roborazzi: the report will not show ${unreadableImages.size} of ${results.size} images, " +
          "because this machine cannot read them, such as ${unreadableImages.take(3).joinToString()}. " +
          "Paths on a device must be readable from this machine."
      )
    }
    val captureResults = CaptureResults.from(results)
    val reportFile = File(reportDir.get().asFile, "index.html")
    writeRoborazziReport(captureResults, reportFile)
    val summary = captureResults.resultSummary
    logger.lifecycle(
      "Roborazzi report: ${reportFile.toURI()} (recorded ${summary.recorded}, added ${summary.added}, " +
        "changed ${summary.changed}, unchanged ${summary.unchanged})"
    )
  }
}

/** The images the report shows that do not exist on this machine. */
internal fun unreadableReportImages(results: List<CaptureResult>): List<String> =
  results.map(CaptureResult::reportFile).filterNot { File(it).isFile }

/** Writes the report's index.html and the assets it loads next to it. */
internal fun writeRoborazziReport(captureResults: CaptureResults, reportFile: File) {
  val reportDir = reportFile.parentFile
  reportDir.mkdirs()
  WebAssets.create().writeToRoborazziReportsDir(reportDir)
  val reportHtml = WebAssets::class.java.classLoader.getResource("META-INF/index.html")
    ?.readText()
    ?: throw FileNotFoundException("index.html not found in resources/META-INF folder")
  reportFile.writeText(
    reportHtml.replace(
      oldValue = "REPORT_TEMPLATE_BODY",
      newValue = captureResults.toHtml(reportDir.absolutePath)
    )
  )
}
