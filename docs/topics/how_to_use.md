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

The `AccessibilityLegend` capture type (experimental) renders the screenshot next to a legend of the elements a screen
reader focuses, numbered in traversal order. It is recorded and verified like any other screenshot, so a changed label,
role, state or order shows up as a golden diff.

```kotlin
composeTestRule.onRoot().captureRoboImage(
  roborazziOptions = RoborazziOptions(
    captureType = RoborazziOptions.CaptureType.AccessibilityLegend(),
  ),
)
```

<img src="https://github.com/user-attachments/assets/0a05ee3d-befb-46ca-8554-187df0dacd53" alt="Accessibility legend example" width="600" />

For each element the legend shows:

- the label: content description or text; for a clickable container, the texts of its descendants;
- the role (Button, Checkbox, Switch, Tab, Slider, Heading, EditText, …), the state (checked, selected, disabled,
  collapsed or expanded, or a state description) and the value of sliders and progress bars;
- the actions: `clickable`, click and long click labels, custom actions and links in text, and `not clickable` for an
  element such as a selected tab, which does nothing when tapped;
- for text fields, the value, hint, error and whether it is a password;
- live regions and pane titles;
- `⚠ NO LABEL` for an element that TalkBack can focus or act on, but that has no label;
- the position in a list or a group, such as `2 of 3` for the second of three tabs.

The legend lists only the elements in the captured image, so every number has its frame. An element that is partly in the
image is listed too, with the texts in the image as its label, or the texts that are cut off when there are no others. To
check the elements further down a screen that scrolls, capture it scrolled or with a taller size.

The numbers sit in a column next to the screenshot, so they don't cover the UI. Colors come from a hash of the element's
text, so inserting an element rarely recolors the others.

The legend is there to help you notice accessibility problems, such as a missing label, while you review a screenshot. It
is close to what TalkBack reads, but it is not an exact copy of it, so check important screens with TalkBack too.

The legend follows the rules TalkBack uses to choose its focus stops and what it reads for each one, applied to the
`AccessibilityNodeInfo` tree that TalkBack reads: the one of each View, so `AccessibilityDelegate`s are taken into
account, and the one Compose builds for each node of its unmerged semantics tree. Views and Compose follow the same
rules, so, as with TalkBack, a clickable element inside a merged row gets its own focus stop, and a dialog hides the
screen below it. Compose content is ordered the way Compose reports to screen readers. Compose reports no order for some
elements, such as a layout with only a content description, and TalkBack can read one before what is above it on the
screen; the legend does the same. Compose computes the order only while a screen reader is on, so the capture turns one on in Robolectric while it reads the tree and restores the
previous state afterwards. The screenshot itself is taken before that. `RecyclerView` prepares its items for screen
readers only when it binds them while one is on, as it always is with TalkBack, so the legend adds what `RecyclerView`
gives them then. It doesn't bind them again, so it doesn't show what your adapter sets only while a screen reader is on.

The legend doesn't run TalkBack. Its focus stops, labels, states and actions are checked against TalkBack 16 recordings
of the patterns in the `sample-android` module (see `scripts/talkback-oracle`), not word for word. For a list longer
than the screen, only the items on the screenshot are checked. It works on Android with Robolectric on API 26 or higher
only.

The legend reads a few internals of Compose UI. If your version of Compose UI doesn't have one it needs, the capture fails
and names the internal and the version, instead of drawing a legend that could be wrong. Please update Roborazzi, or
report it if the latest version fails too.

Known limitations:

- TalkBack scrolls a list or a scroll view and reads the elements outside of the screen too. The legend doesn't list
  them, so a missing label on one of them is not reported.
- A View that is a live region announces the changes of its children too, so the legend shows it on the focus stops
  inside it. Compose announces a change from the node that changed, so a Compose live region is shown only on a focus
  stop that declares it. The recordings check where TalkBack stops in a live region, not what it says when the region
  changes.
- A `ListView` or a `GridView` is not read as a list: its items get no position and no click action. Like
  `RecyclerView`, it prepares its items for screen readers only when it binds them while one is on, but the legend
  doesn't redo that for it.
- Views that expose virtual children through their own `AccessibilityNodeProvider` (for example charts or custom
  widgets) are not expanded: their virtual children don't appear in the legend.
- A View is read in the order of the View tree: `accessibilityTraversalBefore` and `accessibilityTraversalAfter` are not
  taken into account.

The legend shows the position only in a list or a group with a single row or column. TalkBack also says the size of a
list ("In list, 30 items"), and its description, when the focus moves into it from outside; the legend leaves that
out, as it depends on where the focus comes from.

## Roborazzi options

Please check out [RoborazziOptions](https://github.com/takahirom/roborazzi/blob/main/include-build/roborazzi-core/src/commonJvmMain/kotlin/com/github/takahirom/roborazzi/RoborazziOptions.kt) for available Roborazzi options.
