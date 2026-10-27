// Glance 코드가 `@Composable` 이라 Compose **컴파일러**가 필요하지만, 그리는 것은 `RemoteViews` 라
// Compose UI 컴포넌트는 하나도 쓰지 않는다. 그래서 컴파일러 플러그인만 직접 붙이고
// `untangle.android.library.compose` 는 쓰지 않는다 — 그 규약이 붙이는 Material3 가 클래스패스에
// 있으면 위젯에서 부를 수 없는 컴포넌트를 부르는 실수가 컴파일에서 막히지 않고, 그 실수는 빌드가
// 아니라 홈 화면에서 위젯이 안 그려지는 것으로 드러난다.
plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.untangle.feature.widget"

    buildFeatures {
        compose = true
    }

    // Robolectric의 12시간 표기와 리시버 메타데이터 검증에는 병합 리소스·매니페스트가 필요하다.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    // 논리적 오늘(`logicalTodayKey`) — 위젯이 자기 날짜 계산을 따로 갖지 않는다.
    implementation(projects.core.common)

    // 목록의 유일한 입력 — `tasks` 행.
    implementation(projects.core.database)

    // 색과 `+` 글리프의 정본. 값을 이 모듈에 다시 적지 않는다. 위젯 화면은 여기서 R과 색 값만 쓴다.
    implementation(projects.core.designsystem)

    // 위젯 이벤트 넷을 이 모듈이 소유한다(`WidgetAnalytics`).
    implementation(projects.core.analytics)

    // `untangle_widget` — 옛 `widget_count` 사용자 속성을 비운 사실을 남긴다.
    implementation(projects.core.datastore)

    // 위젯 진입 링크(PlanLinks)와 위젯 종류 목록(WidgetKind).
    implementation(projects.core.deeplink)

    implementation(libs.androidx.glance.appwidget)
    // Glance 가 전이로 끌어오는 2.7.1 을 올린다 — 그 버전은 release 축소 뒤 위젯을 못 그린다(카탈로그 주석).
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)

    // `core:designsystem` 이 아이콘 세트를 `api` 로 노출하는데 그 좌표엔 버전이 없다(Compose BOM 이
    // 잡는다) — 이 모듈이 Compose UI 를 쓰지 않아도 BOM 이 없으면 그 전이 좌표가 해석되지 않는다.
    implementation(platform(libs.androidx.compose.bom))

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    // Robolectric 4.14.1은 SDK <= 35만 지원하는데 compileSdk는 37이다 — Robolectric 테스트 클래스에
    // @Config(sdk = [34])를 달지 않으면 부팅 단계에서 실패한다.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
