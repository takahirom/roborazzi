plugins {
  id("java")
  id("org.jetbrains.kotlin.jvm")
  id("org.jetbrains.intellij.platform") version "2.1.0"
}

group = "io.github.takahirom.roborazzi"
version = "1.10.0"

// Configure Gradle IntelliJ Plugin
// Read more: https://plugins.jetbrains.com/docs/intellij/tools-gradle-intellij-plugin.html
repositories {
  // Maven Central, fetched from Google's mirror, as in the root settings.gradle.
  maven("https://maven-central.storage-download.googleapis.com/maven2/") {
    content {
      // The IntelliJ Platform Gradle Plugin serves these groups from a local Ivy
      // repository. Without this, Gradle asks Maven Central for them first, and
      // an error there other than 404 fails the build instead of falling through.
      excludeGroup("bundledPlugin")
      excludeGroup("bundledModule")
      excludeGroup("localIde")
      excludeGroup("localPlugin")
      excludeGroup("localJetBrainsRuntime")
    }
  }

  intellijPlatform {
    defaultRepositories()
  }
}

dependencies {
  intellijPlatform {
    intellijIdeaCommunity("2024.2.2", false)
    bundledPlugin("com.intellij.java")
    bundledPlugin("org.jetbrains.kotlin")
    bundledPlugin("com.intellij.gradle")

    instrumentationTools()
  }
}

tasks {
  patchPluginXml {
    sinceBuild.set("232")
  }
}
