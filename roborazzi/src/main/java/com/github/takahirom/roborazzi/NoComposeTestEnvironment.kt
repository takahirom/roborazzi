package com.github.takahirom.roborazzi

/**
 * Pass this to [recordRoboVideo] or [recordScreenRoboVideo] when the test has no Compose test
 * environment, that is, neither a `ComposeTestRule` nor `runComposeUiTest { }`. Compose content in
 * an ordinary Activity can be recorded this way, as well as classic Views.
 *
 * With a Compose test environment, pass the `composeRule` or the `composeUiTest` instead: Compose
 * content then follows the test's clock, which a recording without it can't advance.
 */
@ExperimentalRoborazziApi
object NoComposeTestEnvironment
