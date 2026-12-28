package com.github.takahirom.roborazzi

const val DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH: String = "build/outputs/roborazzi"
/**
 * The Gradle property, and the instrumentation argument the plugin passes on, that turns on
 * Roborazzi's experimental support for connected tests on an Android runtime, such as apksim:
 * default directories under `additionalTestOutputDir` and a report after each connected test task.
 */
@InternalRoborazziApi
const val ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED: String = "roborazzi.androidRuntime.experimental.enabled"

var ROBORAZZI_DEBUG: Boolean = getSystemProperty("roborazzi.debug")?.toBoolean() ?: false

@ExperimentalRoborazziApi
fun roborazziSystemPropertyOutputDirectory(): String {
  return getSystemProperty("roborazzi.output.dir") ?: defaultOutputDirectory()
}

@ExperimentalRoborazziApi
fun roborazziSystemPropertyCompareOutputDirectory(): String {
  return getSystemProperty("roborazzi.compare.output.dir") ?: defaultOutputDirectory()
}

@ExperimentalRoborazziApi
fun roborazziSystemPropertyImageExtension(): String {
  return getSystemProperty("roborazzi.record.image.extension", "png")
}

@ExperimentalRoborazziApi
fun roborazziSystemPropertyResultDirectory(): String {
  // The fallback path is for backward compatibility with non-Gradle environments (e.g., Bazel).
  // When using the Gradle plugin, this property is set to a variant-aware path.
  return getSystemProperty("roborazzi.result.dir")
    ?: androidTestAdditionalOutputDirectory()?.let { "$it/${RoborazziReportConst.ANDROID_TEST_RESULT_DIR_PATH}/" }
    ?: "build/test-results/roborazzi/results/"
}

/**
 * On an Android runtime the relative default would point at the device's root, so images go under
 * the directory AGP pulls to the host after the tests.
 */
private fun defaultOutputDirectory(): String =
  androidTestOutputDirectory() ?: DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH

/** The default image directory of a connected test, under `additionalTestOutputDir`. Null elsewhere. */
internal fun androidTestOutputDirectory(): String? =
  androidTestAdditionalOutputDirectory()?.let { "$it/${RoborazziReportConst.ANDROID_TEST_OUTPUT_DIR_PATH}" }

/**
 * The asset of the test APK that holds the golden at [goldenFilePath], when the golden is in
 * [outputDirectory]: the plugin packages the project's goldens there. Null for any other path.
 */
internal fun androidTestGoldenAssetPath(goldenFilePath: String, outputDirectory: String): String? {
  val relativePath = goldenFilePath.removePrefix(outputDirectory.trimEnd('/') + "/")
  if (relativePath == goldenFilePath) return null
  val segments = relativePath.split('/')
  if (segments.any { it.isEmpty() || it == ".." }) return null
  // "a/./b" names the same file as "a/b", which is where the plugin packages it.
  val assetSegments = segments.filterNot { it == "." }
  if (assetSegments.isEmpty()) return null
  return "${RoborazziReportConst.ANDROID_TEST_REFERENCE_IMAGE_ASSET_DIR_PATH}/${assetSegments.joinToString("/")}"
}

/**
 * Before a connected test compares against the golden at [goldenFilePath], replaces the file on the
 * device with the golden packaged in the test APK, or deletes it when the APK has none, so the
 * comparison uses the project's golden and not one an earlier run left on the device.
 * Only goldens in the default image directory are replaced. Does nothing elsewhere.
 */
internal expect fun restoreAndroidTestGolden(goldenFilePath: String)

/**
 * Keeps the file Roborazzi wrote at [filePath] when Android Test Orchestrator runs with `clearPackageData`,
 * which deletes `additionalTestOutputDir` before the next test. Does nothing elsewhere.
 *
 * Call it for each file, inside the test: a failure in a run listener would not fail the build.
 */
@InternalRoborazziApi
expect fun keepAndroidTestOutput(filePath: String)

/**
 * The instrumentation argument `additionalTestOutputDir` when the test runs on an Android runtime
 * with [ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED]: AGP passes it to connected tests and pulls the
 * directory to the host after them. Null elsewhere.
 */
internal expect fun androidTestAdditionalOutputDirectory(): String?

/**
 * An instrumentation argument of a connected test on an Android runtime, or null elsewhere.
 * The plugin passes Gradle properties to the device this way, as it passes them to a unit test
 * as system properties.
 */
internal expect fun androidTestArgument(key: String): String?

internal enum class PngWriterType(val propertyValue: String) {
  /** Roborazzi's own writer, which compresses PNGs on several threads. */
  Roborazzi("roborazzi"),

  /** The JDK ImageIO PNG writer. */
  ImageIo("imageio"),
}

/**
 * The PNG writer selected by `roborazzi.record.image.png.writer`. Decoded pixels are the same with
 * either writer; the file bytes differ. An unknown value fails instead of falling back, so a typo
 * in an opt-out is not silently ignored.
 */
internal fun roborazziRecordPngWriter(): PngWriterType {
  val value = getSystemProperty("roborazzi.record.image.png.writer", PngWriterType.ImageIo.propertyValue)
  return PngWriterType.entries.firstOrNull { it.propertyValue.equals(value.trim(), ignoreCase = true) }
    ?: throw IllegalArgumentException(
      "Unknown roborazzi.record.image.png.writer=$value. " +
        "Use one of: ${PngWriterType.entries.joinToString { it.propertyValue }}"
    )
}

@ExperimentalRoborazziApi
// This will be removed when we found if this is safe.
fun roborazziEnableContextData(): Boolean {
  return getSystemProperty("roborazzi.contextdata", "true").toBoolean()
}

/**
 * Applies the [roborazziEnableContextData] flag to the user-supplied context data.
 * When the flag is disabled the context data is dropped (empty map); when enabled
 * the user-supplied [RoborazziOptions.contextData] is returned as-is.
 *
 * Platform facades (e.g. iOS) use this directly. The JVM facade additionally
 * injects default context data (the test class name) on top of the result; that
 * default is JVM-only and is not part of this common policy.
 */
@InternalRoborazziApi
fun applyContextDataPolicy(roborazziOptions: RoborazziOptions): Map<String, Any> =
  if (roborazziEnableContextData()) {
    roborazziOptions.contextData
  } else {
    // This will be removed when we found if this is safe.
    emptyMap()
  }

@Deprecated(
  message = "Use roborazziSystemPropertyTaskType()",
  replaceWith = ReplaceWith("roborazziSystemPropertyTaskType().isEnabled()"),
)
fun roborazziEnabled(): Boolean {
  return roborazziSystemPropertyTaskType().isEnabled()
}

@Deprecated(
  message = "Use roborazziSystemPropertyTaskType()",
  ReplaceWith("roborazziSystemPropertyTaskType().isRecord()")
)
fun roborazziRecordingEnabled(): Boolean {
  return roborazziSystemPropertyTaskType().isRecording()
}

@Deprecated(
  message = "Use roborazziSystemPropertyTaskType()",
  ReplaceWith("roborazziSystemPropertyTaskType().isComparing()")
)
fun roborazziCompareEnabled(): Boolean {
  return roborazziSystemPropertyTaskType().isComparing()
}

@Deprecated(
  message = "Use roborazziSystemPropertyTaskType()",
  ReplaceWith("roborazziSystemPropertyTaskType().isVerifying()")
)
fun roborazziVerifyEnabled(): Boolean {
  return roborazziSystemPropertyTaskType().isVerifying()
}

/** A connected test has no system property from Gradle; the plugin passes the task type as an argument. */
private fun taskTypeProperty(key: String): String? = getSystemProperty(key) ?: androidTestArgument(key)

@ExperimentalRoborazziApi
fun roborazziSystemPropertyTaskType(): RoborazziTaskType {
  val result = run {
    val roborazziRecordingEnabled = taskTypeProperty("roborazzi.test.record") == "true"
    val roborazziCompareEnabled = taskTypeProperty("roborazzi.test.compare") == "true"
    val roborazziVerifyEnabled = taskTypeProperty("roborazzi.test.verify") == "true"
    RoborazziTaskType.of(
      isRecording = roborazziRecordingEnabled,
      isComparing = roborazziCompareEnabled,
      isVerifying = roborazziVerifyEnabled
    )
  }
  roborazziDebugLog {
    "roborazziSystemPropertyTaskType():\n" +
      "roborazziTaskType: $result \n" +
      "roborazziDefaultResizeScale(): ${roborazziDefaultResizeScale()}\n"
  }
  return result
}

/**
 * Specify the file path strategy for the recorded image.
 * Default: roborazzi.record.filePathStrategy=relativePathFromCurrentDirectory
 * If set to relativePathFromRoborazziContextOutputDirectory, the file will be saved to the output directory specified by RoborazziRule.Options.outputDirectoryPath.
 */
fun roborazziDefaultResizeScale(): Double {
  return checkNotNull(getSystemProperty("roborazzi.record.resizeScale", "1.0")).toDouble()
}

fun roborazziSystemPropertyProjectPath(): String {
  return getSystemProperty("roborazzi.project.path", ".")
}