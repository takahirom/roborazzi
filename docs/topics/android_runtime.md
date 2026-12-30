# Run on an Android runtime, including apksim (experimental)

> **Experimental**
> This support is new and incomplete. The API and behaviour may change.
> It has been verified on apksim and on API 34 and 36 emulators, not yet on a real device.

Roborazzi normally runs in JVM unit tests with Robolectric. It can also run in instrumented tests
(`androidTest`) on an Android runtime: an emulator, a real device, or apksim.

apksim runs an app in a process on the host, with Android's own runtime (ART) and framework, and
no emulator. It is the reason for this support. See [With apksim](#with-apksim).

## What works

For most tests, `roborazzi` is the only Roborazzi module you need, for Compose too.

| To capture | Call | Module | On an Android runtime |
|---|---|---|---|
| A Compose screen, or one node of it | `composeRule.onRoot().captureRoboImage()` | `roborazzi` | Works |
| A Compose dialog | `composeRule.onNode(isDialog()).captureRoboImage()` | `roborazzi` | Works |
| A view found with Espresso | `onView(...).captureRoboImage()` | `roborazzi` | Works |
| A `View` or a `Bitmap` | `view.captureRoboImage()`, `bitmap.captureRoboImage()` | `roborazzi` | Works |
| With a rule | `RoborazziRule` | `roborazzi-junit-rule` | Works by default and with `LastImage()`; other capture types are not verified |
| A composable, without a Compose rule | `captureRoboImage { MyScreen() }` | `roborazzi-compose` | Works, except for the options that need Robolectric. See [below](#a-composable-without-a-compose-rule) |
| The whole screen, with its dialogs, popups, and bottom sheets | `captureScreenRoboImage()` | `roborazzi` | Works |
| GIFs, videos, and all or the last of the images | `captureRoboGif`, `recordRoboVideo`, `captureRoboAllImage`, `captureRoboLastImage` | `roborazzi` | **Does not work**: throws `UnsupportedOperationException`. A compare or a verify without a record skips `captureRoboGif` and its block, as with Robolectric |
| Compose Previews | `generateComposePreviewRobolectricTests` | `roborazzi-compose-preview-scanner-support` | Runs as unit tests only. Call the preview function in `captureRoboImage { }` or `setContent` instead |

The screen is what the app draws: the clock and the icons of the system bars are not in the image. While something is open in a window of
its own, such as a dialog, a popup, or a modal bottom sheet, capturing a Compose node captures the whole screen,
as with Robolectric. A view is captured on its own.

### A composable without a Compose rule

```kotlin
@Test fun myScreen() {
  captureRoboImage { MyScreen() }
}
```

This needs `roborazzi-compose`, and `ui-test-manifest` in the app, whose `ComponentActivity` shows the composable.
The background is that of the activity, which is opaque; with Robolectric it is transparent.

| `RoborazziComposeOptions` | On an Android runtime |
|---|---|
| `background`, `inspectionMode` | Apply |
| `size`, `locale`, `uiMode`, `fontScale`, `activityTheme`, and your own `RoborazziComposeSetupOption` | Throw `UnsupportedOperationException`: they change the environment Robolectric simulates. Configure the device or the content instead, for example with `Modifier.size` or your theme's dark mode parameter |

## Set up

This needs AGP 8.2 or later; AGP 8.13.2 is verified on an emulator, and AGP 9.5.3 on apksim.

1. Apply the Roborazzi plugin to the module that has the tests, as for unit tests (see
   [Build setup](https://takahirom.github.io/roborazzi/build-setup.html)):

   ```kotlin
   plugins {
     id("io.github.takahirom.roborazzi")
   }

   roborazzi {
     // Experimental. Required: see "Gradle DSL" below
     separateOutputDirs.set(true)
   }
   ```

2. Turn the experimental support on in `gradle.properties`:

   ```properties
   roborazzi.androidRuntime.experimental.enabled=true
   ```

3. Set the test runner, which a new Android Studio project already does, and add the dependencies:

   ```kotlin
   android {
     defaultConfig {
       testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
     }
   }

   dependencies {
     androidTestImplementation("io.github.takahirom.roborazzi:roborazzi:[version]")
     androidTestImplementation("androidx.test.ext:junit:[version]")
     // Roborazzi brings Espresso 3.5.1, with which tests that wait for the UI fail on API 36
     androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")

     // For Compose
     androidTestImplementation("androidx.compose.ui:ui-test-junit4:[version]")
     debugImplementation("androidx.compose.ui:ui-test-manifest:[version]")

     // Only for captureRoboImage { MyScreen() }
     androidTestImplementation("io.github.takahirom.roborazzi:roborazzi-compose:[version]")

     // Only for RoborazziRule
     androidTestImplementation("io.github.takahirom.roborazzi:roborazzi-junit-rule:[version]")
   }
   ```

4. Write a test:

   ```kotlin
   @RunWith(AndroidJUnit4::class)
   class ScreenshotTest {
     @get:Rule val composeRule = createAndroidComposeRule<MainActivity>()

     @Test fun compose() {
       composeRule.onRoot().captureRoboImage()
     }
   }
   ```

5. Connect a device, start an emulator, or start apksim (see [With apksim](#with-apksim)), and record,
   then verify:

   ```bash
   ./gradlew :app:recordRoborazziDebugAndroidTest
   ./gradlew :app:verifyRoborazziDebugAndroidTest
   ```

   The report is at `app/build/reports/roborazzi/debugAndroidTest/index.html`.

To share test code with Robolectric tests, put it in a separate `com.android.library` module and add it to both `testImplementation` and `androidTestImplementation`. Leave Robolectric out of that module, as it does not run on a device.

## Tasks

These are the tasks of the `debug` variant. Each variant that has connected tests, by default the debug
build type of each flavor, has its own, such as `recordRoborazziFreeDebugAndroidTest`.

| Task | What it does |
|---|---|
| `recordRoborazziDebugAndroidTest` | Runs the connected tests and records reference images |
| `compareRoborazziDebugAndroidTest` | Runs them and writes comparison images; a difference does not fail the test |
| `verifyRoborazziDebugAndroidTest` | Runs them and fails with `AssertionError: Roborazzi: ... is changed` on a difference |

Each runs `connectedDebugAndroidTest` itself. These run with it, so you do not call them:

| Task | What it does |
|---|---|
| `packageRoborazziDebugAndroidTestReferenceImages` | Before the tests, adds the reference images to the test APK. The app's APK does not change |
| `copyRoborazziDebugAndroidTestReferenceImages` | After the tests, copies what they wrote into the project: comparison images always, reference images only when recording |
| `generateRoborazziDebugAndroidTestReport` | After the tests, even when they fail, builds the report |

There is no `verifyAndRecordRoborazzi*` or `clearRoborazzi*` task for connected tests. The tasks for unit
tests, such as `recordRoborazziDebug` and `recordRoborazzi`, do not run connected tests, and
`clearRoborazzi*` does not clear their images.

## Where the files are

With the default settings:

```
app/build/
  outputs/roborazzi/
    debug/                        <- unit tests, for comparison
    debugAndroidTest/             <- connected tests
      com.example.ScreenshotTest.compose.png           reference image
      com.example.ScreenshotTest.compose_compare.png   reference, difference, and new, side by side
      com.example.ScreenshotTest.compose_actual.png    new image
  reports/roborazzi/
    debugAndroidTest/index.html   <- report
  outputs/connected_android_test_additional_output/debugAndroidTest/connected/<device>/
                                  <- what AGP pulled from each device
```

| What | Default | To change it |
|---|---|---|
| Reference images | `build/outputs/roborazzi/debugAndroidTest/` | `roborazzi { outputDir }`: the images go to `<outputDir>/debugAndroidTest/` |
| `*_compare.png`, `*_actual.png` | `build/outputs/roborazzi/debugAndroidTest/` | `roborazzi { compare { outputDir } }`: `<compare.outputDir>/debugAndroidTest/` |
| Report | `build/reports/roborazzi/debugAndroidTest/index.html` | Fixed |
| Pulled copies | `build/outputs/connected_android_test_additional_output/` | Fixed by AGP |

On the device, all of them are under `additionalTestOutputDir`, which AGP chooses: images in
`roborazzi/outputs` and a result JSON file for each capture in `roborazzi/results`.
With Android Test Orchestrator and `clearPackageData`, they are also kept in `TestStorage`, so nothing needs to change.

### The path of one image

| Call | Reference image |
|---|---|
| `captureRoboImage()` | `com.example.ScreenshotTest.compose.png`, from the test class and method |
| `captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/home/top.png")` | `home/top.png` |
| `captureRoboImage("top.png")` | **Fails**: a relative path starts at the device's read-only root |

`roborazziSystemPropertyOutputDirectory()` needs `@OptIn(ExperimentalRoborazziApi::class)`. An absolute path
elsewhere on the device works too, but Roborazzi neither packages that reference image nor copies it back.

AGP leaves some names out of the test APK: a directory whose name starts with `_`, and a directory or file
whose name starts with `.` or ends with `~`. A verify does not find such a reference image, so the
record warns about it; rename it.

## Gradle DSL

```kotlin
roborazzi {
  separateOutputDirs.set(true)
  outputDir.set(file("src/screenshots"))
  compare {
    outputDir.set(file("build/screenshots-compare"))
  }
}
```

| Property | On connected tests |
|---|---|
| `separateOutputDirs` | Must be `true`: packaging or copying images fails otherwise. It also moves the screenshots of **unit tests** from `build/outputs/roborazzi` to a directory for each variant, such as `build/outputs/roborazzi/debug`: move the ones you keep there, or record them again |
| `outputDir` | Applies. Set it to a source directory to commit the reference images |
| `compare.outputDir` | Applies |
| `generateComposePreviewRobolectricTests` | Does not apply: it generates unit tests |

## Gradle properties

| Property | On connected tests |
|---|---|
| `roborazzi.androidRuntime.experimental.enabled` | Turns this support on. While it is off (the default), the plugin adds no task and changes nothing in the build |
| `roborazzi.test.record`, `roborazzi.test.compare`, `roborazzi.test.verify` | Apply to a plain `connectedDebugAndroidTest`, such as `-Proborazzi.test.record=true` |
| `roborazzi.cleanupOldScreenshots` | Does not apply |
| Other `roborazzi.*` properties, such as `roborazzi.record.resizeScale` | Do not reach the device. Use `RoborazziOptions`, or `System.setProperty` in the test |

For example, `System.setProperty("roborazzi.record.filePathStrategy", "relativePathFromRoborazziContextOutputDirectory")`
before a capture makes `captureRoboImage("home/top.png")` work. `roborazzi.record.namingStrategy` is read once,
at the first capture without a path, so setting it later has no effect.

### Which one decides the task type

- Without a task, a property, or an instrumentation argument, captures do nothing: the tests pass, and nothing
  is recorded or reported.
- A task decides over the properties: with `roborazzi.test.record=true` in `gradle.properties`,
  `verifyRoborazziDebugAndroidTest` only verifies.
- Without a task, properties add up: with `roborazzi.test.record=true` in `gradle.properties`,
  `-Proborazzi.test.verify=true` verifies and records, which overwrites a reference image that differs. So does
  running a record task and a verify task in one build. `-Proborazzi.test.record=false` overrides the property.
- `roborazzi.test.*` in `testInstrumentationRunnerArguments` applies to a plain connected test run. On the
  command line, `-Pandroid.testInstrumentationRunnerArguments.roborazzi.test.record=true` decides over all of
  the above, as AGP gives it precedence: the reference images are then copied back even with a verify task.

## Capture options

| `RoborazziOptions` | On an Android runtime |
|---|---|
| `recordOptions.resizeScale` | Applies |
| `compareOptions.changeThreshold` | Applies |
| `recordOptions.imageIoFormat` | Ignored: images are always PNG. A path with another extension, such as `.webp`, throws `UnsupportedOperationException` |
| `recordOptions.pixelBitConfig` | Used only while a view or a Compose node is drawn: the saved image is always `ARGB_8888` |
| `captureType` | The default screenshot only; others, such as `Dump`, throw `UnsupportedOperationException` |
| `contextData` | Not written into the PNG |

The annotated image of the UI tree dump is not written either.

## Reference images

A record copies the reference images the tests wrote into the output directory and writes only those whose
content changed. A compare or a verify uses the ones packaged in the test APK, so they must be in the output
directory before the build. On CI, download them first (see [GitHub Actions](https://takahirom.github.io/roborazzi/github-actions.html)) or
commit them. Without a reference image, a verify fails, unless the capture is blank.

As for unit tests, an earlier run's comparison images stay in the directory.

Nothing is copied back:

- with `android.enableAdditionalTestOutput=false`, as AGP then pulls nothing;
- when the connected test task is skipped, for example by `onlyIf`;
- for a capture whose custom `CaptureResultReporter` writes no result in the default result directory.

### Several devices

All devices share the directory, so there is one reference image for each path. When devices record
different images for one path, the record fails and changes nothing in the project. It also fails when a
record that verifies or compares finds the capture of one device unchanged and that of another changed. When a
compare or a verify writes different comparison images for one path, the directory keeps those of the device
whose name sorts last, with a warning; the report shows each device's.

Devices rarely draw the same pixels, so to test on several, put what tells them apart in the path:

```kotlin
@OptIn(ExperimentalRoborazziApi::class)
@Test fun top() {
  val device = "${Build.MODEL}_${Build.VERSION.SDK_INT}"
  composeRule.onRoot().captureRoboImage("${roborazziSystemPropertyOutputDirectory()}/$device/top.png")
}
```

Each device then has its own images, such as
`build/outputs/roborazzi/debugAndroidTest/sdk_gphone64_arm64_36/top.png`, so record on each device first. Two
emulators with the same system image have the same model and SDK version; add what differs between them,
such as the screen size.

## The report

The report shows the images in the output directories. When one is missing there or is not what the device
produced, for example because devices wrote different images for one path, it shows the copy AGP pulled,
and the build log says how many it took from there. With several devices, it names the device of each result.
When the tests wrote no Roborazzi results, the task removes an earlier report and writes none.

To open the report from CI with its images, upload it together with the output directories and the pulled
copies, keeping their paths under `app/build`. If you set `outputDir` or `compare.outputDir`, upload those
directories too:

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

### The apksim of apksim.dev

[apksim.dev](https://apksim.dev) is a different tool with the same name, not made by Google. Roborazzi detects
it as an Android runtime, so recording, comparing and verifying work with its `apksim --instrument`, but it is
not part of Roborazzi's tests. If something does not work there, please file an issue.

The Gradle tasks that run connected tests, such as `recordRoborazziDebugAndroidTest`, do not work with it
[for now](https://github.com/aglose/apksim/blob/v0.111.0/runtime/src/main/java/dev/apksim/LiveInstrumentation.java#L145):
they run no tests ("Starting 0 tests"). Build the APKs, run the tests with `apksim --instrument` from the project's
root directory, and then build the report:

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest

# Remove the results of the last run, so that they are not in the report
rm -rf build/test-results/roborazzi/results
apksim --headless \
  --instrument app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk \
  -e roborazzi.androidRuntime.experimental.enabled true -e roborazzi.test.record true \
  app/build/outputs/apk/debug/app-debug.apk

./gradlew :app:generateRoborazziDebugAndroidTestReport --result-dir="$PWD/build/test-results/roborazzi/results"
```

- To compare or verify, pass `roborazzi.test.compare` or `roborazzi.test.verify` instead of `roborazzi.test.record`.
- Roborazzi's Gradle settings, such as `outputDir`, do not apply to this run: by default the images are in
  `build/outputs/roborazzi/`. To use another directory, such as one you keep in Git, set
  `JAVA_TOOL_OPTIONS="-Droborazzi.output.dir=<outputDir>/debugAndroidTest"` with an absolute path when you run `apksim`.
- A library module has no app APK: pass its test APK in both places.

## Without connected tests

When the tests run outside Gradle, such as with `am instrument`, pass the arguments the plugin would
pass: `roborazzi.androidRuntime.experimental.enabled`, without which Roborazzi reads no argument, and the task
type. Set the directories with system properties in the test, and build the report with
`generateRoborazziDebugAndroidTestReport --result-dir`, which reads the results from that directory. Connected
tests do not need it, as they build the report themselves. The example below keeps the reference images in the app's storage on the device.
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

./gradlew :app:generateRoborazziDebugAndroidTestReport --result-dir=<directory with the result JSON files>
```

- `--result-dir` is absolute or relative to the project directory, so name the task with its project
  path, such as `:app:generateRoborazziDebugAndroidTestReport`.
- The task reads the JSON files directly in that directory, not in its subdirectories, and fails when
  there are none. Clear the directory before each run, or old results stay in the report.
- The report links to the images by the paths in the JSON files, so they must be absolute and
  readable from the machine running Gradle. On apksim the paths are host paths and work as they are;
  on an emulator or a real device, `adb pull` the files and rewrite the paths first.
- The report is written to the same place as after connected tests,
  `app/build/reports/roborazzi/debugAndroidTest/index.html`. That directory is cleared first, so keep the
  results and images outside it.

### Reference images in the app's storage

A capture to a path in the app's storage keeps its reference image on the device. AGP does not pull it, so on
an emulator or a real device the report cannot show it for a recorded or an unchanged result.

AGP uninstalls the app after the connected tests, and an emulator or a real device is expected to delete
the app's storage with it (not verified yet). apksim keeps it. There, the storage is a directory on the host,
under `~/.apksim/run/<instance>/storage/emulated/0/...`, so you can put reference images there with `cp`, and
the report can read them. This layout is an apksim internal, not a public contract, and may change.

## Differences from Robolectric

- **Rendering is not deterministic.** Robolectric pauses the clock and draws the same pixels on every
  run; a device does not. Animations and ripples, for example, can differ between runs, so
  verify may fail on a screen that did not change. A capture also reads the last frame that was
  drawn, so if the UI has just changed and the new frame is not drawn yet, the old frame may be
  captured.
- **Reference images from Robolectric do not match.** Record them on the same kind of runtime that verifies
  them.
- **Not supported yet:**
  - A `SurfaceView`, such as a video, inside a captured screen or view: the image has a hole there.
  - Gradle Managed Devices. Use a connected device or emulator.
- **Before API 29,** a popup is captured without its shadow, and one with a hardware bitmap fails.
- **Not verified:** a real device, accessibility checks, AI-powered image assertions, and Kotlin
  Multiplatform modules.
