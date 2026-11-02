// 화면 없는 피처라 `untangle.android.feature`를 쓰지 않는다 — 그 플러그인이 붙이는 Compose·
// Nav3·core:ui·designsystem·navigation·analytics가 전부 미사용 의존이 된다.
plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.notification"

    // Robolectric(알람 예약·수신 테스트)에는 병합된 Android 리소스·매니페스트가 필요하다.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    // 알림 시각의 저장 포맷(사전순=시간순)을 만든 쪽과 같은 유틸로 "지금"을 찍는다.
    implementation(projects.core.common)

    // 예약 대상 판정의 입력 — `tasks` 행.
    implementation(projects.core.database)

    // 게시·탭 계측 이벤트 둘(`ReminderAnalytics`)을 이 모듈이 소유한다.
    implementation(projects.core.analytics)

    // 예약 대상 판정의 나머지 입력 — 리마인더 토글(꺼져 있으면 예약 대상이 없다).
    implementation(projects.core.datastore)

    // 알림 탭 링크를 만든다(PlanLinks).
    implementation(projects.core.deeplink)

    // FCM 토큰 등록 — `PushRegistration`이 사용자 id를 관찰하고 피처 소유 service로 서버에 올린다.
    implementation(projects.core.auth)
    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)

    // 푸시 SDK는 이 모듈만 링크한다 — Firebase를 core:analytics 안에 가두는 캡슐화의 유일한 예외.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(libs.kotlinx.coroutines.android)

    // 전면 진입마다 설치 등록을 다시 보낸다(OS 권한·채널·빌드 변경을 따라잡는다).
    implementation(libs.androidx.lifecycle.process)

    // Robolectric 4.14.1은 SDK <= 35만 지원하는데 compileSdk는 37이다 — Robolectric 테스트 클래스에
    // @Config(sdk = [34])를 달지 않으면 부팅 단계에서 실패한다.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.retrofit.kotlinx.serialization)
    testImplementation(platform(libs.okhttp.bom))
    testImplementation(libs.okhttp.mockwebserver)
}
