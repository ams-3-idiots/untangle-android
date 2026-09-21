// Glance 코드가 `@Composable` 이라 Compose 컴파일러가 필요하지만 화면은 `RemoteViews` 다 —
// `untangle.android.feature` 를 쓰지 않는 것은 그 플러그인이 붙이는 Navigation 3 와 `core:ui` ·
// `core:navigation` 이 전부 미사용 의존이 되기 때문이다. `core:ui` 가 보이지 않아야 위젯에서 부를
// 수 없는 Compose UI 컴포넌트를 부르는 실수가 컴파일에서 막힌다.
plugins {
    id("untangle.android.library.compose")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.feature.widget"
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
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
