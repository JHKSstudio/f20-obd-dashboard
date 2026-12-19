// The Android Gradle plugin is put on the classpath only where an Android SDK exists (see
// settings.gradle.kts), so the pure Kotlin core and its tests also build on a machine without one.
buildscript {
    val hasAndroidSdk: Boolean by extra(
        System.getenv("ANDROID_HOME") != null ||
            System.getenv("ANDROID_SDK_ROOT") != null ||
            file("local.properties").takeIf { it.exists() }?.readText()?.contains("sdk.dir") == true
    )
    repositories {
        maven("https://maven.google.com")
        mavenCentral()
    }
    dependencies {
        if (hasAndroidSdk) classpath("com.android.tools.build:gradle:8.7.3")
    }
}

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.0.21" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
