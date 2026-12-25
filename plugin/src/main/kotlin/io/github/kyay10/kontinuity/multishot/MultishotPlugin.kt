package io.github.kyay10.kontinuity.multishot

import org.gradle.api.Action
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

class MultishotPlugin : Plugin<Project> {
  override fun apply(target: Project) = with(target) {
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") { configureKotlinJvmTasks() }
    pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") { configureKotlinJvmTasks() }
  }

  private fun Project.configureKotlinJvmTasks() {
    tasks.withType(KotlinJvmCompile::class.java).configureEach { task ->
      task.doLast("multishotOptimize", Action {
        task.outputs.files.asFileTree
          .filter { it.isFile && it.name.endsWith(".class") }
          .forEach { file -> MultishotTransform.transform(file.readBytes())?.let(file::writeBytes) }
      })
    }
  }
}
