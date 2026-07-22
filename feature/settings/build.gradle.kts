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
    // settings owns an in-app report/feedback transport layer (#91) and the account-deletion call
    // (#150): its data/remote/ has feature-owned Retrofit services (@POST/@DELETE ...:
    // Response<Dto>) built from the shared Retrofit that core:network injects, with @Serializable
    // DTOs unwrapped via checkResponse.
    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)
    // core:datastore — 로그아웃 시 공유 세션 스토어(SessionPreferencesDataSource)를 비운다(§3-A 로그아웃 seam).
    // 계정 삭제(#150)는 여기에 더해 user prefs(이름·온보딩 진행)까지 비운다.
    implementation(projects.core.datastore)
    // core:database (#150) — 계정 삭제가 서버에서 성공하면 이 기기의 tasks(할 일·하위작업)도 함께
    // 지워야 한다. AccountRepositoryImpl이 TaskDao를 직접 조합한다(계약 §1.6 — 피처 Repository가
    // 로컬 datasource를 조합; 이미 허용된 매트릭스 셀 = todo/chat 선례).
    implementation(projects.core.database)

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // mockk to fake the remote seam / TaskDao / prefs datasources, coroutines-test for suspend fns.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
