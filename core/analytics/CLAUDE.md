# :core:analytics — 계측 + 크래시 리포팅 seam + build type별 백엔드 교체

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
피처/ViewModel이 의존하는 **계측 + 크래시 리포팅 인터페이스(seam)**. 소비자는 `AnalyticsHelper`·`CrashReporter` 두 seam만 알고 구체 백엔드(Firebase/logcat/no-op)는 모른다.
- **계측:** `logEvent(type, params)` 하나로 이벤트를 받아 build type에 따라 교체된 구현으로 흘려보낸다. 제품 가설 탐색 이벤트 택소노미(#191)의 뿌리.
- **크래시:** `CrashReporter`는 앱이 살아남는 **비치명적(non-fatal)** 실패("알고 싶은 실패", 예: 예상 못한 AI 응답 예외)를 골라 보고하는 seam. **fatal 크래시(uncaught)의 자동 캡처는 이 모듈이 아니라 app 빌드 배선(Crashlytics 플러그인)이 담당** — 이 모듈은 non-fatal seam만 소유한다.

## 여기 두는 것
### 계측 (AnalyticsHelper seam)
- `AnalyticsHelper` 인터페이스 3메서드: `logEvent(type, params = emptyMap())` · `setUserId(id?)` · `setUserProperty(name, value?)`. `params: Map<String, Any?>`는 기본값이 있어 파라미터 없는 호출부가 그대로 컴파일된다.
- `AnalyticsParams`(internal, `android.*` 미의존) — GA4 wire 규칙의 단일 집행 지점이자 순수 함수라 유닛 테스트 대상: 값은 String/Long/Double 3종으로만 정규화(Boolean → `"true"`/`"false"`, 정수류 → Long, 실수류 → Double, 그 외 타입 drop, null drop), 이름 ≤40자·영숫자+`_`·문자 시작·예약 접두사 금지 위반 시 **그 파라미터만** drop(이벤트는 살린다), 파라미터 25개 초과분 drop, 문자열 값 100자 초과는 `…` 마커 붙여 절단(잘린 값이 진짜 값으로 읽히지 않게), user property는 이름 24자·값 36자로 더 좁다. 위반은 `warnings`로 반환되고 **debug logcat 미러에서만** 출력된다.
- 구현: `FirebaseAnalyticsHelper`(src/main, `internal`, 정규화 결과를 Bundle로 — 빈 파라미터는 `null` Bundle), `StubAnalyticsHelper`(src/main, `internal`, 정규화된 payload + warnings를 logcat에), `DebugAnalyticsHelper`(src/debug, `internal`, 둘에 fan-out), `NoOpAnalyticsHelper`(src/main, **`public`** — Hilt 바인딩이 아니라 core:ui `LocalAnalyticsHelper`의 기본값이라 타 모듈에서 생성한다).
- Hilt: `FirebaseAnalyticsModule`(src/main, `FirebaseAnalytics` 싱글턴 provide). @Binds 교체 모듈은 **build type source set**에만: `src/debug` → `DebugAnalyticsHelper`, `src/release` → `FirebaseAnalyticsHelper` (src/main에 두면 이중 바인딩).
- **debug도 Firebase로 전송한다** — DebugView 없이는 17 이벤트 택소노미를 배포 전에 검증할 수단이 없다. 대가로 debug 이벤트가 프로덕션 GA4 속성에 섞이므로 `is_internal` user property로 걸러낸다(배선은 #191 이벤트 단계). 기기별 DebugView 스트림: `adb shell setprop debug.firebase.analytics.app untangle.ai.kr`.

### 크래시 리포팅 (CrashReporter seam — AnalyticsHelper 1:1 미러)
- `CrashReporter` 인터페이스(`recordException(throwable)` + `log(message)` 브레드크럼). non-fatal 리포팅 seam(fatal 자동 캡처는 app 빌드 배선 소관).
- 구현 2종(모두 `internal`): `FirebaseCrashReporter`(src/main, `FirebaseCrashlytics` 위임), `StubCrashReporter`(src/main, logcat only, Firebase 미접촉).
- Hilt: `FirebaseCrashlyticsModule`(src/main, `FirebaseCrashlytics.getInstance()` 싱글턴 provide, lazy — `FirebaseAnalytics`와 달리 Context 인자 없음). @Binds 교체 모듈 `CrashReporterModule`은 **build type source set**에만: `src/debug` → Stub, `src/release` → Firebase (src/main에 두면 이중 바인딩). `AnalyticsModule`과 별도 파일(seam별 바인딩 분리).

## 여기 두지 않는 것
- **Compose 확장(`logScreenView`·`TrackScreenViewEvent`·`LocalAnalyticsHelper`)** → `core:ui`(파일: `AnalyticsExtensions.kt`). Compose 의존 분리 목적. 그 파일은 analytics-engineer 소유, 모듈은 foundation 소유(파일 단위 소유).
- **이벤트명·파라미터 키 상수** → 발화하는 쪽. 계측 seam은 택소노미를 모른다.
- 화면/피처별 이벤트 빌더 → 단일 피처 전용이면 그 피처 로컬, 2+ 피처 공용이면 core:ui.
- 서버리스 전송 계층(client/Auth) → 실전송을 서버리스로 바꾸면 `core:network` 재사용(직접 OkHttp 중복 금지).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음**(내부 core 의존 0 — #23로 `core:model` 제거). 외부: firebase-bom + firebase-analytics + firebase-crashlytics를 **`implementation`으로 캡슐화**(api 아님 → 피처로 전이 누설 금지 — Crashlytics도 core:analytics 내부 detail로만).
- plugins: `untangle.android.library` + `untangle.android.hilt`.
- 금지: `core:common`/`ui`/`data` 등 다른 core·모든 feature·app 의존(계약: core↛상위). CompositionLocal용 `compose.runtime`은 확장이 core:ui에 있으므로 **여기 불필요**.

## 관례
- 구현은 `internal`, 소비자엔 인터페이스만 노출. 교체는 `@Binds`(source set 분기)로. 예외는 `NoOpAnalyticsHelper` 하나 — CompositionLocal 기본값이라 타 모듈이 생성해야 한다.
- 호출부는 wire 값을 **명시**한다: `status.name` 같은 도메인 심볼을 그대로 싣지 않는다(리네임이 택소노미 의미를 조용히 바꾼다). 그래서 `AnalyticsParams`는 enum을 지원하지 않고 drop한다.
- Firebase 이벤트명 제약: ≤40자, 영숫자+`_`, 첫 글자는 문자, 예약 접두사(`firebase_`/`google_`/`ga_`) 금지. 위반해도 이벤트는 전송되고 debug logcat에 경고만 남는다 — 클라이언트가 막으면 데이터가 0이 되지만, 보내면 Firebase가 판정한 결과를 DebugView에서 확인할 수 있다.
- **예약 접두사 금지에 예외는 없다** — GA4 표준 이벤트도 클라이언트가 쓰는 이름은 따로 있다(`screen_view`는 `screen_name`을 보내고 `firebase_screen` 컬럼은 SDK가 만든다). 컬럼 이름을 그대로 넘기면 SDK가 `Name starts with reserved prefix`로 거부한다(에뮬 실측).
- 소비 두 경로: (A) UI = `TrackScreenViewEvent()`/`LocalAnalyticsHelper.current`(core:ui), (B) ViewModel = `@Inject AnalyticsHelper`.
- 테스트: `AnalyticsParams`가 `android.*`를 안 쓰므로 wire 규칙은 junit+truth 순수 테스트(Robolectric 불요). Bundle 쓰기·logcat은 그 규칙 바깥의 얇은 어댑터라 미검증.

## 관련 모듈
- 내부 core 의존 없음(#23, `core:model` 제거) — 계측 seam은 도메인 타입을 몰라도 된다.
- `:core:ui` — logXxx·TrackScreenViewEvent·LocalAnalyticsHelper 확장 위치(foundation 소유 모듈, 파일만 협조 편집). **매트릭스에 `core:ui → core:analytics`가 등록돼 있고**(#191) core:ui가 `api(projects.core.analytics)`로 선언한다 — 확장 시그니처가 `AnalyticsHelper`를 core:ui public API에 노출하고, `:app`은 core:analytics를 직접 선언하지 않아 그 전이 노출로 컴포지션 루트에서 seam을 제공받는다.
- `:core:network` — 실전송을 서버리스로 전환 시 전송 계층 공유(network-engineer 협의).
- `feature:*` / `app` — 소비자(ViewModel 주입·TrackScreenViewEvent). analytics를 의존하되 Firebase는 못 본다.
