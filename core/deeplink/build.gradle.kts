plugins {
    id("untangle.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.core.deeplink"
}

dependencies {
    api(libs.androidx.navigation3.runtime)
}
