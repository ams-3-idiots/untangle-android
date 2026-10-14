plugins {
    id("untangle.android.library.compose")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.core.navigation"
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    api(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(projects.core.deeplink)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
