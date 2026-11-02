---
name: performance-measurement
description: "Untangle 성능 측정 3축(JankStats 집계 · Baseline Profile/Macrobenchmark · TTI seam)의 플레이북 정본 — implementer가 성능 작업 전 반드시 Read. '성능 측정', 'jank', '프레임 드랍', '스크롤 버벅임', '콜드 스타트', 'baseline profile', 'macrobenchmark', '벤치마크', 'TTI', '페이지 로딩 시간', 'recomposition', '성능 개선' 요청 시 + 후속(재실행/수정/보완/추적 지점 추가) 시 반드시 사용. 경계: 단순 빌드 검증은 gradle-build-check, 화면 시각 검증은 verify-screen, 제품 이벤트 계측(logEvent)은 core:analytics 소관 — 이 스킬은 프레임·시작 시간·로딩 시간 측정만 다룬다."
---

# Performance Measurement — 성능 측정 플레이북 정본

성능 측정 3축의 운영 규약이다. 구현이 지금 어떤 모양인지는 코드가 정본이고, 이 문서는 확장·실행 절차와 불변식, 그 근거만 둔다. **축이 이미 있는지는 아래 "현황 확인"으로 코드에서 확인하라** — 있는 축은 재작성하지 말고 확장만 하며, 없는 축(예: §D)은 요청 없이 선제 구현하지 마라.

## 현황 확인

- JankStats 프레임 수집: `app/src/main/java/com/untangle/app/di/JankStatsModule.kt`(리스너 → reporter 위임) · `app/src/main/java/com/untangle/app/MainActivity.kt`(생명주기 토글·flush).
- Compose 태깅 확장과 집계: `core/ui/src/main/kotlin/com/untangle/core/ui/JankStatsExtensions.kt` · `core/ui/src/main/kotlin/com/untangle/core/ui/jank/`. 호출부는 `grep -rn -E 'TrackScrollJank|TrackPageJank' app core feature --include='*.kt'`로 찾는다.
- Baseline Profile / Macrobenchmark: `baselineprofile/` 모듈 · `app/build.gradle.kts`의 `baselineProfile` 블록. variant·서명 표는 `app/CLAUDE.md`.
- TTI seam: `core/analytics/src/main/kotlin/com/untangle/core/analytics/tti/` · `core/analytics/CLAUDE.md`의 TTI 절. 소비처는 `grep -rln TtiTracker feature --include='*.kt'`.
- Compose 컴파일러 메트릭: §D. `grep -rn -E 'reportsDestination|metricsDestination' build-logic --include='*.kt'`가 비어 있으면 미구성이다.
- 성능 관련 카탈로그 별칭: `grep -n -i -E 'metrics|benchmark|uiautomator|profileinstaller|baselineprofile|firebase.?perf' gradle/libs.versions.toml`. benchmark 계열 핀 근거는 §B-2.

## A. JankStats 운영 규약

### A-1. 배선 규약 (재작성 금지, 확장만)

- 리스너는 프레임마다 로그를 남기지 않고 집계기(`JankReporter`)에 위임한다 — 프레임당 1건 로그는 스팸이고 비용이다.
- JankStats는 Activity 소유 `Window` 단위라 `ActivityComponent`에 설치한다. 추적 토글은 Activity 생명주기(resume/pause)에, 잔여 버킷 flush는 백그라운드 진입(stop)에 묶는다.
- `FrameData`는 JankStats가 재사용하는 가변 객체다 — 리스너에서 동기로 읽고 붙잡아 두지 않는다.
- Compose 쪽 태깅 확장은 스크롤 구간과 페이지에 `PerformanceMetricsState` 상태를 붙이고 reporter 훅을 부른다. 시그니처·동작은 `JankStatsExtensions.kt`의 KDoc이 정본이다. 스크롤 컨테이너는 스크롤 확장으로, 화면(페이지) 단위는 페이지 확장으로 태깅한다.
- 별도 window(`ModalBottomSheet` 등) 안의 `putState`는 Activity의 JankStats에 잡히지 않는다. 같은 Window의 오버레이가 닫히면 reporter의 페이지 스택에 남은 화면을 `page` 태그에 복원한다. 버킷 귀속도 같은 스택을 따른다.

### A-2. 집계형 JankReporter 불변식

구현은 `core/ui/src/main/kotlin/com/untangle/core/ui/jank/`다. 수치는 그 파일의 상수가 정본이다.

- 프레임은 JankStats 전용 스레드에서, 페이지·스크롤 훅은 main 스레드에서 온다. reporter의 변이는 전부 동기화하며 새 메서드도 같다.
- frozen frame(Android Vitals 기준 700ms 이상)은 버킷과 별개로 즉시 단일 프레임 스냅샷으로 보고하고, 버킷은 계속 누적한다.
- 일반 보고는 표본이 충분하고 janky 비율이 임계 이상일 때만 하고 버킷을 reset한다 — 정상 구간의 보고 스팸을 막는다.
- 구간이 끝나는 경계(페이지 전환·스크롤 시작/끝·백그라운드 진입)에서 잔여 버킷을 강제 보고한다. 보고하지 않고 넘기면 다음 구간의 프레임과 섞여 귀속이 틀어진다.
- 데이터(`JankSnapshot`)와 sink(`JankReport`)를 나누고, 빌드타입별 sink의 `@Binds` 모듈은 `src/debug`·`src/release` 미러에만 둔다(`src/main`에 두면 이중 바인딩 — `core/analytics/CLAUDE.md`와 같은 규칙).
- Compose에서는 `LocalJankReporter`로 받는다. 기본값이 no-op sink라 프리뷰·테스트에서 provide 없이도 안전하다.
- 페이지 식별자는 NavKey 이름이다. 오버레이처럼 위에 얹히는 화면은 페이지 스택 top이 되고, dismiss되면 자동으로 밑 페이지로 복귀한다(재-enter 불필요).

## B. Baseline Profile / Macrobenchmark (재작성 금지, 여정·태그 확장만)

### B-1. 구성 요소

- 정본: 계측 모듈 `baselineprofile/build.gradle.kts`, 테스트 `baselineprofile/src/main/kotlin/com/untangle/baselineprofile/`(`BaselineProfileGenerator.kt`·`StartupBenchmarks.kt`), app 소비 배선 `app/build.gradle.kts`.
- 이 모듈은 **제품 의존성 그래프 밖**이다 — app이 의존하지 않고, 이 모듈도 어떤 프로젝트 모듈에 의존할 수 없다. 규칙의 정본은 `module-dependency-contract` §2다.
- 벤치마크는 dev flavor에만 산다(prod 조합은 `beforeVariants`로 비활성). 프로필은 dev variant에서 생성되지만 적용 대상은 prodRelease라 `src/main`으로 병합한다(`app/build.gradle.kts`의 `baselineProfile` 블록).
- GMD는 **aosp 이미지**여야 한다 — 프로필 캡처에 root 접근이 필요한데 Play Services가 든 이미지는 막는다.

**소스셋 주의**: `com.android.test` 모듈은 테스트 클래스가 **`src/main/kotlin`**에 있다(androidTest 아님). Kotlin은 AGP built-in이라 별도 kotlin 플러그인을 넣지 않는다. 또한 이 모듈은 `androidx.test.ext:junit`에 의존하지 않으므로 테스트 클래스에 `@RunWith(AndroidJUnit4::class)`를 **붙이지 않는다**(AndroidJUnitRunner가 순수 JUnit4 클래스를 기본 러너로 실행).

### B-2. 버전 선택 근거 (카탈로그 핀)

`benchmark` 버전 하나가 `androidx.baselineprofile` gradle 플러그인과 `benchmark-macro-junit4`를 **동시에 핀**한다 — 둘을 따로 올리지 않는다. 안정판이 AGP를 지원하지 않아 alpha 계열을 쓰는 근거와 재검토 조건(AGP를 올릴 때, 안정판이 AGP를 지원할 때)은 `gradle/libs.versions.toml`의 `benchmark` 핀 주석이 정본이다. `uiautomator` 선언은 benchmark의 transitive로 더 높은 버전으로 해석될 수 있다(정상).

### B-3. testTag 계측 (드리프트 주의 — 하드코딩 복제 계약)

- 원본 상수는 `grep -rn TEST_TAG app feature --include='*.kt'`로 찾고, 복제본은 `BaselineProfileGenerator.kt`의 companion 상수다.
- **드리프트 함정**: `com.android.test`는 타 모듈에 의존할 수 없어 그 상수는 원본의 **문자열 하드코딩 복제**다. 태그를 바꾸면 양쪽을 동시에 고친다(원본·복제 양쪽에 상호 참조 주석이 있다). 한쪽만 바꾸면 여정의 대기가 타임아웃으로 끝나고 프로필이 시작 구간만 담은 채 조용히 퇴화한다.
- `testTagsAsResourceId = true`는 별도 window(`ModalBottomSheet` 등)에 닿지 않으므로 그 window의 루트에서 다시 세운다. 켜진 곳은 `grep -rn testTagsAsResourceId app core feature --include='*.kt'`.
- UiAutomator 탐색은 **단일 인자 `By.res(tag)`**(`pkg:id/name` 오버로드 아님) — testTagsAsResourceId 경유 시 raw 태그 문자열이 곧 리소스 이름.

### B-4. 프로필 여정 작성 규칙

여정의 정본은 `BaselineProfileGenerator.kt`다. 단계를 더하거나 고칠 때 지킨다.

- `startup`은 홈 최초 표시까지만 수집하고 `includeInStartupProfile = true`로 둔다. 스크롤·채팅 진입을 포함한 `generate`는 `false`로 수집한다. Startup Profile에는 시작 여정만, Baseline Profile에는 검증된 여정의 관측 규칙을 병합한다. 시작 전용 범위가 확인되지 않은 Startup 산출물은 배포하지 않는다.

- 화면이 뜰 때까지의 대기는 `Until.hasObject`와 타임아웃으로 한다. 상수(패키지·태그·타임아웃·횟수)는 companion object에 둔다.
- 스크롤 대상은 비었거나 짧아 스크롤할 수 없을 수 있다 — `By.scrollable(true)` 결과를 null-safe로 다뤄 no-op으로 넘긴다.
- 반복(iteration)마다 시작 상태가 같아야 한다 — 여정 끝에서 연 시트·오버레이를 back으로 닫는다.

### B-5. 시작 벤치마크

`CompilationMode.None()`과 `CompilationMode.Partial(BaselineProfileMode.Require)`를 같은 콜드 스타트 측정으로 비교해 프로필 효과를 정량화한다(`StartupBenchmarks.kt`). `Require`는 프로필이 없으면 조용히 오염된 측정 대신 **실패**한다 — 이 의미를 약화하지 않는다.

### B-6. 실행 명령

```bash
./gradlew :app:generateBaselineProfile                             # GMD에서 프로필 생성 → app/src/main/generated/baselineProfiles (mergeIntoMain)
./gradlew :baselineprofile:connectedDevBenchmarkReleaseAndroidTest # 연결 기기에서 시작 벤치마크 (useConnectedDevices=true)
./gradlew :baselineprofile:assemble                                # 벤치마크 클래스 컴파일만 검증 (기기 불필요)
```

- GMD 최초 실행은 aosp 시스템 이미지 다운로드가 필요하다(대용량·장시간) — CI/로컬 환경 준비 없이 트리거하지 마라.
- 에뮬레이터 벤치마크 절대치는 신뢰 불가(경고만 참고) — 비교/회귀 감지는 실기기.
- google-services 플러그인이 app에 적용돼 있다 — 벤치마크·논미니파이드 variant에서 `google-services.json` 처리 에러가 나면 variant별 비활성화를 검토한다. 이 variant들은 flavor 소스셋의 파일(`app/src/<flavor>/google-services.json`)을 읽는다.

## C. TTI(응답 대기 타임라인) seam (재작성 금지, 추적 지점 확장만)

### C-1. 구성 요소와 불변식

정본은 `core/analytics/src/main/kotlin/com/untangle/core/analytics/tti/`와 `core/analytics/CLAUDE.md`의 TTI 절이다. 설계 근거는 `TtiTracker`·`TtiReport`·`ReleaseTtiReport`의 KDoc과 `docs/decisions/changelog.md`의 TTI 도입 행에 있다. 동작은 `core/analytics/src/test/kotlin/com/untangle/core/analytics/tti/TtiTrackerTest.kt`가 고정한다(시계를 `mockkStatic`으로 고정한 순수 JVM 테스트다).

- **시간 기준은 `SystemClock.elapsedRealtime()`** — 부팅 이후 monotonic이라 추적 도중 기기 시각이 바뀌어도 음수·과장 duration이 나오지 않는다.
- **타임아웃은 타이머 없는 lazy sweep** — 모든 진입 메서드가 먼저 임계를 넘긴 열린 추적을 `TIMEOUT`으로 닫는다. 그래서 `TIMEOUT` 스냅샷의 `totalMs`는 임계값이 아니라 **실제 경과**다(회수 시점 = 다음 상호작용). 데이터를 읽을 때 이렇게 해석한다.
- **sink는 추적이 열릴 때도 통보받는다(`TtiReport.onStart`)** — Firebase `Trace`는 자기 start~stop 사이의 벽시계를 재므로 완료된 스냅샷으로 재구성할 수 없다. 같은 이름으로 재시작하면 BOUNCE `report`가 새 `onStart`보다 먼저 온다(이름으로 키를 잡는 sink가 살아 있는 항목을 덮어쓰지 않게 — 테스트가 순서를 고정한다).
- **release 전송(Firebase Performance custom trace) 규칙**: 상세는 `ReleaseTtiReport` KDoc이 정본이다.
  - trace 이름이 곧 콘솔 지표 키다 — 바꾸면 히스토리가 갈린다.
  - **모든 outcome을 stop한다.** 성공만 남기면 정작 아픈 구간(실패·이탈·타임아웃)이 대시보드에서 사라진다.
  - 한 추적에서 반복되는 단계(RETRY)는 `incrementMetric`, 한 번뿐인 단계는 `putMetric` — 반복 단계를 `putMetric`으로 올리면 2회가 1회로 보인다.
  - duration은 trace 자체이고 별도 `total_ms`를 올리지 않는다 — 같은 대기의 두 번째 숫자는 콘솔이 percentile을 세우는 duration과 어긋날 수 있다.
  - `Stage.metadata`는 올리지 않는다 — 키가 소비자 소유라 무한한데 attribute는 trace당 5개뿐이다(metric 한도는 32개).
- **빌드 배선 규칙**: Performance Gradle 플러그인은 자동 계측(앱 시작·HTTP 요청)용이고, custom trace는 플러그인 없이도 동작한다. debug는 수집을 끄고(`src/debug/AndroidManifest.xml`) ASM 계측도 끈다(`app/build.gradle.kts` debug 블록의 주석이 근거). `core:analytics`는 SDK를 `implementation`으로 캡슐화해 피처로 전이 누설하지 않는다.

### C-2. API 규칙

시그니처는 `TtiTracker.kt`가 정본이다(`start` · 이름 있는/없는 `stage` · `end` · `cancelAll`).

- `stage`/`end`는 대상 추적이 없으면 **no-op**이다 — 계측이 제품 경로를 깨지 않는다.
- 같은 이름의 추적이 열려 있는데 `start`하면 열려 있던 것은 BOUNCE로 닫힌다.
- 이름 없는 `stage`는 가장 최근 열린 추적에 귀속한다. 동시에 여러 개가 열릴 수 있으면 추적을 지목한다.
- `metadata: Map<String, String>`는 그 마일스톤에만 붙는다.

### C-3. 측정 구간과 배선 규약

**측정 구간** = 입력이 대기를 시작한 순간 → 결과가 상태로 반영돼 다시 입력 가능해진 순간. 픽셀 draw가 아니라 **ViewModel 상태 방출** 기준이다(차이는 한 프레임 수준).

- trace 이름은 소비 피처가 소유한다(중앙 enum 없음). 소비처와 이름은 `grep -rn TtiTracker feature --include='*.kt'`로 찾고 그 피처의 `CLAUDE.md`가 설명한다.
- 추적의 개폐는 ViewModel이, 단계 마킹은 데이터 레이어가 한다. 데이터 레이어는 trace 이름을 모르므로 **이름 없는 `stage` 오버로드만** 쓴다.
- **함정 — 응답 도착 단계(`RESPONSE`)는 공용 호출 헬퍼 안에 두지 않는다.** 같은 헬퍼를 타는 다른 호출(예: 세션 생성)의 응답까지 같은 단계로 잡힌다. 각 플로우에서 찍는다.
- 오버레이 ViewModel처럼 화면(시트)을 닫아도 살아남는 홀더는 진입 때 `cancelAll()`로 직전의 미완 추적을 BOUNCE로 회수한다. 회수하지 않으면 다음 진입의 시간에 섞인다.

### C-4. 확인 방법

`$ADB`는 verify-screen §1에서 잡는다.

**debug(logcat)** — 완료된 추적당 한 줄. 태그는 `DebugTtiReport.kt`의 `TAG`가 정본이다.

```bash
"$ADB" logcat -s UntangleTTI
```

**release(Firebase Performance)** — 이 경로는 **debug 빌드로 볼 수 없다**: sink 바인딩이 release이고 debug는 수집 자체가 꺼져 있다. `:app:assembleDevRelease`로 확인한다(release build type이라 sink가 붙고, dev flavor라 debug 키로 서명돼 설치 가능하다). Perf 로그를 보려면 app main 매니페스트에 `firebase_performance_logcat_enabled=true` meta-data를 **일시적으로** 넣는다 — 커밋하지 않는다. 콘솔 반영은 수 시간 지연되므로 배선 확인은 logcat(`FirebasePerformance` 태그)으로 한다.

그 로그에는 custom trace 외에 플러그인의 **자동 HTTP 계측**(network request trace)도 찍힌다. 같은 대기를 서버 왕복 관점에서 따로 잡아 주므로, custom trace의 `response_ms`와 대조하면 네트워크 밖에서 쓴 시간이 드러난다.

### C-5. 새 추적 지점 추가 절차

1. **trace 이름은 그 슬라이스가 소유**한다 — 중앙 enum을 만들지 말고 피처 안 private 상수에 둔다(문자열 계약). 이름은 **열 때** 정해지므로, 나누는 축은 응답 결과가 아니라 시작 시점에 이미 아는 것(요청 종류·진입 경로)이어야 한다.
2. 그 대기를 시작·종료하는 지점(보통 ViewModel handler)에서 `start`/`end`를 **양 분기 모두** 덮는다. 실패 분기를 빠뜨리면 그 추적은 `TIMEOUT`으로만 닫혀 실패 시간이 타임아웃 값으로 오염돼 보인다.
3. 화면·시트를 떠나거나 재사용되는 홀더에 재진입할 때 `cancelAll()`.
4. 중간 마일스톤은 `stage`. trace 이름을 모르는 계층(데이터 레이어)은 이름 없는 오버로드, 동시에 여러 추적이 열릴 수 있으면 이름 있는 오버로드.
5. 새 마일스톤 종류가 필요하면 `TtiStage`에 값을 더한다(공용 enum이므로 core:analytics 변경).

## D. Compose 컴파일러 메트릭 (도입 시)

AndroidArchi 패턴: `-Pcomposecompiler.reports=true` 프로퍼티 게이트 → `composeCompiler { reportsDestination/metricsDestination = build/compose_reports }` → stability/recomposition 리포트로 불안정 클래스·과다 recomposition 진단.

구성 여부는 "현황 확인"의 grep으로 먼저 본다. 없으면 `build-logic/convention/src/main/kotlin/com/untangle/AndroidCompose.kt`의 `configureAndroidCompose`에 프로퍼티 게이트로 추가하라(항상 켜면 빌드 캐시가 오염되므로 반드시 opt-in 플래그 뒤에).

## 공통 마무리 규칙

- 코드 변경을 동반한 작업은 완료 전 `gradle-build-check` 스킬 절차로 green을 확인한다(R8 전체 조립은 PR 직전).
- `MainActivity`·core:ui는 공유 파일 — 디스패치 파일 목록에 있는 범위(jank 훅·확장 파일)만 수정한다.
- 카탈로그 별칭 추가는 implementer 소관.
