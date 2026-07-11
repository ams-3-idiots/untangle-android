plugins {
    id("untangle.android.feature")
    // Report/feedback DTOs are @Serializable — the feature owns its own Retrofit service (#91).
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.settings"
}

dependencies {
    // Shared core deps (common/designsystem/ui/navigation/analytics) + Hilt come from the feature
    // convention plugin. Datasources (core:database / core:datastore / core:network) are called
    // directly from this module's data/ package and declared here per the module-dependency-contract
    // (features may depend on core:network directly — the same allowed cell chat/todo hold).
    //
    // settings owns an in-app report/feedback transport layer (#91): its data/remote/ will define a
    // feature-owned Retrofit service (@POST ...: Response<Dto>) built from the shared Retrofit that
    // core:network injects, with @Serializable DTOs unwrapped via checkResponse. These transport
    // coordinates are pre-declared so the feature-engineer can wire that layer without touching the
    // build foundation. core:database is intentionally NOT declared (offline persistence unneeded).
    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)
    // core:datastore — 로그아웃 시 공유 세션 스토어(SessionPreferencesDataSource)를 비운다(§3-A 로그아웃 seam).
    implementation(projects.core.datastore)
}
