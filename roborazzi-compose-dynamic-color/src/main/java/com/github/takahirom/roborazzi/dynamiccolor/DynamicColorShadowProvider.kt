package com.github.takahirom.roborazzi.dynamiccolor

import com.github.takahirom.roborazzi.InternalRoborazziApi
import org.robolectric.internal.ClassTracker
import org.robolectric.internal.ShadowProvider

/**
 * Clears [DynamicColorRegistry] after each test. The wallpaper option restores the colors in a
 * setup cleanup, but callers of `applySetup()` or `configured()` don't run cleanups, and the
 * registry is shared by every test in the sandbox. Provides no shadows.
 */
@InternalRoborazziApi
class DynamicColorShadowProvider : ShadowProvider {
  override fun reset(classTracker: ClassTracker) {
    reset()
  }

  // Robolectric before 4.17 calls reset() without arguments.
  fun reset() {
    DynamicColorRegistry.reset()
  }

  override fun getProvidedPackageNames(): Array<String> = emptyArray()

  override fun getShadows(): Collection<Map.Entry<String, String>> = emptyList()
}
