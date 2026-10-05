plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.core.auth"
}

dependencies {
    implementation(projects.core.common)

    // 토큰이 나가는 곳(TokenProvider/TokenRefresher seam)과 갱신 요청이 도는 곳.
    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)

    // TODO(#548): 옛 계정 파일의 토큰을 untangle_auth로 옮기는 마이그레이션만 쓴다 — 마이그레이션과 함께 지운다.
    implementation(projects.core.datastore)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
