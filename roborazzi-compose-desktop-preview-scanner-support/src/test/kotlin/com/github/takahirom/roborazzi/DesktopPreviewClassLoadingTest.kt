package com.github.takahirom.roborazzi

import org.junit.Assert.assertFalse
import org.junit.Test

class DesktopPreviewClassLoadingTest {

  private class TrackingClassLoader(parent: ClassLoader) : ClassLoader(parent) {
    fun isInitiatingLoaderOf(name: String): Boolean = findLoadedClass(name) != null
  }

  class DeclaringClass

  @Test
  fun loadingTheDeclaringClassDoesNotRecordTheLoaderAsItsInitiatingLoader() {
    val name = DeclaringClass::class.java.name
    val loader = TrackingClassLoader(checkNotNull(DeclaringClass::class.java.classLoader))

    loadClassWithoutBinding(name, loader)

    // Class.forName records the loader as an initiating loader, binding the class to it for good.
    assertFalse(loader.isInitiatingLoaderOf(name))
  }
}
