// Glance 코드가 `@Composable` 이라 Compose **컴파일러**가 필요하지만, 그리는 것은 `RemoteViews` 라
// Compose UI 런타임은 한 줄도 쓰지 않는다. 그래서 컴파일러 플러그인만 직접 붙이고
// `untangle.android.library.compose` 는 쓰지 않는다 — 그 규약이 붙이는 compose-ui 와 Material3 가
// 미사용 의존일 뿐 아니라, 클래스패스에 있으면 위젯에서 부를 수 없는 컴포넌트를 부르는 실수가
// 컴파일에서 막히지 않는다(그 실수는 빌드가 아니라 홈 화면에서 위젯이 안 그려지는 것으로 드러난다).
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

    // 리시버 클래스와 appwidget-provider 메타데이터를 실제 병합 매니페스트에서 검증한다.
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

    implementation(libs.androidx.glance.appwidget)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
