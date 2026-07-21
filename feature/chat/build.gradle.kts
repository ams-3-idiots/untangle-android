plugins {
    id("untangle.android.feature")
    // Report request DTOs are @Serializable — the feature owns its own Retrofit service (#91).
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.chat"
}

dependencies {
    // Shared core deps (common/designsystem/ui/navigation/analytics) + Hilt come from the feature
    // convention plugin. Datasources (core:database / core:datastore / core:network) are called
    // directly from this module's data/ package and declared here ONLY when actually used.
    //
    // core:database (Room DAO=local SSOT) is a datasource consumed directly from this module's
    // data/ package — declared here per the module-dependency-contract (features may depend on
    // core:database directly, and only when actually used; the same allowed cell feature:todo
    // uses). Chat's ChatRepository composes TodoDao to persist committed cards as TodoEntity and
    // to read the Split target/candidates; the Entity<->domain mapping (ACL) ends in data/repository/
    // so TodoEntity never leaks past it. [#84]
    implementation(projects.core.database)

    // core:network (#91 AI-response reporting + #120 AI co-planning): chat owns its data/remote/
    // layer of feature-owned Retrofit services (ChatSessionService for the four AI flows,
    // ReportService for reports) built from the shared Retrofit core:network injects and unwrapped
    // via checkResponse. Both the AI *conversation* (ai-sessions/*, #120) and reporting now talk to
    // the real backend. retrofit-core and kotlinx-serialization-json are declared directly (not
    // transitive from core:network).
    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)

    // core:datastore (#129 온보딩 이름 → 인사말 개인화): chat consumes the shared
    // UserPreferencesDataSource (진짜 공유 prefs — login이 이름을 쓰고 chat이 인사말에서 읽음,
    // 계약 §3-A) from its data/ package. Declared only because actually used (allowed matrix
    // cell — same rule as core:database above).
    implementation(projects.core.datastore)

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // mockk to fake ChatRepository/TaskDao, coroutines-test + turbine for ViewModel Flow tests.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
