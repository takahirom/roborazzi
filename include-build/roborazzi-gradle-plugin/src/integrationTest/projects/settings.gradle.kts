val roborazziRootPath = java.lang.System.getenv("ROBORAZZI_ROOT_PATH") ?: "../../../../.."
pluginManagement {
  repositories {
    google()
    // Maven Central, fetched from Google's mirror, as in the root settings.gradle.
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    gradlePluginPortal()
  }
}
dependencyResolutionManagement {
  versionCatalogs {
    create("libs") {
      from(files("$roborazziRootPath/gradle/libs.versions.toml"))
    }
  }
  repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
  repositories {
    google()
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
  }
}

rootProject.name = "integration-test-project"
include(":app")
include(":sample-generate-preview-tests")
include(":sample-generate-preview-desktop-tests")
include(":sample-kmp-library")

includeBuild(roborazziRootPath) {
  dependencySubstitution {
    substitute(module("io.github.takahirom.roborazzi:roborazzi")).using(project(":roborazzi"))
    substitute(module("io.github.takahirom.roborazzi:roborazzi-compose")).using(project(":roborazzi-compose"))
    substitute(module("io.github.takahirom.roborazzi:roborazzi-compose-preview-scanner-support")).using(project(":roborazzi-compose-preview-scanner-support"))
    substitute(module("io.github.takahirom.roborazzi:roborazzi-compose-desktop")).using(project(":roborazzi-compose-desktop"))
    substitute(module("io.github.takahirom.roborazzi:roborazzi-compose-desktop-preview-scanner-support")).using(project(":roborazzi-compose-desktop-preview-scanner-support"))
    substitute(module("io.github.takahirom.roborazzi:roborazzi-annotations")).using(project(":roborazzi-annotations"))
    substitute(module("io.github.takahirom.roborazzi:roborazzi-junit-rule")).using(project(":roborazzi-junit-rule"))
    substitute(module("io.github.takahirom.roborazzi:roborazzi-junit-platform-reporting")).using(project(":roborazzi-junit-platform-reporting"))
  }
}

val roborazziIncludeBuildRootPath =
  java.lang.System.getenv("ROBORAZZI_INCLUDE_BUILD_ROOT_PATH") ?: "../../../.."
includeBuild(roborazziIncludeBuildRootPath) {
  dependencySubstitution {
    substitute(module("io.github.takahirom.roborazzi:roborazzi-gradle-plugin")).using(project(":roborazzi-gradle-plugin"))
  }
}
