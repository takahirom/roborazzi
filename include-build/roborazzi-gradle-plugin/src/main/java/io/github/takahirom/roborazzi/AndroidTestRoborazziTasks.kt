@file:OptIn(ExperimentalRoborazziApi::class)

package io.github.takahirom.roborazzi

import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.language.base.plugins.LifecycleBasePlugin.VERIFICATION_GROUP

/** Which of the Roborazzi tasks for a connected test the build runs. */
internal data class AndroidTestRoborazziTasksRun(
  val record: Boolean,
  val compare: Boolean,
  val verify: Boolean,
) {
  val any: Boolean get() = record || compare || verify

  companion object {
    val NONE = AndroidTestRoborazziTasksRun(record = false, compare = false, verify = false)
  }
}

private class TasksRunHolder {
  @Volatile
  var value: AndroidTestRoborazziTasksRun? = null

  @Volatile
  var readBeforeTaskGraph: Boolean = false
}

/**
 * Registers `recordRoborazzi<AndroidTest>`, `compareRoborazzi<AndroidTest>`, and
 * `verifyRoborazzi<AndroidTest>`, such as `recordRoborazziDebugAndroidTest`. Each runs the
 * connected test task, and the task type follows the task, as the tasks for a unit test do. Returns
 * which of them the build runs, known once the task graph is ready.
 */
internal fun registerAndroidTestRoborazziTasks(
  project: Project,
  androidTestName: String,
): Provider<AndroidTestRoborazziTasksRun> {
  val variantSlug = androidTestName.replaceFirstChar { it.uppercaseChar() }
  val connectedTaskName = "connected$variantSlug"
  fun register(taskType: String, description: String) =
    project.tasks.register("${taskType}Roborazzi$variantSlug") { task ->
      task.group = VERIFICATION_GROUP
      task.description = description
      // The connected test task is registered after the variant callbacks, so it is named here.
      task.dependsOn(connectedTaskName)
      // The tasks that finalize the connected test run before this task, so a task that depends on
      // this one sees the reference images and the report of this run. They are not dependencies: a
      // task that is also a dependency no longer runs as a finalizer after a failed connected test.
      task.mustRunAfter("copyRoborazzi${variantSlug}ReferenceImages", "generateRoborazzi${variantSlug}Report")
    }
  val recordTask = register("record", "Records the screenshots of $connectedTaskName.")
  val compareTask = register("compare", "Compares the screenshots of $connectedTaskName with the reference images.")
  val verifyTask = register("verify", "Verifies the screenshots of $connectedTaskName against the reference images.")

  val tasksRun = TasksRunHolder()
  project.gradle.taskGraph.whenReady { graph ->
    val run = AndroidTestRoborazziTasksRun(
      record = graph.hasTask(recordTask.get()),
      compare = graph.hasTask(compareTask.get()),
      verify = graph.hasTask(verifyTask.get()),
    )
    if (tasksRun.readBeforeTaskGraph && run.any) {
      // The connected test keeps the task type read then, which came from the properties alone.
      throw GradleException(
        "Roborazzi: the instrumentation arguments of $androidTestName were read before the task graph was " +
          "ready, probably by another plugin, so the Roborazzi tasks cannot pass the task type to the device. " +
          "Run $connectedTaskName with -Proborazzi.test.record=true, -Proborazzi.test.compare=true, or " +
          "-Proborazzi.test.verify=true instead."
      )
    }
    tasksRun.value = run
  }
  // Not a property set when the task graph is ready: a value read during configuration would
  // finalize such a property, and setting it would then fail every build. Until the task graph is
  // ready, the value is that no Roborazzi task runs, which leaves the task type to the properties.
  // A value mapped from the task providers would not do either: it would count those tasks as its
  // producers, and the connected test, which runs before them, could not read it.
  return project.provider {
    tasksRun.value ?: AndroidTestRoborazziTasksRun.NONE.also { tasksRun.readBeforeTaskGraph = true }
  }
}
