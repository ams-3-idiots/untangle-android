plugins {
    id("untangle.android.library")
}

android {
    namespace = "com.untangle.core.common"
}

dependencies {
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
