package com.github.takahirom.roborazzi

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import java.io.File

// The ComposeUiTest overloads live in their own file so that this class does not refer to
// ui-test-junit4 types (ComposeTestRule): a test that uses runComposeUiTest needs only ui-test.

/**
 * Records this node as a video (an animated image) with a fixed frame rate, driving the clock of
 * [composeUiTest] (`this` in `runComposeUiTest { }`). This is the counterpart of the
 * `ComposeTestRule` [recordRoboVideo] for tests that don't use a JUnit4 rule: pass [composeUiTest]
 * where that one takes the rule. [block] can be omitted to record only what [setup] starts, such as
 * entrance animations.
 *
 * The output format is chosen by the [filePath]/[file] extension: `.gif` produces a GIF (256
 * colors; the default) and `.png` produces a lossless, full-color APNG (Animated PNG).
 *
 * The Compose main clock is paused while recording. [setup] runs with the clock paused and before
 * the first frame, so install the content there (`setContent { ... }`) to record its entrance
 * animations. Frame 0 is captured right after [setup] without advancing the clock, so it shows
 * only what [setup] does synchronously (such as the first composition of `setContent`). A state
 * change that needs a recomposition (content already composed, before or in [setup], reads the
 * state) shows from frame 1; a state written in [setup] before `setContent` is read by the first
 * composition and shows in frame 0. [block] runs next; call `delay()` in it to advance virtual
 * time. Recording then continues until the UI settles (see
 * [RoboVideoOptions.settleTimeoutMillis]). The node is looked up again for every frame, so it can
 * be taken before [setup] installs the content: `onRoot()` records the whole root.
 *
 * Content set with `setContent` before this function is recorded too, but the clock advances on
 * its own until the UI is idle, so its entrance animations have finished by frame 0. Use that when
 * only [block] matters, and [setup] when the video should show the content appearing.
 *
 * ```kotlin
 * runComposeUiTest {
 *   onRoot().recordRoboVideo(
 *     composeUiTest = this,
 *     filePath = "build/outputs/roborazzi/video.gif",
 *     setup = { setContent { MyScreen() } },
 *   ) {
 *     onNodeWithTag("toggle").performClick()
 *     delay(300)
 *   }
 * }
 * ```
 *
 * In compare/verify mode the recording is compared with the golden video frame by frame. When a
 * frame differs, a `_compare` video (golden and actual side by side, with a header and a timeline
 * strip marking the changed frames) and the actual video are written, and verify fails. When the
 * Roborazzi task is disabled, this function is a no-op: [setup] and [block] are not executed.
 */
@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
fun SemanticsNodeInteraction.recordRoboVideo(
  composeUiTest: ComposeUiTest,
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordRoboVideo(
    composeUiTest = composeUiTest,
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    setup = setup,
    block = block,
  )
}

@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
fun SemanticsNodeInteraction.recordRoboVideo(
  composeUiTest: ComposeUiTest,
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  val test = composeUiTest
  val node = this
  recordVideoWithComposeMainClock(
    mainClock = test.mainClock,
    waitForIdle = test::waitForIdle,
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    setup = { test.setup() },
    block = block,
  ) {
    // Re-fetch the node each frame so the capture reflects the current animation state.
    RoboComponent.Compose(
      node = node.fetchSemanticsNode("roborazzi can't find component"),
      roborazziOptions = roborazziOptions
    )
  }
}

/**
 * Records the whole screen (all window roots) as a video, driving the clock of [composeUiTest]
 * (`this` in `runComposeUiTest { }`). This is the screen-level counterpart of
 * [SemanticsNodeInteraction.recordRoboVideo], like the `ComposeTestRule` [recordScreenRoboVideo].
 * Every frame has the device size and includes dialogs and other windows added while recording.
 *
 * [setup] works as in [SemanticsNodeInteraction.recordRoboVideo]: it runs with the clock paused
 * and before the first frame, so content installed there has its entrance animations recorded.
 * Frame 0 shows only what [setup] does synchronously, so a state change that needs a recomposition
 * shows from frame 1.
 *
 * To record an Activity, call this in `runAndroidComposeUiTest<MyActivity> { }`. That Activity is
 * launched before the test body runs, so its entrance animation has finished by frame 0. To record
 * the entrance, use `runEmptyComposeUiTest { }` and launch the Activity in [setup], for example
 * with `ActivityScenario.launch(MyActivity::class.java)`.
 *
 * When the Roborazzi task is disabled, this function is a no-op: [setup] and [block] are not
 * executed.
 */
@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
fun recordScreenRoboVideo(
  composeUiTest: ComposeUiTest,
  filePath: String = DefaultFileNameGenerator.generateFilePath("gif"),
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  recordScreenRoboVideo(
    composeUiTest = composeUiTest,
    file = fileWithRecordFilePathStrategy(filePath),
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    setup = setup,
    block = block,
  )
}

@ExperimentalRoborazziApi
@OptIn(ExperimentalTestApi::class)
fun recordScreenRoboVideo(
  composeUiTest: ComposeUiTest,
  file: File,
  videoOptions: RoboVideoOptions = RoboVideoOptions(),
  roborazziOptions: RoborazziOptions = provideRoborazziContext().options,
  setup: ComposeUiTest.() -> Unit = {},
  block: RoboVideoRecorderScope.() -> Unit = {},
) {
  if (!roborazziOptions.taskType.isEnabled()) return
  val test = composeUiTest
  recordVideoWithComposeMainClock(
    mainClock = test.mainClock,
    waitForIdle = test::waitForIdle,
    file = file,
    videoOptions = videoOptions,
    roborazziOptions = roborazziOptions,
    setup = { test.setup() },
    block = block,
  ) {
    // As in the ComposeTestRule overload: lay out windows added mid-recording, then capture all
    // window roots.
    idleMainLooperFor(0)
    RoboComponent.Screen(
      rootsOrderByDepth = fetchRobolectricWindowRoots(),
      roborazziOptions = roborazziOptions
    )
  }
}
