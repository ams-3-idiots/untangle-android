plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.notification"
}

dependencies {
    // 알림 시각의 저장 포맷(사전순=시간순)을 만든 쪽과 같은 유틸로 "지금"을 찍는다.
    implementation(projects.core.common)

    // 예약 대상 판정의 유일한 입력 — `tasks` 행.
    implementation(projects.core.database)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
