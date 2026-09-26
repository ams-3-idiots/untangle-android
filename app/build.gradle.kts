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

    defaultConfig {
        applicationId = "untangle.ai.kr"
        targetSdk = 36
        // ── 버전 규칙(사용자 결정 2026-09-07) ────────────────────────────────────
        // versionCode = **스토어 최고값 + 1** · versionName = **스토어 최신값 + 0.0.1**
        //
        // 기준은 이 파일의 직전 값이 아니라 **Play 가 실제로 가진 값**이다. 둘은 갈라 있었다 —
        // 2026-09-07 실측: 이 파일은 4/"1.0" 인데 Play 프로덕션은 이미 **5(1.0.1)** 이었다.
        // 누군가 로컬에서 값을 올려 빌드·업로드하고 그 변경을 커밋하지 않았기 때문이다
        // (`git log -L` 상 versionCode 변경 커밋은 4까지뿐이다). 그래서 이 값을 손으로 올릴 땐
        // **이 파일을 보고 +1 하지 말 것** — 드리프트가 재발하면 같은 번호를 다시 쓰게 된다.
        // 스토어 실값은 Play Console 에서 확인한다.
        //
        // ⚠️ 둘 다 **되돌릴 수 없다** — Play 는 versionCode 재사용을 거부한다.
        versionCode = 11 // release 10 + 1
        versionName = "2.2.5" // iOS 마케팅 버전과 정렬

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
    implementation(projects.feature.login)
    implementation(projects.feature.chat)
    implementation(projects.feature.todo)
    implementation(projects.feature.settings)
    implementation(projects.feature.onboarding)
    implementation(projects.feature.timer)

    // 프로세스 시작 시 알림 재동기화 관찰을 켠다 — app 은 시작점만 부르고 Room 을 읽지 않는다.
    implementation(projects.feature.notification)

    // 프로세스 시작 시 위젯 갱신 관찰을 켠다 — 여기서도 app 은 시작점만 부른다.
    implementation(projects.feature.widget)

    // 서버 동기화. 시작 신호를 부르는 배선은 후속이고, 지금은 이 엣지가 모듈을 앱 빌드에 들인다 —
    // 없으면 R8 축과 Hilt 집계가 이 모듈의 `@Serializable`·`@Module` 을 한 번도 보지 못한다.
    implementation(projects.feature.sync)

    // 루트 게이트 판정 전용 — 인증 상태와 온보딩 신호를 읽는다(계약 §2 예외).
    implementation(projects.core.auth)
    implementation(projects.core.datastore)

    implementation(projects.core.analytics)
    implementation(projects.core.designsystem)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)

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
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
