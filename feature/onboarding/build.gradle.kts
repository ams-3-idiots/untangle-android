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
    // core:datastore — 온보딩 이름 저장(UserPreferencesDataSource, 완료 판정 SSOT) + 뒤로가기
    // 로그아웃 seam 소비(공유 세션 스토어 SessionPreferencesDataSource clear — feature:settings와
    // 같은 §3-A 허용 셀; feature:login의 SessionManager가 store를 관찰해 게이트가 복귀한다).
    //
    // Onboarding is a local profile-setup slice (#129) — no core:network / core:database /
    // retrofit / serialization / credentials deps (allowed cells, intentionally unused).
    implementation(projects.core.datastore)
}
