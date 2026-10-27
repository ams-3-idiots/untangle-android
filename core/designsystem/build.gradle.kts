plugins {
    id("untangle.android.library.compose")
}

android {
    namespace = "com.untangle.core.designsystem"

    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    api(libs.androidx.compose.material.iconsExtended)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
}
