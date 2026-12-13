package com.github.takahirom.roborazzi

import android.os.Build

/**
 * True when the test runs on an Android runtime, such as a device, an emulator, or apksim,
 * and false under Robolectric.
 * An Android runtime has no `java.awt`, so screenshots are kept as [android.graphics.Bitmap].
 */
@InternalRoborazziApi
fun isOnAndroidRuntime(): Boolean = Build.FINGERPRINT != "robolectric"
