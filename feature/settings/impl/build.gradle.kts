plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.settings"
}

dependencies {
    implementation(projects.feature.settings.api)

    // 로그아웃 = 서버 세션 폐기 + 로컬 clear. 토큰은 이 피처에 노출되지 않는다.
    implementation(projects.core.auth)

    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(projects.core.report)
    implementation(projects.core.datastore)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
