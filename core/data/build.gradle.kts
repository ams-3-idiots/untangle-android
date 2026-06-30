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
    implementation(projects.core.database)
    implementation(libs.kotlinx.coroutines.android)
    // NOTE: core:network (TEA-236) and core:datastore are intentionally NOT
    // dependencies yet. The remote-sync boundary is a TODO seam inside
    // OfflineFirstNoteRepository; they get wired in their own tickets.
}
