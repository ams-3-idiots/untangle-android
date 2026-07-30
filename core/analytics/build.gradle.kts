plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.analytics"
    buildFeatures {
        // Needed for BuildConfig.DEBUG — the Clarity log level gate (Verbose/None).
        buildConfig = true
    }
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

    // Explicit coroutines coordinate: the session recorder reads its opt-out preference
    // (a Flow seam) synchronously before initializing the SDK and observes it afterwards.
    implementation(libs.kotlinx.coroutines.android)

    // Microsoft Clarity session replay — same encapsulation rule as firebase above. The artifact
    // pulls in compose-ui transitively (it captures the composition tree), but this module's own
    // sources stay compose-free: the SDK reaches the tree itself, we only call static APIs.
    implementation(libs.clarity.compose)

    // Unit test harness [test/unit-test-harness]. TtiTracker takes its clock as a constructor
    // seam and AnalyticsParams is kept free of android.* — both test as plain JVM code, so
    // junit + truth suffice (no Robolectric).
    // mockk 은 CrashReporter seam 검증용 — FirebaseCrashlytics 는 final 클래스라 페이크를 손으로
    // 쓸 수 없다(레닥션 자체는 순수 함수라 mockk 없이 테스트된다).
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
}
