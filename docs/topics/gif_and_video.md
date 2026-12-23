# Capture GIFs and videos

Roborazzi can record test interactions as animated images: `captureRoboGif()`
captures visually distinct states as a GIF, and `recordRoboVideo()` records
animations frame by frame over virtual time.

## Generate gif image

```kotlin
@Test
fun captureRoboGifSample() {
  onView(ViewMatchers.isRoot())
    .captureRoboGif("build/test.gif") {
      // launch
      ActivityScenario.launch(MainActivity::class.java)
      // move to next page
      onView(withId(R.id.button_first))
        .perform(click())
      // back
      pressBack()
      // move to next page
      onView(withId(R.id.button_first))
        .perform(click())
    }
}
```

<img alt="GIF of the test interactions captured by captureRoboGif" width="350" src="https://user-images.githubusercontent.com/1386930/226362212-35d34c9e-6df1-4671-8949-10fad7ad98c9.gif" />

## Generate gif with test rule

> **Note**  
> You **don't need to use RoborazziRule** if you're using captureRoboGif().

With the JUnit test rule, you do not need to name the gif image,
and if you prefer, you can output the gif image **only if the test fails**.

This test will output this file.

`build/outputs/roborazzi/com.github.takahirom.roborazzi.sample.RuleTestWithOnlyFail_captureRoboGifSampleFail.gif`

```kotlin
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RuleTestWithOnlyFail {
  @get:Rule
  val roborazziRule = RoborazziRule(
    captureRoot = onView(isRoot()),
    options = Options(
      captureType = RoborazziRule.CaptureType.Gif(
        onlyFail = true
      ),
    )
  )

  @Test
  fun captureRoboGifSampleFail() {
    // launch
    ActivityScenario.launch(MainActivity::class.java)
    // move to next page
    onView(withId(R.id.button_first))
      .perform(click())
    // should fail because the button does not exist
    // Due to failure, the gif image will be saved in the outputs folder.
    onView(withId(R.id.button_first))
      .perform(click())
  }
}
```

## Generate Jetpack Compose gif with test rule

Test target

```kotlin
@Composable
fun SampleComposableFunction() {
  var count by remember { mutableStateOf(0) }
  Column(
    Modifier
      .size(300.dp)
  ) {
    Box(
      Modifier
        .testTag("AddBoxButton")
        .size(50.dp)
        .clickable {
          count++
        }
    )
    (0..count).forEach {
      Box(
        Modifier
          .size(30.dp)
      )
    }
  }
}
```

Test (Just add RoborazziRule)

```kotlin
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposeTest {
  @get:Rule
  val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @get:Rule
  val roborazziRule = RoborazziRule(
    composeRule = composeTestRule,
    captureRoot = composeTestRule.onRoot(),
    options = RoborazziRule.Options(
      RoborazziRule.CaptureType.Gif()
    )
  )

  @Test
  fun composable() {
    composeTestRule.setContent {
      SampleComposableFunction()
    }
    (0 until 3).forEach { _ ->
      composeTestRule
        .onNodeWithTag("AddBoxButton")
        .performClick()
    }
  }
}
```

![com github takahirom roborazzi sample ComposeTest_composable](https://user-images.githubusercontent.com/1386930/226366224-b9950b60-26a2-489e-bc03-08bfb86c533a.gif)

## Record a video of the UI (experimental)

`recordRoboVideo()` records how the UI evolves over virtual time -- animations, transitions,
gestures and any other time-driven change -- as an animated image that plays back in real time.
Unlike `captureRoboGif()`, which only records visually distinct states with a fixed 1-second
delay, it pauses the Compose main clock and drives it frame by frame, so intermediate animation
frames are captured with faithful timing. Interactions in the block run with the clock paused;
call `delay()` in the scope to advance virtual time while frames are recorded. After the block
returns, recording continues until the UI settles, so a block that only performs a click still
records the whole animation the click starts. The UI counts as settled once it has stayed
unchanged for more than three frames (48ms with a Compose test), because an animation usually shows
its first change only that long after the state change that starts it. The unchanged frames at the end are
dropped.

```kotlin
@OptIn(ExperimentalRoborazziApi::class)
@Test
fun recordVideo() {
  composeTestRule.setContent {
    AnimatedBoxContent()
  }
  composeTestRule.onNodeWithTag("root")
    .recordRoboVideo(
      composeRule = composeTestRule,
      filePath = "build/outputs/roborazzi/video.gif",
      videoOptions = RoboVideoOptions(fps = 10),
    ) {
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(300)
      composeTestRule.onNodeWithTag("toggle").performClick()
      delay(300)
    }
}
```

Tests that use `runComposeUiTest { }` instead of a `ComposeTestRule` call the same functions and
pass the test (`this`) where those take the rule. `setup` runs before the first frame, so content
set there has its entrance animations (the animations that start when it appears) recorded. The
node is looked up again for every frame, so you can take it before `setup` sets the content. To
record a single node instead of the whole root, use `onNodeWithTag(...)` in place of `onRoot()`:

```kotlin
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
@Test
fun recordVideoWithRunComposeUiTest() = runComposeUiTest {
  onRoot().recordRoboVideo(
    composeUiTest = this,
    filePath = "build/outputs/roborazzi/video.gif",
    setup = { setContent { AnimatedBoxContent() } },
  ) {
    onNodeWithTag("toggle").performClick()
    delay(300)
  }
}
```

You can also call `setContent` before `recordRoboVideo` instead of in `setup`. The content is
recorded the same way, but the test clock advances on its own until the UI is idle, so its entrance
animations have already finished in the first frame. Use that when you only need what happens in
the block (such as the toggle animation above), and use `setup` when the video should start with the
content appearing.

Like the `ComposeTestRule` functions, these functions do nothing when no Roborazzi task is enabled
(for example, in a plain `test` run): neither `setup` nor the block runs. Content set in `setup` is
then not there, so don't assert on it after the recording. Content set before `recordRoboVideo` is
still there.

- `RoboVideoOptions`: `fps` (default `10`), `settleTimeoutMillis` (additional virtual time to
  keep recording while the UI is still changing after the block ends; default `3000`; an
  infinite animation never settles, so it is recorded until this timeout), and
  `backgroundColor` (ARGB fill for the fixed recording viewport when frames have different
  sizes; default white), and `onAdvanceTime` (called with each step before the recording
  advances virtual time; see below).
- **Output format is chosen by the file extension:** `.gif` produces a GIF (256 colors; the
  default), `.png` a lossless, full-color APNG (Animated PNG) -- prefer `.png` when color
  fidelity matters. Only these animated-image formats are supported for now; the "video" name
  was chosen deliberately so real video formats (e.g. mp4) can be added later without renaming
  the API.
- GIF stores frame delays in centiseconds (10ms resolution), so prefer an `fps` whose frame step
  (`1000 / fps`) is a multiple of 10ms (e.g. 10, 20, 25, 50) for exact GIF timing. APNG encodes
  the step exactly.
- Every frame plays back for one frame step. When you `delay()` by a time that is not a multiple
  of the step, the last step is shorter but still plays for a full step, so that part plays
  slower. Delay by multiples of `1000 / fps` (for example `delay(300)` at fps 10) to keep
  playback even.
- The Compose test clock draws a new frame only every 16ms, so an `fps` above 64 (a step below
  16ms) adds duplicate frames, not new ones.
- The API is experimental (`@ExperimentalRoborazziApi`).

`recordScreenRoboVideo()` records all window roots instead of a single node, mirroring how
`captureScreenRoboImage()` relates to `captureRoboImage()`. Prefer it when you want a stable,
device-sized viewport for every frame, or to capture window overlays such as dialogs added
mid-recording or touch/tap indicators, which live on separate window roots and are invisible to a
node-scoped recording. Usage is the same, just without node scoping:

```kotlin
recordScreenRoboVideo(
  composeRule = composeTestRule,
  filePath = "build/outputs/roborazzi/video_screen.gif",
  videoOptions = RoboVideoOptions(fps = 10),
) {
  composeTestRule.onNodeWithTag("toggle").performClick()
  delay(300)
}
```

To record an Activity with `runComposeUiTest`-style tests, use `runAndroidComposeUiTest<MyActivity>`
and `recordScreenRoboVideo()`. It also records classic Views next to Compose, and Espresso
clicks work in the block. The Activity is launched before your test body runs, so an entrance
animation has already finished by the first frame. View animators such as `ObjectAnimator` are not
recorded step by step: with Robolectric's default (not paused) Choreographer, each frame advances
the clock and runs right away, so they jump to their end value at the next frame. This also
happens outside a recording and with a `ComposeTestRule`. To record an entrance animation, start
without an Activity and launch it in `setup`:

```kotlin
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
@Test
fun recordActivityEntrance() = runEmptyComposeUiTest {
  var scenario: ActivityScenario<MyActivity>? = null
  try {
    recordScreenRoboVideo(
      composeUiTest = this,
      filePath = "build/outputs/roborazzi/entrance.gif",
      setup = { scenario = ActivityScenario.launch(MyActivity::class.java) },
    ) {
      delay(500)
    }
  } finally {
    scenario?.close()
  }
}
```

Because the recorder idles the Robolectric main Looper in lockstep with the Compose main clock,
suspend-based gesture drivers make progress while frames are recorded. For example, you can drive
a swipe with [saket/touch-robot](https://github.com/saket/touch-robot) from a `LaunchedEffect`,
use `recordScreenRoboVideo()` so the touch indicator overlay is captured, and just pump virtual
time in the block:

```kotlin
composeTestRule.setContent {
  // A composable whose LaunchedEffect drives a touch-robot swipe on the root.
  DraggableBoxContent()
}
recordScreenRoboVideo(
  composeRule = composeTestRule,
  filePath = "build/outputs/roborazzi/swipe.gif",
) {
  // Pump virtual time so the LaunchedEffect gesture progresses while frames are captured.
  delay(1000)
}
```

### Record without a Compose test

A test that launches its Activity with `ActivityScenario` and has neither a `ComposeTestRule` nor
`runComposeUiTest { }` passes `NoComposeTestEnvironment` instead. Both classic Views and Compose
content are recorded:

```kotlin
@OptIn(ExperimentalRoborazziApi::class)
@Test
fun recordWithoutComposeTest() {
  ActivityScenario.launch(MyActivity::class.java).use { scenario ->
    recordScreenRoboVideo(
      environment = NoComposeTestEnvironment,
      filePath = "build/outputs/roborazzi/video.gif",
    ) {
      scenario.onActivity { it.findViewById<View>(R.id.button).performClick() }
      delay(300)
    }
  }
}
```

To record a single View, use `view.recordRoboVideo(NoComposeTestEnvironment) { }`. The View has to be
in a window, such as that of an Activity. Like `view.captureRoboImage()`, it doesn't include dialogs
or other windows.

- **View animators show their intermediate frames**, unlike in a recording with a Compose test,
  because Robolectric's Choreographer is paused during the recording.
- **Time that the block moves itself is not recorded**, only `delay()` and the settling after the
  block are. Espresso's `click()` moves the clock by about 300ms after the click, so the start of an
  animation it triggers is missing from the video. Click with `performClick()` as above instead. In
  the same way, if your app's own work moves the clock past the end of a frame, the video plays that
  part faster than real time.
- **It needs Robolectric** with `LooperMode.Mode.PAUSED`, which is the default.
- **Compose content of a Compose test is rejected.** If the test has a `ComposeTestRule` (including
  `createEmptyComposeRule()`) or uses `runComposeUiTest { }`, its Compose content follows the test's
  clock and would look frozen, so the recording fails and asks you to pass the rule or the test.
  If you set a parent `CompositionContext` of your own, such as with `setParentCompositionContext`,
  its `Recomposer` has to run on `AndroidUiDispatcher.Main`, or the recording fails too.
- **Content that animates forever** (an infinite animation, or an open Compose `Popup`) can be
  recorded, but with Robolectric's default Choreographer the test hangs when it idles the main
  Looper outside the recording, as `ActivityScenario.onActivity` and Espresso do. To avoid that,
  call `ShadowChoreographer.setPaused(true)` after launching the Activity and before the content
  appears, not before launching, which makes `ActivityScenario.launch` fail. If the Activity shows
  such content as soon as it launches, `ActivityScenario.launch` itself hangs, with or without
  Roborazzi, so show the content after the launch instead.

### Advance your app's clocks with the recording

The recording advances the Compose main clock (if you pass a Compose test) and the Robolectric main
Looper, but not clocks it doesn't know about, such as the `TestCoroutineScheduler` behind your app's coroutines. Work your
app schedules with `delay` then doesn't run during the recording, and after it the app lags behind
the UI by the recorded time. `onAdvanceTime` is called with each step before the recording advances
virtual time, in `delay()` and while it waits for the UI to settle, so you can advance those clocks
by the same amount:

```kotlin
val appDispatcher = StandardTestDispatcher() // the dispatcher you inject into your app

recordScreenRoboVideo(
  composeRule = composeTestRule,
  filePath = "build/outputs/roborazzi/video.gif",
  videoOptions = RoboVideoOptions(
    onAdvanceTime = { stepMillis ->
      appDispatcher.scheduler.advanceTimeBy(stepMillis)
      // advanceTimeBy doesn't run work due exactly at the new time
      appDispatcher.scheduler.runCurrent()
    },
  ),
) {
  composeTestRule.onNodeWithTag("toggle").performClick()
  delay(300)
}
```

If your Compose rule was created with the same dispatcher (`createComposeRule(appDispatcher)`),
advancing it in the hook also advances the Compose main clock, and the recording advances the main
clock only by the rest of the step. Don't idle the main Looper or call `waitForIdle` in the hook. It
is also better not to move the main Looper's clock in it: with `NoComposeTestEnvironment` only one
UI frame then runs per step, so animations start late. An exception thrown from it fails the
recording.

### Compare and verify videos

`compareRoborazzi*` and `verifyRoborazzi*` record the video again and compare it with the golden
frame by frame, like a screenshot:

- Frames are matched by index. A frame whose pixels differ (judged by your
  `RoborazziOptions.compareOptions`), a different frame count, a different frame size, or a
  different frame delay makes the video changed.
  Frames are not re-aligned: if a frame is inserted, every later frame is compared with the
  golden frame one position earlier, so the later frames are changed unless they happen to look
  the same (for example, the settled frames at the end).
- When the video changed, a `_compare` video and an `_actual` video are written next to the
  golden (or to the compare output directory). Each `_compare` frame shows golden | diff | actual,
  a header with the frame number, its time and its verdict, and a strip at the bottom that marks
  every changed frame (red), every frame present on one side only (orange), and the current frame
  (blue border). The log also lists the changed frames with their time.

  <img width="600" alt="A _compare video: golden, diff and actual side by side, with a strip at the bottom that marks the changed frames" src="https://github.com/user-attachments/assets/567b9921-af5d-4efb-b2d3-222369ea9dc2" />

- `verifyRoborazzi*` fails when the video changed or the golden is missing. `*AndRecord` tasks
  overwrite the golden with the new video when it changed.
- If the block throws while comparing or verifying, nothing is written and the exception is
  rethrown.
- **Ripples follow Robolectric's clock while a video is recorded (experimental).** Ripples animate
  on the RenderThread. With Robolectric's native graphics, the RenderThread follows the host's real
  time instead of Robolectric's clock
  ([robolectric/robolectric#11973](https://github.com/robolectric/robolectric/issues/11973); seen on
  Robolectric 4.16.1 and later), so a ripple (including the one a Material `Button` shows when
  clicked) would progress differently in each run and verifying its video would fail. While
  recording, Roborazzi passes the frame time from Robolectric's clock to the RenderThread instead,
  so the same recording gives the same video in every run.
  - A ripple's sparkle pattern depends on Robolectric's current time. Recording the same
    interaction at a different point in a test, for example after a recording or a `delay` added
    before it, can give a different video.
  - RenderThread animations that started before the recording jump ahead when it starts, so they
    have usually finished by its first frame.
  - Only ripples have been checked. `AnimatedVectorDrawable` and `AnimatedImageDrawable` (animated
    GIF or WebP) also animate on the RenderThread and may still make videos differ between runs.
  - Outside recordings, tests that run before the first recording in the test JVM keep Robolectric's
    own behavior. The RenderThread never lets its time go back, so after a recording, later frames
    in the same JVM get a time shifted ahead of the recording. On Robolectric before 4.17, their
    RenderThread animations then follow Robolectric's clock instead of the host's time.
  - If Roborazzi cannot do this with your Robolectric version or setup (for example, when a test
    configures its own `HardwareRenderer` shadow, or runs in `LooperMode.Mode.LEGACY`), the
    recording fails at its first frame, before it writes anything. The message names the Gradle
    property `roborazzi.video.syncRenderThreadClock`; set it to `false` to record with Robolectric's
    own behavior. When the tests don't run through the Roborazzi Gradle plugin (no plugin, or an
    IDE that starts JUnit directly), set it as a system property of the test JVM, for example
    `-Droborazzi.video.syncRenderThreadClock=false`.
    See the [Gradle properties](https://takahirom.github.io/roborazzi/gradle-properties-options.html) page.
  - Recordings that don't use the RenderThread are not affected: below SDK 29,
    `GraphicsMode.Mode.LEGACY`, and `robolectric.pixelCopyRenderMode=software`.
- Prefer `.png` for videos you verify. APNG is lossless. A GIF picks a 256-color palette for each
  frame from that frame's pixels. The encoding is deterministic, so the same frame always gives the
  same output. However, when part of a frame really changes, its palette changes too, and the
  colors of unchanged areas (mostly anti-aliased edges) can shift. They then appear in the diff
  image and count toward the frame's diff ratio. With a `changeThreshold` above zero, this can make
  a small real change fail verification.
- Whether the UI has settled after the block is always judged with Roborazzi's default image
  comparator, independent of your `compareOptions`, so a lenient comparator does not cut the
  recording short.

### Record a video from a Compose Preview

To record a video of a `@Preview` without writing a test, use `videoOptions` in `@RoboComposePreviewOptions`. See the "Record a video of a preview" section of the Compose Preview support page.
