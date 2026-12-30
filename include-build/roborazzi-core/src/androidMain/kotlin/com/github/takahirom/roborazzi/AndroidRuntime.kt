package com.github.takahirom.roborazzi

/**
 * True when the test runs on an Android runtime, such as a device, an emulator, or apksim,
 * and false under Robolectric.
 * An Android runtime has no `java.awt`, so screenshots are kept as [android.graphics.Bitmap].
 *
 * It checks the VM rather than `Build.FINGERPRINT`, which a Robolectric test can change with
 * `ShadowBuild` and which a plain JVM unit test reads from a stub `android.jar`.
 * ART reports `Dalvik` as `java.vm.name`; Robolectric and plain JVM tests run on a JVM.
 * The apksim of apksim.dev runs on a JVM too and shows its name there, but reports `Android Runtime` as
 * `java.runtime.name`.
 */
@InternalRoborazziApi
fun isOnAndroidRuntime(): Boolean = System.getProperty("java.vm.name") == "Dalvik" ||
  System.getProperty("java.runtime.name") == "Android Runtime"
