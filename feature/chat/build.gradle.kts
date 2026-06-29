plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.chat"
}

dependencies {
    // The public data API (Repository). Features never touch database/datastore/network directly.
    implementation(projects.core.data)
}
