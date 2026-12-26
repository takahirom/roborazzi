@file:OptIn(ExperimentalRoborazziApi::class)

import com.github.takahirom.roborazzi.AnnotationFilter.Filter
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi

plugins {
  id("com.android.application")
//  id("com.android.library")
  id("org.jetbrains.kotlin.android")
  id("org.jetbrains.kotlin.plugin.compose")
  id("io.github.takahirom.roborazzi")
}

// Execute ./gradlew :sample-generate-preview-tests:recordRoborazziDebug --rerun-tasks
roborazzi {
  generateComposePreviewRobolectricTests {
    enable = true
    packages = listOf("com.github.takahirom.preview.tests")
    annotationFilter = Filter.RoboPreviewExclude
    //annotationFilter = Include("com.github.takahirom.roborazzi.annotations.RoboPreviewInclude")
    //annotationFilter = Exclude("com.github.takahirom.roborazzi.annotations.RoboPreviewExclude")
  }
}

repositories {
  maven("https://maven-central.storage-download.googleapis.com/maven2/")
  google()
}

android {
  namespace = "com.github.takahirom.preview.tests"
  compileSdk = libs.versions.compileSdk.get().toInt()

  defaultConfig {
    minSdk = 24

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
      )
    }
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.systemProperties["robolectric.pixelCopyRenderMode"] = "hardware"
// For large preview
        it.maxHeapSize = "4096m"
        it.jvmArgs("-noverify")
      }
    }
  }
}

dependencies {
  implementation(project(":roborazzi-annotations"))
  implementation(libs.androidx.compose.material3)
  implementation(libs.google.android.material)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling)
  implementation(libs.androidx.compose.runtime)
  // PreviewWrapper/PreviewWrapperProvider requires Compose UI 1.11+.
  // This raises the androidx.compose.ui artifacts in this module only.
  implementation("androidx.compose.ui:ui-tooling-preview:1.11.4")

// replaced by dependency substitution
  testImplementation("io.github.takahirom.roborazzi:roborazzi-compose-preview-scanner-support:0.1.0")
  testImplementation("io.github.takahirom.roborazzi:roborazzi-compose-dynamic-color:0.1.0")
  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.composable.preview.scanner)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.espresso.core)
}