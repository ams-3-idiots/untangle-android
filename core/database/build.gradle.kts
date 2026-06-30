plugins {
    id("untangle.android.library")
    id("untangle.android.room")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.database"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    // Flow-returning DAO reads.
    implementation(libs.kotlinx.coroutines.android)
}
