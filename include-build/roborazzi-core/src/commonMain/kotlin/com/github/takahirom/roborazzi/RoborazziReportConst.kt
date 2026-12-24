package com.github.takahirom.roborazzi

@InternalRoborazziApi
object RoborazziReportConst {
  /** Where a connected test writes its result JSON files, relative to `additionalTestOutputDir`. */
  const val ANDROID_TEST_RESULT_DIR_PATH = "roborazzi/results"
  /** Where a connected test writes its images by default, relative to `additionalTestOutputDir`. */
  const val ANDROID_TEST_OUTPUT_DIR_PATH = "roborazzi/outputs"
  /**
   * Where the goldens of a connected test are in the test APK's assets. A golden at
   * `<output dir>/<path>` is read from the asset `roborazzi/<path>`.
   */
  const val ANDROID_TEST_REFERENCE_IMAGE_ASSET_DIR_PATH = "roborazzi"

  fun getResultsSummaryFilePathFromBuildDir(variantName: String) =
    "test-results/roborazzi/$variantName/results-summary.json"
  fun getResultDirPathFromBuildDir(variantName: String) =
    "test-results/roborazzi/$variantName/results/"
  fun getReportFilePathFromBuildDir(variantName: String) =
    "reports/roborazzi/$variantName/index.html"

  sealed interface DefaultContextData {
    val key: String
    val title: String

    object DescriptionClass : DefaultContextData {
      override val key = "roborazzi_description_class"
      override val title = "Class"
    }

    companion object {
      fun keyToTitle(key: String): String {
        return when (key) {
          DescriptionClass.key -> DescriptionClass.title
          else -> key
        }
      }
    }
  }
}