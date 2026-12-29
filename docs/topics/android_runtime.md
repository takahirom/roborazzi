# Run on an Android runtime (experimental)

> **Experimental**
> This support is new and incomplete. The API and behaviour may change.
> It has been verified on apksim only, not yet on an emulator or a real device.

Roborazzi normally runs in JVM unit tests with Robolectric. It can also run in instrumented tests
(`androidTest`) on an Android runtime: an emulator, a real device, or apksim. The same
`captureRoboImage` calls record, compare, and verify screenshots there.

## Set up

Turn the experimental support on in `gradle.properties`:

```properties
roborazzi.androidRuntime.experimental.enabled=true
```

While it is off (the default), the plugin adds no task and changes nothing in the build.

Add Roborazzi to the instrumented test dependencies:

```kotlin
dependencies {
  androidTestImplementation("io.github.takahirom.roborazzi:roborazzi:<version>")
  // For Compose
  androidTestImplementation("io.github.takahirom.roborazzi:roborazzi-compose:<version>")
}
```

To run connected tests on apksim, use AGP 9.5 or later. AGP 8 sends the device shell commands that
apksim does not accept, so `connectedAndroidTest` runs no tests there ("Starting 0 tests"); with AGP 8,
run the tests with `am instrument` and build the report as described in
[Without connected tests](#without-connected-tests). AGP 9.5.3 is verified; 9.0 to 9.4 are not.

## Write a test

With the support on, Roborazzi writes images and result JSON files under the directory AGP passes
to connected tests as `additionalTestOutputDir`, and AGP pulls that directory to the host after the
tests.

Pass the task type as a Gradle property, as you would for a unit test:
`-Proborazzi.test.record=true`, `-Proborazzi.test.compare=true`, or `-Proborazzi.test.verify=true`.
The plugin passes it to the device as an instrumentation argument, so the test does not choose it.

```kotlin
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
  @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

  // AGP clears additionalTestOutputDir before each run, so the reference images that a compare
  // or verify run reads live in the app's own storage.
  private val referenceImageDir = File(
    InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
    "roborazzi/reference"
  )

  @Test fun compose() {
    composeRule.onRoot().captureRoboImage(File(referenceImageDir, "compose.png").absolutePath)
  }

  @Test fun view() {
    var decorView: View? = null
    composeRule.activityRule.scenario.onActivity { decorView = it.window.decorView }
    decorView!!.captureRoboImage(File(referenceImageDir, "view.png").absolutePath)
  }

  @Test fun bitmap() {
    InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
      .captureRoboImage(File(referenceImageDir, "bitmap.png").absolutePath)
  }
}
```

Without a path, as in a unit test, the file name comes from the test class and method, and the image
goes to `additionalTestOutputDir`. AGP clears that directory before each run, so use this to collect
screenshots with record, not to compare them with a later run.

## Run the tests and see the report

```bash
# Record reference images
./gradlew :app:connectedDebugAndroidTest -Proborazzi.test.record=true
# Compare with them, or verify against them
./gradlew :app:connectedDebugAndroidTest -Proborazzi.test.compare=true
./gradlew :app:connectedDebugAndroidTest -Proborazzi.test.verify=true
```

Without any of these properties, captures do nothing: the tests pass, and nothing is recorded or
reported.

The properties also apply when they are in `gradle.properties`, while the experimental support is
on. With `roborazzi.test.record=true` there, a plain connected test run records, and
`-Proborazzi.test.verify=true` verifies and records, which overwrites a reference image that differs. Remove
it, or override it with `-Proborazzi.test.record=false`.

After the connected test task, even when tests fail, `generateRoborazziDebugAndroidTestReport` builds
the report at `app/build/reports/roborazzi/debugAndroidTest/index.html`. Each variant has its own
task. The report shows the copies AGP pulled to
`app/build/outputs/connected_android_test_additional_output/`. AGP pulls everything under
`additionalTestOutputDir`, which holds the default image directory, so those images show on any machine
that has the `build` directory. A reference image elsewhere, such as in the app's storage, is not pulled, so
a recorded or unchanged result shows it only where that path can be read. When the tests wrote no Roborazzi results, the task removes an earlier report and writes none.

Verify fails with `AssertionError: Roborazzi: ... is changed` when a screenshot differs from its
reference image.

## Where the files are

| What | Where |
|---|---|
| Reference images | The path you pass to `captureRoboImage`; by default, under `additionalTestOutputDir` |
| `*_compare.png`, `*_actual.png` | `roborazzi/outputs` under `additionalTestOutputDir` |
| Result JSON for each capture | `roborazzi/results` under `additionalTestOutputDir`; the report reads only this directory |
| Pulled copies | `app/build/outputs/connected_android_test_additional_output/<variant>AndroidTest/connected/<device>/` |
| Report | `app/build/reports/roborazzi/<variant>AndroidTest/index.html` |

Reference images in the app's storage stay on the device. On apksim the app's storage is a directory on the
host, under `~/.apksim/run/<instance>/storage/emulated/0/...`, so you can put reference images there with `cp`.
This layout is an apksim internal, not a public contract, and may change.

AGP uninstalls the app after the connected tests. apksim keeps the app's storage when it does, so
reference images stay for the next run. An emulator or a real device is expected to delete the app's storage
on uninstall, which also deletes reference images kept there (not verified yet).

## Without connected tests

When the tests run outside Gradle, such as with `am instrument`, pass the arguments the plugin would
pass: `roborazzi.androidRuntime.experimental.enabled`, without which Roborazzi reads no argument, and the task
type. Set the directories with system properties in the test, and build the report with
`generateRoborazziReport`:

```kotlin
@Before fun setUpDirectories() {
  // AGP passes this to connected tests; keep its directories then, so it can pull the results.
  if (InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") != null) return
  val base = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
  System.setProperty("roborazzi.output.dir", File(base, "roborazzi/out").absolutePath)
  System.setProperty("roborazzi.compare.output.dir", File(base, "roborazzi/out").absolutePath)
  System.setProperty("roborazzi.result.dir", File(base, "roborazzi/results").absolutePath + "/")
}
```

```bash
adb shell am instrument -w \
  -e roborazzi.androidRuntime.experimental.enabled true -e roborazzi.test.compare true \
  -e class com.example.ScreenshotTest \
  com.example.test/androidx.test.runner.AndroidJUnitRunner

./gradlew :app:generateRoborazziReport --result-dir=<directory with the result JSON files>
```

- `--result-dir` is absolute or relative to the project directory, so name the task with its project
  path, such as `:app:generateRoborazziReport`.
- The task reads the JSON files directly in that directory, not in its subdirectories, and fails when
  there are none. Clear the directory before each run, or old results stay in the report.
- The report links to the images by the paths in the JSON files, so they must be absolute and
  readable from the machine running Gradle. On apksim the paths are host paths and work as they are;
  on an emulator or a real device, `adb pull` the files and rewrite the paths first.
- The report is written to `app/build/reports/roborazzi-generated/index.html`.

## The compare image

The compare image puts three images side by side: reference image, diff, and actual. In the diff, pixels that
differ are red and the others are the reference image, faded. The dp grid and the comparison styles of the
JVM compare image are not drawn.

## What is not supported yet

Compared with Roborazzi in unit tests, these are the main gaps:

- **Reference images are not kept in the project.** In a unit test, reference images are files in the project that you
  commit. On a device, they are files in the app's storage, which you put there and keep yourself.
  Nothing copies reference images from the project to the device, or recorded images back to the project.
- **The Gradle tasks do nothing for connected tests.** `recordRoborazzi*`, `compareRoborazzi*`,
  `verifyRoborazzi*`, `verifyAndRecordRoborazzi*`, and `clearRoborazzi*` act on unit tests only. Use
  the `roborazzi.test.*` properties with the connected test task instead.
- **Only the task type reaches the device.** Of the `roborazzi.*` Gradle properties, only
  `roborazzi.test.record`, `roborazzi.test.compare`, and `roborazzi.test.verify` are passed on. Others,
  such as `roborazzi.record.resizeScale` or `roborazzi.record.filePathStrategy`, are not.
- **Rendering is not deterministic.** Robolectric pauses the clock and draws the same pixels on every
  run; a device does not. Animations and ripples, for example, can differ between runs, so
  verify may fail on a screen that did not change. A capture also reads the last frame that was
  drawn, so if the UI has just changed and the new frame is not drawn yet, the old frame may be
  captured.
- **Reference images from Robolectric do not match.** Rendering differs from a device, so record reference images on
  the same kind of runtime that verifies them.
- **Verified on apksim only.** Emulators and real devices are not verified yet.
- **Not verified:** `RoborazziRule`, the Compose Preview test generator
  (`generateComposePreviewRobolectricTests`, which generates Robolectric tests), accessibility checks,
  AI-powered image assertions, and Compose Multiplatform targets.

These throw `UnsupportedOperationException` on an Android runtime:

- Image formats other than PNG
- `captureRoboGif`, `captureRoboLastImage`, `captureRoboAllImage`, and video recording
- Capture types other than the default screenshot, such as `Dump`

These options are ignored on an Android runtime: `imageIoFormat` (beyond requiring PNG),
`contextData` (no PNG metadata is written), `pixelBitConfig`, `comparisonStyle`, and the annotated
image of the UI tree dump.

Other limitations:

- The report shows an unchanged result by its reference image. AGP does not pull reference images in the app's storage,
  so on an emulator or a real device the report cannot show unchanged results; on apksim it reads
  the reference image from the host.
- `captureScreenRoboImage` and multi-window capture look up windows the Robolectric way, so they are
  not expected to work on a device (not verified).
