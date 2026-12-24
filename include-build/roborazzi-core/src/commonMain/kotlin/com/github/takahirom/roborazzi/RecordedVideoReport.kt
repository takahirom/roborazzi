package com.github.takahirom.roborazzi

/**
 * Reports a saved video as a recorded result, so the Gradle plugin knows the file belongs to this
 * run (its `cleanupOldScreenshots` deletes managed images that no result refers to) and the report
 * lists it. Does nothing unless the task only records: when it also compares or verifies
 * (`compareAndRecord`, `verifyAndRecord`), recording the video already reported its comparison
 * result for the same file.
 *
 * [absoluteFilePath] must be the absolute path of the saved video.
 */
@InternalRoborazziApi
fun reportRecordedVideo(absoluteFilePath: String, roborazziOptions: RoborazziOptions) {
  val taskType = roborazziOptions.taskType
  if (!taskType.isRecording() || taskType.isComparing() || taskType.isVerifying()) return
  roborazziOptions.reportOptions.captureResultReporter.report(
    captureResult = CaptureResult.Recorded(
      goldenFile = absoluteFilePath,
      timestampNs = roborazziCurrentTimeNs(),
      contextData = roborazziOptions.contextData,
    ),
    roborazziTaskType = taskType,
  )
}
