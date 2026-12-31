package com.github.takahirom.roborazzi

import org.robolectric.config.ConfigurationRegistry
import org.robolectric.annotation.GraphicsMode

@OptIn(InternalRoborazziApi::class)
actual fun canScreenshot(): Boolean {
  // An Android runtime always draws, and it has no Robolectric classes to ask.
  if (isOnAndroidRuntime()) return true
  return try {
    Class.forName("org.robolectric.annotation.GraphicsMode")
    ConfigurationRegistry.get(GraphicsMode.Mode::class.java) == GraphicsMode.Mode.NATIVE
  } catch (e: ClassNotFoundException) {
    false
  }
}
