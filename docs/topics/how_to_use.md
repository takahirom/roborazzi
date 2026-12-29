# How to use

## Take a screenshot manually

You can take a screenshot by calling captureRoboImage().

app/src/test/java/../ManualTest.kt

```kotlin
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

// All you need to do is use the captureRoboImage function in the test!
import com.github.takahirom.roborazzi.captureRoboImage


// Tips: You can use Robolectric while using AndroidJUnit4
@RunWith(AndroidJUnit4::class)
// Enable Robolectric Native Graphics (RNG) 
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ManualTest {
  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun captureRoboImageSample() {
    // Tips: You can use Robolectric with Espresso API
    // launch
    ActivityScenario.launch(MainActivity::class.java)

    // Capture screen
    onView(ViewMatchers.isRoot())
      // If you don't specify a screenshot file name, Roborazzi will automatically use the method name as the file name for you.
      // The format of the file name will be as follows:
      // build/outputs/roborazzi/com_..._ManualTest_captureRoboImageSample.png
      .captureRoboImage()

    // Capture Jetpack Compose Node
    composeTestRule.onNodeWithTag("AddBoxButton")
      .onParent()
      .captureRoboImage("build/compose.png")
  }
}
```

Roborazzi supports the following APIs.

<table>
<tr><td>Capture</td><td>Code</td></tr>
<tr><td>
✅ Jetpack Compose's onNode()
</td><td>

```kotlin
composeTestRule.onNodeWithTag("AddBoxButton")
  .captureRoboImage()
```

</td></tr>
<tr><td>
✅ Espresso's onView()
</td><td>

```kotlin
onView(ViewMatchers.isRoot())
  .captureRoboImage()
```

```kotlin
onView(withId(R.id.button_first))
  .captureRoboImage()
```

</td></tr>
<tr><td>
✅ View
</td><td>

```kotlin
val view: View = composeTestRule.activity.findViewById<View>(R.id.button_second)
view.captureRoboImage()
```

</td></tr>

<tr><td>
✅ Jetpack Compose lambda

</td><td>

```kotlin
captureRoboImage() {
  Text("Hello Compose!")
}
```

</td></tr>

<tr><td>
Experimental🧪<br/> 
✅ Captures the entire screen, including dialogs
</td><td>

```kotlin
captureScreenRoboImage()
```

</td></tr>

<tr><td>
✅ Bitmap

</td><td>

```kotlin
val bitmap: Bitmap = createBitmap(100, 100, Bitmap.Config.ARGB_8888)
  .apply {
    applyCanvas {
      drawColor(android.graphics.Color.YELLOW)
    }
  }
bitmap.captureRoboImage()
```

</td></tr>

</table>

## Device configuration

You can configure the device by using the `@Config` annotation and `RobolectricDeviceQualifiers`.

<table>
<tr><td>Configuration</td><td>Code</td></tr>
<tr><td>
✅ Predefined device configuration
</td><td>

You can change the device configuration by adding `@Config` to the class or method.

```kotlin
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class RoborazziTest {
```

```kotlin
@Test
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
fun test() {
```

</td></tr>
<tr><td>
✅ Night mode
</td><td>

```kotlin
@Config(qualifiers = "+night")
```

</td></tr>
<tr><td>
✅ Locale
</td><td>

```kotlin
@Config(qualifiers = "+ja")
```

</td></tr>
<tr><td>
✅ Screen size
</td><td>

```kotlin
@Config(qualifiers = RobolectricDeviceQualifiers.MediumTablet)
```

</td></tr>

</table>

## Integrate to your GitHub Actions

See [Integrate to your GitHub Actions](https://takahirom.github.io/roborazzi/github-actions.html)
for CI workflows that store, verify, and compare screenshots.

## RoborazziRule (Optional)

RoborazziRule is a JUnit rule for Roborazzi.
RoborazziRule is **optional**. You can use `captureRoboImage()` without this rule.

RoborazziRule has two features.

1. Provide context such as `RoborazziOptions` and `outputDirectoryPath` etc for `captureRoboImage()`.
2. Capture screenshots for each test when specifying RoborazziRule.options.captureType.

For example, The following code generates an output file
named `**custom_outputDirectoryPath**/**custom_outputFileProvider**-com.github.takahirom.roborazzi.sample.RuleTestWithPath.captureRoboImage.png` :

```kotlin
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RuleTestWithPath {
  @get:Rule
  val roborazziRule = RoborazziRule(
    options = Options(
      outputDirectoryPath = "$DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH/custom_outputDirectoryPath",
      outputFileProvider = { description, outputDirectory, fileExtension ->
        File(
          outputDirectory,
          "custom_outputFileProvider-${description.testClass.name}.${description.methodName}.$fileExtension"
        )
      }
    ),
  )

  @Test
  fun captureRoboImage() {
    launch(MainActivity::class.java)
    // The file will be saved using the rule's outputDirectoryPath and outputFileProvider
    onView(isRoot()).captureRoboImage()
  }
}
```

To record test interactions as animated images (`captureRoboGif()`, `recordRoboVideo()`),
see [Capture GIFs and videos](https://takahirom.github.io/roborazzi/gif-and-video.html).

### RoborazziRule options

`RoborazziRule.Options` has:

- `captureType` — what the rule captures per test: `None` (default; the rule only provides
  context), `LastImage`, `AllImage` (an image per layout change, like `TestClass_method_0.png`),
  or `Gif`. The image-generating types take `onlyFail = true` to capture only when the test
  fails. Annotate a test with `@RoborazziRule.Ignore` to exclude it from these capture types.
- `outputDirectoryPath` / `outputFileProvider` — where output files go and how they are named.
- `roborazziOptions` — the `RoborazziOptions` provided to `captureRoboImage()` in the test.

See [RoborazziRule](https://github.com/takahirom/roborazzi/blob/main/roborazzi-junit-rule/src/main/java/com/github/takahirom/roborazzi/RoborazziRule.kt)
for the full definition.

#### Image comparator custom settings
When comparing images, you may encounter differences due to minor changes related to antialiasing. You can use the options below to avoid this.
```kotlin
@get:Rule
val roborazziRule = RoborazziRule(
    options = RoborazziRule.Options(
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.01, // For 1% accepted difference
                imageComparator = SimpleImageComparator(
                    maxDistance = 0.007F, // 0.001F is default value from Differ
                    vShift = 2, // Increasing the shift can help resolve antialiasing issues
                    hShift = 2 // Increasing the shift can help resolve antialiasing issues
                )
            )
        )
    )
)
```

## Experimental WebP support and other image formats

You can set `roborazzi.record.image.extension` to `webp` in your `gradle.properties` file to generate WebP images.

```kotlin
roborazzi.record.image.extension=webp
```

WebP is a lossy image format by default, which can make managing image differences challenging. To address this, we provide a lossless WebP image comparison feature.
To enable WebP support, add `testImplementation("io.github.darkxanter:webp-imageio:0.3.3")` to your `build.gradle.kts` file.

```kotlin
onView(ViewMatchers.withId(R.id.textview_first))
  .captureRoboImage(
    roborazziOptions = RoborazziOptions(
      recordOptions = RoborazziOptions.RecordOptions(
        imageIoFormat = LosslessWebPImageIoFormat(),
      ),
    )
  )
```

You can also use other image formats by implementing your own `AwtImageWriter` and `AwtImageLoader`.

```kotlin
data class JvmImageIoFormat(
  val awtImageWriter: AwtImageWriter,
  val awtImageLoader: AwtImageLoader
) : ImageIoFormat
```

## Dump mode

If you are having trouble debugging your test, try Dump mode as follows.

![image](https://user-images.githubusercontent.com/1386930/226364158-a07a0fb0-d8e7-46b7-a495-8dd217faaadb.png)

For a machine-readable version of the UI tree for tools and AI agents, see
[UI tree dump (JSON)](https://takahirom.github.io/roborazzi/ui-tree-dump.html).

## Accessibility Check

Roborazzi Accessibility Checks is a library that integrates accessibility checks into Roborazzi.
Please refer to [Accessibility Check](https://github.com/takahirom/roborazzi/blob/main/roborazzi-accessibility-check/README.md)

## Accessibility legend

`AccessibilityLegend` (experimental) puts a numbered list next to the screenshot: what a screen reader focuses, in order.
Use it to spot missing labels and wrong roles in review. Changes show up as golden diffs.

```kotlin
composeTestRule.onRoot().captureRoboImage(
  roborazziOptions = RoborazziOptions(
    captureType = RoborazziOptions.CaptureType.AccessibilityLegend(),
  ),
)
```

<img src="https://github.com/user-attachments/assets/0a05ee3d-befb-46ca-8554-187df0dacd53" alt="Accessibility legend example" width="600" />

To fail the test when the legend has a `⚠ NO LABEL`, use `AccessibilityLegend(failOnNoLabel = true)`. The image is recorded or compared first. It fails only when recording, comparing or verifying, not in a plain `test` run without a Roborazzi task.

### What it shows

| Item | Examples |
|---|---|
| Label | content description or text; `⚠ NO LABEL` if an element that can be focused or acted on has none |
| Role | `Button`, `Switch`, `Tab`, `Heading` |
| State and value | `checked`, `disabled`, `30 percent.` |
| Actions | `clickable`, `not clickable`, `long click`, custom actions, links |
| Text field | value, hint, error, password |
| Position | `2 of 3` |
| Other | live region, pane title |

### What to know

- **Requirements**: Android with Robolectric, API 26 or higher.
- **Accuracy**: close to TalkBack, but not an exact copy. Check important screens with TalkBack too.
- **`TalkBack skips it: needs its own label`**: the element is clickable but has nothing to read. Text announced separately next to it is not its label. Give the element a content description, or put the text inside it.
- **`TalkBack stops only inside it`**: the element is clickable and has no label, but TalkBack stops at something inside it, such as a favorite button in a card. If its click matters, give it a label.
- **Range**: only elements in the image. For the rest of a scrolling screen, scroll it or capture it with a taller size.
- **Compose UI updates**: if the capture fails and names a missing Compose internal, update Roborazzi or report it.

### Not supported

- **Virtual children**: elements a View exposes through its own `AccessibilityNodeProvider`, such as chart points.
- **Custom View order**: `accessibilityTraversalBefore` and `accessibilityTraversalAfter`.
- **`ListView` and `GridView`**: item positions, and clicks set with `setOnItemClickListener`.

## Roborazzi options

Please check out [RoborazziOptions](https://github.com/takahirom/roborazzi/blob/main/include-build/roborazzi-core/src/commonJvmMain/kotlin/com/github/takahirom/roborazzi/RoborazziOptions.kt) for available Roborazzi options.
