@file:OptIn(InternalRoborazziApi::class)

package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.CaptureResult
import com.github.takahirom.roborazzi.CaptureResults
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED
import com.github.takahirom.roborazzi.RoborazziReportConst
import com.github.takahirom.roborazzi.isComparisonImageFileName
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.ProjectLayout
import org.gradle.api.model.ObjectFactory
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.language.base.plugins.LifecycleBasePlugin.VERIFICATION_GROUP
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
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
    val results = jsonFiles.map(::readReportResult).sortedBy(CaptureResult::goldenFile)
    writeReport(results, reportDir.get().asFile)
  }
}

/**
 * Builds the HTML report of an Android test variant after its connected test task, from the
 * results the tests wrote under the instrumentation argument `additionalTestOutputDir`.
 *
 * AGP pulls that directory from each device into [additionalTestOutputDir], one subdirectory per
 * device, even when tests fail, and clears it before each run. The task reads the JSON files in
 * `<device>/roborazzi/results` and points each image at its copy in [referenceImageDir] or
 * [comparisonImageDir], where unit tests keep theirs, or at the pulled copy when the copy there is
 * missing or is not the image this device produced. So the report does not depend on the device or
 * on a path that only one machine can read, and shows what each device produced.
 * When no device wrote results, as in a project that uses Roborazzi only in unit tests, the task
 * removes an earlier report and writes none.
 */
@ExperimentalRoborazziApi
@UntrackedTask(because = "Its input is whatever the connected test task pulled from the devices")
abstract class GenerateRoborazziAndroidTestReportTask @Inject constructor(
  objects: ObjectFactory,
) : DefaultTask() {
  /** Where AGP pulls the additional test output of each device. */
  @get:Internal
  val additionalTestOutputDir: DirectoryProperty = objects.directoryProperty()

  /** Where the reference images of the connected test are kept. */
  @get:Internal
  val referenceImageDir: DirectoryProperty = objects.directoryProperty()

  /** Where the comparison images of the connected test are copied. */
  @get:Internal
  val comparisonImageDir: DirectoryProperty = objects.directoryProperty()

  /**
   * The directory to write index.html and its assets into. It is not an output directory, so a
   * run without results leaves nothing behind.
   */
  @get:Internal
  val reportDir: DirectoryProperty = objects.directoryProperty()

  @TaskAction
  fun generate() {
    val reportDirFile = reportDir.get().asFile
    // First, so that a run without results or with an unreadable one does not leave an earlier run's report.
    if (!reportDirFile.deleteRecursively()) {
      throw GradleException("Roborazzi: the report of an earlier run in $reportDirFile could not be deleted")
    }
    val jsonFilesByDevice = additionalTestOutputDir.get().asFile.listFiles().orEmpty()
      .filter(File::isDirectory)
      .sorted()
      .flatMap { deviceDir ->
        File(deviceDir, RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH).listFiles { file -> file.isFile && file.extension == "json" }
          .orEmpty()
          .sorted()
          .map { jsonFile -> deviceDir to jsonFile }
      }
    if (jsonFilesByDevice.isEmpty()) {
      logger.info("Roborazzi: no results in ${additionalTestOutputDir.get().asFile}/*/${RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH}")
      return
    }
    val severalDevices = jsonFilesByDevice.distinctBy { (deviceDir, _) -> deviceDir }.size > 1
    val results = jsonFilesByDevice
      .map { (deviceDir, jsonFile) ->
        val result = readReportResult(jsonFile).withImagesPulledInto(deviceDir, ::projectCopy)
        // The devices share the paths of the images, so the paths do not tell them apart.
        if (severalDevices) result.withContextData(DEVICE_CONTEXT_KEY, deviceDir.name) else result
      }
      .sortedBy(CaptureResult::goldenFile)
    writeReport(results, reportDirFile)
    val pulledImages = results.count { File(it.reportFile).startsWith(additionalTestOutputDir.get().asFile) }
    if (pulledImages > 0) {
      logger.lifecycle(
        "Roborazzi: the report shows $pulledImages of ${results.size} images from ${additionalTestOutputDir.get().asFile}, " +
          "because the project has no copy with the same content. Keep that directory with the report."
      )
    }
  }

  /** The project's copy of [image] when it has the same content, or null. */
  private fun projectCopy(image: PulledImage): File? {
    val dir = if (isComparisonImageFileName(image.relativePath)) comparisonImageDir else referenceImageDir
    return dir.orNull?.asFile?.resolve(image.relativePath)
      ?.takeIf { it.isFile && it.readBytes().contentEquals(image.file.readBytes()) }
  }
}

/**
 * Whether [ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED] is on. While it is off, the plugin adds no task
 * and no instrumentation argument, so a build is as it was without the experimental support.
 */
internal fun isAndroidRuntimeExperimentalEnabled(project: Project): Boolean =
  project.providers.gradleProperty(ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED).orNull?.toBoolean()
    ?: ANDROID_RUNTIME_EXPERIMENTAL_ENABLED_BY_DEFAULT

/** The task type properties a connected test reads on the device, as Roborazzi reads them on the JVM. */
private val ANDROID_TEST_TASK_TYPE_PROPERTIES = listOf(
  "roborazzi.test.record",
  "roborazzi.test.compare",
  "roborazzi.test.verify",
)

/**
 * The instrumentation arguments that carry what a connected test needs to the device, where Gradle
 * properties do not reach: the switch itself and the task type, so that
 * `-Proborazzi.test.record=true` or `recordRoborazziDebugAndroidTest` works there as it does for a
 * unit test.
 */
internal fun androidTestInstrumentationArguments(
  gradleProperties: Map<String, Any?>,
  tasksRun: AndroidTestRoborazziTasksRun = AndroidTestRoborazziTasksRun.NONE,
): Map<String, String> =
  mapOf(ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED to "true") + androidTestTaskType(gradleProperties, tasksRun)

/**
 * The task type of a connected test. As for a unit test, a Roborazzi task the build runs decides
 * it, and the `roborazzi.test.*` properties apply only when the build runs none.
 */
internal fun androidTestTaskType(
  gradleProperties: Map<String, Any?>,
  tasksRun: AndroidTestRoborazziTasksRun,
): Map<String, String> =
  if (tasksRun.any) {
    mapOf(
      "roborazzi.test.record" to tasksRun.record.toString(),
      "roborazzi.test.compare" to tasksRun.compare.toString(),
      "roborazzi.test.verify" to tasksRun.verify.toString(),
    )
  } else {
    ANDROID_TEST_TASK_TYPE_PROPERTIES.mapNotNull { key -> gradleProperties[key]?.let { key to it.toString() } }.toMap()
  }

/** Whether a connected test records with [value] as its `roborazzi.test.record` instrumentation argument. */
internal fun isAndroidTestRecordArgument(value: String?): Boolean = value == "true"

/** Not decided yet; off keeps every existing build unchanged. */
private const val ANDROID_RUNTIME_EXPERIMENTAL_ENABLED_BY_DEFAULT = false

internal fun registerAndroidTestReportTask(
  project: Project,
  androidTestName: String,
  copyTask: TaskProvider<CopyRoborazziAndroidTestReferenceImagesTask>,
) {
  val variantSlug = androidTestName.replaceFirstChar { it.uppercaseChar() }
  val reportTask = project.tasks.register(
    "generateRoborazzi${variantSlug}Report",
    GenerateRoborazziAndroidTestReportTask::class.java
  ) { task ->
    task.group = VERIFICATION_GROUP
    task.description = "Builds the Roborazzi HTML report from the results of connected${variantSlug}."
    task.additionalTestOutputDir.convention(project.layout.buildDirectory.dir(androidTestAdditionalOutputPath(androidTestName)))
    task.reportDir.convention(project.layout.buildDirectory.dir("reports/roborazzi/$androidTestName"))
    task.referenceImageDir.set(copyTask.flatMap { it.referenceImageDir })
    task.comparisonImageDir.set(copyTask.flatMap { it.comparisonImageDir })
    // Not dependsOn: the report is needed also when the copy fails, and shows the pulled copies then.
    task.mustRunAfter(copyTask)
  }
  val connectedTaskName = "connected$variantSlug"
  // The connected task is registered after the variant callbacks, so it is matched by name.
  project.tasks.configureEach { task ->
    if (task.name == connectedTaskName) task.finalizedBy(reportTask)
  }
}

private fun Task.readReportResult(jsonFile: File): CaptureResult {
  val result = try {
    CaptureResult.fromJsonFile(jsonFile.path)
  } catch (e: Exception) {
    throw GradleException("Roborazzi: $jsonFile could not be read as a Roborazzi result JSON file", e)
  }
  // The report shows one image per result: the comparison, the new image or the golden.
  val image = File(result.reportFile)
  // A path on a device starts with "/", which Windows does not count as absolute.
  if (!image.isAbsolute && !result.reportFile.startsWith("/")) {
    throw GradleException(
      "Roborazzi: the report needs absolute image paths, but $jsonFile has $image"
    )
  }
  return result
}

private fun Task.writeReport(results: List<CaptureResult>, reportDir: File) {
  val unreadableImages = unreadableReportImages(results)
  if (unreadableImages.isNotEmpty()) {
    logger.warn(
      "Roborazzi: the report will not show ${unreadableImages.size} of ${results.size} images, " +
        "because this machine cannot read them, such as ${unreadableImages.take(3).joinToString()}. " +
        "Paths on a device must be readable from this machine."
    )
  }
  val captureResults = CaptureResults.from(results)
  val reportFile = File(reportDir, "index.html")
  writeRoborazziReport(captureResults, reportFile)
  val summary = captureResults.resultSummary
  logger.lifecycle(
    "Roborazzi report: ${reportFile.toURI()} (recorded ${summary.recorded}, added ${summary.added}, " +
      "changed ${summary.changed}, unchanged ${summary.unchanged})"
  )
}

/**
 * This result with each image that was pulled into [deviceDir] replaced by [projectCopy] of it, or
 * by the pulled copy when that returns null.
 */
internal fun CaptureResult.withImagesPulledInto(
  deviceDir: File,
  projectCopy: (PulledImage) -> File? = { null },
): CaptureResult {
  fun String.pulled(): String =
    (pulledImage(this, deviceDir)?.let(projectCopy) ?: pulledCopy(this, deviceDir))?.path ?: this
  return when (this) {
    is CaptureResult.Recorded -> copy(goldenFile = goldenFile.pulled())
    is CaptureResult.Added -> copy(
      compareFile = compareFile.pulled(),
      actualFile = actualFile.pulled(),
      goldenFile = goldenFile.pulled(),
    )
    is CaptureResult.Changed -> copy(
      compareFile = compareFile.pulled(),
      goldenFile = goldenFile.pulled(),
      actualFile = actualFile.pulled(),
    )
    is CaptureResult.Unchanged -> copy(goldenFile = goldenFile.pulled())
  }
}

private fun CaptureResult.withContextData(key: String, value: String): CaptureResult {
  val contextData = contextData + (key to value)
  return when (this) {
    is CaptureResult.Recorded -> copy(contextData = contextData)
    is CaptureResult.Added -> copy(contextData = contextData)
    is CaptureResult.Changed -> copy(contextData = contextData)
    is CaptureResult.Unchanged -> copy(contextData = contextData)
  }
}

/** The entry of the report that names the device of a result; tests can have a `device` of their own. */
private const val DEVICE_CONTEXT_KEY = "roborazzi_device"

/**
 * The file under [deviceDir] that a path on the device was pulled to: the longest trailing part of
 * the path that names a file there. The part has a directory and a file name at least, so that a
 * file name alone does not match a file of another directory.
 */
internal fun pulledCopy(devicePath: String, deviceDir: File): File? {
  val parts = devicePath.split('/').filter(String::isNotEmpty)
  return (0..parts.size - 2).asSequence()
    .map { start -> File(deviceDir, parts.drop(start).joinToString("/")) }
    .firstOrNull(File::isFile)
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
