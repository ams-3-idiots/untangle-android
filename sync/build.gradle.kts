// 피처가 아니라서 `untangle.android.feature`를 쓰지 않는다 — 그 플러그인이 붙이는 Compose·
// Nav3·core:ui·designsystem·navigation이 전부 미사용 의존이 된다.
plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.sync"
}

dependencies {
    // 서버가 준 offset 시각을 Room 의 UTC 밀리초 포맷으로 정규화한다.
    implementation(projects.core.common)

    // 동기화가 읽고 쓰는 데이터 — `tasks`·`task_sync_state` 행과 일정 사본 `event`·`event_sync_state`.
    implementation(projects.core.database)

    // 구성된 Retrofit 과 `checkResponse`. `Authorization` 헤더와 401 재시도는 이쪽 인터셉터가 맡는다.
    implementation(projects.core.network)

    // 계정 식별자와 인증 상태. 토큰 문자열은 읽지 않는다.
    implementation(projects.core.auth)

    // 마지막으로 동기화한 계정과 마지막 성공 시각, 이 기기가 연결한 캘린더.
    implementation(projects.core.datastore)

    // 동기화 기록 파일을 세션 폐기의 삭제에 등록한다.
    implementation(projects.core.cache)

    // 연결한 캘린더의 회차 읽기와 변경 관찰. 쓰기는 피처가 직접 부른다.
    implementation(projects.core.calendar)

    // 앱이 전면으로 돌아오는 신호.
    implementation(libs.androidx.lifecycle.process)

    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.retrofit.kotlinx.serialization)
    testImplementation(platform(libs.okhttp.bom))
    testImplementation(libs.okhttp.core)
}
