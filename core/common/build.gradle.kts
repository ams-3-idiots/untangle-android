plugins {
    id("untangle.android.library")
}

android {
    namespace = "com.untangle.core.common"
}

dependencies {
    implementation(projects.core.model)
    implementation(libs.kotlinx.coroutines.android)
    // MVI base의 androidx.lifecycle.ViewModel + viewModelScope. lifecycle 2.10.0 train(36 호환).
    implementation(libs.androidx.lifecycle.viewmodel)
}
