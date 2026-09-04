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
        // dev에만 방출 — 테스트 키가 스토어 아티팩트(prodRelease)에 실리지 않아야 한다.
        getByName("dev") {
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
