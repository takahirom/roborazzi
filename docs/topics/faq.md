# FAQ

## Q: How can I run only screenshot tests using Roborazzi?

**A:** To run only screenshot tests, you can configure your project with the following:

```groovy
android {
    testOptions {
        unitTests {
            all {
                // -Pscreenshot to filter screenshot tests
                it.useJUnit {
                    if (project.hasProperty("screenshot")) {
                        includeCategories("io.github.takahirom.roborazzi.testing.category.ScreenshotTests")
                    }
                }
            }
        }
    }
}
```

Include the `-Pscreenshot` property, and only the screenshot tests will be run.

Note: This feature is not provided in the Roborazzi library itself, to keep it simple and utilize JUnit's built-in features for test filtering.

You can also annotate your tests like this:

```kotlin
/**
 * You can filter ScreenshotTests using -Pscreenshot parameter
 */
interface ScreenshotTests

@Test
@Category(ScreenshotTests::class)
fun checkLaunchShot() {
  onRoot().captureRoboImage(roborazziOptions = roborazziOptions)
}
```

This allows you to create a category of screenshot tests and filter them using the `-Pscreenshot` property, thus making it easier to run only those specific tests.

## Q: How can I execute screenshot tests using Android Studio's Run button?

A: To execute screenshot tests using Android Studio's Run button, configure your project as follows:

`gradle.properties`

```groovy
roborazzi.test.record=true
```

After that, you can execute screenshot tests using either Android Studio's Run or Debug button as you normally would.

## Q: My screenshot tests are not capturing images. What could be the issue?

**A:** If your screenshot tests are not capturing images, there may be several patterns that are causing this issue. Please follow these troubleshooting steps:

- **Enable Debugging**: Set `ROBORAZZI_DEBUG = true` to see logs.
- **Check Plugin**: Ensure that the plugin is properly applied.
- **Run Task**: Verify that the `recordRoborazziDebug` task is running.
- **Call Method**: Confirm that `captureRoboImage()` is being called.

## Q: Can I run Roborazzi with Bazel?

**A:** As of now, there is no direct support for running Roborazzi with Bazel. However, it is possible to do so. Please refer to the following comment for more details:
[Roborazzi Bazel Support Comment](https://github.com/takahirom/roborazzi/issues/63#issuecomment-1531990825)

## Q: My tests are being skipped or, conversely, are being run when they should be skipped. How can I handle caching to address this?

**A:** The behavior you are experiencing may be related to caching issues. Although it's
experimental, you can set the `outputDir` parameter in your `build.gradle` file to handle caching
and improve the stability of your tests. This parameter allows you to specify the output directory
for your screenshots, which can help in managing the cache. Here is how you can set it up:
If you use the default output directory(module/build/outputs/roborazzi), specifying the `outputDir`
parameter is not necessary. For more reference, you can check
out [the issue](https://github.com/takahirom/roborazzi/issues/193#issuecomment-1782073746).

```gradle
roborazzi {
    outputDir = "src/your/screenshot/folder"
}
```

If the caching problems appear when several Roborazzi test tasks run in a single
Gradle invocation (for example `check` or Kotlin Multiplatform's `allTests`), the tasks
may be racing over the shared output directory. In that case you can enable the
experimental `separateOutputDirs` option so each variant/target gets its own directory.
See [Separate output directories per variant/target](build_setup.md#separate-output-directories-per-variant-target-experimental).

## Q: Why do my screenshot tests fail inconsistently across different operating systems like macOS, Ubuntu, and Windows?

**A:** This is a known issue caused by variations in how graphics libraries render components on different platforms.
As we've seen with [Now in Android](https://github.com/android/nowinandroid/issues/1242#issuecomment-2032962982), there are no guarantees for identical rendering across all environments. 
To ensure more consistent results, consider configuring your continuous integration (CI) environment to both record and test screenshots. This setup minimizes discrepancies by using the same settings and resources for all tests.

## Q: Can I run Roborazzi on Linux arm64 (e.g. GitHub Actions `ubuntu-24.04-arm`)?

**A:** Yes, with Robolectric 4.18 or later. Earlier versions have no Linux arm64 native runtime and fail with `The Robolectric native runtime is not supported on Linux (aarch64)`.

Keep the following in mind:

- **Record and verify on the same CPU architecture.** Screenshots recorded on Linux arm64 differ slightly from those recorded on Linux x86_64, even with the same Robolectric version. The differences are small (a channel value off by 1 or 2), but large enough to fail `verify` with the default settings. If you mix architectures, for example arm64 CI runners and x86_64 developer machines, pick one architecture for recording and verifying.
- **aapt2 must be the arm64 build.** AGP versions before 9.5.0 always download the x86_64 aapt2, which cannot run on Linux arm64. Upgrade AGP, or download the `linux_arm64` aapt2 jar from Google's Maven repository, extract the whole jar (it contains a loader library next to the `aapt2` binary), and pass the binary with `-Pandroid.aapt2FromMavenOverride=/path/to/aapt2`.
- **iOS targets cannot be built on Linux arm64**, because Kotlin/Native does not support it as a host. In a Kotlin Multiplatform project, declare iOS targets only on supported hosts if you want to run Android or JVM screenshot tests there.

## Q: The images taken from Roborazzi seem broken

**A:** First, please check if you are using the correct version of the Android SDK. Consider using API level 28 or higher because it seems that Robolectric Native Graphics doesn't work properly on older SDK versions.

You can specify the SDK version like `@Config(sdk = [33])` or by using `robolectric.properties` with `sdk=33`.  
[https://robolectric.org/configuring/](https://robolectric.org/configuring/)  

If your images are mostly fine but there are some drawing issues like shadows or shape graphics, you can try using Robolectric's Hardware Rendering mode. Please refer to [this issue](https://github.com/takahirom/roborazzi/issues/255#issuecomment-1972838571).

## Q: I am seeing Out Of Memory errors.

**A:** You may solve this by using `unitTests.maxHeapSize` to adjust the unit test heap size as follows:
```groovy
android {
  ...
  testOptions {
    unitTests.all {
      maxHeapSize = "4096m"
    }
  }
}
```
It is discussed in [this issue](https://github.com/takahirom/roborazzi/issues/272).
Additionally, it might be worth trying to run your tests with VisualVM to monitor memory usage and identify potential leaks.

## Q: [IDEA Plugin] Roborazzi Gradle task is not displayed in Tool Window.

**A:** It is discussed in [this issue](https://github.com/takahirom/roborazzi/issues/493).  
To enable the display of Roborazzi tasks, please enable ***Configure all Gradle tasks during Gradle Sync (this can make Gradle Sync slower)*** in the Settings | Experimental | Gradle.  
<img alt="Android Studio setting to enable Configure all Gradle tasks during Gradle Sync" src="https://github.com/user-attachments/assets/67fbb2a8-6b2a-458c-bb31-99025f1c1cab" width="800" />