import com.android.build.api.dsl.ManagedVirtualDevice

/**
 * A `com.android.test` module cannot depend on any project module, so this one sits outside the
 * product graph and is configured directly rather than through a convention plugin.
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

    // com.android.test 모듈은 대상 앱과 같은 flavor 차원을 선언해야 variant가 매칭된다.
    flavorDimensions += "env"
    productFlavors {
        create("dev") { dimension = "env" }
        create("prod") { dimension = "env" }
    }

    // aosp image (no Play Services) — the profile capture needs root access.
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

androidComponents {
    // 프로필 캡처용 aosp GMD에는 Play 서비스가 없어 Google 로그인이 불가하다 — 게이트를 넘는
    // 테스트 로그인은 dev flavor에만 있으므로 prod에서는 생성기를 돌릴 수 없다.
    beforeVariants(selector().withFlavor("env", "prod")) { it.enable = false }
}

dependencies {
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.junit)
}
