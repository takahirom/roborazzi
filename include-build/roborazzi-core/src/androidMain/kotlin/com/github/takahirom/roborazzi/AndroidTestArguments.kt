package com.github.takahirom.roborazzi

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

internal actual fun androidTestAdditionalOutputDirectory(): String? =
  androidTestArgument("additionalTestOutputDir")?.takeIf(String::isNotBlank)?.trimEnd('/')

/**
 * The instrumentation argument [key] of a connected test, read only while the plugin's
 * experimental support is on: the plugin passes it then, and nothing changes while it is off.
 */
@OptIn(InternalRoborazziApi::class)
internal actual fun androidTestArgument(key: String): String? {
  // Under Robolectric the tests read Gradle properties as system properties, as they always have.
  if (!isOnAndroidRuntime()) return null
  val arguments = try {
    InstrumentationRegistry.getArguments()
  } catch (e: IllegalStateException) {
    // No instrumentation is registered, so there is no argument to read.
    return null
  }
  if (arguments.getString(ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED) != "true") return null
  return arguments.getString(key)
}

internal actual fun restoreAndroidTestGolden(goldenFilePath: String) {
  val outputDirectory = androidTestOutputDirectory() ?: return
  val assetPath = androidTestGoldenAssetPath(goldenFilePath, outputDirectory) ?: return
  // The test APK's own context: the goldens are in its assets, not in the app's.
  val assets = InstrumentationRegistry.getInstrumentation().context.assets
  val goldenFile = File(goldenFilePath)
  val input = try {
    assets.open(assetPath)
  } catch (e: FileNotFoundException) {
    // The project has no golden for this capture, so it is new. One left behind would be compared instead.
    if (!goldenFile.delete() && goldenFile.exists()) {
      throw IOException("Roborazzi: could not delete $goldenFile, which the project has no reference image for.")
    }
    return
  }
  // A failure to write the golden is not a missing golden, so it is not caught.
  input.use {
    goldenFile.parentFile?.mkdirs()
    goldenFile.outputStream().use(input::copyTo)
  }
}
