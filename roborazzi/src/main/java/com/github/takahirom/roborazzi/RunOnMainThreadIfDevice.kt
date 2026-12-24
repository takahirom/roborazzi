package com.github.takahirom.roborazzi

import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask

/**
 * Runs [block] on the main thread on an Android runtime, where a test runs on another thread but
 * windows and views have to be read and changed on the main one. Robolectric already runs the test
 * on the main thread, so there [block] just runs.
 *
 * What [block] throws is rethrown to the caller: thrown on the main thread, it would crash the
 * process instead of failing the test.
 */
@OptIn(InternalRoborazziApi::class)
internal fun <T> runOnMainThreadIfDevice(block: () -> T): T {
  if (!isOnAndroidRuntime() || Looper.myLooper() == Looper.getMainLooper()) return block()
  val task = FutureTask(block)
  InstrumentationRegistry.getInstrumentation().runOnMainSync(task)
  try {
    return task.get()
  } catch (e: ExecutionException) {
    throw e.cause ?: e
  }
}
