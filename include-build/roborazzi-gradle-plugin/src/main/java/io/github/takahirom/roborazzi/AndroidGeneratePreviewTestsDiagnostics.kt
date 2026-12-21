package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.RoborazziProblem
import com.github.takahirom.roborazzi.RoborazziProblemSeverity
import com.github.takahirom.roborazzi.RoborazziProblems

// Advisory diagnostics for the Compose preview test generation feature, reported as
// RoborazziProblems so users set their severity with roborazzi.problemSeverity.<id>.
//
// Everything in THIS file is pure (no Gradle API reference anywhere in the facade) so a unit
// test can exercise the decision logic on a classpath without gradle-api. The Gradle-facing
// side effect (log vs. throw) lives in reportPreviewDiagnostic in PreviewDiagnosticReporter.kt;
// keeping it out of here is what lets the tests load this facade class at all.

/**
 * What a diagnostic resolves to once its severity is applied. Kept separate from the
 * Gradle-facing side effect (log vs. throw) so the decision is a pure function and can be
 * unit-tested without the Gradle API.
 */
internal sealed interface PreviewDiagnosticAction {
  /** Disabled: emit nothing. */
  object Silence : PreviewDiagnosticAction

  /** Emit [message] at warning level. */
  data class Warn(val message: String) : PreviewDiagnosticAction

  /** Fail the build with [message]. */
  data class Fail(val message: String) : PreviewDiagnosticAction
}

/**
 * Resolves [problem] to an action with the severity set by `roborazzi.problemSeverity.<id>` in
 * [problemSeverities] (the result of [RoborazziProblems.parseSeverities]), or its default.
 * The message is [messageBody] followed by the problem ID and how to change its severity.
 */
internal fun previewDiagnosticAction(
  problemSeverities: Map<String, RoborazziProblemSeverity>,
  problem: RoborazziProblem,
  messageBody: String,
): PreviewDiagnosticAction {
  val severity = RoborazziProblems.severityOf(problem, problemSeverities)
  return when (severity) {
    RoborazziProblemSeverity.Disabled -> PreviewDiagnosticAction.Silence
    RoborazziProblemSeverity.Warning ->
      PreviewDiagnosticAction.Warn(RoborazziProblems.formatMessage(problem, messageBody.trimEnd(), severity))
    RoborazziProblemSeverity.Error ->
      PreviewDiagnosticAction.Fail(RoborazziProblems.formatMessage(problem, messageBody.trimEnd(), severity))
  }
}
