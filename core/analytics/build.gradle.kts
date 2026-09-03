plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.analytics"
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.perf)

    implementation(libs.kotlinx.coroutines.android)

    // clarity-compose 는 compose-ui 를 전이 의존으로 끌어온다(SDK 가 컴포지션 트리를 직접
    // 캡처) — 이 모듈 자신의 소스는 여전히 compose-free 다.
    implementation(libs.clarity.compose)
    implementation(libs.play.installreferrer)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
}
