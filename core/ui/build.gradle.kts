plugins {
    id("untangle.android.library.compose")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.ui"

    // 문자열을 만드는 함수의 테스트(Robolectric)가 병합된 리소스를 읽는다.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.designsystem)

    // 아래 둘은 `api` — 이 모듈의 Compose 확장이 두 타입을 자기 public 시그니처에 올려서,
    // 소비자가 타입을 보지 못하면 호출할 수 없다.
    api(projects.core.analytics)

    api(libs.androidx.metrics.performance)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
