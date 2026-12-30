@file:OptIn(InternalRoborazziApi::class, ExperimentalRoborazziApi::class)

package io.github.takahirom.roborazzi

import com.android.build.api.variant.AndroidTest
import com.github.takahirom.roborazzi.CaptureResult
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED
import com.github.takahirom.roborazzi.RoborazziReportConst
import com.github.takahirom.roborazzi.isComparisonImageFileName
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.FileTreeElement
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.specs.Spec
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.UntrackedTask
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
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
      spec.from(referenceImageDir) { it.exclude(NotReferenceImage) }
      spec.includeEmptyDirs = false
      spec.into(outputDir.dir(RoborazziReportConst.ANDROID_TEST_REFERENCE_IMAGE_ASSET_DIR_PATH))
    }
  }
}

/**
 * After a connected test task, copies the reference images the tests wrote on the devices into the
 * project, as a record does for a unit test. AGP pulls them with the rest of
 * `additionalTestOutputDir`.
 *
 * It copies only when the run recorded (`recordRoborazzi<AndroidTest>` or `roborazzi.test.record`),
 * because only a record writes reference images; a compare or a verify replaces each reference image
 * on the device with the copy in the test APK, which may be older than the project's. A reference
 * image is copied when its content differs from the project's.
 *
 * Whatever the run did, it copies the comparison images (`_compare` and `_actual`) into the output
 * directory of the comparison images, as unit tests write theirs there.
 *
 * All devices share both directories. When they recorded different reference images for one path,
 * the task fails and copies none, because the project can keep only one; when their comparison
 * images differ, it warns and keeps one, as AGP's directory still has each device's.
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

  /** Where the comparison images are copied. */
  @get:Internal
  val comparisonImageDir: DirectoryProperty = objects.directoryProperty()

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

  /** Whether the build runs the connected test task. */
  @get:Input
  val connectedTestInGraph: Property<Boolean> = objects.property(Boolean::class.java)

  @get:Internal
  internal val connectedTestRun: Property<AndroidTestRunService> = objects.property(AndroidTestRunService::class.java)

  @TaskAction
  fun copyReferenceImages() {
    if (connectedTestInGraph.get() && !connectedTestRun.get().executed) {
      // Skipped, for example by onlyIf: the pulled output is from an earlier run.
      logNothingCopied("the connected test did not run")
      return
    }
    if (!additionalTestOutputEnabled.get()) {
      logNothingCopied("android.enableAdditionalTestOutput is false")
      return
    }
    // First, because it fails when devices recorded different ones, and must not change the project then.
    if (recording.get()) copyRecordedReferenceImages()
    copyComparisonImages()
  }

  private fun logNothingCopied(reason: String) {
    if (recording.get()) {
      logger.warn("Roborazzi: $reason, so no reference image is copied into ${referenceImageDir.get().asFile}")
    } else {
      logger.info("Roborazzi: $reason, so no comparison image is copied into ${comparisonImageDir.get().asFile}")
    }
  }

  private fun copyComparisonImages() {
    val copied = copyPulledComparisonImages(
      additionalTestOutputDir = additionalTestOutputDir.get().asFile,
      comparisonImageDir = comparisonImageDir.get().asFile,
      warn = logger::warn,
      shouldCopy = {
        // Not an error: it would hide why the connected test failed.
        if (!separateOutputDirs.get()) {
          logger.warn(
            "Roborazzi: the comparison images are not copied into ${comparisonImageDir.get().asFile}, because " +
              "roborazzi.separateOutputDirs is false in ${projectPath.get()}"
          )
        }
        separateOutputDirs.get()
      },
    )
    if (copied.isNotEmpty()) {
      logger.lifecycle("Roborazzi: copied ${copied.size} comparison images into ${comparisonImageDir.get().asFile}")
    }
  }

  private fun copyRecordedReferenceImages() {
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

/**
 * The files in the directory of the reference images that the test APK does not need: the
 * comparison images [copyPulledComparisonImages] copies there, and `.DS_Store`.
 */
private object NotReferenceImage : Spec<FileTreeElement> {
  override fun isSatisfiedBy(element: FileTreeElement): Boolean =
    !element.isDirectory && (element.name == ".DS_Store" || isComparisonImageFileName(element.name))
}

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

/** Whether a connected test task ran its actions in this build. */
internal abstract class AndroidTestRunService : BuildService<BuildServiceParameters.None> {
  @Volatile
  var executed: Boolean = false
}

internal fun registerAndroidTestGoldenTasks(
  project: Project,
  androidTest: AndroidTest,
  outputDir: Provider<Directory>,
  compareOutputDir: Provider<Directory>,
  separateOutputDirs: Provider<Boolean>,
  recording: Provider<Boolean>,
): TaskProvider<CopyRoborazziAndroidTestReferenceImagesTask> {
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
    task.referenceImages.from(referenceImageDir.map { dir -> dir.asFileTree.matching { it.exclude(NotReferenceImage) } })
    task.separateOutputDirs.set(separateOutputDirs)
    task.projectPath.set(project.path)
    task.usesService(referenceImageDirService)
  }
  androidTest.sources.assets?.addGeneratedSourceDirectory(packageTask) { it.outputDir }

  val connectedTaskName = "connected$variantSlug"
  val connectedTestRunService = project.gradle.sharedServices.registerIfAbsent(
    "roborazzi-androidTestRun-${project.path}-$variantSlug",
    AndroidTestRunService::class.java
  ) {}
  val connectedTestInGraph = project.objects.property(Boolean::class.java).convention(false)
  val connectedTaskPath = "${project.path.removeSuffix(":")}:$connectedTaskName"
  project.gradle.taskGraph.whenReady { graph -> connectedTestInGraph.set(graph.hasTask(connectedTaskPath)) }
  val copyTask = project.tasks.register(
    "copyRoborazzi${variantSlug}ReferenceImages",
    CopyRoborazziAndroidTestReferenceImagesTask::class.java
  ) { task ->
    task.description = "Copies the reference images connected$variantSlug recorded, and its comparison images, " +
      "into <roborazzi output dir>/${androidTest.name}."
    task.additionalTestOutputDir.convention(project.layout.buildDirectory.dir(androidTestAdditionalOutputPath(androidTest.name)))
    task.referenceImageDir.set(referenceImageDir)
    task.comparisonImageDir.set(compareOutputDir.map { it.dir(androidTest.name) })
    task.recording.set(recording)
    task.additionalTestOutputEnabled.set(
      project.providers.gradleProperty("android.enableAdditionalTestOutput").map(String::toBoolean).orElse(true)
    )
    task.separateOutputDirs.set(separateOutputDirs)
    task.projectPath.set(project.path)
    task.connectedTestInGraph.set(connectedTestInGraph)
    task.connectedTestRun.set(connectedTestRunService)
    task.usesService(referenceImageDirService)
    task.usesService(connectedTestRunService)
  }
  val pulledOutputDir = project.layout.buildDirectory.dir(androidTestAdditionalOutputPath(androidTest.name))
  // The connected task is registered after the variant callbacks, so it is matched by name.
  project.tasks.configureEach { task ->
    if (task.name == connectedTaskName) {
      task.finalizedBy(copyTask)
      task.usesService(connectedTestRunService)
      task.doFirst {
        // AGP clears an earlier run's output only once its own action starts, so a failure before
        // that would leave the earlier run's reference images to be copied as this run's.
        clearPulledRoborazziOutput(pulledOutputDir.get().asFile)
        connectedTestRunService.get().executed = true
      }
    }
  }
  return copyTask
}

/**
 * Copies into [referenceImageDir] each reference image that a result JSON in a device directory of
 * [additionalTestOutputDir] says was written (recorded, added or changed while recording) and that
 * was pulled from the device's image directory, when its content differs from the copy in
 * [referenceImageDir]. Returns the files it wrote. Throws, and copies none, when devices have
 * different images for one of them.
 */
internal fun copyPulledGoldens(
  additionalTestOutputDir: File,
  referenceImageDir: File,
  warn: (String) -> Unit,
  beforeCopying: () -> Unit = {},
): List<File> {
  val goldens = pulledResults(additionalTestOutputDir)
    .mapNotNull { pulled -> pulled.result.goldenFile?.let(pulled::pulledImage)?.let { pulled.result to it } }
    // A separator the device does not use, such as `\` on Windows, could still lead outside.
    .filter { (_, image) -> File(referenceImageDir, image.relativePath).canonicalFile.startsWith(referenceImageDir.canonicalFile) }
    .groupBy({ (_, image) -> image.relativePath }, { it })
    // An unchanged result left the reference image as it was, so there is nothing to copy. It still
    // counts below when another device wrote the image: the two devices need different ones.
    .filterValues { results -> results.any { (result, _) -> result !is CaptureResult.Unchanged } }
    .mapValues { (_, results) -> results.map { (_, image) -> image.file }.distinct() }
  if (goldens.isEmpty()) return emptyList()
  beforeCopying()
  val conflicts = goldens.filterValues { !haveSameContent(it) }
  if (conflicts.isNotEmpty()) {
    throw GradleException(
      conflicts.entries.joinToString(
        prefix = "Roborazzi: the devices need different reference images, and the project keeps one for each path, " +
          "so none is copied into $referenceImageDir:\n",
        separator = "\n",
        postfix = "\nRecord on one device, or put what differs, such as the model, in the path passed to captureRoboImage.",
      ) { (relativePath, files) -> "- $relativePath: ${files.joinToString()}" }
    )
  }
  return goldens.mapNotNull { (relativePath, pulledFiles) ->
    val pulled = pulledFiles.last()
    val golden = File(referenceImageDir, relativePath)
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
 * Copies into [comparisonImageDir] the comparison images (`_compare` and `_actual`) that a result
 * JSON in a device directory of [additionalTestOutputDir] names, with the paths they have in the
 * device's image directory. When devices wrote different images for one path, it warns and keeps
 * the one from the device whose directory name sorts last. Asks [shouldCopy] only when there is an
 * image to copy. Returns the files it copied.
 */
internal fun copyPulledComparisonImages(
  additionalTestOutputDir: File,
  comparisonImageDir: File,
  warn: (String) -> Unit,
  shouldCopy: () -> Boolean = { true },
): List<File> {
  val images = pulledResults(additionalTestOutputDir)
    .flatMap { pulled ->
      listOfNotNull(pulled.result.compareFile, pulled.result.actualFile)
        // While recording, the actual image is the reference image itself.
        .filter(::isComparisonImageFileName)
        .mapNotNull(pulled::pulledImage)
    }
    // A separator the device does not use, such as `\` on Windows, or a linked directory could
    // still lead outside.
    .filter { File(comparisonImageDir, it.relativePath).canonicalFile.startsWith(comparisonImageDir.canonicalFile) }
    .groupBy(PulledImage::relativePath, PulledImage::file)
    .mapValues { (_, files) -> files.distinct() }
  if (images.isEmpty() || !shouldCopy()) return emptyList()
  val conflicts = images.filterValues { !haveSameContent(it) }
  if (conflicts.isNotEmpty()) {
    warn(
      "Roborazzi: devices wrote different images for ${conflicts.size} comparison images, such as " +
        "${conflicts.keys.first()}; $comparisonImageDir has those of one device. The report shows each device's."
    )
  }
  return images.map { (relativePath, files) ->
    File(comparisonImageDir, relativePath).also { replaceAtomically(files.last(), it) }
  }
}

private fun haveSameContent(files: List<File>): Boolean {
  if (files.size < 2) return true
  val first = files.first().readBytes()
  return files.drop(1).all { it.readBytes().contentEquals(first) }
}

/** A result JSON that AGP pulled into [deviceDir]. */
private class PulledResult(val deviceDir: File, val result: CaptureResult) {
  fun pulledImage(devicePath: String): PulledImage? = pulledImage(devicePath, deviceDir)
}

/**
 * The copy under [deviceDir] of the image at [devicePath], or null when it is not in the device's
 * image directory: an image elsewhere, such as in the app's files, stays on the device.
 */
internal fun pulledImage(devicePath: String, deviceDir: File): PulledImage? {
  val parts = devicePath.split('/')
  // A path that goes up could lead out of the directory the image is copied into.
  if (parts.any { it == ".." }) return null
  val outputDir = File(deviceDir, RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH)
  // "a/./b" names the same file as "a/b".
  return pulledCopy(parts.filterNot { it == "." }.joinToString("/"), deviceDir)
    ?.takeIf { it.startsWith(outputDir) }
    ?.let { PulledImage(relativePath = it.relativeTo(outputDir).invariantSeparatorsPath, file = it) }
}

/** An image pulled to [file], at [relativePath] in the device's image directory. */
internal class PulledImage(val relativePath: String, val file: File)

/** The results AGP pulled into each device directory of [additionalTestOutputDir]. */
private fun pulledResults(additionalTestOutputDir: File): List<PulledResult> =
  additionalTestOutputDir.listFiles().orEmpty()
    // A linked device directory is not followed, as the cleanup before the test leaves it alone.
    .filter { Files.isDirectory(it.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) }
    .sortedBy(File::getName)
    .flatMap { deviceDir ->
      File(deviceDir, RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH)
        .listFiles { file -> file.isFile && file.extension == "json" }
        .orEmpty()
        .sorted()
        .map { jsonFile ->
          val result = try {
            CaptureResult.fromJsonFile(jsonFile.path)
          } catch (e: Exception) {
            throw GradleException("Roborazzi: $jsonFile could not be read as a Roborazzi result JSON file", e)
          }
          PulledResult(deviceDir, result)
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

/**
 * Deletes the Roborazzi output pulled from each device into [additionalTestOutputDir], which may
 * itself be a link to another disk. Below it no link is followed: a linked device directory is left
 * alone, and a link in the output is deleted, not its target. Throws when something stays.
 */
internal fun clearPulledRoborazziOutput(additionalTestOutputDir: File) {
  try {
    // A missing directory means nothing was pulled; any other failure to read it is an error.
    val deviceDirs = try {
      Files.newDirectoryStream(additionalTestOutputDir.toPath()).use { it.toList() }
    } catch (e: NoSuchFileException) {
      return
    }
    deviceDirs
      .filter { readAttributesOrNull(it)?.isDirectory == true }
      .map { it.resolve("roborazzi") }
      .filter { readAttributesOrNull(it) != null }
      .forEach(::deleteWithoutFollowingLinks)
  } catch (e: IOException) {
    throw GradleException(
      "Roborazzi: could not delete the output an earlier connected test pulled into $additionalTestOutputDir",
      e
    )
  }
}

/** The attributes of [path] itself, not of what a link points to, or null when it does not exist. */
internal fun readAttributesOrNull(path: Path): BasicFileAttributes? =
  try {
    Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
  } catch (e: NoSuchFileException) {
    null
  }

internal fun deleteWithoutFollowingLinks(root: Path) {
  // walkFileTree follows no link: it visits a link as a file.
  Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
      Files.delete(file)
      return FileVisitResult.CONTINUE
    }

    override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
      if (exc != null) throw exc
      Files.delete(dir)
      return FileVisitResult.CONTINUE
    }
  })
}

/** AGP's default for the connected test task's additional output; AGP 8 and 9 both use it. */
internal fun androidTestAdditionalOutputPath(androidTestName: String): String =
  "outputs/connected_android_test_additional_output/$androidTestName/connected"
