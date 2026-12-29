package com.github.takahirom.roborazzi

import androidx.test.platform.app.InstrumentationRegistry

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
