# Roborazzi gradle.properties Options and Recommendations

You can configure the following options in your `gradle.properties` file.
You can also use `-P` to set the options in the command line. For example, `./gradlew test -Proborazzi.test.record=true`.

## roborazzi.test

This option enables you to configure the behavior of Roborazzi. By default, all settings are set to false.
For the tasks these properties correspond to, see [Build setup](https://takahirom.github.io/roborazzi/build-setup.html).

```properties
roborazzi.test.record=true
# roborazzi.test.compare=true
# roborazzi.test.verify=true
```

## roborazzi.record

### roborazzi.record.resizeScale

This option lets you set the resize scale for the image being recorded. The default value is 1.0.

```properties
roborazzi.record.resizeScale=0.5
```

### roborazzi.record.filePathStrategy

This setting allows you to specify the file path strategy for the recorded image. The default strategy is `relativePathFromCurrentDirectory`. If you choose `relativePathFromRoborazziContextOutputDirectory`, the file will be saved in the output directory specified by `roborazzi.outputDir`.

```properties
roborazzi.record.filePathStrategy=relativePathFromRoborazziContextOutputDirectory
```

### roborazzi.record.namingStrategy

This option enables you to define the naming strategy for the recorded image. The default strategy is `testPackageAndClassAndMethod`.

- If you choose `testPackageAndClassAndMethod`, the file name will be `com.example.MyTest.testMethod.png`.
- If you choose `escapedTestPackageAndClassAndMethod`, the file name will be `com_example_MyTest.testMethod.png`.
- If you choose `testClassAndMethod`, the file name will be `MyTest.testMethod.png`.
- If you choose `testPackageDirAndClassAndMethod`, the file will be saved as `com.example/MyTest.testMethod.png` (the package becomes a single directory level).
- If you choose `testNestedPackageDirAndClassAndMethod`, the file will be saved as `com/example/MyTest.testMethod.png` (the package becomes nested directories).

```properties
roborazzi.record.namingStrategy=testClassAndMethod
```

### roborazzi.record.image.png.writer

**Experimental.** Selects the writer for PNG images. The default value is `imageio`. It will change to `roborazzi` soon; set `imageio` to keep the current writer.

- `imageio`: The JDK ImageIO PNG writer.
- `roborazzi`: Roborazzi's own writer. It compresses PNG images on several threads, so writing a large screenshot becomes several times faster on a multi-core machine.

With `roborazzi`, the decoded pixels and the text metadata are the same as with `imageio`, but the file bytes are not, so switching writers rewrites the existing PNG files the next time they are recorded. The file size stays about the same. Only ARGB images are written by the `roborazzi` writer; other images still use `imageio`. This property only affects the default writer of `JvmImageIoFormat`, not a custom `AwtImageWriter`. An unknown value fails the recording.

```properties
roborazzi.record.image.png.writer=roborazzi
```

## roborazzi.cleanupOldScreenshots

This option allows you to clean up old screenshots. By default, this option is set to false.
The reason why Roborazzi does not delete old screenshots by default is that Roborazzi doesn't know if you are running filtered tests or not. If you are running filtered tests, Roborazzi will delete the screenshots that are not related to the current test run.

```properties
roborazzi.cleanupOldScreenshots=true
```

## roborazzi.dumpUiTree

This option enables the [UI tree dump (JSON)](https://takahirom.github.io/roborazzi/ui-tree-dump.html).
When set to `true`, each captured screenshot gets a machine-readable
`.uitree.json` sidecar written next to the image it describes
(`MyTest.uitree.json` on record, `MyTest_actual.uitree.json` on compare/verify).
By default this option is set to false. The sidecar is informational only: it
never participates in image diffing and never fails verification.

```properties
roborazzi.dumpUiTree=true
```

## roborazzi.video.syncRenderThreadClock

While a video is recorded on Robolectric, Roborazzi makes animations that run on the RenderThread,
such as ripples, follow Robolectric's clock, so the same recording gives the same video in every
run. This is experimental, and the option may change. See [Record a video of the UI](https://takahirom.github.io/roborazzi/gif-and-video.html). If Roborazzi
cannot do this with your Robolectric version or setup, the recording fails at its first
frame, before it writes anything. Set this option to `false` to record with Robolectric's own behavior instead; then
RenderThread animations may differ in every run. By default this option is set to true.

```properties
roborazzi.video.syncRenderThreadClock=false
```

## roborazzi.problemSeverity

Some Roborazzi messages report something that is probably a mistake but may be intentional. For example, a setting passed from Gradle may not be applied by a custom preview tester. Each of these problems has an ID, and each message shows its ID and how to change its severity.

These options set the severity of each problem, with one property per problem ID: `roborazzi.problemSeverity.<id>`. The levels are `error`, `warning`, and `disabled`.

These options are experimental: the property names, the problem IDs, and the levels may change.

```properties
roborazzi.problemSeverity.composePreview.renderScaleMismatch=warning
```

- You can raise a problem to `error` or lower it to `warning` or `disabled`.
- `disabled` only stops the report. It does not change how settings are applied or how screenshots are compared.
- Set them in the root project's `gradle.properties` or with `-P`. Like other `roborazzi.*` properties, they are not read from a subproject's `gradle.properties`.
- An unknown ID or level fails the build, and so does `roborazzi.problemSeverity` without an ID. A typo in the `roborazzi.problemSeverity` part itself is not detected.
- A warning reported while tests run is printed to the test's standard error, which Gradle shows only with `--info` or when [`testLogging`](https://docs.gradle.org/current/dsl/org.gradle.api.tasks.testing.logging.TestLoggingContainer.html) shows standard streams.
- Invalid settings, such as a negative render scale, and screenshot comparison failures are not problems and cannot be changed by these options.

| Problem ID | Default | Reported when |
|---|---|---|
| `composePreview.renderScaleMismatch` | `error` | A custom `ComposePreviewTester` does not apply the `renderScale` configured for the generated preview tests, or declared with `@RoboComposePreviewOptions(renderScale = ...)` on a preview. |
| `junitPlatformReporting.oldGradle` | `error` | `roborazzi-junit-platform-reporting` is used on Gradle older than 9.4, which cannot show attachments. See [JUnit Platform reporting](https://takahirom.github.io/roborazzi/junit-platform-reporting.html#troubleshooting). |
| `junitPlatformReporting.notJUnitPlatform` | `error` | `roborazzi-junit-platform-reporting` is used, but the `Test` task does not run on the JUnit Platform. |
| `junitPlatformReporting.engineNotSelected` | `error` | `roborazzi-junit-platform-reporting` is used, but the engine filters leave out `roborazzi-vintage`. |
| `junitPlatformReporting.doubleExecution` | `error` | `roborazzi-junit-platform-reporting` is used, and the stock `junit-vintage` engine also runs, so every test runs twice. |

## Robolectric Options

### robolectric.pixelCopyRenderMode

I recommend setting `it.systemProperties["robolectric.pixelCopyRenderMode"] = "hardware"` in your `build.gradle` file to enhance the accuracy of your screenshots. For more details, please refer to the [issue](https://github.com/takahirom/roborazzi/issues/296).

```kotlin
android {
    testOptions {
    ...
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.systemProperties["robolectric.pixelCopyRenderMode"] = "hardware"
            }
        }
    }
}
```
