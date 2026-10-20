plugins {
    id("untangle.android.feature")
    id("untangle.android.room")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.chat"

    // Robolectric(Room DAO 테스트)에는 병합된 Android 리소스·매니페스트가 필요하다.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(projects.feature.chat.api)
    implementation(projects.feature.plan.api)
    implementation(projects.feature.todo.api)

    // Importance.labelRes의 @StringRes. core-ktx가 전이로 노출하지만, 그 전이에
    // 기대지 않도록 명시 선언(버전은 core-ktx가 이미 끌어오는 것과 동일 — 해석 결과 불변).
    implementation(libs.androidx.annotation)

    implementation(projects.core.database)

    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)

    // 대화 기록을 세션 폐기의 삭제에 등록한다.
    implementation(projects.core.cache)

    implementation(projects.core.speech)
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.retrofit.kotlinx.serialization)
    testImplementation(platform(libs.okhttp.bom))
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
