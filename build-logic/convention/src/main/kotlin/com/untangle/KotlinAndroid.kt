package com.untangle

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project

/**
 * AGP 9 uses built-in Kotlin support (no `org.jetbrains.kotlin.android` plugin), so the Kotlin jvm
 * target follows the Java `compileOptions` target compatibility.
 *
 * Its non-generic [CommonExtension] only exposes getters for `defaultConfig` / `compileOptions` /
 * `buildFeatures` — the lambda-action forms live on the concrete Library/Application extensions.
 */
internal fun Project.configureKotlinAndroid(
    commonExtension: CommonExtension,
) {
    with(commonExtension) {
        compileSdk {
            version = release(36)
        }
        defaultConfig.minSdk = 28
        compileOptions.sourceCompatibility = JavaVersion.VERSION_17
        compileOptions.targetCompatibility = JavaVersion.VERSION_17
    }
}
