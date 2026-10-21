import java.util.Properties

plugins {
    id("untangle.android.feature")
    alias(libs.plugins.kotlin.serialization)
}

// local.properties의 값은 이미 따옴표를 포함한 문자열 리터럴이라 buildConfigField에 그대로 넘긴다
// (다시 감싸면 `""..."""`로 깨진다).
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val testKeyField: String = localProperties.getProperty("TEST_KEY") ?: "\"\""

android {
    namespace = "com.untangle.feature.login"

    buildFeatures {
        buildConfig = true
    }

    productFlavors {
        // 키는 dev flavor에만 실린다 — prod에 달면 devRelease와 함께 스토어 빌드에도 들어간다.
        getByName("dev") {
            buildConfigField("String", "TEST_KEY", testKeyField)
        }
    }
}

dependencies {
    implementation(projects.feature.login.api)

    // 토큰 수명주기는 여기서 소유하지 않는다 — 세션 발급을 위임할 TokenManager만 본다.
    implementation(projects.core.auth)

    implementation(projects.core.network)
    implementation(libs.kotlinx.serialization.json)

    // 설명용 할 일 시드와 온보딩 완료 관찰 — tasks 행, 자기 마커 파일(untangle_onboarding), todo가 읽는 시드일.
    implementation(projects.core.database)
    implementation(projects.core.datastore)

    // Retrofit service는 dev flavor의 개발 계정 진입점 하나뿐이다.
    devImplementation(libs.retrofit.core)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.lottie.compose)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
