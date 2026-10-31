plugins {
    id("untangle.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.todo"
}

dependencies {
    implementation(projects.feature.todo.api)
    implementation(projects.feature.chat.api)
    implementation(projects.feature.notice.api)
    implementation(projects.feature.settings.api)
    implementation(projects.feature.timer.api)

    // 할 일 데이터의 정본은 Room이다(서버 sync 없음). core:network는 피드백 전송(POST report)
    // 한 경로에만 쓴다.
    implementation(projects.core.database)

    implementation(projects.core.datastore)
    implementation(projects.core.deeplink)
    // 계정 수명 prefs 파일을 세션 폐기의 삭제에 등록한다.
    implementation(projects.core.cache)

    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.activity.compose)
    implementation(libs.reorderable)
    implementation(libs.play.review)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
}
