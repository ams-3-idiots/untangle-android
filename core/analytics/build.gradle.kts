import java.util.Properties

plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

// local.properties 값은 평문이다(app/build.gradle.kts 서명 자격 증명과 같은 이유) — BASE_URL과
// 달리 따옴표를 포함하지 않으므로 buildConfigField에 직접 감싸 넣는다.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val airbridgeAppToken: String? = localProperties.getProperty("AIRBRIDGE_APP_TOKEN")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.untangle.core.analytics"
    buildFeatures {
        buildConfig = true
    }

    // dev flavor에는 필드 자체가 없다 — SDK도 없는 flavor에 토큰을 실을 이유가 없다.
    productFlavors {
        getByName("prod") {
            buildConfigField("String", "AIRBRIDGE_APP_TOKEN", "\"${airbridgeAppToken.orEmpty()}\"")
            // Airbridge의 consumer rule(proguard.txt)이 자체 FCM 훅의 dontwarn을 안 실어 R8이
            // RemoteMessage 누락으로 :app:minifyProdReleaseWithR8 을 막는다 — prod에만 보정한다.
            consumerProguardFiles("consumer-rules-airbridge.pro")
        }
    }
}

// 토큰 없이 나간 스토어 빌드는 어트리뷰션이 소리 없이 사라진다 — dev는 이 SDK 자체가 없어 영향받지
// 않지만, prod release만은 preBuild에서 명확한 메시지로 막는다. AGP가 variant task를 만드는 시점은
// 이 스크립트 본문보다 늦으므로(`afterEvaluate`) `preProdReleaseBuild`는 그 뒤에야 이름으로 찾힌다.
afterEvaluate {
    tasks.named("preProdReleaseBuild") {
        doLast {
            check(airbridgeAppToken != null) {
                "AIRBRIDGE_APP_TOKEN is missing or blank in local.properties — prod release build " +
                    "refuses to ship without Airbridge attribution."
            }
        }
    }
}

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.perf)

    implementation(libs.kotlinx.coroutines.android)

    // clarity-compose 는 compose-ui 를 전이 의존으로 끌어온다(SDK 가 컴포지션 트리를 직접
    // 캡처) — 이 모듈 자신의 소스는 여전히 compose-free 다.
    // prod 한정: dev APK 에는 SDK 클래스가 실리지 않는다(세션 리플레이는 스토어 빌드만 수집).
    prodImplementation(libs.clarity.compose)
    implementation(libs.play.installreferrer)

    // Airbridge MMP 어트리뷰션. prod 한정: dev APK 에는 SDK 클래스가 실리지 않는다.
    prodImplementation(libs.airbridge.sdk)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
}
