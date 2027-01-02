package io.github.takahirom.roborazzi

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

// Kept free of Gradle and AGP types so that it runs on the plugin's unit-test classpath.

private const val JUNIT_VINTAGE_ENGINE_CLASS = "org/junit/vintage/engine/VintageTestEngine.class"

/**
 * Looks for the engine class itself rather than a jar name, so that a renamed jar still counts and
 * a `-sources` jar does not. Jars named like the engine are checked first, so that the usual case
 * opens one jar.
 */
internal fun containsJUnitVintageEngine(classpath: Collection<File>): Boolean =
  classpath
    .sortedByDescending { it.name.startsWith("junit-vintage-engine") }
    .any { entry -> containsClassFile(entry, JUNIT_VINTAGE_ENGINE_CLASS) }

private fun containsClassFile(classpathEntry: File, classFile: String): Boolean = when {
  classpathEntry.isDirectory -> File(classpathEntry, classFile).isFile
  classpathEntry.isFile && classpathEntry.name.endsWith(".jar") -> try {
    ZipFile(classpathEntry).use { it.getEntry(classFile) != null }
  } catch (e: IOException) {
    false
  }
  else -> false
}
