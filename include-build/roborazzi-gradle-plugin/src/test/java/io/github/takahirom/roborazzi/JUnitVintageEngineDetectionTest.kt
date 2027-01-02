package io.github.takahirom.roborazzi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class JUnitVintageEngineDetectionTest {
  @get:Rule
  val tempFolder = TemporaryFolder()

  private val engineClass = "org/junit/vintage/engine/VintageTestEngine.class"

  @Test
  fun engineJarIsFound() {
    val jar = jar("junit-vintage-engine-5.12.2.jar", engineClass)
    assertTrue(containsJUnitVintageEngine(listOf(jar("junit-4.13.2.jar", "org/junit/Test.class"), jar)))
  }

  @Test
  fun renamedEngineJarIsFound() {
    assertTrue(containsJUnitVintageEngine(listOf(jar("vintage.jar", engineClass))))
  }

  @Test
  fun engineClassInDirectoryIsFound() {
    val dir = tempFolder.newFolder("classes")
    File(dir, engineClass).apply { parentFile.mkdirs() }.writeBytes(byteArrayOf())
    assertTrue(containsJUnitVintageEngine(listOf(dir)))
  }

  @Test
  fun sourcesJarNamedLikeEngineIsNotFound() {
    val sources = jar(
      "junit-vintage-engine-5.12.2-sources.jar",
      "org/junit/vintage/engine/VintageTestEngine.java"
    )
    assertFalse(containsJUnitVintageEngine(listOf(sources)))
  }

  @Test
  fun missingAndNonJarEntriesAreIgnored() {
    val notAJar = tempFolder.newFile("junit-vintage-engine.txt")
    val missing = File(tempFolder.root, "junit-vintage-engine-missing.jar")
    assertFalse(containsJUnitVintageEngine(listOf(notAJar, missing)))
  }

  private fun jar(name: String, vararg entries: String): File {
    val file = tempFolder.newFile(name)
    ZipOutputStream(file.outputStream()).use { zip ->
      entries.forEach { entry ->
        zip.putNextEntry(ZipEntry(entry))
        zip.closeEntry()
      }
    }
    return file
  }
}
