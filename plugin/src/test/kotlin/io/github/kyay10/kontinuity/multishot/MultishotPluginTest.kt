package io.github.kyay10.kontinuity.multishot

import java.nio.file.Files
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.objectweb.asm.ClassReader

class MultishotPluginTest {
  @get:Rule val testProjectDir = TemporaryFolder()

  @Test
  fun `transforms compiled continuation classes`() {
    val projectDir = testProjectDir.root.toPath()
    Files.writeString(
      projectDir.resolve("settings.gradle.kts"),
      """
      pluginManagement {
        repositories {
          gradlePluginPortal()
          mavenCentral()
        }
      }
      rootProject.name = "multishot-consumer"
      """.trimIndent(),
    )
    Files.writeString(
      projectDir.resolve("build.gradle.kts"),
      """
      plugins {
        id("org.jetbrains.kotlin.jvm") version "2.4.0-RC"
        id("io.github.kyay10.kontinuity.multishot")
      }
      repositories {
        mavenCentral()
      }
      """.trimIndent(),
    )
    val sourceDir = Files.createDirectories(projectDir.resolve("src/main/kotlin/sample"))
    Files.writeString(
      sourceDir.resolve("Example.kt"),
      """
      package sample

      import kotlin.coroutines.resume
      import kotlin.coroutines.suspendCoroutine

      suspend fun suspendHere() = suspendCoroutine<Unit> { it.resume(Unit) }

      suspend fun example() {
        suspendHere()
        suspendHere()
      }
      """.trimIndent(),
    )

    val result =
      GradleRunner.create()
        .withProjectDir(projectDir.toFile())
        .withPluginClasspath()
        .withArguments("compileKotlin")
        .build()

    assertEquals(TaskOutcome.SUCCESS, result.task(":compileKotlin")?.outcome)
    val classFiles = projectDir.resolve("build/classes/kotlin/main")
    val classSuperclasses =
      Files.walk(classFiles).use { paths ->
        paths
          .filter { it.toString().endsWith(".class") }
          .map { ClassReader(Files.readAllBytes(it)).let { classReader -> "${classReader.className} -> ${classReader.superName}" } }
          .toList()
      }
    assertTrue(
      "Expected generated continuation class to use the multishot base class; found $classSuperclasses",
      classSuperclasses.any { it.endsWith(" -> kotlin/coroutines/jvm/internal/MultishotContinuationImpl") },
    )
  }
}