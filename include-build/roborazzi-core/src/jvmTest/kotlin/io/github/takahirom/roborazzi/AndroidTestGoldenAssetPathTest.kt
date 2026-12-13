package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.androidTestGoldenAssetPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidTestGoldenAssetPathTest {
  private val outputDirectory = "/sdcard/Android/media/com.example/additional_test_output/roborazzi/outputs"

  @Test
  fun mapsAGoldenInTheOutputDirectoryToItsAsset() {
    assertEquals(
      "roborazzi/com.example.ScreenshotTest.capture.png",
      androidTestGoldenAssetPath("$outputDirectory/com.example.ScreenshotTest.capture.png", outputDirectory),
    )
  }

  @Test
  fun keepsTheSubdirectoriesOfTheGolden() {
    assertEquals(
      "roborazzi/home/top.png",
      androidTestGoldenAssetPath("$outputDirectory/home/top.png", "$outputDirectory/"),
    )
  }

  @Test
  fun dropsTheCurrentDirectorySegmentsOfTheGolden() {
    assertEquals(
      "roborazzi/home/top.png",
      androidTestGoldenAssetPath("$outputDirectory/./home/./top.png", outputDirectory),
    )
  }

  @Test
  fun ignoresAGoldenOutsideTheOutputDirectory() {
    assertNull(androidTestGoldenAssetPath("/data/user/0/com.example/files/top.png", outputDirectory))
    assertNull(androidTestGoldenAssetPath("${outputDirectory}2/top.png", outputDirectory))
  }

  @Test
  fun ignoresAPathThatLeavesTheOutputDirectory() {
    assertNull(androidTestGoldenAssetPath("$outputDirectory/../top.png", outputDirectory))
    assertNull(androidTestGoldenAssetPath("$outputDirectory//top.png", outputDirectory))
  }
}
