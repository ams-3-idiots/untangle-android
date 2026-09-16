plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.timer"
}

dependencies {
    implementation(projects.core.database)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
