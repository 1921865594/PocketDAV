plugins {
    // ACSIDE current project template baseline (2026): Gradle 9.8.2 + AGP 9.4.1.
    id("com.android.application") version "9.4.1" apply false
    // AGP 9 has built-in Kotlin support; the Compose compiler plugin pins KGP 2.4.21.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
