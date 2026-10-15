plugins {
    id("untangle.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.todo"
}

dependencies {
    // 할 일 데이터의 정본은 Room이다(서버 sync 없음). core:network는 피드백 전송(POST report)
    // 한 경로에만 쓴다.
    implementation(projects.core.database)

    implementation(projects.core.datastore)

    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
