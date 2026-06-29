plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.data"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.datastore)
    implementation(projects.core.database)
    implementation(projects.core.network)
}
