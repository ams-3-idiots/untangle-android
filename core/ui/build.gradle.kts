plugins {
    id("untangle.android.library.compose")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.ui"
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.designsystem)

    // `api`: :app이 core:analytics를 직접 선언하지 않는데 컴포지션 루트가 LocalAnalyticsHelper를
    // 제공하려면 AnalyticsHelper 타입이 전이로 보여야 한다.
    api(projects.core.analytics)

    // `api`: JankStats/PerformanceMetricsState가 이 모듈 확장들의 시그니처에 드러난다.
    api(libs.androidx.metrics.performance)
}
