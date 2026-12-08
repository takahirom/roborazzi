package com.github.takahirom.roborazzi

import org.junit.platform.engine.EngineExecutionListener
import org.junit.platform.engine.ExecutionRequest
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Returns a copy of this request that reports to [listener] instead, carrying over everything
 * else the request holds.
 *
 * This calls `ExecutionRequest.create` reflectively because its overloads differ between JUnit
 * Platform versions, and this module is compiled against 1.12 while users may resolve a newer
 * platform (for example junit-bom 5.14, which Robolectric's JUnit 5 support uses):
 * - 1.12 has `create(TestDescriptor, EngineExecutionListener, ConfigurationParameters,
 *   OutputDirectoryProvider)`.
 * - 1.14 removed it and has `create(..., OutputDirectoryCreator, NamespacedHierarchicalStore)`
 *   instead.
 * - Both have `create(TestDescriptor, EngineExecutionListener, ConfigurationParameters)`.
 *
 * A direct call to the 1.12 overload fails with NoSuchMethodError on 1.14, so every test fails
 * before it runs. Instead, the overload with the most parameters whose arguments can all be taken
 * from this request's getters of the same type is used, so the copy keeps as much as possible.
 */
internal fun ExecutionRequest.withEngineExecutionListener(
  listener: EngineExecutionListener
): ExecutionRequest {
  val requestClass = ExecutionRequest::class.java
  val getters = requestClass.methods.filter { it.isPublicInstanceGetter() }
  val factories = requestClass.methods
    .filter {
      it.name == "create" &&
        Modifier.isStatic(it.modifiers) &&
        it.returnType == requestClass
    }
    .sortedByDescending { it.parameterCount }
  val failures = mutableListOf<String>()
  for (factory in factories) {
    val args = factory.parameterTypes.map { type ->
      if (type == EngineExecutionListener::class.java) {
        listener
      } else {
        val getter = getters.singleOrNull { it.returnType == type }
        if (getter == null) {
          failures += "$factory: no single getter returns ${type.name}"
          null
        } else {
          try {
            getter.invoke(this) ?: run {
              failures += "$factory: ${getter.name}() returned null"
              null
            }
          } catch (e: InvocationTargetException) {
            // For example, getStore() throws when the launcher did not configure a store.
            failures += "$factory: ${getter.name}() threw ${e.targetException}"
            null
          }
        }
      }
    }
    if (args.any { it == null }) continue
    return factory.invoke(null, *args.toTypedArray()) as ExecutionRequest
  }
  throw IllegalStateException(
    "Roborazzi could not copy the JUnit Platform ExecutionRequest with a new listener. " +
      "Tried: ${failures.joinToString("; ")}"
  )
}

private fun Method.isPublicInstanceGetter(): Boolean =
  parameterCount == 0 &&
    !Modifier.isStatic(modifiers) &&
    returnType != Void.TYPE &&
    name.startsWith("get")
