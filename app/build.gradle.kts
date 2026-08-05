import java.util.Properties

plugins {
    id("untangle.android.application.compose")
    id("untangle.android.hilt")
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
    // Performance Monitoring instruments only the module it is applied to (automatic app-start /
    // HTTP-request traces). Custom traces — the release TTI sink — work without this plugin.
    alias(libs.plugins.firebase.perf)
    alias(libs.plugins.androidx.baselineprofile)
}

// Credentials live in the gitignored root local.properties alongside BASE_URL / TEST_KEY — note
// those two are stored *quoted* (passed verbatim to buildConfigField) whereas these must NOT be.
// The keystore is deliberately optional: CI and other developers have no copy, so an absent file
// leaves `release` unsigned rather than failing the build.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val uploadStoreFile = localProperties.getProperty("UNTANGLE_UPLOAD_STORE_FILE")
    ?.let { rootProject.file(it) }
    ?.takeIf { it.exists() }

android {
    // Not reverse-DNS — the literal string is the identity, shared verbatim with iOS. Source
    // packages stay `com.untangle.*`, so the manifest must spell its component classes out in
    // full instead of using namespace-relative `.Name`.
    namespace = "untangle.ai.kr"

    defaultConfig {
        applicationId = "untangle.ai.kr"
        targetSdk = 36
        versionCode = 4
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (uploadStoreFile != null) {
            create("upload") {
                storeFile = uploadStoreFile
                storePassword = localProperties.getProperty("UNTANGLE_UPLOAD_STORE_PASSWORD")
                keyAlias = localProperties.getProperty("UNTANGLE_UPLOAD_KEY_ALIAS")
                keyPassword = localProperties.getProperty("UNTANGLE_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Collection is already off here (src/debug/AndroidManifest.xml), so the plugin's ASM
            // pass — which rewrites every dependency class — is pure build-time cost. It also
            // silences its unresolved-class warnings over platform types it cannot see.
            configure<com.google.firebase.perf.plugin.FirebasePerfExtension> {
                setInstrumentationEnabled(false)
            }
        }
        release {
            // findByName (not getByName): null when the keystore is absent, rather than throwing.
            signingConfig = signingConfigs.findByName("upload")
            // The library-specific keeps this app needs (kotlinx.serialization, Retrofit, Room,
            // Hilt, OkHttp, Compose, Credential Manager) ship inside those artifacts as consumer
            // rules and merge automatically — `proguard-rules.pro` only holds what nothing supplies.
            isMinifyEnabled = true
            // Firebase reads its google-services strings via Resources.getIdentifier, so
            // res/raw/keep.xml pins those rather than trusting the shrinker's heuristic.
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        // Release-representative but debug-signed on purpose: benchmarking is a local developer
        // loop, so it must not depend on the upload keystore being present.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            // Library modules (feature/core) only ship debug/release variants.
            matchingFallbacks += listOf("release")
            isDebuggable = false
            isProfileable = true
        }
    }
}

dependencies {
    implementation(projects.feature.login)
    implementation(projects.feature.onboarding)
    implementation(projects.feature.chat)
    implementation(projects.feature.todo)
    implementation(projects.feature.settings)

    implementation(projects.core.designsystem)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(libs.androidx.profileinstaller)
    // Artifact-only configuration added by the androidx.baselineprofile plugin: consumes the
    // generated profile. NOT a compile dependency — :baselineprofile stays outside the graph.
    "baselineProfile"(project(":baselineprofile"))

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
