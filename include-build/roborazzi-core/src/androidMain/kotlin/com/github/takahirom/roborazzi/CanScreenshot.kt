package com.github.takahirom.roborazzi

import org.robolectric.config.ConfigurationRegistry
import org.robolectric.annotation.GraphicsMode

@OptIn(InternalRoborazziApi::class)
actual fun canScreenshot(): Boolean {
  // An Android runtime always draws, and it has no Robolectric classes to ask. It captures only
  // while the plugin's experimental support is on, so nothing changes while it is off.
  if (isOnAndroidRuntime()) return androidTestArgument(ROBORAZZI_ANDROID_RUNTIME_EXPERIMENTAL_ENABLED) == "true"
  return try {
    Class.forName("org.robolectric.annotation.GraphicsMode")
    ConfigurationRegistry.get(GraphicsMode.Mode::class.java) == GraphicsMode.Mode.NATIVE
  } catch (e: ClassNotFoundException) {
    false
  }
}
