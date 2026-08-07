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

    // 토큰의 영속 사본.
    implementation(projects.core.datastore)

    // 세션이 바뀌는 유일한 지점이라 계측 신원도 여기서 맞춘다.
    implementation(projects.core.analytics)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
