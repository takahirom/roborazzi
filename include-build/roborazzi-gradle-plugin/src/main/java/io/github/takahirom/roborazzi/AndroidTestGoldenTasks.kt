@file:OptIn(InternalRoborazziApi::class, ExperimentalRoborazziApi::class)

package io.github.takahirom.roborazzi

import com.android.build.api.variant.AndroidTest
import com.github.takahirom.roborazzi.CaptureResult
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED
import com.github.takahirom.roborazzi.RoborazziReportConst
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject

/**
 * Copies the reference images of a connected test, kept in `<roborazzi output dir>/<androidTest
 * name>`, into a directory the plugin adds to the androidTest assets, under `roborazzi/`, so the
 * test compares against them on the device. A reference image at `<output dir>/<path>` on the
 * device is kept at `<reference image dir>/<path>`.
 */
@ExperimentalRoborazziApi
@DisableCachingByDefault(because = "Copying the reference images is faster than fetching them from a cache")
abstract class PackageRoborazziAndroidTestReferenceImagesTask @Inject constructor(
  objects: ObjectFactory,
  private val fileSystemOperations: FileSystemOperations,
) : DefaultTask() {
  /** The reference images of the connected test. */
  @get:InputFiles
  @get:IgnoreEmptyDirectories
  @get:PathSensitive(PathSensitivity.RELATIVE)
  val referenceImages: ConfigurableFileCollection = objects.fileCollection()

  /** The directory of [referenceImages]; the files keep their paths relative to it. */
  @get:Internal
  val referenceImageDir: DirectoryProperty = objects.directoryProperty()

  @get:OutputDirectory
  val outputDir: DirectoryProperty = objects.directoryProperty()

  /** Whether the unit test tasks keep their screenshots in `<output dir>/<variant>`. */
  @get:Input
  val separateOutputDirs: Property<Boolean> = objects.property(Boolean::class.java)

  /** The path of the project, for the message when [separateOutputDirs] is off. */
  @get:Internal
  val projectPath: Property<String> = objects.property(String::class.java)

  @TaskAction
  fun packageReferenceImages() {
    if (!referenceImages.isEmpty) requireSeparateOutputDirs(separateOutputDirs.get(), projectPath.get())
    fileSystemOperations.sync { spec ->
      spec.from(referenceImageDir) { it.exclude(IGNORED_GOLDEN_FILES) }
      spec.into(outputDir.dir(RoborazziReportConst.ANDROID_TEST_REFERENCE_IMAGE_ASSET_DIR_PATH))
    }
  }
}

/**
 * After a connected test task, copies the reference images the tests wrote on the devices into the
 * project, as a record does for a unit test. AGP pulls them with the rest of
 * `additionalTestOutputDir`.
 *
 * It copies only when the run recorded (`roborazzi.test.record`), because only a record writes
 * reference images; a compare or a verify replaces each reference image on the device with the copy
 * in the test APK, which may be older than the project's. A reference image is copied when its
 * content differs from the project's.
 */
@ExperimentalRoborazziApi
@UntrackedTask(because = "It writes the reference images into the project, which the project also edits")
abstract class CopyRoborazziAndroidTestReferenceImagesTask @Inject constructor(
  objects: ObjectFactory,
) : DefaultTask() {
  /** Where AGP pulls the additional test output of each device. */
  @get:Internal
  val additionalTestOutputDir: DirectoryProperty = objects.directoryProperty()

  /** Where the reference images of the connected test are kept. */
  @get:Internal
  val referenceImageDir: DirectoryProperty = objects.directoryProperty()

  /** Whether the connected test recorded, as the task type passed to the device says. */
  @get:Input
  val recording: Property<Boolean> = objects.property(Boolean::class.java)

  /**
   * Whether AGP pulled the additional test output in this run. When it did not, the directory holds
   * an earlier run's output, which must not be copied again.
   */
  @get:Input
  val additionalTestOutputEnabled: Property<Boolean> = objects.property(Boolean::class.java)

  /** Whether the unit test tasks keep their screenshots in `<output dir>/<variant>`. */
  @get:Input
  val separateOutputDirs: Property<Boolean> = objects.property(Boolean::class.java)

  /** The path of the project, for the message when [separateOutputDirs] is off. */
  @get:Internal
  val projectPath: Property<String> = objects.property(String::class.java)

  @TaskAction
  fun copyReferenceImages() {
    if (!recording.get()) return
    if (!additionalTestOutputEnabled.get()) {
      logger.warn("Roborazzi: android.enableAdditionalTestOutput is false, so no reference image is copied into ${referenceImageDir.get().asFile}")
      return
    }
    val copied = copyPulledGoldens(
      additionalTestOutputDir = additionalTestOutputDir.get().asFile,
      referenceImageDir = referenceImageDir.get().asFile,
      warn = logger::warn,
      beforeCopying = { requireSeparateOutputDirs(separateOutputDirs.get(), projectPath.get()) },
    )
    if (copied.isNotEmpty()) {
      logger.lifecycle("Roborazzi: copied ${copied.size} reference images into ${referenceImageDir.get().asFile}")
    }
  }
}

private val IGNORED_GOLDEN_FILES = listOf("**/.DS_Store")

/**
 * Keeps a task from packaging reference images while another copies reference images into the same
 * directory, which a custom output dir could make two variants share.
 */
internal abstract class AndroidTestReferenceImageDirService : BuildService<BuildServiceParameters.None>

/**
 * Fails unless the unit test tasks keep their screenshots in `<output dir>/<variant>`. The reference
 * images of connected tests are kept in `<output dir>/<androidTest name>`; unit test tasks that
 * shared the whole output dir would delete them as old screenshots and restore stale copies over
 * them. Only the tasks that read or write those reference images check it, so a module that keeps
 * none is not affected by the property, which applies to every module of the build.
 */
internal fun requireSeparateOutputDirs(separateOutputDirs: Boolean, projectPath: String) {
  if (separateOutputDirs) return
  throw GradleException(
    "Roborazzi: $ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED keeps the reference images of connected tests " +
      "in <roborazzi output dir>/<androidTest name>, such as build/outputs/roborazzi/debugAndroidTest, and " +
      "needs the unit test tasks to keep theirs in <roborazzi output dir>/<variant>. " +
      "Please set 'roborazzi.separateOutputDirs = true' in $projectPath, then move the unit test screenshots " +
      "into <roborazzi output dir>/<variant> or record them again."
  )
}

internal fun registerAndroidTestGoldenTasks(
  project: Project,
  androidTest: AndroidTest,
  outputDir: Provider<Directory>,
  separateOutputDirs: Provider<Boolean>,
) {
  val variantSlug = androidTest.name.replaceFirstChar { it.uppercaseChar() }
  // Next to <output dir>/<variant>, where the unit test tasks keep the screenshots of each variant
  // with separateOutputDirs, which requireSeparateOutputDirs requires.
  val referenceImageDir = outputDir.map { it.dir(androidTest.name) }
  val referenceImageDirService = project.gradle.sharedServices.registerIfAbsent(
    "roborazzi-androidTestGoldenDir-${project.path}",
    AndroidTestReferenceImageDirService::class.java
  ) { it.maxParallelUsages.set(1) }
  val packageTask = project.tasks.register(
    "packageRoborazzi${variantSlug}ReferenceImages",
    PackageRoborazziAndroidTestReferenceImagesTask::class.java
  ) { task ->
    task.description = "Adds the reference images in <roborazzi output dir>/${androidTest.name} to the assets of ${androidTest.name}."
    task.referenceImageDir.set(referenceImageDir)
    task.referenceImages.from(referenceImageDir.map { dir -> dir.asFileTree.matching { it.exclude(IGNORED_GOLDEN_FILES) } })
    task.separateOutputDirs.set(separateOutputDirs)
    task.projectPath.set(project.path)
    task.usesService(referenceImageDirService)
  }
  androidTest.sources.assets?.addGeneratedSourceDirectory(packageTask) { it.outputDir }

  val copyTask = project.tasks.register(
    "copyRoborazzi${variantSlug}ReferenceImages",
    CopyRoborazziAndroidTestReferenceImagesTask::class.java
  ) { task ->
    task.description = "Copies the reference images connected$variantSlug recorded into <roborazzi output dir>/${androidTest.name}."
    task.additionalTestOutputDir.convention(project.layout.buildDirectory.dir(androidTestAdditionalOutputPath(androidTest.name)))
    task.referenceImageDir.set(referenceImageDir)
    task.recording.set(project.providers.gradleProperty("roborazzi.test.record").map(String::toBoolean).orElse(false))
    task.additionalTestOutputEnabled.set(
      project.providers.gradleProperty("android.enableAdditionalTestOutput").map(String::toBoolean).orElse(true)
    )
    task.separateOutputDirs.set(separateOutputDirs)
    task.projectPath.set(project.path)
    task.usesService(referenceImageDirService)
  }
  val connectedTaskName = "connected$variantSlug"
  // The connected task is registered after the variant callbacks, so it is matched by name.
  project.tasks.configureEach { task ->
    if (task.name == connectedTaskName) task.finalizedBy(copyTask)
  }
}

/**
 * Copies into [referenceImageDir] each reference image that a result JSON in a device directory of
 * [additionalTestOutputDir] says was written (recorded, added or changed while recording) and that
 * was pulled from the device's image directory, when its content differs from the copy in
 * [referenceImageDir]. Returns the files it wrote.
 */
internal fun copyPulledGoldens(
  additionalTestOutputDir: File,
  referenceImageDir: File,
  warn: (String) -> Unit,
  beforeCopying: () -> Unit = {},
): List<File> {
  val pulledGoldens = additionalTestOutputDir.listFiles().orEmpty()
    // A linked device directory is not followed, as the cleanup before the test leaves it alone.
    .filter { Files.isDirectory(it.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) }
    .sorted()
    .flatMap { deviceDir ->
      val outputDir = File(deviceDir, RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH)
      File(deviceDir, RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH)
        .listFiles { file -> file.isFile && file.extension == "json" }
        .orEmpty()
        .sorted()
        .mapNotNull { jsonFile ->
          val result = try {
            CaptureResult.fromJsonFile(jsonFile.path)
          } catch (e: Exception) {
            throw GradleException("Roborazzi: $jsonFile could not be read as a Roborazzi result JSON file", e)
          }
          // An unchanged result left the reference image as it was.
          if (result is CaptureResult.Unchanged) return@mapNotNull null
          val goldenPath = result.goldenFile ?: return@mapNotNull null
          // A path that goes up could lead out of the project's reference image directory.
          if (goldenPath.split('/').any { it == ".." }) return@mapNotNull null
          // "a/./b" names the same file as "a/b".
          val devicePath = goldenPath.split('/').filterNot { it == "." }.joinToString("/")
          // A reference image outside the image directory, such as one in the app's files, stays on
          // the device.
          pulledCopy(devicePath, deviceDir)
            ?.takeIf { it.startsWith(outputDir) }
            ?.let { pulled -> pulled.relativeTo(outputDir).invariantSeparatorsPath to pulled }
        }
    }
    .distinctBy { (_, pulled) -> pulled }
  if (pulledGoldens.isNotEmpty()) beforeCopying()
  return pulledGoldens
    .groupBy({ (relativePath, _) -> relativePath }, { (_, pulled) -> pulled })
    .mapNotNull { (relativePath, pulledFiles) ->
      if (pulledFiles.map { it.readBytes().toList() }.distinct().size > 1) {
        warn(
          "Roborazzi: devices recorded different reference images for $relativePath; keeping " +
            "${pulledFiles.last()}. Record on one device."
        )
      }
      val pulled = pulledFiles.last()
      val golden = File(referenceImageDir, relativePath)
      // A separator the device does not use, such as `\` on Windows, could still lead outside.
      if (!golden.canonicalFile.startsWith(referenceImageDir.canonicalFile)) return@mapNotNull null
      if (golden.isFile && golden.readBytes().contentEquals(pulled.readBytes())) return@mapNotNull null
      if (isLeftOutOfAssetsByAgp(relativePath)) {
        warn(
          "Roborazzi: AGP leaves $relativePath out of the test APK's assets by default, so a compare " +
            "or a verify will not find it. Rename the directory or file."
        )
      }
      replaceAtomically(pulled, golden)
      golden
    }
}

/**
 * Whether AGP's default `ignoreAssetsPattern` leaves [relativePath] out of the assets: a directory
 * starting with `_`, or a directory or file starting with `.` or ending with `~`.
 */
private fun isLeftOutOfAssetsByAgp(relativePath: String): Boolean {
  val parts = relativePath.split('/')
  return parts.dropLast(1).any { it.startsWith("_") } || parts.any { it.startsWith(".") || it.endsWith("~") }
}

/** Replaces [target] with a copy of [source] so that no reader sees a partly written file. */
private fun replaceAtomically(source: File, target: File) {
  target.parentFile.mkdirs()
  val temp = File.createTempFile(".roborazzi-${target.name}", ".tmp", target.parentFile)
  try {
    source.copyTo(temp, overwrite = true)
    try {
      Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
      Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
  } finally {
    temp.delete()
  }
}

/** AGP's default for the connected test task's additional output; AGP 8 and 9 both use it. */
internal fun androidTestAdditionalOutputPath(androidTestName: String): String =
  "outputs/connected_android_test_additional_output/$androidTestName/connected"
