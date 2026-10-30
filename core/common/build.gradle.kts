plugins {
    id("untangle.android.library")
}

android {
    namespace = "com.untangle.core.common"
}

dependencies {
    // UiText.Res의 @StringRes. core-ktx가 전이로 노출하지만, 그 전이에
    // 기대지 않도록 명시 선언(버전은 core-ktx가 이미 끌어오는 것과 동일 — 해석 결과 불변).
    implementation(libs.androidx.annotation)
    // @ApplicationScope 한정자만 쓴다 — Hilt는 붙이지 않는다.
    implementation(libs.javax.inject)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.viewmodel)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
