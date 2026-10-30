plugins {
    id("untangle.android.feature.api")
}

android {
    namespace = "com.untangle.feature.notice.api"
}

dependencies {
    implementation(projects.core.deeplink)
}
