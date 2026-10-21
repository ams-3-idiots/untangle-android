plugins {
    id("untangle.android.library")
    id("untangle.android.room")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.database"

    // Robolectric(Room DAO 테스트)에는 병합된 Android 리소스·매니페스트가 필요하다.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(projects.core.common)
    // 할 일·집중 기록을 세션 폐기의 삭제에 등록한다.
    implementation(projects.core.cache)
    implementation(libs.kotlinx.coroutines.android)

    // Robolectric 4.14.1은 SDK <= 35만 지원하는데 compileSdk는 37이다 — Robolectric 테스트 클래스에
    // @Config(sdk = [34])를 달지 않으면 부팅 단계에서 실패한다.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
