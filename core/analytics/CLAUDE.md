# :core:analytics — 계측 + 크래시 리포팅 + TTI seam + build type별 백엔드 교체

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
피처/ViewModel이 의존하는 **계측 + 크래시 리포팅 + 응답 대기 시간(TTI) 인터페이스(seam)**. 소비자는 `AnalyticsHelper`·`CrashReporter`·`TtiTracker` 세 seam만 알고 구체 백엔드(Firebase/logcat/no-op)는 모른다.
- **계측:** NIA식 단일 `logEvent(...)` API로 이벤트를 받아 build type에 따라 교체된 구현으로 흘려보낸다. North Star(할일 세분화·우선순위 정렬 횟수) 계측의 뿌리.
- **크래시:** `CrashReporter`는 앱이 살아남는 **비치명적(non-fatal)** 실패("알고 싶은 실패", 예: 예상 못한 AI 응답 예외)를 골라 보고하는 seam. **fatal 크래시(uncaught)의 자동 캡처는 이 모듈이 아니라 app 빌드 배선(Crashlytics 플러그인)이 담당** — 이 모듈은 non-fatal seam만 소유한다.
- **TTI:** `TtiTracker`는 "사용자가 기다린 구간"을 단계별로 재는 seam(운영 규약 정본은 `.claude/skills/performance-measurement` §C). 프레임 성능(JankStats)은 core:ui 소관 — 이 모듈은 대기 시간만 본다.

## 여기 두는 것
### 계측 (AnalyticsHelper seam)
- `AnalyticsHelper` 인터페이스(단일 메서드). 현재 시그니처는 `logEvent(type: String)` — NIA식 `logEvent(event: AnalyticsEvent)` + `AnalyticsEvent/Param/Types/ParamKeys` 모델로 확장 예정(골격만, 아직 미도입).
- 구현 3종(모두 `internal`): `FirebaseAnalyticsHelper`(src/main, 실전송), `StubAnalyticsHelper`(src/main, logcat only), `NoOpAnalyticsHelper`(src/main, no-op 기본값).
- Hilt: `FirebaseAnalyticsModule`(src/main, `FirebaseAnalytics` 싱글턴 provide, lazy). @Binds 교체 모듈은 **build type source set**에만: `src/debug` → Stub, `src/release` → Firebase (src/main에 두면 이중 바인딩).

### 크래시 리포팅 (CrashReporter seam — AnalyticsHelper 1:1 미러)
- `CrashReporter` 인터페이스(`recordException(throwable)` + `log(message)` 브레드크럼). non-fatal 리포팅 seam(fatal 자동 캡처는 app 빌드 배선 소관).
- 구현 2종(모두 `internal`): `FirebaseCrashReporter`(src/main, `FirebaseCrashlytics` 위임), `StubCrashReporter`(src/main, logcat only, Firebase 미접촉).
- Hilt: `FirebaseCrashlyticsModule`(src/main, `FirebaseCrashlytics.getInstance()` 싱글턴 provide, lazy — `FirebaseAnalytics`와 달리 Context 인자 없음). @Binds 교체 모듈 `CrashReporterModule`은 **build type source set**에만: `src/debug` → Stub, `src/release` → Firebase (src/main에 두면 이중 바인딩). `AnalyticsModule`과 별도 파일(seam별 바인딩 분리).

### TTI (TtiTracker seam — `tti/` 패키지)
- `TtiTracker`(`@Singleton`, **public** — 소비 피처가 직접 주입): `start(trace)` / `stage(stage, metadata)`[가장 최근 열린 추적에 귀속] / `stage(trace, stage, metadata)` / `end(trace, outcome)` / `cancelAll()`[BOUNCE]. `stage`·`end`는 대상 추적이 없으면 no-op — 계측이 제품 경로를 깨지 않는다.
- **trace 이름은 소비 피처가 소유**(중앙 enum 없음, 문자열 계약). `TtiStage`·`TtiOutcome`·`TtiSnapshot`(+ 중첩 `Stage`)만 여기 있다.
- 시간은 `SystemClock.elapsedRealtime()`(monotonic — 기기 시각 변경에 안전), 시계는 **생성자 seam**이라 테스트가 Android 프레임워크를 타지 않는다(`@Inject` 생성자는 실 시계 위임).
- 버려진 추적 회수는 **타이머 없는 lazy sweep** — 모든 진입 메서드가 20s 넘은 것을 `TIMEOUT`으로 닫는다. 그래서 `TIMEOUT`의 `totalMs`는 임계값이 아니라 실제 경과다.
- 호출자가 임의 디스패처의 코루틴이므로 `TtiTracker`의 **전 메서드 `@Synchronized`**.
- 구현 2종(모두 `internal`): `DebugTtiReport`(src/main, logcat `UntangleTTI` 한 줄), `ReleaseTtiReport`(src/main, no-op — 원격 전송은 TODO). @Binds 교체 모듈 `TtiReportModule`은 **build type source set**에만: `src/debug` → Debug, `src/release` → Release (src/main에 두면 이중 바인딩).

## 여기 두지 않는 것
- **Compose 확장(`logScreenView`/`logTaskBreakdown`/`logPriorityReordered`·`TrackScreenViewEvent`·`LocalAnalyticsHelper`)** → `core:ui`(파일: `AnalyticsExtensions.kt`). Compose 의존 분리 목적. 그 파일은 analytics-engineer 소유, 모듈은 foundation 소유(파일 단위 소유). 미도입 상태.
- 화면/피처별 이벤트 빌더 → 단일 피처 전용이면 그 피처 로컬, 2+ 피처 공용이면 core:ui.
- 서버리스 전송 계층(client/Auth) → 실전송을 서버리스로 바꾸면 `core:network` 재사용(직접 OkHttp 중복 금지).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음**(내부 core 의존 0 — #23로 `core:model` 제거). 외부: firebase-bom + firebase-analytics + firebase-crashlytics를 **`implementation`으로 캡슐화**(api 아님 → 피처로 전이 누설 금지 — Crashlytics도 core:analytics 내부 detail로만).
- plugins: `untangle.android.library` + `untangle.android.hilt`.
- 금지: `core:common`/`ui`/`data` 등 다른 core·모든 feature·app 의존(계약: core↛상위). CompositionLocal용 `compose.runtime`은 확장이 core:ui에 있으므로 **여기 불필요**.

## 관례
- 구현은 전부 `internal`, 소비자엔 인터페이스만 노출. 교체는 `@Binds`(source set 분기)로. 예외는 `TtiTracker` — 교체 대상이 아니라 **수집 로직 자체**라 구현 클래스가 public이고, 교체되는 것은 그 뒤의 `TtiReport` sink다(생성자는 `internal`이라 clock seam은 모듈 밖으로 새지 않는다).
- Firebase 이벤트명 제약(상수 도입 시 준수): ≤40자, 영숫자+`_`, 첫 글자는 문자, 예약 접두사(`firebase_`/`google_`/`ga_`) 금지.
- 소비 두 경로: (A) UI = `TrackScreenViewEvent()`/`LocalAnalyticsHelper.current`(core:ui), (B) ViewModel = `@Inject AnalyticsHelper`.

## 관련 모듈
- 내부 core 의존 없음(#23, `core:model` 제거) — 계측 seam은 도메인 타입을 몰라도 된다.
- `:core:ui` — logXxx·TrackScreenViewEvent 확장 위치(foundation 소유 모듈, 파일만 협조 편집). 이 확장 도입 시 매트릭스에 **core:ui → core:analytics 추가 필요**(현재 미등록) → gradle-architect 요청 대상.
- `:core:network` — 실전송을 서버리스로 전환 시 전송 계층 공유(network-engineer 협의).
- `feature:*` / `app` — 소비자(ViewModel 주입·TrackScreenViewEvent). analytics를 의존하되 Firebase는 못 본다. 현재 `TtiTracker` 소비처는 `feature:chat`(AI 턴 4종) — feature convention이 이 모듈을 이미 주입하므로 추적 지점 추가에 build 변경이 없다.
