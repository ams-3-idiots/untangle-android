plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.splash"
}

dependencies {
    implementation(projects.feature.splash.api)
    implementation(projects.feature.login.api)

    implementation(projects.core.auth)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
