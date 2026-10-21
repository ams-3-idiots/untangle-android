plugins {
    id("untangle.android.feature.api")
}

android {
    namespace = "com.untangle.feature.plan.api"
}

dependencies {
    implementation(projects.core.deeplink)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.serialization.json)
}
