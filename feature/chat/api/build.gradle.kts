plugins {
    id("untangle.android.feature.api")
}

android {
    namespace = "com.untangle.feature.chat.api"
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.serialization.json)
}
