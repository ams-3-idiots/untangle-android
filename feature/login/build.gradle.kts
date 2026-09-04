plugins {
    id("untangle.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.login"
}

dependencies {
    // 토큰 수명주기는 여기서 소유하지 않는다 — 세션 발급을 위임할 TokenManager만 본다.
    implementation(projects.core.auth)

    // 에러 계약(HttpResponseException·isCommonErrorHandling)만 쓴다 — 이 피처엔 Retrofit service가 없다.
    implementation(projects.core.network)
    implementation(libs.kotlinx.serialization.json)

    implementation(projects.core.datastore)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
