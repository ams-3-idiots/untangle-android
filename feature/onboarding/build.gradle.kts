plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.onboarding"
}

dependencies {
    // 이탈 로그아웃 = 설정과 같은 signOut() 경로(서버 폐기 포함).
    implementation(projects.core.auth)

    implementation(projects.core.datastore)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
