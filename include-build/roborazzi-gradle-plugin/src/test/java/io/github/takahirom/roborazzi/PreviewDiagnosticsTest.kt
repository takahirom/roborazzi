package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.RoborazziProblemSeverity
import com.github.takahirom.roborazzi.RoborazziProblems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit coverage for the preview-generation diagnostic decision logic ([previewDiagnosticAction]).
 *
 * It is a pure function (no Gradle API), so the tests run on the unit-test classpath without
 * gradle-api. Each problem is a warning by default, and `roborazzi.problemSeverity.<id>` turns it
 * into an error or disables it.
 */
class PreviewDiagnosticsTest {
  private val body = "Roborazzi: Please set 'isIncludeAndroidResources = true' ..."
  private val problem = RoborazziProblems.ComposePreviewIncludeAndroidResources

  @Test
  fun warnsByDefaultWithProblemIdAndHowToChangeIt() {
    val action = previewDiagnosticAction(
      problemSeverities = emptyMap(),
      problem = problem,
      messageBody = body,
    )

    assertTrue("must fire as a warning", action is PreviewDiagnosticAction.Warn)
    val message = (action as PreviewDiagnosticAction.Warn).message
    assertTrue("keeps the original body", message.contains(body))
    assertTrue(
      "names the problem id and its severity",
      message.contains("Problem: composePreview.includeAndroidResources (warning)"),
    )
    assertTrue(
      "shows how to change the severity",
      message.contains("roborazzi.problemSeverity.composePreview.includeAndroidResources=disabled"),
    )
  }

  @Test
  fun disabledSilencesTheWarning() {
    val action = previewDiagnosticAction(
      problemSeverities = mapOf(problem.id to RoborazziProblemSeverity.Disabled),
      problem = problem,
      messageBody = body,
    )

    assertEquals(PreviewDiagnosticAction.Silence, action)
  }

  @Test
  fun errorFailsTheBuild() {
    val action = previewDiagnosticAction(
      problemSeverities = mapOf(problem.id to RoborazziProblemSeverity.Error),
      problem = problem,
      messageBody = body,
    )

    assertTrue("must fail", action is PreviewDiagnosticAction.Fail)
    val message = (action as PreviewDiagnosticAction.Fail).message
    assertTrue(
      "names the problem id and its severity",
      message.contains("Problem: composePreview.includeAndroidResources (error)"),
    )
  }

  @Test
  fun anotherProblemsSeverityDoesNotApply() {
    val action = previewDiagnosticAction(
      problemSeverities = mapOf(
        RoborazziProblems.ComposePreviewPixelCopyRenderMode.id to RoborazziProblemSeverity.Disabled,
      ),
      problem = problem,
      messageBody = body,
    )

    assertTrue("must still warn", action is PreviewDiagnosticAction.Warn)
  }
}
