// 화면 없는 피처라 `untangle.android.feature`를 쓰지 않는다 — 그 플러그인이 붙이는 Compose·
// Nav3·core:ui·designsystem·navigation·analytics가 전부 미사용 의존이 된다.
plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.feature.notification"
}

dependencies {
    // 알림 시각의 저장 포맷(사전순=시간순)을 만든 쪽과 같은 유틸로 "지금"을 찍는다.
    implementation(projects.core.common)

    // 예약 대상 판정의 입력 — `tasks` 행.
    implementation(projects.core.database)

    // 예약 대상 판정의 나머지 입력 — 리마인더 토글(꺼져 있으면 예약 대상이 없다).
    implementation(projects.core.datastore)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
