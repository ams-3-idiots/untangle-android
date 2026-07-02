---
name: performance-measurement
description: "Untangle 성능 측정 3축(JankStats 집계 · Baseline Profile/Macrobenchmark · TTI seam)의 플레이북 정본 — jankstats-engineer가 성능 작업 전 반드시 Read. '성능 측정', 'jank', '프레임 드랍', '스크롤 버벅임', '콜드 스타트', 'baseline profile', 'macrobenchmark', '벤치마크', 'TTI', '페이지 로딩 시간', 'recomposition', '성능 개선' 요청 시 + 후속(재실행/수정/보완/추적 지점 추가) 시 반드시 사용. 경계: 단순 빌드 검증은 gradle-build-check, 화면 시각 검증은 verify-screen, 제품 이벤트 계측(logEvent)은 core:analytics(analytics-engineer) 소관 — 이 스킬은 프레임·시작 시간·로딩 시간 측정만 다룬다."
---

# Performance Measurement — 성능 측정 플레이북 정본

레퍼런스 프로젝트 AndroidArchi의 성능 측정 3축을 Untangle에 번안한 정본. **각 항목의 상태 라벨(✅ 구현됨 / ⛔ 현재 미구축 — 도입 시)을 혼동하지 마라** — 미구축 항목을 "이미 있다"고 보고하거나, 요청 없이 선제 구현하지 마라.

## 현황 요약 (실코드 확인 기준)

| 축 | 상태 | 위치 |
|---|---|---|
| JankStats per-frame logcat | ✅ 구현됨 | `app/.../di/JankStatsModule.kt` + `MainActivity` |
| core:ui Compose 확장 | ✅ 정의됨 (피처 호출부는 아직 0곳) | `core/ui/.../JankStatsExtensions.kt` |
| 집계형 JankReporter | ⛔ 미구현 (도입 시 패턴 §A-2) | — |
| Baseline Profile / Macrobenchmark | ⛔ 미구축 (도입 절차 §B) | — |
| TTI seam | ⛔ 미구축 (문서화만, §C) | — |
| Compose 컴파일러 메트릭 | ⛔ 미구성 (도입 시 §D) | — |

카탈로그(`gradle/libs.versions.toml`)의 성능 관련 별칭은 `androidx-metrics-performance`(androidx.metrics:metrics-performance 1.0.0-beta01) **하나뿐**이다. benchmark/uiautomator/profileinstaller/baselineprofile 계열은 전부 미등록.

## A. JankStats 운영 규약

### A-1. 현재 배선 (✅ 구현됨 — 재작성 금지, 확장만)

`app/src/main/java/com/untangle/app/di/JankStatsModule.kt` — `@Module @InstallIn(ActivityComponent::class)`(JankStats가 Activity 소유 `Window` 단위이므로):

```kotlin
@Provides
fun providesOnFrameListener(): JankStats.OnFrameListener =
    JankStats.OnFrameListener { frameData ->
        if (frameData.isJank) {
            Log.v("UntangleJank", frameData.toString())   // janky 프레임만 per-frame 로깅
        }
    }

@Provides fun providesWindow(activity: Activity): Window = activity.window

@Provides
fun providesJankStats(window: Window, frameListener: JankStats.OnFrameListener): JankStats =
    JankStats.createAndTrack(window, frameListener)
```

`MainActivity`(`app/src/main/java/com/untangle/app/MainActivity.kt`) — 지연 생성 + 생명주기 토글:

```kotlin
@Inject lateinit var lazyStats: dagger.Lazy<JankStats>
override fun onResume() { super.onResume(); lazyStats.get().isTrackingEnabled = true }
override fun onPause() { super.onPause(); lazyStats.get().isTrackingEnabled = false }
```

`core/ui/src/main/kotlin/com/untangle/core/ui/JankStatsExtensions.kt` — Compose 태깅 확장 4종:
- `rememberMetricsStateHolder()`: `PerformanceMetricsState.getHolderForHierarchy(LocalView.current)`
- `TrackScrollJank(scrollableState, stateName)`: `isScrollInProgress` 동안 `putState(stateName, "Scrolling=true")` / 종료 시 `removeState(stateName)`
- `TrackJank(vararg keys) { holder -> }` / `TrackDisposableJank(vararg keys) { holder -> }`

**주의: 이 확장들은 정의만 되어 있고 feature/app 어디에서도 아직 호출하지 않는다**(grep 확인). 즉시 가능한 최소 개선 = Today 리스트(feature:todo `TodoScreen`)의 스크롤 상태에 `TrackScrollJank(listState, "todo:list")` 부착. 라이브러리는 core:ui에 `api`로 선언되어 있어 피처에 transitive 노출 — 좌표 추가 불필요.

### A-2. 집계형 JankReporter (⛔ 현재 미구현 — 도입 시 권장 패턴, AndroidArchi 번안)

현재 per-frame `Log.v`는 프로덕션 수집에 부적합(프레임당 1건 = 스팸·비용). 도입 시 `OnFrameListener` 본문을 **집계기**로 교체한다:

- **Bucket 누적**: `totalFrames / jankFrames / frozenFrames / maxFrameMillis / sumFrameMillis`를 페이지 단위로 누적.
- **frozen frame 즉시 보고**: 프레임 duration ≥ **700ms**(Android Vitals frozen 기준)는 버킷과 별개로 즉시 1건 보고.
- **threshold 보고**: 표본 `totalFrames ≥ 120` **이고** `jankRatio ≥ 5%`일 때만 보고 후 버킷 reset — 정상 구간에서의 보고 스팸 방지.
- **flush 시점**: 페이지 이탈 · 스크롤 종료 · 앱 백그라운드 진입(onPause) 시 잔여 버킷 강제 보고.
- **데이터/싱크 분리**: `JankSnapshot(page, reason, totalFrames, jankFrames, frozenFrames, maxFrameMillis, ...)` 데이터 클래스 + `JankReport` sink 인터페이스. 빌드타입 `@Binds` 분리 — **debug=logcat 구현, release=원격 seam no-op**. 이는 Untangle core:analytics의 Stub(debug logcat)/Firebase(release) `@Binds` 분리와 동일 철학이다 — 같은 모양으로 만들어라.
- **페이지 태깅**: `PerformanceMetricsState`에 `putState("page", ...)`로 현재 페이지를 태깅해 jank를 귀속. Untangle의 페이지 식별자는 **NavKey 이름**(`core:navigation` `TopLevelRoutes.kt`의 `TodoRoute` / `ChatRoute`)을 쓴다. 현 위상은 one-tab + 오버레이: 백스택 목적지는 Todo뿐, Chat은 `chatOverlay: ChatRoute?` 오버레이 — 오버레이 표시 중엔 page를 `"ChatRoute"`로 태깅.
- **배치**: 집계기는 현 `JankStatsModule` 인접(app) 또는 core:ui. 원격 sink 실배선은 원격 연동 미확정이므로 no-op seam까지만 — 전송은 network-engineer와 협의.

## B. Baseline Profile / Macrobenchmark 도입 플레이북 (⛔ 현재 미구축)

> **경고: 구조 변경이다.** 신규 `:baselineprofile` 모듈 추가는 (1) `module-dependency-contract` 갱신, (2) 루트 CLAUDE.md 변경 이력 행 추가, (3) iOS parity 미러링(포팅 가이드 + iOS 저장소)이 **필수 동반**된다. 반드시 `untangle-architecture-orchestrator` 경유로 진행하라.

### B-1. 카탈로그 추가 항목 (전부 현재 미등록 → 추가 필요, gradle-architect 소관)

```toml
[versions]  # 도입 시점의 최신 안정 버전 확인 후 핀
benchmarkMacroJunit4 = "..."
uiautomator = "..."
profileinstaller = "..."
baselineprofile = "..."

[libraries]
androidx-benchmark-macro-junit4 = { group = "androidx.benchmark", name = "benchmark-macro-junit4", version.ref = "benchmarkMacroJunit4" }
androidx-uiautomator = { group = "androidx.test.uiautomator", name = "uiautomator", version.ref = "uiautomator" }
androidx-profileinstaller = { group = "androidx.profileinstaller", name = "profileinstaller", version.ref = "profileinstaller" }

[plugins]
android-test = { id = "com.android.test", version.ref = "agp" }        # agp = 기존 버전 재사용
androidx-baselineprofile = { id = "androidx.baselineprofile", version.ref = "baselineprofile" }
```

### B-2. 신규 `:baselineprofile` 모듈 (AndroidArchi 구성 번안)

`settings.gradle.kts`에 `include(":baselineprofile")` 추가 후, `baselineprofile/build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
    // + kotlin (프로젝트 컨벤션에 맞춰 built-in kotlin 확인)
}

android {
    namespace = "com.untangle.baselineprofile"
    targetProjectPath = ":app"

    testOptions.managedDevices.allDevices {
        create<com.android.build.api.dsl.ManagedVirtualDevice>("pixel6Api34") {
            device = "Pixel 6"
            apiLevel = 34
            systemImageSource = "aosp"
        }
    }
}

baselineProfile {
    managedDevices += "pixel6Api34"
    useConnectedDevices = false   // 실기기로 돌리려면 true (벤치마크 절대치는 실기기가 정확)
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.uiautomator)
    implementation(libs.junit)
}
```

### B-3. app 소비 배선

`app/build.gradle.kts`:

```kotlin
plugins { /* 기존 */ alias(libs.plugins.androidx.baselineprofile) }

android.buildTypes {
    create("benchmark") {
        initWith(getByName("release"))
        signingConfig = signingConfigs.getByName("debug")  // 이 프로젝트는 release 서명 미구성 — 필수
        isProfileable = true
        matchingFallbacks += listOf("release")
    }
}

dependencies {
    implementation(libs.androidx.profileinstaller)
    "baselineProfile"(project(":baselineprofile"))
}
```

주의: app에는 현재 `release` buildType만 커스텀되어 있다(benchmark 없음). google-services 플러그인이 적용돼 있으므로 benchmark variant에서 `google-services.json` 처리 에러가 나면 variant별 비활성화를 검토.

### B-4. BaselineProfileGenerator 템플릿 (Untangle 여정으로 번안)

대표 사용자 여정 = **앱 시작 → Today 리스트 스크롤 → FAB 탭으로 Chat 오버레이 열기**.

```kotlin
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test fun generate() = rule.collect(
        packageName = "com.untangle.app",
        includeInStartupProfile = true,
    ) {
        pressHome(); startActivityAndWait()
        // Today 리스트 스크롤 → Chat 오버레이 열기 (testTag 기반 UiAutomator 탐색)
    }
}
```

**Compose testTag 함정 2가지(반드시 명시적으로 처리):**
1. UiAutomator가 Compose 노드를 리소스 id로 찾으려면 화면에 `Modifier.testTag(...)` + 루트에 `testTagsAsResourceId = true` semantics가 필요하다. **현재 Untangle 코드에는 testTag가 한 곳도 없다**(grep 확인) — 도입 시 대상 화면에 태그부터 부여해야 한다.
2. `com.android.test` 모듈은 **타 모듈에 의존할 수 없다** → core:ui 등의 testTag 상수를 import하지 못하고 **문자열을 하드코딩 복제**하게 된다. 태그 문자열 변경 시 조용히 어긋나는 드리프트 함정 — 생성기 파일 상단에 원본 위치 주석을 남겨라.

### B-5. StartupBenchmarks 템플릿

```kotlin
@RunWith(AndroidJUnit4::class)
class StartupBenchmarks {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test fun startupWithoutProfile() = startup(CompilationMode.None())
    @Test fun startupWithProfile() =
        startup(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun startup(mode: CompilationMode) = rule.measureRepeated(
        packageName = "com.untangle.app",
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        startupMode = StartupMode.COLD,
        iterations = 10,
    ) { pressHome(); startActivityAndWait() }
}
```

None vs Partial(Require) 비교로 프로필 효과(timeToInitialDisplay 개선)를 정량화한다.

### B-6. 실행 명령

```bash
./gradlew :app:generateReleaseBaselineProfile          # 프로필 생성 → app/src/release/generated/baselineProfiles
./gradlew :baselineprofile:connectedBenchmarkAndroidTest  # 연결 기기에서 시작 벤치마크
```

에뮬레이터 벤치마크 절대치는 신뢰 불가(경고만 참고) — 비교/회귀 감지는 실기기.

## C. TTI(페이지 로딩 타임라인) seam 패턴 (⛔ 선택 도입 — 지금은 문서화만, 코드 없음)

AndroidArchi `:tti` = **순수 Kotlin JVM 모듈** 패턴:
- `TTIHelper` 인터페이스: 페이지별 start/end tracking + 타임라인 이벤트 기록 + metadata 첨부.
- `TimelineCategory`: `tti_time / view_creation / api_request_ready / api_response / image_loaded` — 페이지 로딩을 구간별로 분해.
- 페이지 정의(`TTIPage`)는 **피처가 소유**(중앙 enum 아님) — Untangle의 "도메인은 피처 소유" 원칙과 동형.
- **20s 타임아웃 강제 flush**(끝나지 않은 추적 유실 방지) + **bounce 판정**(로딩 완료 전 이탈).
- Reporter/Logger seam: Debug=println/logcat, Remote=no-op — "얇은 seam + 빌드타입 sink 교체"로 Untangle core:analytics 철학과 일치.

**도입 판단 기준**: 실사용자 로딩 성능 데이터가 필요해질 때(= 원격 연동·실데이터 로딩이 확정된 후). 현재는 로컬 Room seed뿐이라 측정할 원격 로딩이 없다 — 조기 도입 금지.
**배치 권장**: 신규 `:core:tti`(순수 Kotlin — 기존 `KotlinLibraryConventionPlugin` 재사용) 또는 core:analytics 인접. 모듈 신설이므로 §B와 동일하게 계약 갱신 + iOS parity 필수.

## D. Compose 컴파일러 메트릭 (⛔ 현재 미구성 — 도입 시)

AndroidArchi 패턴: `-Pcomposecompiler.reports=true` 프로퍼티 게이트 → `composeCompiler { reportsDestination/metricsDestination = build/compose_reports }` → stability/recomposition 리포트로 불안정 클래스·과다 recomposition 진단.

**Untangle build-logic 확인 결과: 없음**(`build-logic/convention/src/main/kotlin/com/untangle/AndroidCompose.kt`에 관련 설정 부재). 도입 시 `configureAndroidCompose`에 프로퍼티 게이트로 추가하라(항상 켜면 빌드 캐시가 오염되므로 반드시 opt-in 플래그 뒤에).

## 공통 마무리 규칙

- 코드 변경을 동반한 작업은 완료 전 `gradle-build-check` 스킬 절차로 `:app:assembleDebug` green 확인(프로젝트 불변).
- MainActivity·core:ui는 공유 파일 — jankstats-engineer 소유 범위(jank 훅·확장 파일)만 수정, 소유 경계는 에이전트 정의를 따른다.
- 카탈로그 별칭 추가는 gradle-architect, 원격 전송 sink는 network-engineer와 협의.
