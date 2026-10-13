plugins {
    id("untangle.android.library")
}

android {
    namespace = "com.untangle.core.deeplink"
}

dependencies {
    api(libs.androidx.navigation3.runtime)
}
