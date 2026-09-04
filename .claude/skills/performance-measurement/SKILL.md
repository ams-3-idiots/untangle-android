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
| Baseline Profile / Macrobenchmark | ✅ 구축됨 [TEA-252] (§B) | `:baselineprofile` + 플러그인 생성 variant `devBenchmarkRelease`·`devNonMinifiedRelease` + testTag 4종 |
| TTI seam | ✅ 구현됨 [#187] (§C) — chat AI 턴 4종 계측 | `core/analytics/.../tti/`(`TtiTracker`·`TtiSnapshot`·`TtiReport`·Debug/Release sink) + 소비처 feature:chat(`ChatViewModel`·`ChatRepositoryImpl`) |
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
| app 소비 배선 | `app/build.gradle.kts` — `androidx.baselineprofile` 플러그인이 만드는 `benchmarkRelease`·`nonMinifiedRelease` build type(수동 선언 없음) + `profileinstaller` + `"baselineProfile"(project(":baselineprofile"))`(artifact-only 구성). **prod 조합은 `beforeVariants`로 비활성**이라 벤치마크는 dev flavor에만 산다. dev flavor 전체가 **debug 키로 서명**되므로 minify가 켜진 채로 설치할 수 있다. `baselineProfile { mergeIntoMain = true }` — 프로필은 dev variant에서 생성되지만 `src/main`으로 병합돼 prodRelease에 적용된다 |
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

`rule.collect(packageName = "untangle.ai.kr.dev", includeInStartupProfile = true)`:
cold start → `today_list` 대기(`Until.hasObject`, 10s) → 리스트 fling DOWN 3회(`By.scrollable(true)` **null-safe** — 리스트가 비었거나 짧아 스크롤 불가면 no-op 스킵, `gestureMargin = displayWidth/5`) → `chat_fab` 클릭 → `chat_sheet` 대기 → back으로 시트 닫기(반복 iteration 상태 동일화). 상수(패키지/태그/타임아웃/횟수)는 companion object.

### B-5. 시작 벤치마크 (StartupBenchmarks — 구현됨)

`startupCompilationNone()` = `CompilationMode.None()` vs `startupCompilationBaselineProfile()` = `CompilationMode.Partial(BaselineProfileMode.Require)`(프로필 없으면 조용히 오염된 측정 대신 **실패**). `StartupTimingMetric` · `StartupMode.COLD` · iterations 10 · setupBlock `pressHome()`. 두 모드의 `timeToInitialDisplay` 비교 = 프로필 효과 정량화.

### B-6. 실행 명령

```bash
./gradlew :app:generateBaselineProfile                             # GMD(pixel6Api34)에서 프로필 생성 → app/src/main/generated/baselineProfiles (mergeIntoMain)
./gradlew :baselineprofile:connectedDevBenchmarkReleaseAndroidTest # 연결 기기에서 시작 벤치마크 (useConnectedDevices=true)
./gradlew :baselineprofile:assemble                                # 벤치마크 클래스 컴파일만 검증 (기기 불필요)
```

- GMD 최초 실행은 aosp 시스템 이미지 다운로드가 필요하다(대용량·장시간) — CI/로컬 환경 준비 없이 트리거하지 마라.
- 에뮬레이터 벤치마크 절대치는 신뢰 불가(경고만 참고) — 비교/회귀 감지는 실기기.
- google-services 플러그인이 app에 적용돼 있다 — `devBenchmarkRelease`·`devNonMinifiedRelease`에서 `google-services.json` 처리 에러가 나면 variant별 비활성화를 검토(현재는 문제 없음). 이 두 variant는 dev flavor 소스셋의 파일(`app/src/dev/google-services.json`)을 읽는다.

## C. TTI(응답 대기 타임라인) seam (✅ 구현됨 [#187] — 재작성 금지, 추적 지점 확장만)

### C-1. 구성 요소 (실코드 경로)

| 요소 | 위치 |
|---|---|
| 수집기 | `core/analytics/src/main/kotlin/com/untangle/core/analytics/tti/TtiTracker.kt` — `@Singleton`, 열린 추적을 start 순서 `LinkedHashMap`으로 보관. 호출자가 임의 디스패처의 코루틴이라 **전 메서드 `@Synchronized`** |
| 데이터 | `TtiSnapshot`(`trace`·`outcome`·`totalMs`·`stages[Stage(stage, atMs, deltaMs, metadata)]`) · `TtiStage{SESSION_READY, RESPONSE, RETRY}` · `TtiOutcome{SUCCESS, FAILURE, BOUNCE, TIMEOUT}` |
| sink seam | `TtiReport` 인터페이스(`onStart(trace)` 기본 no-op + `report(snapshot)`) + 구현 2종(`src/main`): `DebugTtiReport`(logcat 태그 **`UntangleTTI`** 한 줄, `onStart` 미override) / `ReleaseTtiReport`(Firebase Performance **custom trace** 실전송). `@Binds` `TtiReportModule`은 **`src/debug`·`src/release` 미러에만**(src/main에 두면 이중 바인딩) |
| 테스트 | `core/analytics/src/test/.../tti/TtiTrackerTest.kt` — 시계가 생성자 seam이라 `SystemClock` 미접촉(순수 JVM junit+truth, Robolectric 불요) |
| 소비처 | feature:chat — `ChatViewModel`(추적 개폐) + `ChatRepositoryImpl`(단계 마킹) |

**배치(결정)**: 신규 `:core:tti` 모듈이 아니라 **core:analytics `tti/` 패키지**. feature convention plugin이 이미 core:analytics를 주입하므로 소비처 의존성 배선이 0이고, 모듈 신설이면 의존성 매트릭스 개정 + iOS 미러 issue가 딸려온다. 빌드타입 `@Binds` sink 분리 형상은 같은 모듈의 `CrashReporter`·core:ui `JankReport`와 동일.

**시간 기준**: `SystemClock.elapsedRealtime()` — 부팅 이후 monotonic이라 추적 도중 기기 시각이 바뀌어도 음수·과장 duration이 나오지 않는다.

**타임아웃**: 타이머 없는 **lazy sweep** — 모든 진입 메서드가 먼저 20s 넘은 열린 추적을 `TIMEOUT`으로 닫는다. 그래서 `TIMEOUT` 스냅샷의 `totalMs`는 임계값이 아니라 **실제 경과**다(회수 시점 = 다음 상호작용).

**개시 훅 `onStart`**: Firebase `Trace`는 자기 `start()`~`stop()` 사이의 벽시계를 재므로 완료된 `TtiSnapshot`으로 재구성할 수 없다(만들자마자 멈추면 duration이 0 — percentile 대시보드를 쓰려고 Perf를 골랐으니 목적 자체를 잃는다). 그래서 sink는 추적이 **열릴 때**도 통보받고, 기본 구현이 no-op이라 완료본만 쓰는 sink는 그대로 무시한다. `TtiTracker.start()`는 추적 등록 **후** `onStart`를 부르며, 같은 이름 재시작 시 **BOUNCE `report`가 새 `onStart`보다 먼저** 온다 — 이름으로 키를 잡는 sink가 살아 있는 항목을 덮어쓰면 안 되기 때문이고, 이 순서는 테스트가 고정한다.

**release 전송(Firebase Performance)**: `ReleaseTtiReport`가 `onStart`에서 trace를 열어 이름으로 보관하고, `report`에서 꺼내 속성·메트릭을 붙인 뒤 `stop()`한다. 짝이 없는 `report`는 조용히 버린다(계측이 제품 경로를 깨지 않는다). 콘솔에 뜨는 키:

| 키 | 값 |
|---|---|
| trace 이름 | `chat_brain_dump` · `chat_quick_add` · `chat_split` · `chat_what_now` — `:`→`_` 정규화. **이 이름이 곧 콘솔 지표 키**라 나중에 바꾸면 히스토리가 갈린다 |
| attribute `outcome` | `success`\|`failure`\|`bounce`\|`timeout` — **모든 outcome을 stop한다**. 성공만 남기면 정작 아픈 구간(실패·이탈·타임아웃)이 대시보드에서 사라진다 |
| metric | `session_ready_ms`·`response_ms`는 `putMetric`, `retry_count`는 `incrementMetric` — RETRY는 한 추적에서 반복되므로 `putMetric`이면 2회가 1회로 보인다 |
| duration | trace 자체(별도 `total_ms` 없음 — 같은 대기의 두 번째 숫자는 콘솔이 percentile을 세우는 duration과 어긋날 수 있다) |

한도 사용량은 attribute **1/5** · metric **3/32**. `Stage.metadata`는 올리지 않는다 — 키가 소비자 소유라 무한한데 attribute는 5개뿐이다.

**빌드 배선**: 카탈로그 `firebase-perf`(BOM 관리) + 플러그인 `firebase-perf 2.0.2`(BOM 밖이라 명시 핀, AGP 9.1.1 호환은 실빌드로 확인) · 루트 `apply false` · `:app`에 적용 · `core:analytics`는 `implementation(libs.firebase.perf)`로 캡슐화(피처 전이 누설 금지). **플러그인은 자동 계측(앱 시작·HTTP 요청)용이고, custom trace는 플러그인 없이도 동작한다.** debug는 **수집 끔**(`src/debug/AndroidManifest.xml` `firebase_performance_collection_enabled=false` — Crashlytics와 같은 형상) + **ASM 계측 끔**(build type DSL `setInstrumentationEnabled(false)`): 수집이 꺼진 빌드에서 전 의존성 클래스를 재작성할 이유가 없고, 플랫폼 제공 타입에 대한 미해결 경고도 함께 사라진다.

### C-2. API

```kotlin
tracker.start(trace)                                  // 열기(같은 이름이 열려 있으면 그건 BOUNCE로 닫음)
tracker.stage(TtiStage.RESPONSE)                      // 가장 최근 열린 추적에 귀속
tracker.stage(trace, TtiStage.RESPONSE, metadata)     // 추적을 지목(동시에 여러 개 열릴 때)
tracker.end(trace, TtiOutcome.SUCCESS)                // 닫기(기본값 SUCCESS)
tracker.cancelAll()                                   // 열린 것 전부 BOUNCE
```

`stage`/`end`는 대상 추적이 없으면 **no-op**(계측이 제품 경로를 깨지 않는다). `metadata: Map<String, String>`는 그 마일스톤에만 붙는다.

### C-3. 배선 (feature:chat, 실코드)

**측정 구간** = 입력이 AI 턴을 시작한 순간 → 결과가 상태로 반영돼 다시 입력 가능해진 순간. 픽셀 draw가 아니라 **ViewModel 상태 방출** 기준이다(차이는 한 프레임 수준).

- **trace 이름은 피처 소유**(중앙 enum 없음): `chat:brain_dump` · `chat:quick_add` · `chat:what_now` · `chat:split_start` · `chat:split_continue` — `ChatViewModel`의 private `ChatTti` 상수.
- **쪼개기는 요청 종류로 나뉜다**(`startDecompose` / `continueDecompose`): 첫 분해는 보통 되묻는 질문을 받고 이어가기는 단계 목록을 만든다 — 서버 작업량이 달라 한 이름에 섞으면 두 분포가 같은 percentile에 겹친다. 이름은 추적을 **열 때** 정해져야 하므로(Firebase `Trace` 이름은 생성 시 고정) 응답 모양은 축이 될 수 없다. 이어가기 경로는 **API 선택과 같은 값**(`session != null`)으로 이름을 고른다 — 세션이 없어 `startDecompose`로 폴백하면 `chat:split_start`로 기록된다.
- **살아 있지만 영원히 빈 지표 2종** — `chat:quick_add`·`chat:what_now`는 진입 정책이 오늘 배정 개수로 대화를 정하면서 4모드 칩이 은퇴해 도달 경로가 없다. 핸들러·계측·서버 API는 그대로 두므로(진입점이 돌아오면 그대로 발화) 콘솔에서는 데이터가 쌓이지 않는다.
- **개폐 = `ChatViewModel`**: AI handler 4종이 `start(trace)` → 성공/실패 분기에서 각각 `end(trace, SUCCESS)` / `end(trace, FAILURE)`. `onEnter`가 `cancelAll()` — 오버레이 ViewModel은 시트 close를 넘어 살아남으므로, 결과를 못 보고 나간 직전 턴을 여기서 BOUNCE로 회수하지 않으면 다음 오픈의 턴 시간에 섞인다.
- **단계 = `ChatRepositoryImpl`**: 이 계층은 trace 이름을 모르므로 **이름 없는 `stage` 오버로드만** 쓴다. `withSession` 성공 직후 `SESSION_READY`, 각 AI 플로우가 `RESPONSE`, 재시도 분기가 `RETRY{attempt}`.
- **함정 — `RESPONSE`는 `callAi` 안에 두지 않는다**: `createSession()`도 `callAi`를 타므로 안에 두면 세션 생성 응답까지 `RESPONSE`로 잡힌다. 각 플로우가 `markResponse()`로 찍는다.

### C-4. 확인 방법

**debug(logcat)** — 완료된 추적당 한 줄:

```bash
adb logcat -s UntangleTTI
```

**실제로 발화하는 것은 3종**(`chat:brain_dump`·`chat:split_start`·`chat:split_continue`) — 나머지 둘(`chat:quick_add`·`chat:what_now`)은 진입 경로가 없어 logcat에도 콘솔에도 나타나지 않는다(고장이 아니다, §C-3).

에뮬레이터 실측(실 백엔드, 2026-07-29 — `chat:split`은 쪼개기를 요청 종류로 나누기 전의 실측 시점 이름이다. 지금 같은 대기는 `chat:split_start` 또는 `chat:split_continue`로 찍힌다):

```
D UntangleTTI: trace=chat:brain_dump outcome=SUCCESS total=6150ms | session_ready=289ms(+289) response=6149ms(+5860)
D UntangleTTI: trace=chat:split       outcome=SUCCESS total=4446ms | response=4445ms(+4445)
D UntangleTTI: trace=chat:split       outcome=FAILURE total=77ms
```

`split`에 `session_ready`가 없는 것은 그 플로우가 세션을 따로 만들지 않기 때문이고, 세 번째 줄은 오프라인 상태에서 전송한 경우다.

**release(Firebase Performance)** — 이 경로는 **debug 빌드로 볼 수 없다**: sink 바인딩이 release이고 debug는 수집 자체가 꺼져 있다. `:app:assembleDevRelease`로 확인한다(release build type이라 sink가 붙고, dev flavor라 debug 키로 서명돼 설치 가능하다). Perf 로그를 보려면 app main 매니페스트에 `firebase_performance_logcat_enabled=true` meta-data를 **일시적으로** 넣는다 — 커밋하지 않는다. 콘솔 반영은 수 시간 지연되므로 배선 확인은 logcat으로 한다.

에뮬레이터 실측(release sink, 실 백엔드, 2026-07-29):

```
I FirebasePerformance: Logging trace metric: chat_brain_dump (duration: 6550.753ms)
D FirebasePerformance: Setting attribute 'outcome' to 'success' on trace 'chat_brain_dump'
D FirebasePerformance: Setting metric 'session_ready_ms' to '185' on trace 'chat_brain_dump'
D FirebasePerformance: Setting metric 'response_ms' to '6551' on trace 'chat_brain_dump'
I FirebasePerformance: Logging network request trace: .../ai-sessions (responseCode: 201, responseTime: 173.659ms)
I FirebasePerformance: Logging network request trace: .../ai-sessions/{id}/dump (responseCode: 200, responseTime: 6362.885ms)
```

뒤 두 줄은 custom trace가 아니라 플러그인의 **자동 HTTP 계측**이다 — 같은 대기를 서버 왕복 관점에서 따로 잡아 주므로, `response_ms`와 대조하면 네트워크 밖에서 쓴 시간이 드러난다.

### C-5. 새 추적 지점 추가 절차

1. **trace 이름은 그 슬라이스가 소유**한다 — 중앙 enum을 만들지 말고 피처 안 private 상수에 둔다(문자열 계약). 이름은 **열 때** 정해지므로, 나누는 축은 응답 결과가 아니라 시작 시점에 이미 아는 것(요청 종류·진입 경로)이어야 한다.
2. 그 대기를 시작·종료하는 지점(보통 ViewModel handler)에서 `start`/`end`를 **양 분기 모두** 덮는다. 실패 분기를 빠뜨리면 그 추적은 `TIMEOUT`으로만 닫혀 실패 시간이 20s로 오염돼 보인다.
3. 화면·시트를 떠나거나 재사용되는 홀더에 재진입할 때 `cancelAll()`.
4. 중간 마일스톤은 `stage`. trace 이름을 모르는 계층(데이터 레이어)은 이름 없는 오버로드, 동시에 여러 추적이 열릴 수 있으면 이름 있는 오버로드.
5. 새 마일스톤 종류가 필요하면 `TtiStage`에 값을 더한다(공용 enum이므로 core:analytics 변경).

### C-6. AndroidArchi 원본 대비 편차

| 원본 | Untangle | 근거 |
|---|---|---|
| `:tti` 순수 Kotlin JVM 모듈 | core:analytics `tti/` 패키지 | C-1 배치 결정(배선 0·매트릭스 불변) |
| 타이머 강제 flush | 타이머 없는 lazy sweep(20s) | 이 seam이 달리 필요로 하지 않는 백그라운드 스코프를 만들지 않는다 — 다음 상호작용이 똑같이 회수 |
| bounce 자동 판정 | 호출자가 `cancelAll()` 명시 | "이탈"의 정의는 화면 수명주기를 아는 쪽이 안다 |
| `TimelineCategory` 5종 | `TtiStage` 3종 | 지금 계측이 필요로 하는 단계만 — 값 추가로 확장 |
| `TTIPage` 정의 = 피처 소유 | trace 이름 = 피처 소유 | 원칙 승계(중앙 enum 없음) |
| `TTIReporter.startView/stopView`(Datadog RUM 지향) + release 로그 sink 미연결(TODO) | `TtiReport.onStart` + `report(snapshot)`, release = Firebase Performance custom trace **실전송** | 이미 Analytics·Crashlytics로 Firebase를 쓰므로 새 SDK·전송 계층 없이 percentile 대시보드를 얻는다. 완료 스냅샷만으로는 `Trace` duration이 0이라 개시 훅이 필요 |

## D. Compose 컴파일러 메트릭 (⛔ 현재 미구성 — 도입 시)

AndroidArchi 패턴: `-Pcomposecompiler.reports=true` 프로퍼티 게이트 → `composeCompiler { reportsDestination/metricsDestination = build/compose_reports }` → stability/recomposition 리포트로 불안정 클래스·과다 recomposition 진단.

**Untangle build-logic 확인 결과: 없음**(`build-logic/convention/src/main/kotlin/com/untangle/AndroidCompose.kt`에 관련 설정 부재). 도입 시 `configureAndroidCompose`에 프로퍼티 게이트로 추가하라(항상 켜면 빌드 캐시가 오염되므로 반드시 opt-in 플래그 뒤에).

## 공통 마무리 규칙

- 코드 변경을 동반한 작업은 완료 전 `gradle-build-check` 스킬 절차로 `:app:assembleDevDebug`·`:app:assembleProdRelease` green 확인(프로젝트 불변).
- MainActivity·core:ui는 공유 파일 — jankstats-engineer 소유 범위(jank 훅·확장 파일)만 수정, 소유 경계는 에이전트 정의를 따른다.
- 카탈로그 별칭 추가는 gradle-architect, jank의 원격 전송 sink(§A-2, 아직 no-op)는 network-engineer와 협의. TTI는 Firebase Performance로 이미 전송된다.
