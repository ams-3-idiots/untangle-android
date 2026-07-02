---
name: performance-measurement
description: "Untangle 성능 측정 3축(JankStats 집계 · Baseline Profile/Macrobenchmark · TTI seam)의 플레이북 정본 — jankstats-engineer가 성능 작업 전 반드시 Read. '성능 측정', 'jank', '프레임 드랍', '스크롤 버벅임', '콜드 스타트', 'baseline profile', 'macrobenchmark', '벤치마크', 'TTI', '페이지 로딩 시간', 'recomposition', '성능 개선' 요청 시 + 후속(재실행/수정/보완/추적 지점 추가) 시 반드시 사용. 경계: 단순 빌드 검증은 gradle-build-check, 화면 시각 검증은 verify-screen, 제품 이벤트 계측(logEvent)은 core:analytics(analytics-engineer) 소관 — 이 스킬은 프레임·시작 시간·로딩 시간 측정만 다룬다."
---

# Performance Measurement — 성능 측정 플레이북 정본

레퍼런스 프로젝트 AndroidArchi의 성능 측정 3축을 Untangle에 번안한 정본. **각 항목의 상태 라벨(✅ 구현됨 / ⛔ 현재 미구축 — 도입 시)을 혼동하지 마라** — 미구축 항목을 "이미 있다"고 보고하거나, 요청 없이 선제 구현하지 마라.

## 현황 요약 (실코드 확인 기준)

| 축 | 상태 | 위치 |
|---|---|---|
| JankStats 프레임 수집 | ✅ 구현됨 — per-frame logcat을 **집계형으로 대체**(TEA-251) | `app/.../di/JankStatsModule.kt`(리스너→reporter) + `MainActivity`(토글·onStop flush) |
| core:ui Compose 확장 | ✅ 배선됨 — `TrackScrollJank`(feature:todo `TodoScreen` "todo:list") · `TrackPageJank`(app `UntangleApp` 백스택 top + Chat 오버레이) | `core/ui/.../JankStatsExtensions.kt` |
| 집계형 JankReporter | ✅ 구현됨 (§A-2, TEA-251) | `core/ui/.../jank/`(`JankReporter`·`JankSnapshot`·`JankReport`·Debug/Release sink·`LocalJankReporter`) |
| Baseline Profile / Macrobenchmark | ✅ 구축됨 [TEA-252] (§B) | `:baselineprofile` + app `benchmark` buildType + testTag 4종 |
| TTI seam | ⛔ **도입 보류 — 사용자 결정(2026-07-02), 재논의 전 구현 금지** (§C) | — |
| Compose 컴파일러 메트릭 | ⛔ 미구성 (도입 시 §D) | — |

카탈로그(`gradle/libs.versions.toml`)의 성능 관련 별칭: `androidx-metrics-performance`(androidx.metrics:metrics-performance 1.0.0-beta01) + [TEA-252]로 등록된 benchmark 계열(`androidx-benchmark-macro-junit4`·`androidx-test-uiautomator`·`androidx-profileinstaller`·`androidx-test-runner`, 플러그인 `android-test`·`androidx-baselineprofile`) — 버전 근거는 §B-2.

## A. JankStats 운영 규약

### A-1. 현재 배선 (✅ 구현됨 — 재작성 금지, 확장만)

`app/src/main/java/com/untangle/app/di/JankStatsModule.kt` — `@Module @InstallIn(ActivityComponent::class)`(JankStats가 Activity 소유 `Window` 단위이므로). **TEA-251부터 리스너 본문은 per-frame 로깅이 아니라 집계기 위임이다:**

```kotlin
@Provides
fun providesOnFrameListener(jankReporter: JankReporter): JankStats.OnFrameListener =
    JankStats.OnFrameListener { frameData -> jankReporter.onFrame(frameData) }  // 매 프레임 → 버킷 누적

@Provides fun providesWindow(activity: Activity): Window = activity.window

@Provides
fun providesJankStats(window: Window, frameListener: JankStats.OnFrameListener): JankStats =
    JankStats.createAndTrack(window, frameListener)
```

`MainActivity`(`app/src/main/java/com/untangle/app/MainActivity.kt`) — 지연 생성 + 생명주기 토글 + 백그라운드 flush + CompositionLocal 제공:

```kotlin
@Inject lateinit var lazyStats: dagger.Lazy<JankStats>
@Inject lateinit var jankReporter: JankReporter
override fun onResume() { super.onResume(); lazyStats.get().isTrackingEnabled = true }
override fun onPause() { super.onPause(); lazyStats.get().isTrackingEnabled = false }
override fun onStop() { super.onStop(); jankReporter.onAppBackground() }  // 잔여 버킷 강제 flush
// setContent { CompositionLocalProvider(LocalJankReporter provides jankReporter) { ... } }
```

`core/ui/src/main/kotlin/com/untangle/core/ui/JankStatsExtensions.kt` — Compose 태깅 확장 5종:
- `rememberMetricsStateHolder()`: `PerformanceMetricsState.getHolderForHierarchy(LocalView.current)`
- `TrackScrollJank(scrollableState, stateName)`: `isScrollInProgress` 동안 `putState(stateName, "Scrolling=true")` / 종료 시 `removeState(stateName)` + **reporter의 `onScrollStart`/`onScrollEnd` 호출**(초기 false 방출은 flush를 유발하지 않음)
- `TrackPageJank(pageName)`: `putState("page", pageName)` + `DisposableEffect`로 reporter `onPageEnter`/`onPageExit` 훅 (TEA-251 신설)
- `TrackJank(vararg keys) { holder -> }` / `TrackDisposableJank(vararg keys) { holder -> }`

**호출부(실배선, TEA-251):** feature:todo `TodoScreen`이 `rememberLazyListState()` + `TrackScrollJank(listState, "todo:list")`, app `UntangleApp()`이 백스택 top NavKey 이름으로 `TrackPageJank` + Chat 오버레이(`ModalBottomSheet` 내부)에서 `TrackPageJank("ChatRoute")`. 라이브러리는 core:ui에 `api`로 선언되어 있어 피처에 transitive 노출 — 좌표 추가 불필요. (오버레이 시트는 **별도 window**라 시트 내부 `putState`는 Activity JankStats에 안 잡히지만, reporter의 페이지 스택이 귀속을 담당하므로 무해 — `TrackPageJank` KDoc 참조.)

### A-2. 집계형 JankReporter (✅ 구현됨 — TEA-251, AndroidArchi 번안)

per-frame `Log.v`(프레임당 1건 = 스팸·비용)를 **집계기**로 교체 완료. 구현 위치: `core/ui/src/main/kotlin/com/untangle/core/ui/jank/`.

- **Bucket 누적** (`JankReporter`, `@Singleton`): `totalFrames / jankFrames / frozenFrames / maxFrameDurationNanos / sumFrameDurationNanos` + janky 프레임의 states 태그(`"key=value"`→건수). 프레임은 JankStats 전용 스레드, 훅은 main 스레드에서 오므로 전 메서드 `@Synchronized`.
- **frozen frame 즉시 보고**: 프레임 duration ≥ **700ms**(Android Vitals frozen 기준)는 버킷과 별개로 즉시 1건(단일 프레임 스냅샷, reason=`FROZEN_FRAME`) 보고 — 버킷은 계속 누적.
- **threshold 보고**: 표본 `totalFrames ≥ 120` **이고** `jankRatio ≥ 5%`일 때만 보고(reason=`THRESHOLD_EXCEEDED`) 후 버킷 reset — 정상 구간에서의 보고 스팸 방지.
- **flush 시점**: `onPageEnter`(이전 페이지 잔여 안전망)/`onPageExit`(reason=`PAGE_EXIT`) · `onScrollStart`(스크롤 전 idle 구간 절단, reason=`PAGE_EXIT`)/`onScrollEnd`(reason=`SCROLL_END`) · `onAppBackground`(**MainActivity `onStop`**, reason=`BACKGROUND`) 시 잔여 버킷 강제 보고. idle 절단과 실제 페이지 이탈은 states 맵(스크롤 태그 유무)으로 구분.
- **데이터/싱크 분리**: `JankSnapshot(page, reason, totalFrames, jankFrames, frozenFrames, maxFrameDurationMs, sumFrameDurationMs, states)` + 파생 `jankRatio`/`avgFrameDurationMs` — sink는 `JankReport` 인터페이스. 빌드타입 `@Binds` 분리(core:analytics의 Stub/Firebase 분리와 동일 모양): impls는 `src/main`(`DebugJankReport`=Log.d `"UntangleJank"` 한 줄 요약 / `ReleaseJankReport`=no-op seam·원격 전송 TODO), `@Binds` `JankReportModule`은 `src/debug`·`src/release` 소스셋에 미러로만 존재.
- **페이지 태깅**: `TrackPageJank`가 `putState("page", <NavKey 이름>)` + reporter 페이지 스택 유지. 페이지 식별자는 **NavKey 이름**(`TodoRoute`/`ChatRoute`). one-tab + 오버레이 위상: 오버레이 표시 중엔 `"ChatRoute"`가 스택 top → dismiss 시 자동으로 밑 페이지로 복귀(재-enter 불필요).
- **배치(결정)**: core:ui `jank/` 패키지 — jank 확장·metrics-performance `api` 노출을 이미 core:ui가 소유하고, 확장(`TrackScrollJank`)이 reporter를 직접 불러야 하므로(app 배치면 core:ui가 app 타입을 못 봄) core:ui에 `untangle.android.hilt`를 적용해 배치. Compose 쪽 접근은 `LocalJankReporter`(CompositionLocal, 기본값=no-op sink reporter — 프리뷰/테스트 안전). 원격 sink 실배선은 원격 연동 미확정이므로 no-op seam까지만 — 전송은 network-engineer와 협의.

## B. Baseline Profile / Macrobenchmark (✅ 구축됨 [TEA-252] — 재작성 금지, 여정·태그 확장만)

### B-1. 구성 요소 (실코드 경로)

| 요소 | 위치 |
|---|---|
| 계측 모듈 | `baselineprofile/build.gradle.kts` — `com.android.test` + `androidx.baselineprofile`, `targetProjectPath = ":app"`. **제품 의존성 그래프 밖**(app이 이 모듈에 의존하지 않고, 이 모듈은 어떤 프로젝트 모듈에도 의존 불가) |
| 프로필 생성기 | `baselineprofile/src/main/kotlin/com/untangle/baselineprofile/BaselineProfileGenerator.kt` |
| 시작 벤치마크 | `baselineprofile/src/main/kotlin/com/untangle/baselineprofile/StartupBenchmarks.kt` |
| app 소비 배선 | `app/build.gradle.kts` — `androidx.baselineprofile` 플러그인 + `benchmark` buildType(release initWith·**debug 서명**(release 서명 미구성)·`isProfileable=true`·`matchingFallbacks=["release"]`) + `profileinstaller` + `"baselineProfile"(project(":baselineprofile"))`(artifact-only 구성) |
| GMD | `pixel6Api34` — Pixel 6 · API 34 · **aosp 이미지**(프로필 캡처의 root 접근에 Play Services 없는 이미지 필수) |

**소스셋 주의**: `com.android.test` 모듈은 테스트 클래스가 **`src/main/kotlin`**에 있다(androidTest 아님). Kotlin은 AGP 9 built-in — 별도 kotlin 플러그인 없음. 또한 이 모듈은 `androidx.test.ext:junit` 미의존 — 테스트 클래스에 `@RunWith(AndroidJUnit4::class)`를 **붙이지 않는다**(AndroidJUnitRunner가 순수 JUnit4 클래스를 기본 러너로 실행).

### B-2. 버전 선택 근거 (카탈로그 핀)

`benchmark = "1.5.0-alpha07"` — `androidx.baselineprofile` gradle 플러그인과 `benchmark-macro-junit4`를 **한 버전으로 동시 핀**. 안정판 **benchmark 1.4.x는 AGP 9.1.1과 비호환**이라 1.5.0-alpha 계열이 강제된 선택이다(AGP 9 지원은 1.5.0-alpha부터). AGP를 올리거나 benchmark 안정판이 AGP 9을 지원하게 되면 핀을 재검토하라. `uiautomator = 2.3.0` 선언은 benchmark의 transitive로 2.4.0-beta02로 상향 해석된다(정상).

### B-3. testTag 계측 4종 (드리프트 주의 — 하드코딩 복제 계약)

| 태그 | 원본 (상수) | 부착 지점 |
|---|---|---|
| `today_list` | `TODAY_LIST_TEST_TAG` — `feature/todo/.../presentation/TodoScreen.kt` | Today LazyColumn |
| `todo_item` | `TODO_ITEM_TEST_TAG` — 〃 | `TodoRow` 호출부 modifier |
| `chat_fab` | `CHAT_FAB_TEST_TAG` — 〃 | `UntangleFab` 호출부 modifier |
| `chat_sheet` | `CHAT_SHEET_TEST_TAG` — `app/.../MainActivity.kt` | Chat `ModalBottomSheet` modifier |

- **루트 플래그 2곳**: `MainActivity`의 루트 `Surface`에 `Modifier.semantics { testTagsAsResourceId = true }` + Chat `ModalBottomSheet`에도 재설정(시트는 **별도 window**라 메인 루트의 플래그가 닿지 않는다).
- UiAutomator 탐색은 **단일 인자 `By.res(tag)`**(`pkg:id/name` 오버로드 아님) — testTagsAsResourceId 경유 시 raw 태그 문자열이 곧 리소스 이름.
- **드리프트 함정**: `com.android.test`는 타 모듈 의존 불가 → `BaselineProfileGenerator.kt`의 companion 상수는 위 원본의 **문자열 하드코딩 복제**다. 태그 변경 시 양쪽 동시 수정(원본·복제 양쪽에 상호 참조 주석 있음).

### B-4. 프로필 여정 (BaselineProfileGenerator — 구현됨)

`rule.collect(packageName = "com.untangle.app", includeInStartupProfile = true)`:
cold start → `today_list` 대기(`Until.hasObject`, 10s) → 리스트 fling DOWN 3회(`By.scrollable(true)` **null-safe** — seed 데이터가 작아 스크롤 불가면 no-op 스킵, `gestureMargin = displayWidth/5`) → `chat_fab` 클릭 → `chat_sheet` 대기 → back으로 시트 닫기(반복 iteration 상태 동일화). 상수(패키지/태그/타임아웃/횟수)는 companion object.

### B-5. 시작 벤치마크 (StartupBenchmarks — 구현됨)

`startupCompilationNone()` = `CompilationMode.None()` vs `startupCompilationBaselineProfile()` = `CompilationMode.Partial(BaselineProfileMode.Require)`(프로필 없으면 조용히 오염된 측정 대신 **실패**). `StartupTimingMetric` · `StartupMode.COLD` · iterations 10 · setupBlock `pressHome()`. 두 모드의 `timeToInitialDisplay` 비교 = 프로필 효과 정량화.

### B-6. 실행 명령

```bash
./gradlew :app:generateReleaseBaselineProfile             # GMD(pixel6Api34)에서 프로필 생성 → app/src/release/generated/baselineProfiles
./gradlew :baselineprofile:connectedBenchmarkAndroidTest  # 연결 기기에서 시작 벤치마크 (useConnectedDevices=true)
./gradlew :baselineprofile:assemble                       # 벤치마크 클래스 컴파일만 검증 (기기 불필요)
```

- GMD 최초 실행은 aosp 시스템 이미지 다운로드가 필요하다(대용량·장시간) — CI/로컬 환경 준비 없이 트리거하지 마라.
- 에뮬레이터 벤치마크 절대치는 신뢰 불가(경고만 참고) — 비교/회귀 감지는 실기기.
- google-services 플러그인이 app에 적용돼 있다 — benchmark/nonMinifiedRelease variant에서 `google-services.json` 처리 에러가 나면 variant별 비활성화를 검토(현재는 문제 없음).

## C. TTI(페이지 로딩 타임라인) seam 패턴 (⛔ 도입 보류 — 사용자 결정(2026-07-02), **재논의 전 구현 금지**)

> **상태: 도입 보류.** 2026-07-02 사용자 결정으로 보류 확정 — 사용자와 재논의해 보류가 해제되기 전에는 어떤 형태로도 구현하지 마라(문서화만 유지).

AndroidArchi `:tti` = **순수 Kotlin JVM 모듈** 패턴:
- `TTIHelper` 인터페이스: 페이지별 start/end tracking + 타임라인 이벤트 기록 + metadata 첨부.
- `TimelineCategory`: `tti_time / view_creation / api_request_ready / api_response / image_loaded` — 페이지 로딩을 구간별로 분해.
- 페이지 정의(`TTIPage`)는 **피처가 소유**(중앙 enum 아님) — Untangle의 "도메인은 피처 소유" 원칙과 동형.
- **20s 타임아웃 강제 flush**(끝나지 않은 추적 유실 방지) + **bounce 판정**(로딩 완료 전 이탈).
- Reporter/Logger seam: Debug=println/logcat, Remote=no-op — "얇은 seam + 빌드타입 sink 교체"로 Untangle core:analytics 철학과 일치.

**도입 판단 기준**: 실사용자 로딩 성능 데이터가 필요해질 때(= 원격 연동·실데이터 로딩이 확정된 후). 현재는 로컬 Room seed뿐이라 측정할 원격 로딩이 없다 — 조기 도입 금지. **또한 위 보류 결정(2026-07-02)에 따라, 조건이 충족되더라도 사용자 재논의 없이는 착수하지 않는다.**
**배치 권장**: 신규 `:core:tti`(순수 Kotlin — 기존 `KotlinLibraryConventionPlugin` 재사용) 또는 core:analytics 인접. 모듈 신설이므로 §B와 동일하게 계약 갱신 + iOS parity 필수.

## D. Compose 컴파일러 메트릭 (⛔ 현재 미구성 — 도입 시)

AndroidArchi 패턴: `-Pcomposecompiler.reports=true` 프로퍼티 게이트 → `composeCompiler { reportsDestination/metricsDestination = build/compose_reports }` → stability/recomposition 리포트로 불안정 클래스·과다 recomposition 진단.

**Untangle build-logic 확인 결과: 없음**(`build-logic/convention/src/main/kotlin/com/untangle/AndroidCompose.kt`에 관련 설정 부재). 도입 시 `configureAndroidCompose`에 프로퍼티 게이트로 추가하라(항상 켜면 빌드 캐시가 오염되므로 반드시 opt-in 플래그 뒤에).

## 공통 마무리 규칙

- 코드 변경을 동반한 작업은 완료 전 `gradle-build-check` 스킬 절차로 `:app:assembleDebug` green 확인(프로젝트 불변).
- MainActivity·core:ui는 공유 파일 — jankstats-engineer 소유 범위(jank 훅·확장 파일)만 수정, 소유 경계는 에이전트 정의를 따른다.
- 카탈로그 별칭 추가는 gradle-architect, 원격 전송 sink는 network-engineer와 협의.
