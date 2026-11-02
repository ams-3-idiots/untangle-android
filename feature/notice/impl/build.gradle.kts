plugins {
    id("untangle.android.feature")
    id("untangle.android.room")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.notice"

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(projects.feature.notice.api)

    implementation(projects.core.auth)
    implementation(projects.core.cache)
    implementation(projects.core.database)
    implementation(projects.core.deeplink)
    implementation(projects.core.network)

    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.retrofit.kotlinx.serialization)
    testImplementation(platform(libs.okhttp.bom))
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
}
