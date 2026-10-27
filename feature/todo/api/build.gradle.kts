plugins {
    id("untangle.android.feature.api")
}

android {
    namespace = "com.untangle.feature.todo.api"
}

dependencies {
    implementation(projects.core.deeplink)
}
