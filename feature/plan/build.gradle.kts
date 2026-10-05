plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.plan"
}

dependencies {
    implementation(libs.androidx.activity.compose)
}
