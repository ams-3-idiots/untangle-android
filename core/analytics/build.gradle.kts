plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.analytics"
}

dependencies {
    // Firebase Analytics + Crashlytics + Performance — all encapsulated as `implementation` (not
    // api) so they stay internal details of core:analytics and never leak transitively to feature
    // modules. firebase-perf backs the release TtiReport sink (custom traces); the automatic
    // traces it also collects come from the Gradle plugin applied in :app.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.perf)

    // Unit test harness [test/unit-test-harness]. TtiTracker takes its clock as a constructor
    // seam and AnalyticsParams is kept free of android.* — both test as plain JVM code, so
    // junit + truth suffice (no Robolectric).
    // mockk 은 CrashReporter seam 검증용 — FirebaseCrashlytics 는 final 클래스라 페이크를 손으로
    // 쓸 수 없다(레닥션 자체는 순수 함수라 mockk 없이 테스트된다).
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
}
