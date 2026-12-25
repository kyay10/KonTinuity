import org.gradle.plugin.compatibility.compatibility
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  kotlin("jvm") version "2.4.0-RC"
  `java-gradle-plugin`
  id("com.gradle.plugin-publish") version "2.2.1"
}

group = "io.github.kyay10"

version = "0.1"

repositories {
  mavenCentral()
}

dependencies {
  implementation("org.ow2.asm:asm:9.11.1")
  implementation("org.ow2.asm:asm-tree:9.11.1")
  compileOnly(kotlin("gradle-plugin-api"))
  testImplementation(kotlin("test-junit"))
  testImplementation(gradleTestKit())
  testImplementation("junit:junit:4.13.2")
}

gradlePlugin {
  website = "https://github.com/kyay10/kontinuity"
  vcsUrl = "https://github.com/kyay10/kontinuity.git"
  plugins {
    create("multishot") {
      id = "io.github.kyay10.kontinuity"
      implementationClass = "io.github.kyay10.kontinuity.multishot.MultishotPlugin"
      displayName = "KonTinuity Multishot Gradle Plugin"
      description =
        "Transforms Kotlin/JVM continuation classes, allowing them to be cloned. This is used by the KonTinuity library for implementing multishot continuations"
      tags.set(listOf("kotlin", "coroutines", "multishot", "continuations"))
      compatibility {
        features {
          configurationCache = false
          isolatedProjects = false
        }
      }
    }
  }
}

tasks.test {
  useJUnit()
}

kotlin {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_17)
  }
}

java {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
}
