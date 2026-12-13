# Run on an Android runtime, including apksim (experimental)

> **Experimental**
> This support is new and incomplete. The API and behaviour may change.
> It has been verified on apksim and on an API 36 emulator, not yet on a real device.

Roborazzi normally runs in JVM unit tests with Robolectric. It can also run in instrumented tests
(`androidTest`) on an Android runtime: an emulator, a real device, or apksim. The same
`captureRoboImage` calls record, compare, and verify screenshots there.

apksim runs an app in a process on the host, with Android's own runtime (ART) and framework, and
no emulator. It is the reason for this support. See [With apksim](#with-apksim).

## Set up

This needs AGP 8.2 or later; AGP 8.13.2 is verified on an emulator, and AGP 9.5.3 on apksim.

1. Apply the Roborazzi plugin to the app module, as for unit tests (see
   [Build setup](build_setup.md)):

   ```kotlin
   plugins {
     id("io.github.takahirom.roborazzi")
   }

   roborazzi {
     // Experimental
     separateOutputDirs.set(true)
   }
   ```

   The reference images of connected tests are kept next to the screenshots of unit tests, so each
   unit test task must keep its screenshots in its own directory: adding the reference images to the
   test APK or copying them into the project fails without `separateOutputDirs`. The screenshots of
   unit tests then move from `build/outputs/roborazzi` to a directory for each variant, such as
   `build/outputs/roborazzi/debug`: move the ones you keep there, or record them again.

2. Turn the experimental support on in `gradle.properties`:

   ```properties
   roborazzi.androidRuntime.experimental.enabled=true
   ```

   While it is off (the default), the plugin adds no task and changes nothing in the build.

3. Add Roborazzi and AndroidX Test to the instrumented test dependencies. The tests run with
   `AndroidJUnitRunner`, which a new Android Studio project already sets:

   ```kotlin
   android {
     defaultConfig {
       testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
     }
   }
   ```

   ```kotlin
   dependencies {
     androidTestImplementation("androidx.test.ext:junit:[version]")
     androidTestImplementation("io.github.takahirom.roborazzi:roborazzi:[version]")
     // For Compose
     androidTestImplementation("io.github.takahirom.roborazzi:roborazzi-compose:[version]")
     androidTestImplementation("androidx.compose.ui:ui-test-junit4:[version]")
   }
   ```

4. Write a test that calls `captureRoboImage` (see [Write a test](#write-a-test)).

5. Connect a device, start an emulator, or start apksim (see [With apksim](#with-apksim)), and record
   the reference images:

   ```bash
   ./gradlew :app:recordRoborazziDebugAndroidTest
   ```

   The task runs `connectedDebugAndroidTest` itself; you do not run it separately. The reference images are
   copied into `app/build/outputs/roborazzi/debugAndroidTest` (see [Reference images](#reference-images)).

6. Verify against the reference images, for example on CI. As for unit tests, keep the reference images between runs,
   for example as a CI artifact (see [GitHub Actions](github_actions.md)), or set the output
   directory and commit them:

   ```bash
   ./gradlew :app:verifyRoborazziDebugAndroidTest
   ```

## With apksim

apksim is a hidden feature of the `android` CLI at the time of writing: it may change or go away,
and its version follows the CLI's.

1. Use AGP 9.5 or later. AGP 9.5.3 is verified; 9.0 to 9.4 are not. For AGP 8, see below.

2. Start apksim with an adb daemon, and leave it running:

   ```bash
   ANDROID_CLI_APKSIM=1 android apksim -- adbd --port 5621 --headless
   ```

   The first run downloads apksim. It then shows up in `adb devices` as `127.0.0.1:5621`.

3. With AGP 9.5 or later, run the Roborazzi tasks against it:

   ```bash
   ANDROID_SERIAL=127.0.0.1:5621 ./gradlew :app:recordRoborazziDebugAndroidTest
   ```

<details>
<summary>With AGP 8</summary>

AGP 8 sends the device shell commands that apksim does not accept, so `connectedAndroidTest` runs no
tests there ("Starting 0 tests"), with or without Roborazzi. Run the tests outside Gradle instead, as
described in [Without connected tests](#without-connected-tests). First add the directory setup it shows
to the test, as the test APK must be built with it; then, once apksim runs (step 2), build and install
the app and test APKs yourself:

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
export ANDROID_SERIAL=127.0.0.1:5621
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

Then run the tests with `am instrument` and build the report as described there. Pass `-e roborazzi.test.record true` instead of
`-e roborazzi.test.compare true` on the first run, as there are no reference images yet.

</details>

Screenshots taken on apksim do not match those Robolectric takes, so the reference images of unit tests
cannot be reused; the reference images of instrumented tests are kept apart from them anyway.

## Write a test

With the support on, Roborazzi writes images and result JSON files under the directory AGP passes
to connected tests as `additionalTestOutputDir`, and AGP pulls that directory to the host after the
tests.

Choose the task type as you would for a unit test: run `recordRoborazziDebugAndroidTest`,
`compareRoborazziDebugAndroidTest`, or `verifyRoborazziDebugAndroidTest`, or pass
`-Proborazzi.test.record=true`, `-Proborazzi.test.compare=true`, or `-Proborazzi.test.verify=true` to
the connected test task. The plugin passes it to the device as an instrumentation argument, so the
test does not choose it.

```kotlin
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
  @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

  @Test fun compose() {
    composeRule.onRoot().captureRoboImage()
  }
}
```

Without a path, as in a unit test, the file name comes from the test class and method, such as
`com.example.ScreenshotTest.compose.png`. To name a reference image yourself, put it in the same directory:

```kotlin
@OptIn(ExperimentalRoborazziApi::class)
@Test fun top() {
  composeRule.onRoot().captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/home/top.png")
}
```

## Reference images

Reference images are kept in Roborazzi's output directory, `build/outputs/roborazzi` by default, in a
directory for each connected test, as the screenshots of unit tests are in one for each variant with
`separateOutputDirs`: `app/build/outputs/roborazzi/debugAndroidTest` for `connectedDebugAndroidTest`,
next to `app/build/outputs/roborazzi/debug` for `testDebugUnitTest`. To keep them elsewhere, for example
to commit them, set the output directory, as for unit tests (see [Build setup](build_setup.md)).

- A record (`recordRoborazziDebugAndroidTest`, or `-Proborazzi.test.record=true`, also with verify
  or compare) copies the reference images the
  tests wrote back into that directory, after the connected test task
  (`copyRoborazziDebugAndroidTestReferenceImages`). Only reference images whose content changed are written. A
  compare or a verify alone copies no reference image back.
- The comparison images (`*_compare.png` and `*_actual.png`) are copied into the comparison output directory,
  the same `build/outputs/roborazzi/debugAndroidTest` by default, next to the reference image, as for unit
  tests. They are not packaged into the test APK. As for unit tests, an
  earlier run's comparison images stay there.
- Each build of the test APK packages that directory into its assets
  (`packageRoborazziDebugAndroidTestReferenceImages`). A compare or a verify compares each capture with the
  reference image there, so the reference images must be in the directory
  before the test APK is built: on CI, download them before running the connected test, as in
  [GitHub Actions](github_actions.md).
- `clearRoborazzi*` and `roborazzi.cleanupOldScreenshots` leave the directory alone; they act on the
  directories of unit tests.

The test APK carries the reference images; the app's APK does not change. Each variant has its own tasks and
its own directory.

This applies to reference images in Roborazzi's default image directory, the one a capture without a path
uses. A reference image at another path, such as one in the app's storage, is used where it is on the device,
and is not copied into the output directory.

- AGP leaves some names out of the assets by default: a directory whose name starts with `_`, and a
  directory or file whose name starts with `.` or ends with `~`. A compare or a verify does not find such a reference image, so the
  record warns when it copies one into the directory; rename it.
- With `android.enableAdditionalTestOutput=false`, AGP pulls nothing, so nothing is copied back.
- When the connected test task is skipped, for example by `onlyIf`, nothing is copied back.

### Several devices

All devices share the directory, so there is one reference image for each path. When devices record
different images for one path, the record fails and copies none, and the reference images stay as they
were. It also fails when a record that verifies or compares finds the capture of one device unchanged and
that of another changed. When a compare or a verify writes different comparison images for one path, the
directory keeps those of the device whose name sorts last, with a warning; the report shows each device's.

Devices rarely draw the same pixels, so to test on several, put what tells them apart in the path:

```kotlin
@OptIn(ExperimentalRoborazziApi::class)
@Test fun top() {
  val device = "${Build.MODEL}_${Build.VERSION.SDK_INT}"
  composeRule.onRoot().captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/$device/top.png")
}
```

Each device then has its own reference and comparison images, such as
`build/outputs/roborazzi/debugAndroidTest/sdk_gphone64_arm64_36/top.png`. A device without a reference
image there fails a verify, so record on each device first. Two emulators with the same system image have
the same model and SDK version; add what differs between them, such as the screen size.

## Run the tests and see the report

```bash
# Record reference images
./gradlew :app:recordRoborazziDebugAndroidTest
# Compare with them, or verify against them
./gradlew :app:compareRoborazziDebugAndroidTest
./gradlew :app:verifyRoborazziDebugAndroidTest
```

Each of these tasks runs `connectedDebugAndroidTest`. Each variant that has connected tests, by
default the debug build type of each flavor, has its own, such as `recordRoborazziFreeDebugAndroidTest`.
The tasks for unit tests, such as `recordRoborazziDebug` and `recordRoborazzi`, do not run connected
tests.

The properties do the same with the connected test task:

```bash
./gradlew :app:connectedDebugAndroidTest -Proborazzi.test.record=true
```

Without a task, a property, or a `roborazzi.test.*` instrumentation argument, such as one set in
`testInstrumentationRunnerArguments`, captures do nothing: the tests pass, and nothing is recorded or
reported. With such an argument, a plain connected test run takes that task type, and the reference
images are copied back when it records.

As for unit tests, a task decides the task type over the properties: with
`roborazzi.test.record=true` in `gradle.properties`, `verifyRoborazziDebugAndroidTest` only verifies.
The properties apply when no task is run, including when they are in `gradle.properties`, while the
experimental support is on. With `roborazzi.test.record=true` there, a plain connected test run
records, and `-Proborazzi.test.verify=true` verifies and records, which overwrites a reference image that
differs. Remove it, override it with `-Proborazzi.test.record=false`, or use the tasks. Running a record
task and a verify task in one build also verifies and records.

An instrumentation argument passed through AGP,
`-Pandroid.testInstrumentationRunnerArguments.roborazzi.test.record=true`, reaches the device over
the task type, as AGP gives the command line precedence; the reference images are copied back then too, even
with `verifyRoborazziDebugAndroidTest`.

After the connected test task, even when tests fail, `generateRoborazziDebugAndroidTestReport` builds
the report at `app/build/reports/roborazzi/debugAndroidTest/index.html`. Each variant has its own
task. The report shows the images in the output directories above. When one is missing there or is not
what the device produced, for example because devices wrote different images for one path, the report shows
the copy AGP pulled to `app/build/outputs/connected_android_test_additional_output/`, and the build log says
how many it took from there. With several devices, it names the device of each result. A reference image elsewhere, such as in the app's storage, is not pulled, so
a recorded or unchanged result shows it only where that path can be read. When the tests wrote no Roborazzi results, the task removes an earlier report and writes none.

Verify fails with `AssertionError: Roborazzi: ... is changed` when a screenshot differs from its
reference image.

## Where the files are

| What | Where |
|---|---|
| Reference images | `app/build/outputs/roborazzi/debugAndroidTest` (see [Reference images](#reference-images)); on the device, `roborazzi/outputs` under `additionalTestOutputDir`, or the path you pass to `captureRoboImage` |
| `*_compare.png`, `*_actual.png` | `app/build/outputs/roborazzi/debugAndroidTest`, or `<androidTest name>` in `roborazzi.compare.outputDir`; on the device, `roborazzi/outputs` under `additionalTestOutputDir` |
| Result JSON for each capture | `roborazzi/results` under `additionalTestOutputDir`; the report reads only this directory |
| Pulled copies | `app/build/outputs/connected_android_test_additional_output/<variant>AndroidTest/connected/<device>/` |
| Report | `app/build/reports/roborazzi/<variant>AndroidTest/index.html` |

To open the report from CI with its images, upload it together with the output directories and the pulled
copies, keeping their paths under `app/build`. If you set `roborazzi.outputDir` or
`roborazzi.compare.outputDir`, upload those directories too:

```yaml
- uses: actions/upload-artifact@v4
  if: ${{ always() }}
  with:
    name: android-runtime-report
    path: |
      app/build/reports/roborazzi
      app/build/outputs/roborazzi
      app/build/outputs/connected_android_test_additional_output
```

Reference images you pass by a path in the app's storage stay on the device. On apksim the app's storage is a directory on the
host, under `~/.apksim/run/<instance>/storage/emulated/0/...`, so you can put reference images there with `cp`.
This layout is an apksim internal, not a public contract, and may change.

AGP uninstalls the app after the connected tests. apksim keeps the app's storage when it does, so
reference images stay for the next run. An emulator or a real device is expected to delete the app's storage
on uninstall, which also deletes reference images kept there (not verified yet).

## Without connected tests

When the tests run outside Gradle, such as with `am instrument`, pass the arguments the plugin would
pass: `roborazzi.androidRuntime.experimental.enabled`, without which Roborazzi reads no argument, and the task
type. Set the directories with system properties in the test, and build the report with
`generateRoborazziReport`. The example below keeps the reference images in the app's storage on the device.
The reference images in the test APK are used only for a capture in the directory under
`additionalTestOutputDir`, which `am instrument` does not set unless you pass it, and nothing copies
a recorded reference image back into the project:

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

## What is not supported yet

Compared with Roborazzi in unit tests, these are the main gaps:

- **Reference images are copied back only from the default image directory.** A reference image is copied back
  only when a result JSON names it in the default result directory, so a custom
  `CaptureResultReporter` that writes no result there copies none. See
  [Reference images](#reference-images).
- **Reference images are not kept for each device by themselves.** Put the device in the path; see
  [Several devices](#several-devices).
- **Some Gradle tasks are for unit tests only.** Connected tests have record, compare, and verify
  tasks, such as `recordRoborazziDebugAndroidTest`, but no `verifyAndRecordRoborazzi*` or
  `clearRoborazzi*` task, and the tasks for all variants, such as `recordRoborazzi`, run unit tests
  only.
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
- **Not verified on a real device.** Only apksim and an API 36 emulator are.
- **Not verified:** `RoborazziRule`, the Compose Preview test generator
  (`generateComposePreviewRobolectricTests`, which generates Robolectric tests), accessibility checks,
  AI-powered image assertions, and Compose Multiplatform targets.

These throw `UnsupportedOperationException` on an Android runtime:

- Image formats other than PNG
- `captureRoboGif`, `captureRoboLastImage`, `captureRoboAllImage`, and video recording
- Capture types other than the default screenshot, such as `Dump`

These options are ignored on an Android runtime: `imageIoFormat` (beyond requiring PNG),
`contextData` (no PNG metadata is written), and the annotated image of the UI tree dump.
`pixelBitConfig` is used only while a view or a Compose node is drawn: the saved image is always
`ARGB_8888`, and `Bitmap.captureRoboImage` ignores the option.

Other limitations:

- The report shows an unchanged result by its reference image. AGP does not pull reference images in the app's storage,
  so on an emulator or a real device the report cannot show unchanged results for them; on apksim it
  reads the reference image from the host. Reference images in the default image directory are pulled, so the report shows them.
- `captureScreenRoboImage` and multi-window capture look up windows the Robolectric way, so they are
  not expected to work on a device (not verified).
