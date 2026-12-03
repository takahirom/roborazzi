package com.github.takahirom.preview.tests

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.*
import com.github.takahirom.roborazzi.ComposePreviewTester.TestParameter.JUnit4TestParameter
import org.junit.rules.RuleChain
import org.junit.rules.TestWatcher
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo

@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class)
class MultiplatformPreviewTester : ComposePreviewTester<JUnit4TestParameter<AndroidPreviewInfo>> {
  override fun options(): ComposePreviewTester.Options = super.options().copy(
    testLifecycleOptions = ComposePreviewTester.Options.JUnit4TestLifecycleOptions(
      composeRuleFactory = {
        createAndroidComposeRule<RoborazziActivity>()
      },
      testRuleFactory = { composeTestRule ->
        RuleChain.outerRule(
          object : TestWatcher() {
            override fun starting(description: org.junit.runner.Description?) {
              super.starting(description)
              registerRoborazziActivityToRobolectricIfNeeded()
            }
          })
          .around(composeTestRule)
      }
    )
  )

  override fun testParameters(): List<JUnit4TestParameter<AndroidPreviewInfo>> {
    val options = options()
    val junit4Options = options.testLifecycleOptions as ComposePreviewTester.Options.JUnit4TestLifecycleOptions
    return AndroidComposablePreviewScanner()
      .scanPackageTrees(*options.scanOptions.packages.toTypedArray())
      .getPreviews()
      .map {
        JUnit4TestParameter(
          { junit4Options.composeRuleFactory() },
          it
        )
      }
  }

  override fun test(testParameter: JUnit4TestParameter<AndroidPreviewInfo>) {
    val preview = testParameter.preview
    val screenshotNameSuffix = preview.previewIndex?.let { "_" + preview.previewIndex }.orEmpty()

    testParameter.composeTestRule.setContent {
      preview()
    }
    testParameter.composeTestRule.onRoot()
      .captureRoboImage(DEFAULT_ROBORAZZI_OUTPUT_DIR_PATH + "/" + preview.methodName + screenshotNameSuffix + ".png")
  }
}
