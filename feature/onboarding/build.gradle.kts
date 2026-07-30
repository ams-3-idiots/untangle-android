plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.onboarding"
}

dependencies {
    // Shared core deps (common/designsystem/ui/navigation/analytics) + Hilt come from the feature
    // convention plugin (untangle.android.feature applies untangle.android.hilt).
    //
    // core:datastore — 온보딩 이름 저장(UserPreferencesDataSource, 완료 판정 SSOT) + 로그인이
    // 남긴 이름 제안 읽기(#208).
    //
    // Onboarding is a local profile-setup slice (#129) — no core:network / core:database /
    // retrofit / serialization / credentials deps (allowed cells, intentionally unused).
    implementation(projects.core.datastore)

    // Unit test harness [test/unit-test-harness]. mockk for the prefs seam, coroutines-test for
    // the suspend read + viewModelScope.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
