import java.util.Properties

plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

// local.properties 값은 이미 따옴표를 포함한 Kotlin 문자열 리터럴이라 buildConfigField에
// 그대로 넘긴다 — 다시 감싸면 `""..."""`로 깨진다.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val prodBaseUrlField = "\"https://api.gbstudio.kr/api/v1/\""
val baseUrlField: String = localProperties.getProperty("BASE_URL") ?: prodBaseUrlField

android {
    namespace = "com.untangle.core.network"
    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        buildConfigField("String", "BASE_URL", baseUrlField)
    }

    // prod는 스토어 빌드(prodRelease)뿐이라 local.properties의 dev 주소가 스토어에 실리지 않게 고정한다.
    productFlavors {
        getByName("prod") {
            buildConfigField("String", "BASE_URL", prodBaseUrlField)
        }
    }
}

dependencies {
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.okhttp.mockwebserver)
}
