plugins {
    id("untangle.android.library")
}

android {
    namespace = "com.untangle.core.common"
}

dependencies {
    // UiText.Res·Importance.labelRes의 @StringRes. core-ktx가 전이로 노출하지만, 그 전이에
    // 기대지 않도록 명시 선언(버전은 core-ktx가 이미 끌어오는 것과 동일 — 해석 결과 불변).
    implementation(libs.androidx.annotation)

    implementation(libs.kotlinx.coroutines.android)
    // MVI base의 androidx.lifecycle.ViewModel + viewModelScope. lifecycle 2.10.0 train(36 호환).
    implementation(libs.androidx.lifecycle.viewmodel)

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // coroutines-test (runTest/StandardTestDispatcher) + turbine for BaseViewModel Flow tests.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
