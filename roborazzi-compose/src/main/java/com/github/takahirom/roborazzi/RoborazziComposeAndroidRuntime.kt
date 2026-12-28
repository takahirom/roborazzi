package com.github.takahirom.roborazzi

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File

/** Fails on an Android runtime, so that an option which cannot apply there is not silently ignored. */
@OptIn(InternalRoborazziApi::class)
internal fun requireRobolectric(option: String) {
  if (isOnAndroidRuntime()) {
    throw UnsupportedOperationException(
      "$option needs Robolectric and is not supported on an Android runtime (device, emulator, apksim). " +
        "Configure the device or the content instead."
    )
  }
}

/**
 * Launches the activity Compose's `ui-test-manifest` declares. [RoborazziActivity] cannot be used: it is
 * registered to Robolectric only, and an activity in the test APK would run in another process than the
 * app under test.
 */
internal fun launchActivityOnAndroidRuntime(): ActivityScenario<out ComponentActivity> {
  val context = ApplicationProvider.getApplicationContext<Context>()
  val intent = Intent(context, ComponentActivity::class.java)
  checkNotNull(intent.resolveActivityInfo(context.packageManager, 0)) {
    "captureRoboImage { } needs androidx.activity.ComponentActivity in the app under test. " +
      "Add debugImplementation(\"androidx.compose.ui:ui-test-manifest:[version]\")."
  }
  return ActivityScenario.launch<ComponentActivity>(intent)
}

/**
 * Captures from the test thread. Under Robolectric all of this runs in `onActivity`, but on an Android
 * runtime that is the main thread, which has to be free to lay out and draw [content].
 */
@OptIn(InternalRoborazziApi::class)
internal fun ActivityScenario<out ComponentActivity>.captureRoboImageOnAndroidRuntime(
  file: File,
  roborazziOptions: RoborazziOptions,
  doBeforeCapture: () -> Unit,
  content: @Composable () -> Unit,
) {
  setRoborazziContent(content)
  captureScreenIfMultipleWindows(
    file = file,
    roborazziOptions = roborazziOptions,
    doBeforeScreenCapture = doBeforeCapture,
    captureSingleComponent = {
      doBeforeCapture()
      roborazziContentView().captureRoboImage(file, roborazziOptions)
    }
  )
}
