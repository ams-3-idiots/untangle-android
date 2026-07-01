plugins {
    id("untangle.android.application.compose")
    id("untangle.android.hilt")
    // Processes app/google-services.json → firebase config resource. Analytics is pulled in
    // transitively via feature → core:analytics; no direct firebase dependency is added here.
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.untangle.app"

    defaultConfig {
        applicationId = "com.untangle.app"
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

dependencies {
    // The only module that depends on features — collects the Hilt graph + UI entry points.
    implementation(projects.feature.inbox)
    implementation(projects.feature.chat)
    implementation(projects.feature.todo)

    implementation(projects.core.designsystem)
    implementation(projects.core.navigation)
    // Shared UI foundation: also api-exposes JankStats (metrics-performance), giving
    // JankStatsModule + MainActivity the JankStats type without a direct lib coordinate.
    implementation(projects.core.ui)

    // Nav3 host: the app owns the back stack + NavDisplay. core:navigation api-exposes
    // navigation3-runtime (NavKey); NavDisplay lives in navigation3-ui, added here.
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
