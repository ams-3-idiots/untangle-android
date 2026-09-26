plugins {
    id("untangle.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.todo"
}

dependencies {
    // Importance.labelRes의 @StringRes. core-ktx가 전이로 노출하지만, 그 전이에
    // 기대지 않도록 명시 선언(버전은 core-ktx가 이미 끌어오는 것과 동일 — 해석 결과 불변).
    implementation(libs.androidx.annotation)

    // 할 일 데이터의 정본은 Room이다(서버 sync 없음). core:network는 피드백 전송(POST report)
    // 한 경로에만 쓴다.
    implementation(projects.core.database)

    implementation(projects.core.datastore)

    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
