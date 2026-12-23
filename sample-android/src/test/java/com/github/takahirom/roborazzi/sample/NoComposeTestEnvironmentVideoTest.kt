package com.github.takahirom.roborazzi.sample

import android.animation.ValueAnimator
import android.graphics.Color.BLUE
import android.graphics.Color.RED
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.NoComposeTestEnvironment
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoboVideoRecorderScope
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.recordRoboVideo
import com.github.takahirom.roborazzi.recordScreenRoboVideo
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSystemClock

/**
 * Recording without a Compose test environment. A wrong clock shows as a value that doesn't move,
 * so the tests read the animated values as well as the file.
 */
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoComposeTestEnvironmentVideoTest {
  @get:Rule
  val folder = TemporaryFolder()

  private val moved = mutableStateOf(false)
  private val values = mutableMapOf<String, Float>()
  private val record = RoborazziOptions(taskType = RoborazziTaskType.Record)
  private val file by lazy { File(folder.root, "video.png") }

  @Composable
  private fun Moving(name: String) {
    val x by animateFloatAsState(
      if (moved.value) 100f else 0f, tween(1000, easing = LinearEasing), label = name
    )
    values[name] = x
    Box(Modifier.padding(start = x.dp).size(20.dp).background(Color.Red))
  }

  private fun withActivity(block: (ActivityScenario<ComponentActivity>) -> Unit) =
    ActivityScenario.launch(ComponentActivity::class.java).use(block)

  private fun under(rule: TestRule, block: () -> Unit) = rule.apply(object : Statement() {
    override fun evaluate() = block()
  }, Description.EMPTY).evaluate()

  private fun recordScreen(
    videoOptions: RoboVideoOptions = RoboVideoOptions(),
    block: RoboVideoRecorderScope.() -> Unit
  ) = recordScreenRoboVideo(NoComposeTestEnvironment, file, videoOptions, record, block)

  /** Moves the content and returns the values of each name at 100ms steps. */
  private fun recordMove(
    atTheEnd: () -> Unit = {}
  ): Map<String, List<Float>> {
    val samples = mutableListOf<Map<String, Float>>()
    recordScreen {
      moved.value = true
      repeat(5) {
        delay(100)
        samples += values.toMap()
      }
      atTheEnd()
    }
    assertTrue(file.length() > 0)
    return values.keys.associateWith { name -> samples.map { it.getValue(name) } }
  }

  /**
   * Content that requests frames forever has to go while the recording still pauses the
   * Choreographer: afterwards the test's own idling, such as in onActivity, would never end.
   */
  private fun removeContent(scenario: ActivityScenario<ComponentActivity>) {
    scenario.onActivity { it.setContent { } }
  }

  private fun assertMovesStepByStep(samples: List<Float>) {
    samples.zipWithNext().forEach { (before, after) ->
      assertTrue("$samples", after - before in 5f..15f)
    }
  }

  private fun assertRejected(block: () -> Unit) {
    var blockRan = false
    val error = assertThrows(IllegalStateException::class.java) {
      recordScreen {
        blockRan = true
        block()
      }
    }
    assertTrue(error.message, error.message!!.contains("is not confirmed to follow the main Looper"))
    assertFalse("The check runs before the recording", blockRan)
    assertFalse(file.exists())
    assertFalse(ShadowChoreographer.isPaused())
  }

  @Test
  fun composeInAnActivityMovesStepByStep() = withActivity { scenario ->
    scenario.onActivity { it.setContent { Moving("main") } }
    assertMovesStepByStep(recordMove().getValue("main"))
  }

  @Test
  fun dialogAndPopupMoveStepByStep() = withActivity { scenario ->
    scenario.onActivity {
      it.setContent {
        Moving("main")
        Dialog(onDismissRequest = {}) { Moving("dialog") }
        Popup { Moving("popup") }
      }
    }
    // A Popup requests a frame forever to follow its anchor.
    val samples = recordMove(atTheEnd = { removeContent(scenario) })
    assertEquals(setOf("main", "dialog", "popup"), samples.keys)
    samples.values.forEach(::assertMovesStepByStep)
  }

  /** With Robolectric's default Choreographer, idling an infinite animation never ends. */
  @Test
  fun aRunningInfiniteAnimationIsRecorded() = withActivity { scenario ->
    val seen = mutableSetOf<Float>()
    scenario.onActivity {
      it.setContent {
        val x by rememberInfiniteTransition(label = "t").animateFloat(
          0f, 100f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "x"
        )
        seen += x
        Box(Modifier.padding(start = x.dp).size(20.dp).background(Color.Red))
      }
    }
    recordScreen {
      delay(500)
      removeContent(scenario)
    }
    assertTrue("$seen", seen.size > 10 && seen.all { it <= 60f })
  }

  /** The way the docs give to keep endless content usable outside the recording. */
  @Test
  fun aPausedChoreographerLetsTheTestIdleEndlessContent() = withActivity { scenario ->
    // After the launch: ActivityScenario.launch() fails while the Choreographer is paused.
    ShadowChoreographer.setPaused(true)
    scenario.onActivity { it.setContent { Popup { Moving("popup") } } }
    assertMovesStepByStep(recordMove().getValue("popup"))
    scenario.onActivity { }
    shadowOf(Looper.getMainLooper()).idle()
  }

  @Test
  fun composeViewWithAnOrdinaryParentMoves() = withActivity { scenario ->
    scenario.onActivity {
      it.setContent {
        val parent = rememberCompositionContext()
        AndroidView({ context ->
          ComposeView(context).apply {
            setParentCompositionContext(parent)
            setContent { Moving("item") }
          }
        })
      }
    }
    assertMovesStepByStep(recordMove().getValue("item"))
  }

  /** With the Choreographer already paused, content is not laid out until the clock advances. */
  @Test
  fun contentSetJustBeforeTheRecordingIsInTheFirstFrame() = withActivity { scenario ->
    ShadowChoreographer.setPaused(true)
    lateinit var text: TextView
    scenario.onActivity { it.setContentView(TextView(it).apply { text = this; setText("text") }) }
    recordScreen { assertTrue(text.isLaidOut && !text.isLayoutRequested) }
  }

  /** The x of the leftmost red pixel in each of the first [count] frames. */
  private fun redLeftEdges(gif: File, count: Int) = gifFrames(gif).take(count).map { frame ->
    frame.pixels.indices.filter { frame.pixels[it] and 0xFF00 == 0 }.minOf { it % frame.width }
  }

  @Test
  fun viewAnimatorMovesStepByStepAndOnlyTheViewIsRecorded() = withActivity { scenario ->
    lateinit var parent: View
    lateinit var child: View
    scenario.onActivity {
      child = View(it).apply { setBackgroundColor(android.graphics.Color.RED) }
      parent = FrameLayout(it).apply {
        setBackgroundColor(android.graphics.Color.WHITE)
        addView(child, 20, 20)
      }
      it.setContentView(FrameLayout(it).apply { addView(parent, 140, 30) })
    }
    val gif = File(folder.root, "view.gif")
    parent.recordRoboVideo(NoComposeTestEnvironment, gif, roborazziOptions = record) {
      ValueAnimator.ofFloat(0f, 100f).apply {
        duration = 1000
        interpolator = LinearInterpolator()
        addUpdateListener { child.translationX = it.animatedValue as Float }
        start()
      }
      delay(800)
    }
    val image = gifFrames(gif).first()
    assertEquals(140 to 30, image.width to image.height)
    val left = redLeftEdges(gif, 9)
    assertEquals(9, left.size)
    assertMovesStepByStep(left.drop(1).map { it.toFloat() })
  }

  @Test
  fun aViewInNoWindowIsRejected() = withActivity { scenario ->
    lateinit var view: View
    scenario.onActivity { view = TextView(it) }
    val error = assertThrows(IllegalStateException::class.java) {
      view.recordRoboVideo(NoComposeTestEnvironment, file, roborazziOptions = record) { }
    }
    assertTrue(error.message, error.message!!.contains("is not attached to one"))
    assertFalse(file.exists())
  }

  @Test
  fun aCallOnAnotherThreadIsRejected() = withActivity { scenario ->
    scenario.onActivity { it.setContentView(TextView(it).apply { text = "x" }) }
    var error: Throwable? = null
    val worker = Thread({ error = runCatching { recordScreen { } }.exceptionOrNull() }, "worker")
    worker.isDaemon = true
    worker.start()
    worker.join(10_000)
    assertTrue("$error", error?.message.orEmpty().contains("has to be called on the main thread"))
  }

  @Test
  fun framesWithAFractionalDelayAreRecorded() = withActivity { scenario ->
    val frameDelay = ShadowChoreographer.getFrameDelay()
    ShadowChoreographer.setFrameDelay(java.time.Duration.ofNanos(16_666_667))
    try {
      scenario.onActivity { it.setContent { Moving("x") } }
      assertMovesStepByStep(recordMove().getValue("x"))
    } finally {
      ShadowChoreographer.setFrameDelay(frameDelay)
    }
  }

  @Test
  fun workThatMovesTheClockDoesNotMakeTheStepLonger() = withActivity { scenario ->
    scenario.onActivity { it.setContentView(TextView(it).apply { text = "x" }) }
    var elapsed = 0L
    recordScreen {
      val before = SystemClock.uptimeMillis()
      val handler = Handler(Looper.getMainLooper())
      handler.post { SystemClock.sleep(10) }
      handler.postDelayed({ SystemClock.sleep(10) }, 20)
      delay(100)
      elapsed = SystemClock.uptimeMillis() - before
    }
    assertEquals(100L, elapsed)
  }

  @Test
  fun animationGoesOnAfterTheRecording() = withActivity { scenario ->
    scenario.onActivity { it.setContent { Moving("main") } }
    recordScreen(RoboVideoOptions(settleTimeoutMillis = 0)) {
      moved.value = true
      delay(200)
    }
    assertTrue("$values", values.getValue("main") < 50f)
    assertFalse(ShadowChoreographer.isPaused())
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(100f, values.getValue("main"))
  }

  @Test
  fun aPausedChoreographerStaysPaused() = withActivity { scenario ->
    ShadowChoreographer.setPaused(true)
    scenario.onActivity { it.setContent { Moving("main") } }
    recordScreen { }
    assertTrue(ShadowChoreographer.isPaused())
  }

  @Test
  fun onAdvanceTimeGetsEachVideoStepAndItsTimeIsNotAddedTwice() = withActivity { scenario ->
    scenario.onActivity { it.setContent { Moving("main") } }
    val steps = mutableListOf<Long>()
    val start = SystemClock.uptimeMillis()
    var elapsed = 0L
    recordScreen(RoboVideoOptions(settleTimeoutMillis = 0, onAdvanceTime = {
      steps += it
      shadowOf(Looper.getMainLooper()).idleFor(it / 2, java.util.concurrent.TimeUnit.MILLISECONDS)
    })) {
      val before = SystemClock.uptimeMillis()
      delay(250)
      elapsed = SystemClock.uptimeMillis() - before
    }
    assertEquals(listOf(100L, 100L, 50L), steps)
    assertEquals(250L, elapsed)
    assertTrue(SystemClock.uptimeMillis() > start)
  }

  @Test
  fun composeRuleContentIsRejected() {
    val rule = createComposeRule()
    under(rule) {
      rule.setContent { Moving("main") }
      assertRejected { }
    }
  }

  @Test
  fun runComposeUiTestContentIsRejected() = runComposeUiTest {
    setContent {
      Moving("main")
      Dialog(onDismissRequest = {}) { Moving("dialog") }
    }
    assertRejected { }
  }

  @Test
  fun activityUnderAnEmptyComposeRuleIsRejected() {
    val rule = createEmptyComposeRule()
    under(rule) {
      withActivity { scenario ->
        scenario.onActivity { it.setContent { Moving("main") } }
        assertRejected { }
      }
    }
  }

  @Test
  fun testContentNextToAnOrdinaryActivityIsRejected() = withActivity { scenario ->
    scenario.onActivity { it.setContent { Moving("outer") } }
    runComposeUiTest {
      setContent { Moving("main") }
      assertRejected { }
    }
  }

  private fun recomposerOn(context: CoroutineContext) = Recomposer(context).also { recomposer ->
    CoroutineScope(context).launch(start = CoroutineStart.UNDISPATCHED) {
      recomposer.runRecomposeAndApplyChanges()
    }
  }

  @Test
  fun contentOnAnotherClockNextToOrdinaryContentIsRejected() = withActivity { scenario ->
    val job = Job()
    scenario.onActivity {
      val other = recomposerOn(StandardTestDispatcher() + BroadcastFrameClock() + job)
      it.setContentView(LinearLayout(it).apply {
        addView(ComposeView(it).apply { setContent { Moving("ordinary") } })
        addView(ComposeView(it).apply {
          setParentCompositionContext(other)
          setContent { Moving("other") }
        })
      })
    }
    assertRejected { }
    job.cancel()
  }

  /** It is an AndroidUiDispatcher too, but the one of a Looper that the recording doesn't advance. */
  @Test
  fun contentOnTheDispatcherOfAnotherLooperIsRejected() = withActivity { scenario ->
    val thread = HandlerThread("other").apply { start() }
    val otherContext = runBlocking(Handler(thread.looper).asCoroutineDispatcher()) {
      AndroidUiDispatcher.CurrentThread
    }
    scenario.onActivity {
      it.setContentView(ComposeView(it).apply {
        setParentCompositionContext(Recomposer(otherContext))
        setContent { Moving("other") }
      })
    }
    assertRejected { }
    thread.quit()
  }

  @Test
  fun aRecomposerSetByHandOnTheMainLooperMoves() = withActivity { scenario ->
    val job = Job()
    scenario.onActivity {
      it.setContentView(ComposeView(it).apply {
        setParentCompositionContext(recomposerOn(AndroidUiDispatcher.Main + job))
        setContent { Moving("main") }
      })
    }
    assertMovesStepByStep(recordMove().getValue("main"))
    job.cancel()
  }

  @Test
  fun framesRunOnTimeAcrossVideoSteps() = withActivity { scenario ->
    scenario.onActivity { it.setContentView(TextView(it).apply { text = "x" }) }
    val times = mutableListOf<Long>()
    recordScreen {
      Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
          times += SystemClock.uptimeMillis()
          if (times.size < 20) Choreographer.getInstance().postFrameCallback(this)
        }
      })
      delay(500)
    }
    assertEquals(20, times.size)
    val frameDelay = ShadowChoreographer.getFrameDelay().toMillis()
    assertTrue("$times", times.zipWithNext().all { (before, after) -> after - before == frameDelay })
  }

  @Test
  fun anErrorInPostedWorkFailsTheRecording() = withActivity { scenario ->
    scenario.onActivity { it.setContent { Moving("main") } }
    val error = NoClassDefFoundError("missing dependency of the app")
    val thrown = assertThrows(NoClassDefFoundError::class.java) {
      recordScreen {
        Handler(Looper.getMainLooper()).post { throw error }
        delay(100)
      }
    }
    assertSame(error, thrown)
    assertFalse(ShadowChoreographer.isPaused())
  }

  @Test
  fun recordedPixelsMove() = withActivity { scenario ->
    scenario.onActivity {
      it.setContentView(FrameLayout(it).apply {
        setBackgroundColor(android.graphics.Color.WHITE)
        addView(ComposeView(it).apply { setContent { Moving("main") } })
      })
    }
    val gif = File(folder.root, "video.gif")
    recordScreenRoboVideo(NoComposeTestEnvironment, gif, roborazziOptions = record) {
      moved.value = true
      delay(800)
    }
    val left = redLeftEdges(gif, 9)
    assertTrue("$left", left.size == 9 && left.zipWithNext().all { (before, after) -> after > before })
  }

  @Test
  fun testContentThatAppearsDuringTheRecordingIsRejected() = under(createEmptyComposeRule()) {
    withActivity { scenario ->
      scenario.onActivity { it.setContentView(TextView(it).apply { text = "x" }) }
      val error = assertThrows(IllegalStateException::class.java) {
        recordScreen {
          delay(100)
          scenario.onActivity { it.setContent { Moving("late") } }
          delay(100)
        }
      }
      assertTrue(error.message, error.message!!.contains("is not confirmed to follow"))
      assertFalse(ShadowChoreographer.isPaused())
    }
  }

  @Test
  fun disabledTaskDoesNotRunTheBlock() = recordScreenRoboVideo(
    NoComposeTestEnvironment, file, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.None)
  ) { error("must not run") }

  @Suppress("DEPRECATION")
  @LooperMode(LooperMode.Mode.LEGACY)
  @GraphicsMode(GraphicsMode.Mode.LEGACY)
  @Test
  fun legacyLooperModeFails() {
    val error = assertThrows(IllegalStateException::class.java) { recordScreen { } }
    assertTrue(error.message, error.message!!.contains("LooperMode.Mode.PAUSED"))
  }

  /** GIF's palette rounds colors, so don't look for the exact one. */
  private fun DecodedFrame.showsRed() = pixels.any {
    (it shr 16 and 0xFF) > 200 && (it shr 8 and 0xFF) < 50 && (it and 0xFF) < 50
  }

  /** Shows a View of 100x100 px, and calls [block] with it. */
  private fun withBlueView(block: (ActivityScenario<ComponentActivity>, View) -> Unit) = withActivity { scenario ->
    lateinit var view: View
    scenario.onActivity {
      view = View(it).apply { setBackgroundColor(BLUE) }
      it.setContentView(FrameLayout(it).apply { addView(view, 100, 100) })
    }
    block(scenario, view)
  }

  /** The way the docs give to click: Espresso's click() moves the clock itself. */
  @Test
  fun clickInOnActivityDoesNotMoveTheClock() = withBlueView { scenario, view ->
    view.setOnClickListener {
      view.setBackgroundColor(RED)
      view.postDelayed({ view.setBackgroundColor(BLUE) }, 100)
    }
    val gif = File(folder.root, "video.gif")
    recordScreenRoboVideo(NoComposeTestEnvironment, gif, RoboVideoOptions(fps = 20), record) {
      val before = SystemClock.uptimeMillis()
      scenario.onActivity { view.performClick() }
      assertEquals(before, SystemClock.uptimeMillis())
      delay(300)
    }
    val red = gifFrames(gif).map { it.showsRed() }
    assertEquals("$red", listOf(false, true), red.take(2))
    assertFalse("$red", red[2])
  }

  @Test
  fun workDueWhenOnAdvanceTimeMovesOnlyTheClockIsRecorded() = withBlueView { _, view ->
    val gif = File(folder.root, "video.gif")
    val options = RoboVideoOptions(onAdvanceTime = {
      ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(it))
    })
    recordScreenRoboVideo(NoComposeTestEnvironment, gif, options, record) {
      view.postDelayed({ view.setBackgroundColor(RED) }, 50)
    }
    assertEquals(listOf(false, true), gifFrames(gif).map { it.showsRed() })
  }

  /** The default wait for a settled UI is three 16ms frames, but these come every 17ms. */
  @Test
  fun anAnimationThatStartsLateWithASlowerFrameIsRecorded() = withActivity { scenario ->
    ShadowChoreographer.setFrameDelay(java.time.Duration.ofNanos(16_666_667))
    scenario.onActivity { it.setContent { Moving("main") } }
    recordScreen(RoboVideoOptions(fps = 20)) { moved.value = true }
    assertEquals(100f, values.getValue("main"))
  }

  /** Work that uses up most of a step leaves no time in it for the animation's first frames. */
  @Test
  fun anAnimationThatStartsAfterSlowWorkIsRecorded() = withActivity { scenario ->
    scenario.onActivity { it.setContent { Moving("main") } }
    recordScreen(RoboVideoOptions(fps = 20)) {
      Handler(Looper.getMainLooper()).post {
        SystemClock.sleep(40)
        moved.value = true
      }
    }
    assertEquals(100f, values.getValue("main"))
  }

  /** However far the clock jumps at once, only one Choreographer frame runs. */
  @Test
  fun anAnimationIsRecordedWhenOnAdvanceTimeMovesOnlyTheClock() = withActivity { scenario ->
    scenario.onActivity { it.setContent { Moving("main") } }
    val options = RoboVideoOptions(onAdvanceTime = {
      ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(it))
    })
    recordScreen(options) { moved.value = true }
    assertEquals(100f, values.getValue("main"))
  }

  @Test
  fun chainedFrameCallbacksRunWhenOnAdvanceTimeMovesOnlyTheClock() = withBlueView { _, view ->
    val gif = File(folder.root, "video.gif")
    val options = RoboVideoOptions(onAdvanceTime = {
      ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(it))
    })
    recordScreenRoboVideo(NoComposeTestEnvironment, gif, options, record) {
      view.postOnAnimation { view.postOnAnimation { view.setBackgroundColor(RED) } }
    }
    assertEquals(listOf(false, true), gifFrames(gif).map { it.showsRed() }.distinct())
  }

  /** A PopupWindow has no Window to copy pixels from, so Roborazzi draws it in software. */
  @Test
  fun aViewInAPopupWindowIsRecorded() = withBlueView { scenario, view ->
    lateinit var inPopup: View
    scenario.onActivity {
      inPopup = View(it).apply { setBackgroundColor(BLUE) }
      PopupWindow(inPopup, 50, 50).showAtLocation(view, 0, 0, 0)
    }
    shadowOf(Looper.getMainLooper()).idle()
    val gif = File(folder.root, "video.gif")
    inPopup.recordRoboVideo(NoComposeTestEnvironment, gif, roborazziOptions = record) {
      inPopup.setBackgroundColor(RED)
      delay(100)
    }
    val frames = gifFrames(gif)
    assertEquals(listOf(false, true), frames.map { it.showsRed() })
    assertEquals(50 to 50, frames[0].width to frames[0].height)
  }

  /** The screen has the dialog, a View of the Activity doesn't. */
  @Test
  fun onlyTheScreenHasTheDialog() = withBlueView { scenario, view ->
    lateinit var dialog: android.app.Dialog
    scenario.onActivity {
      dialog = android.app.Dialog(it).apply {
        setContentView(View(it).apply { setBackgroundColor(RED) }, ViewGroup.LayoutParams(50, 50))
        show()
      }
    }
    val screen = File(folder.root, "screen.gif")
    recordScreenRoboVideo(NoComposeTestEnvironment, screen, roborazziOptions = record) { delay(100) }
    assertTrue(gifFrames(screen).all { it.showsRed() })
    val single = File(folder.root, "view.gif")
    view.recordRoboVideo(NoComposeTestEnvironment, single, roborazziOptions = record) { delay(100) }
    assertTrue(gifFrames(single).none { it.showsRed() })
    dialog.dismiss()
  }
}
