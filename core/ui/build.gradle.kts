plugins {
    id("untangle.android.library.compose")
}

android {
    namespace = "com.untangle.core.ui"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
}
