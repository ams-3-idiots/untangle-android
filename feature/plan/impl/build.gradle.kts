plugins {
    id("untangle.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.plan"
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(projects.feature.plan.api)
    implementation(projects.feature.chat.api)
    implementation(projects.feature.notice.api)
    implementation(projects.feature.settings.api)
    implementation(projects.feature.timer.api)

    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.deeplink)

    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
