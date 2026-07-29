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
- **전송 페이로드 레닥션은 seam에서 default-deny**(release only): `FirebaseCrashReporter.recordException`이 `redactedForReport()`(`CrashReportRedaction.kt` — Firebase 미접촉 순수 함수)를 태워 **모든 `message`를 버리고**(cause 체인·suppressed 포함) 타입 FQCN·스택 트레이스만 보낸다. 예외 메시지는 실패 지점의 데이터를 담는다(역직렬화 예외의 JSON 조각 = 원격 응답 본문). 안전한 타입의 메시지만 통과시키는 규칙은 라이브러리 포맷 변경 한 번에 뚫리므로 기본이 폐기고, 기기를 떠나는 유일한 지점에서 막아야 새 호출부도 기본 안전이다.
- `RedactedThrowable`의 `message` = 원래 FQCN이라 콘솔 제목은 `RedactedThrowable: <원래 타입>`, 스택은 원본 그대로 옮긴다(**Crashlytics 그룹핑이 스택 프레임 기준**). cause 체인은 재귀 레닥션 — 순환 cause 가드 + 깊이 상한 8.
- `StubCrashReporter`(debug)는 **원문 유지** — logcat은 기기를 떠나지 않으므로 디버깅 충실도를 낮출 이유가 없다. 이 비대칭이 의도다.
- `log(message)` 브레드크럼은 레닥션 대상이 아니다 — 호출부가 쓰는 **상수 문자열만** 허용한다(변수·예외 메시지·응답 내용을 실으면 `recordException`에서 막은 유출을 브레드크럼으로 다시 연다).
- Hilt: `FirebaseCrashlyticsModule`(src/main, `FirebaseCrashlytics.getInstance()` 싱글턴 provide, lazy — `FirebaseAnalytics`와 달리 Context 인자 없음). @Binds 교체 모듈 `CrashReporterModule`은 **build type source set**에만: `src/debug` → Stub, `src/release` → Firebase (src/main에 두면 이중 바인딩). `AnalyticsModule`과 별도 파일(seam별 바인딩 분리).

### TTI (TtiTracker seam — `tti/` 패키지)
- `TtiTracker`(`@Singleton`, **public** — 소비 피처가 직접 주입): `start(trace)` / `stage(stage, metadata)`[가장 최근 열린 추적에 귀속] / `stage(trace, stage, metadata)` / `end(trace, outcome)` / `cancelAll()`[BOUNCE]. `stage`·`end`는 대상 추적이 없으면 no-op — 계측이 제품 경로를 깨지 않는다.
- **trace 이름은 소비 피처가 소유**(중앙 enum 없음, 문자열 계약). `TtiStage`·`TtiOutcome`·`TtiSnapshot`(+ 중첩 `Stage`)만 여기 있다.
- 시간은 `SystemClock.elapsedRealtime()`(monotonic — 기기 시각 변경에 안전), 시계는 **생성자 seam**이라 테스트가 Android 프레임워크를 타지 않는다(`@Inject` 생성자는 실 시계 위임).
- 버려진 추적 회수는 **타이머 없는 lazy sweep** — 모든 진입 메서드가 20s 넘은 것을 `TIMEOUT`으로 닫는다. 그래서 `TIMEOUT`의 `totalMs`는 임계값이 아니라 실제 경과다.
- 호출자가 임의 디스패처의 코루틴이므로 `TtiTracker`의 **전 메서드 `@Synchronized`**.
- sink seam `TtiReport`는 메서드 2개: `report(snapshot)`(완료된 추적) + `onStart(trace)`(**기본 no-op** — 추적이 열릴 때). 실시간으로 재야 하는 sink만 `onStart`를 override한다. Firebase `Trace`는 자기 `start()`~`stop()` 벽시계를 재므로 완료된 `TtiSnapshot`으로는 duration이 0이 된다. `TtiTracker.start()`는 같은 이름 재시작 시 **BOUNCE `report`를 새 `onStart`보다 먼저** 보낸다 — 이름을 키로 쓰는 sink가 살아 있는 항목을 덮어쓰지 않게(테스트가 고정).
- 구현 2종(모두 `internal`): `DebugTtiReport`(src/main, logcat `UntangleTTI` 한 줄, `onStart` 미override), `ReleaseTtiReport`(src/main, Firebase Performance **custom trace** 실전송 — `onStart`에서 열어 이름으로 보관, `report`에서 속성·메트릭을 붙여 `stop()`, 짝 없는 `report`는 조용히 무시). @Binds 교체 모듈 `TtiReportModule`은 **build type source set**에만: `src/debug` → Debug, `src/release` → Release (src/main에 두면 이중 바인딩).
- **release 페이로드 규칙**(`ReleaseTtiReport`): trace 이름은 영숫자+`_`로 정규화(`chat:brain_dump` → `chat_brain_dump`) — **이름이 곧 콘솔 지표 키**라 나중에 바꾸면 히스토리가 갈린다. attribute는 `outcome` 하나(`success`|`failure`|`bounce`|`timeout` — **모든 outcome을 stop한다**, 성공만 보내면 아픈 구간이 대시보드에서 사라진다). metric은 `session_ready_ms`·`response_ms`(`putMetric`) + `retry_count`(`incrementMetric` — RETRY는 한 추적에서 반복되므로 `putMetric`이면 2회가 1회로 보인다). duration은 trace 자체(별도 `total_ms` 없음). `Stage.metadata`는 올리지 않는다(키가 소비자 소유라 무한, attribute는 5개뿐). 한도 사용량 attribute 1/5 · metric 3/32.
- Hilt: `FirebasePerformanceModule`(src/main, `FirebasePerformance` 싱글턴 provide, lazy — `FirebaseAnalyticsModule` 형상). debug는 수집을 끄므로(app 매니페스트) 이 provider가 실제로 호출되지 않는다.

## 여기 두지 않는 것
- **Compose 확장(`logScreenView`/`logTaskBreakdown`/`logPriorityReordered`·`TrackScreenViewEvent`·`LocalAnalyticsHelper`)** → `core:ui`(파일: `AnalyticsExtensions.kt`). Compose 의존 분리 목적. 그 파일은 analytics-engineer 소유, 모듈은 foundation 소유(파일 단위 소유). 미도입 상태.
- 화면/피처별 이벤트 빌더 → 단일 피처 전용이면 그 피처 로컬, 2+ 피처 공용이면 core:ui.
- 서버리스 전송 계층(client/Auth) → 실전송을 서버리스로 바꾸면 `core:network` 재사용(직접 OkHttp 중복 금지).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음**(내부 core 의존 0 — #23로 `core:model` 제거). 외부: firebase-bom + firebase-analytics + firebase-crashlytics + firebase-perf를 **`implementation`으로 캡슐화**(api 아님 → 피처로 전이 누설 금지 — Crashlytics·Performance도 core:analytics 내부 detail로만). Performance Gradle 플러그인은 여기가 아니라 `:app`에 적용된다(자동 계측용 — custom trace는 플러그인 없이 동작).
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
