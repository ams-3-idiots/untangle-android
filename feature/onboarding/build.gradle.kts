plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.onboarding"
}

dependencies {
    implementation(projects.core.datastore)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
