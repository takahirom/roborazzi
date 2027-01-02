package io.github.takahirom.roborazzi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Gradle integration coverage for the Compose preview generation diagnostics
 * (composePreview.includeAndroidResources / composePreview.pixelCopyRenderMode). The pure
 * decision logic is unit-tested in PreviewDiagnosticsTest; this exercises the real plugin wiring:
 * that the warnings fire (with their problem id and how to change the severity) when the feature
 * is enabled and misconfigured, that roborazzi.problemSeverity.<id> changes them, and — the
 * regression guard for the
 * enable-gating fix — that nothing fires when the feature is disabled or correctly configured.
 *
 * The diagnostics are emitted at configuration time (from afterEvaluate and the test task's
 * configureEach), so each scenario configures the project and realizes the recordRoborazziDebug
 * task graph with `--dry-run`; no tests actually run, which keeps these fast and lets a
 * deliberately misconfigured project be exercised without needing its tests to pass.
 *
 * Run with:
 * ./gradlew roborazzi-gradle-plugin:integrationTest --tests "*PreviewDiagnostics*"
 *
 * Note: integrationTest runs one process at a time.
 */
class PreviewDiagnosticsIntegrationTest {

  private companion object {
    // Problem ids, as users write them in roborazzi.problemSeverity.<id>.
    const val INCLUDE_ANDROID_RESOURCES_ID = "composePreview.includeAndroidResources"
    const val PIXEL_COPY_RENDER_MODE_ID = "composePreview.pixelCopyRenderMode"
    const val JUNIT_VINTAGE_ENGINE_ID = "composePreview.junitVintageEngine"
    const val SEVERITY_PROPERTY_PREFIX = "roborazzi.problemSeverity."
  }

  @get:Rule
  val testProjectDir = TemporaryFolder()

  /**
   * (1) Feature enabled but misconfigured: both isIncludeAndroidResources and
   * pixelCopyRenderMode are wrong, so both advisory warnings fire, each carrying its problem id
   * and how to change its severity.
   */
  @Test
  fun warnsWithIdAndFooterWhenEnabledAndMisconfigured() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.isIncludeAndroidResources = false
      buildGradle.setPixelCopyRenderModeHardware = false

      val output = configureAndReportDiagnostics().output

      for (id in listOf(INCLUDE_ANDROID_RESOURCES_ID, PIXEL_COPY_RENDER_MODE_ID)) {
        assertTrue(
          "Expected the $id warning with its problem id.\n$output",
          output.contains("Problem: $id (warning)"),
        )
        assertTrue(
          "Expected the $id warning to show how to change its severity.\n$output",
          output.contains("$SEVERITY_PROPERTY_PREFIX$id=disabled"),
        )
      }
    }
  }

  /**
   * (2) Disabling a problem silences that warning, and setting it to error fails the build.
   * pixelCopyRenderMode is set correctly so the sole warning candidate is
   * includeAndroidResources.
   */
  @Test
  fun severityDisablesOrFailsTheWarning() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.isIncludeAndroidResources = false
      buildGradle.setPixelCopyRenderModeHardware = true

      val output =
        configureAndReportDiagnostics("-P$SEVERITY_PROPERTY_PREFIX$INCLUDE_ANDROID_RESOURCES_ID=disabled").output

      assertFalse(
        "Expected the includeAndroidResources warning to be disabled.\n$output",
        output.contains("Problem: $INCLUDE_ANDROID_RESOURCES_ID"),
      )

      val failure =
        configureAndFailDiagnostics("-P$SEVERITY_PROPERTY_PREFIX$INCLUDE_ANDROID_RESOURCES_ID=error").output
      assertTrue(
        "Expected the includeAndroidResources problem to fail the build as an error.\n$failure",
        failure.contains("Problem: $INCLUDE_ANDROID_RESOURCES_ID (error)"),
      )
    }
  }

  /**
   * (3) Regression guard for the enable-gating fix: with preview generation disabled, no
   * preview diagnostic fires even though both settings are misconfigured. Before the fix the
   * KMP path warned regardless of enable; this asserts the Android path never does.
   */
  @Test
  fun doesNotWarnWhenPreviewGenerationDisabled() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.enable = false
      buildGradle.isIncludeAndroidResources = false
      buildGradle.setPixelCopyRenderModeHardware = false

      val output = configureAndReportDiagnostics().output

      assertFalse(
        "Expected no preview diagnostic when preview generation is disabled.\n$output",
        output.contains("Problem: composePreview."),
      )
    }
  }

  /**
   * (4) False-positive guard: a correctly configured project (both settings right) trips no
   * preview diagnostic.
   */
  @Test
  fun doesNotWarnWhenCorrectlyConfigured() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.isIncludeAndroidResources = true
      buildGradle.setPixelCopyRenderModeHardware = true

      val output = configureAndReportDiagnostics().output

      assertFalse(
        "Expected no preview diagnostic when the project is correctly configured.\n$output",
        output.contains("Problem: composePreview."),
      )
    }
  }

  /**
   * (5) On JUnit Platform without the JUnit Vintage engine, the generated JUnit 4 preview tests
   * are skipped and the build still passes (the fixture sets failOnNoDiscoveredTests = false, as
   * a module with other JUnit 5 tests would). The check runs when the test task runs, because the
   * runtime classpath is known only then, so this runs the tests instead of using --dry-run, and
   * without the build cache.
   */
  @Test
  fun warnsWhenJUnitPlatformHasNoVintageEngine() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.useJUnitPlatform = true
      buildGradle.addJUnitVintageEngine = false

      // The warning comes from a doFirst action, which does not run when the test task is
      // restored from the build cache that earlier runs of this test filled.
      record(additionalParameters = arrayOf("--no-build-cache")) {
        assertEquals(
          "Expected the $JUNIT_VINTAGE_ENGINE_ID warning with its problem id exactly once.\n$output",
          1,
          output.split("Problem: $JUNIT_VINTAGE_ENGINE_ID (warning)").size - 1,
        )
      }
      checkNoImages()
    }
  }

  /** (6) False-positive guard: with the JUnit Vintage engine, the preview tests run and nothing fires. */
  @Test
  fun doesNotWarnWhenJUnitPlatformHasVintageEngine() {
    RoborazziGradleRootProject(testProjectDir).previewModule.apply {
      buildGradle.useJUnitPlatform = true
      buildGradle.addJUnitVintageEngine = true

      // Without the build cache, so that the check runs instead of a cache hit skipping it.
      record(additionalParameters = arrayOf("--no-build-cache")) {
        assertFalse(
          "Expected no $JUNIT_VINTAGE_ENGINE_ID warning with the Vintage engine.\n$output",
          output.contains(JUNIT_VINTAGE_ENGINE_ID),
        )
      }
      checkHasImages()
    }
  }
}
