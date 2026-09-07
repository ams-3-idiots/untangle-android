plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.onboarding"
}

dependencies {
    implementation(projects.core.datastore)

    // SideEffect.ExitApp이 쓰는 LocalActivity — feature convention 기본 의존에 없다.
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
