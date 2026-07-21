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

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // mockk to fake TodoRepository/TaskDao, coroutines-test + turbine for ViewModel/UseCase Flow.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
