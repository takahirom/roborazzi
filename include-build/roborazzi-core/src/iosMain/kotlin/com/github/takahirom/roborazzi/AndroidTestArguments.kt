package com.github.takahirom.roborazzi

internal actual fun androidTestAdditionalOutputDirectory(): String? = null

internal actual fun androidTestArgument(key: String): String? = null

internal actual fun restoreAndroidTestGolden(goldenFilePath: String) = Unit

@InternalRoborazziApi
actual fun keepAndroidTestOutput(filePath: String) = Unit
