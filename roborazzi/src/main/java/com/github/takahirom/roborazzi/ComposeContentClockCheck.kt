package com.github.takahirom.roborazzi

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.findViewTreeCompositionContext
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext

// This file refers to Compose. Call it only when Compose is on the classpath; see
// checkMainLooperDrivesContent.

/**
 * Fails when Compose content in [rootViews] is not confirmed to follow the main Looper's clock, as
 * content created under a Compose test environment isn't: a recording that advances only the main
 * Looper would show it frozen.
 *
 * It looks at the dispatcher only. A frame clock replaced in a custom `WindowRecomposerFactory`
 * can't be seen from here.
 */
internal fun checkMainLooperDrivesComposeContent(rootViews: List<View>) {
  val unconfirmed = rootViews.firstOrNull { rootView ->
    rootView.selfAndDescendants().any { view ->
      view is ViewRootForTest &&
        // By identity: another thread's AndroidUiDispatcher follows that thread's Looper.
        compositionCoroutineContext(view)?.get(ContinuationInterceptor) !==
        AndroidUiDispatcher.Main[ContinuationInterceptor]
    }
  }
  check(unconfirmed == null) {
    "Compose content in $unconfirmed is not confirmed to follow the main Looper's clock, " +
      "which is the clock a recording with NoComposeTestEnvironment advances, so the video could " +
      "show it frozen.\n" +
      "- If the test uses a Compose test rule or runComposeUiTest, pass it instead: " +
      "recordScreenRoboVideo(composeRule = ...) or recordScreenRoboVideo(composeUiTest = this). " +
      "Such a test can record the screen or a Compose node, but not a single View.\n" +
      "- Otherwise the content probably has a parent CompositionContext that was set by hand and " +
      "doesn't run on AndroidUiDispatcher.Main, which can't be recorded."
  }
}

/**
 * The coroutine context that the composition of [composeRoot] really uses, also in a dialog or
 * popup and with a parent set by hand. Compose has no public Kotlin API for it, but its root View
 * has had this public getter in the bytecode at least from 1.7.0 to 1.13.0. If it goes away, use
 * the public lookup, which finds nothing in a dialog or popup, so those are then rejected.
 */
private fun compositionCoroutineContext(composeRoot: View): CoroutineContext? {
  val getter = try {
    composeRoot.javaClass.getMethod("getCoroutineContext")
  } catch (e: NoSuchMethodException) {
    return composeRoot.findViewTreeCompositionContext()?.effectCoroutineContext
  }
  return getter.invoke(composeRoot) as CoroutineContext
}

private fun View.selfAndDescendants(): Sequence<View> = sequence {
  yield(this@selfAndDescendants)
  if (this@selfAndDescendants is ViewGroup) {
    for (i in 0 until childCount) yieldAll(getChildAt(i).selfAndDescendants())
  }
}
