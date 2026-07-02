import com.android.build.api.dsl.ManagedVirtualDevice

/**
 * Baseline Profile / Macrobenchmark instrumentation module [TEA-252].
 *
 * com.android.test module that instruments :app (targetProjectPath) — it sits OUTSIDE the
 * product dependency graph (app → feature → core): app does not depend on this module, and
 * this module cannot depend on any project module (com.android.test constraint), so feature/
 * core must never reference it. Configured directly (no convention plugin — single module,
 * YAGNI; mirrors the AndroidArchi reference setup).
 *
 * AGP 9 built-in Kotlin applies here too — no separate kotlin plugin needed for the
 * benchmark/generator test classes (added by a follow-up task).
 */
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "com.untangle.baselineprofile"

    compileSdk {
        version = release(36)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"

    // Gradle Managed Device used for headless baseline profile generation (aosp image =
    // no Play Services, required for the profile capture's root access).
    testOptions.managedDevices.allDevices {
        create<ManagedVirtualDevice>("pixel6Api34") {
            device = "Pixel 6"
            apiLevel = 34
            systemImageSource = "aosp"
        }
    }
}

baselineProfile {
    managedDevices += "pixel6Api34"
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.junit)
}
