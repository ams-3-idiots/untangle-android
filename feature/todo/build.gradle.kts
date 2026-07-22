plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.todo"
}

dependencies {
    // Shared core deps (model/common/designsystem/ui/navigation/analytics) + Hilt come from the
    // feature convention plugin (untangle.android.feature applies untangle.android.hilt), so
    // @HiltViewModel + Repository injection works with no extra plugin here.
    //
    // core:database (Room DAO=local SSOT) is a datasource consumed directly from this module's
    // data/ package — declared here per the module-dependency-contract (features may depend on
    // core:database directly and only when actually used). The Repository maps TodoEntity<->domain
    // (ACL) inside data/. TodoDao is injected via the Hilt graph provided by core:database.
    // Todo is offline-only (Room = SSOT) — no core:network / remote layer (#92).
    implementation(projects.core.database)

    // core:datastore (#141 Revisit): 공유 UserPreferencesDataSource(§3-A 진짜 공유 prefs)를 이
    // 모듈 data/ 패키지에서 소비한다 — Revisit 인사말에 쓰는 온보딩 이름(읽기 전용)과 "Revisit을
    // 마지막으로 보여준 논리 날짜"(읽기/쓰기). 실제로 쓰기 때문에만 선언한다(이미 허용된 매트릭스
    // 셀 — 위 core:database와 같은 규칙, feature:chat 선례 #129).
    implementation(projects.core.datastore)

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // mockk to fake TodoRepository/TaskDao, coroutines-test + turbine for ViewModel/UseCase Flow.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
