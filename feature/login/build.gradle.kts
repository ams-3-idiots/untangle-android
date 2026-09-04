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

    buildTypes {
        // 테스트 키는 debug 빌드에만 실린다. `prodDebug`가 비활성화돼 있어 그 빌드 타입은
        // devDebug 하나다.
        getByName("debug") {
            buildConfigField("String", "TEST_KEY", testKeyField)
        }
    }
}

dependencies {
    // 토큰 수명주기는 여기서 소유하지 않는다 — 교환 결과를 넘길 TokenManager만 본다.
    implementation(projects.core.auth)

    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)

    implementation(projects.core.datastore)

    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
