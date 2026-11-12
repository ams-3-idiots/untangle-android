plugins {
    id("untangle.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.plan"
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(projects.feature.plan.api)
    implementation(projects.feature.chat.api)
    implementation(projects.feature.notice.api)
    implementation(projects.feature.settings.api)
    implementation(projects.feature.timer.api)

    implementation(projects.core.database)
    // 캘린더 일정 블록을 끌어 놓으면 기기 캘린더에 쓴다. 일정 표시는 core:database의 사본 표를 읽는다.
    implementation(projects.core.calendar)
    implementation(projects.core.datastore)
    // 계정 수명 prefs 파일을 세션 폐기의 삭제에 등록한다.
    implementation(projects.core.cache)
    implementation(projects.core.deeplink)

    implementation(libs.androidx.activity.compose)
    implementation(libs.reorderable)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
