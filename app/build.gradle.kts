import java.util.Properties

plugins {
    id("untangle.android.application.compose")
    id("untangle.android.hilt")
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
    alias(libs.plugins.firebase.perf)
    alias(libs.plugins.androidx.baselineprofile)
}

// 서명 자격 증명은 gitignore된 루트 local.properties에서 읽는다. 같은 파일의 BASE_URL은
// buildConfigField로 그대로 넘어가느라 *따옴표째* 저장돼 있지만 이 값들은 평문이라 따옴표를 넣으면
// 안 된다. 키스토어는 선택 사항 — 없으면 signingConfig를 만들지 않아 release가 빌드 실패 대신
// 미서명으로 나온다(다른 개발자에게는 사본이 없다).
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val uploadStoreFile = localProperties.getProperty("UNTANGLE_UPLOAD_STORE_FILE")
    ?.let { rootProject.file(it) }
    ?.takeIf { it.exists() }

android {
    // iOS와 문자 그대로 공유하는 팀 확정 식별자(reverse-DNS 아님 — 이 문자열 자체가 계약).
    // 소스 패키지는 `com.untangle.*`라 매니페스트는 컴포넌트를 namespace 상대(`.Name`)가 아니라
    // FQCN으로 적는다.
    namespace = "untangle.ai.kr"

    buildFeatures {
        buildConfig = true
    }

    // 플랫폼은 APK에 리소스가 있는 언어를 기기 목록에서 먼저 고른다. 라이브러리 번역(AndroidX의 fr 등)이
    // 남아 있으면 [fr, ja]에서 fr을 골라 영어 기본값을 띄우고, supportedAppLocale()은 ja를 골라 날짜·글꼴이
    // 어긋난다. 목록은 supportedAppLocale()과 같아야 한다. 앱별 언어 목록(localeConfig)은 이 필터를 거친
    // 리소스에서 생성한다(기본 언어는 res/resources.properties).
    androidResources {
        localeFilters += listOf("en", "ko", "ja", "de", "es")
        generateLocaleConfig = true
    }

    defaultConfig {
        applicationId = "untangle.ai.kr"
        targetSdk = 36
        // 버전 규칙의 정본은 .claude/skills/android-release/SKILL.md 다. 값은 그 스킬의 scripts/bump.sh 로만 올린다.
        versionCode = 18 // release 17 + 1
        versionName = "2.2.8" // iOS 마케팅 버전과 정렬

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (uploadStoreFile != null) {
            create("upload") {
                storeFile = uploadStoreFile
                storePassword = localProperties.getProperty("UNTANGLE_UPLOAD_STORE_PASSWORD")
                keyAlias = localProperties.getProperty("UNTANGLE_UPLOAD_KEY_ALIAS")
                keyPassword = localProperties.getProperty("UNTANGLE_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // debug는 수집이 이미 꺼져 있어(src/debug/AndroidManifest.xml) Performance 플러그인의
            // ASM 패스는 순수 빌드 비용이다 — InstrumentationScope.ALL이라 의존성 클래스까지
            // 재작성하고, 못 보는 플랫폼 제공 타입에 "corrupt stack frames" 경고를 남긴다.
            configure<com.google.firebase.perf.plugin.FirebasePerfExtension> {
                setInstrumentationEnabled(false)
            }
        }
        release {
            signingConfig = signingConfigs.findByName("upload")
            // 라이브러리별 keep 규칙은 각 아티팩트의 consumer rule로 자동 병합되므로
            // `proguard-rules.pro`엔 **아무도 제공하지 않는 것만** 둔다. 병합 결과는
            // build/outputs/mapping/release/configuration.txt에서 확인한다.
            isMinifyEnabled = true
            // Firebase는 google-services 문자열을 Resources.getIdentifier로 읽어 축소
            // 휴리스틱이 잡지 못한다 — res/raw/keep.xml이 그 문자열들을 고정한다.
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

androidComponents {
    // prod는 스토어 빌드만 산다. androidx.baselineprofile 플러그인이 만드는
    // benchmarkRelease·nonMinifiedRelease는 dev 쪽만 쓴다(:baselineprofile도 dev flavor).
    listOf("benchmarkRelease", "nonMinifiedRelease").forEach { type ->
        beforeVariants(selector().withFlavor("env", "prod").withBuildType(type)) { it.enable = false }
    }
    // release build type의 signingConfig(upload)가 flavor 지정보다 우선하므로 variant 단위로 덮는다.
    // dev 산출물은 서로 덮어 설치할 수 있어야 하므로 dev flavor 전체가 같은 키(debug)를 쓴다.
    onVariants(selector().withFlavor("env", "dev")) { variant ->
        variant.signingConfig?.setConfig(android.signingConfigs.getByName("debug"))
    }
}

baselineProfile {
    // 프로필은 dev variant에서만 생성되지만 적용 대상은 prodRelease다 — src/main으로 병합한다.
    mergeIntoMain = true
}

dependencies {
    implementation(libs.androidx.core.splashscreen)
    implementation(projects.feature.login.api)
    implementation(projects.feature.login.impl)
    implementation(projects.feature.chat.api)
    implementation(projects.feature.chat.impl)
    implementation(projects.feature.todo.api)
    implementation(projects.feature.todo.impl)
    implementation(projects.feature.settings.api)
    implementation(projects.feature.settings.impl)
    implementation(projects.feature.timer.api)
    implementation(projects.feature.timer.impl)
    implementation(projects.feature.plan.api)
    implementation(projects.feature.plan.impl)

    // 프로세스 시작 시 알림 재동기화 관찰을 켠다 — app 은 시작점만 부르고 Room 을 읽지 않는다.
    implementation(projects.feature.notification)
    implementation(projects.feature.notice.api)
    implementation(projects.feature.notice.impl)

    // 프로세스 시작 시 위젯 갱신 관찰을 켠다 — 여기서도 app 은 시작점만 부른다.
    implementation(projects.feature.widget)

    // 프로세스 시작 시 서버 동기화 신호를 켠다. `:sync` 는 피처가 아닌 별도 층이고 app 만 의존한다.
    implementation(projects.sync)

    // 루트 전용 — 하이드레이션·시작 및 세션 소실 이동·계측 신원(core:auth)과
    // 설치 유입 마커 파일(untangle_entry_point)을 core:datastore 팩토리로 만든다.
    implementation(projects.core.auth)
    implementation(projects.core.datastore)

    implementation(projects.core.analytics)
    // `@ApplicationScope` 한정자 — `ApplicationModule`이 바인딩한다.
    implementation(projects.core.common)
    implementation(projects.core.deeplink)
    implementation(projects.core.designsystem)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    // Meta 앱 설치 광고 어트리뷰션(#214). 초기화는 SDK 의 FacebookInitProvider 가 하고 구성은
    // 매니페스트 meta-data 로 준다 — 우리 코드에 com.facebook 참조는 0건이다.
    implementation(libs.facebook.core)

    implementation(libs.androidx.profileinstaller)
    // androidx.baselineprofile 플러그인이 추가하는 아티팩트 전용 configuration — :baselineprofile에
    // 대한 컴파일 의존이 아니다(그 모듈은 제품 의존 그래프 밖에 있다).
    "baselineProfile"(project(":baselineprofile"))

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.hilt.android.testing)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.lifecycle.viewmodel.compose)
    kspTest(libs.hilt.compiler)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
