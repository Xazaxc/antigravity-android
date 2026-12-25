plugins {
    id("com.android.application") version "8.9.1" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
}

// Keep root Gradle build outputs out of ./build (which holds build/lib, build/phases, build/tools).
layout.buildDirectory.set(file(".gradle-build"))
