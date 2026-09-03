# :core:analytics — 계측 + 크래시 리포팅 + TTI + 세션 리플레이 seam + build type별 백엔드 교체

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
피처/ViewModel이 의존하는 **계측 + 크래시 리포팅 + 응답 대기 시간(TTI) + 세션 리플레이 인터페이스(seam)**. 소비자는 `AnalyticsHelper`·`CrashReporter`·`TtiTracker`·`SessionRecorder` 네 seam만 알고 구체 백엔드(Firebase/Clarity/logcat/no-op)는 모른다.
- **계측:** `logEvent(type, params)` 하나로 이벤트를 받아 build type에 따라 교체된 구현으로 흘려보낸다. 제품 가설 탐색 이벤트 분류 체계(#191)의 뿌리.
- **크래시:** `CrashReporter`는 앱이 살아남는 **비치명적(non-fatal)** 실패("알고 싶은 실패", 예: 예상 못한 AI 응답 예외)를 골라 보고하는 seam. **fatal 크래시(uncaught)의 자동 캡처는 이 모듈이 아니라 app 빌드 배선(Crashlytics 플러그인)이 담당** — 이 모듈은 non-fatal seam만 소유한다.
- **TTI:** `TtiTracker`는 "사용자가 기다린 구간"을 단계별로 재는 seam(운영 규약 정본은 `.claude/skills/performance-measurement` §C). 프레임 성능(JankStats)은 core:ui 소관 — 이 모듈은 대기 시간만 본다.
- **세션 리플레이:** `SessionRecorder`는 Microsoft Clarity 뒤에 서서 "그 순간 화면에서 무슨 일이"를 남기는 seam. `AnalyticsHelper`가 세는 것과 **같은 화면 이름·같은 user id**를 받아야 두 데이터가 나중에 조인된다.

## 패키지 배치
도메인별로 소비 표면(seam)과 구현을 폴더로 갈라 둔다 — 소비자는 `api/`만 보고, 백엔드를 고치는 사람은 `impl/`만 본다.

| 패키지 | api | impl |
|---|---|---|
| `event` | `AnalyticsHelper` | `AnalyticsParams`·`AnalyticsBundle`·`FirebaseAnalyticsHelper`(src/main) + `StubAnalyticsHelper`·`DebugAnalyticsHelper`(src/debug) |
| `crash` | `CrashReporter` | `CrashReportRedaction`·`FirebaseCrashReporter`(src/main) + `StubCrashReporter`(src/debug) |
| `replay` | `SessionRecorder`·`SessionRecordingPreference` | `ClaritySessionRecorder` |
| `environment` | `AnalyticsEnvironment` | `EnvironmentTags`·`FirebaseAnalyticsEnvironment` |
| `attribution` | 나누지 않는다 — `InstallReferrer`는 Play SDK 어댑터 하나뿐이라 교체 백엔드가 없다(api/impl은 백엔드가 갈릴 때만, §관례). 결과 타입 `InstallReferrerResult`(Available/Terminal/Transient)만 돌려주고 **문자열을 해석하지 않는다** — utm 파싱·분류 체계는 발화하는 `:app`의 것 | |
| `tti` | 나누지 않는다 — `TtiTracker`가 교체 대상이 아니라 **수집 로직 자체**여서(§TTI) api/impl 경계가 그 안을 가로지른다. 타입 5개 + sink 구현 2개를 한 패키지로 둔다 | |
| `di` | Hilt 배선 전부(§관례) | |

- **검사 가능한 불변: `impl/`엔 public 심볼이 없다.** 구현이 전부 `internal`이라 폴더가 곧 가시성 경계다 — `api/`의 시그니처에 `impl/` 타입이 등장하면 그것만으로 규칙 위반이다.
- **debug 전용 구현은 `src/debug/<도메인>/impl/`** — 패키지 이름은 같고 소스셋만 다르다(`event.impl`이 src/main·src/debug 양쪽에 있고 한 빌드에서 합쳐져 한 패키지가 된다). 그래서 `DebugAnalyticsHelper`가 `StubAnalyticsHelper`·`FirebaseAnalyticsHelper`를 import 없이 본다.
- **release 전용 구현은 `src/main`에 남긴다** — `src/release`로 내리면 그 클래스를 볼 수 있는 유닛 테스트 태스크가 없다(이 프로젝트엔 `testDebugUnitTest`만 존재하고 release 유닛 테스트 태스크는 생성되지 않는다). `FirebaseCrashReporter`는 `FirebaseCrashReporterTest`가 검증하므로 src/main이어야 하며 `ReleaseTtiReport`도 같은 이유다. 이 비대칭의 대가는 없다 — 그 variant에 바인딩이 없는 구현은 R8이 클래스 통째로 제거한다(release 산출물 실측).

## 여기 두는 것
### 계측 (AnalyticsHelper seam)
- `AnalyticsHelper` 인터페이스 3메서드: `logEvent(type, params = emptyMap())` · `setUserId(id?)` · `setUserProperty(name, value?)`. `params: Map<String, Any?>`는 기본값이 있어 파라미터 없는 호출부가 그대로 컴파일된다.
- `AnalyticsParams`(internal, `android.*` 미의존) — GA4 wire 규칙의 단일 집행 지점이자 순수 함수라 유닛 테스트 대상: 값은 String/Long/Double 3종으로만 정규화(Boolean → `"true"`/`"false"`, 정수류 → Long, 실수류 → Double, 그 외 타입 drop, null drop), 이름 ≤40자·영숫자+`_`·문자 시작·예약 접두사 금지 위반 시 **그 파라미터만** drop(이벤트는 살린다), 파라미터 25개 초과분 drop, 문자열 값 100자 초과는 `…` 마커 붙여 절단(잘린 값이 진짜 값으로 읽히지 않게), user property는 이름 24자·값 36자로 더 좁다. 위반은 `warnings`로 반환되고 **debug logcat 미러에서만** 출력된다.
- 구현: `FirebaseAnalyticsHelper`(src/main, `internal`, 정규화 결과를 Bundle로 — 빈 파라미터는 `null` Bundle), `StubAnalyticsHelper`(src/debug, `internal`, 정규화된 payload + warnings를 logcat에), `DebugAnalyticsHelper`(src/debug, `internal`, 둘에 fan-out). **no-op 구현은 없다** — core:ui `LocalAnalyticsHelper`가 fallback 없이 provider를 요구한다(계측은 완결성이 곧 가치라 provider 누락은 무음 데이터 소실이 아니라 첫 프레임 실패여야 한다).
- Hilt: `di/FirebaseAnalyticsModule`(src/main, `FirebaseAnalytics` 싱글턴 provide). @Binds 교체 모듈 `di/AnalyticsModule`은 **build type source set**에만: `src/debug` → `DebugAnalyticsHelper`, `src/release` → `FirebaseAnalyticsHelper` (src/main에 두면 이중 바인딩).
- **debug도 Firebase로 전송한다** — DebugView 없이는 이벤트 분류 체계를 배포 전에 검증할 수단이 없다. 대가로 **debug 이벤트가 프로덕션 GA4 속성에 그대로 섞인다**: `applicationId`가 양 variant 동일(=같은 데이터 스트림)이고 debug 매니페스트가 끄는 것은 Crashlytics·Performance 수집뿐이다.
- **내부 트래픽 분리는 아래 환경 태그가 담당한다** — `traffic_type` 기본 이벤트 파라미터 + `env` user property. GA4 콘솔에 사용자 범위 맞춤 측정기준 등록이 함께 필요하고 **소급 적용되지 않는다**(`docs/analytics/ga4-dimensions.md`). 기기별 DebugView 스트림은 **실시간 확인 전용**이며 그 이벤트도 일반 리포트에 집계된다: `adb shell setprop debug.firebase.analytics.app untangle.ai.kr`.

### 환경 태그 (`environment` 도메인 — AnalyticsEnvironment seam)
- `environment/api/AnalyticsEnvironment`(public 인터페이스 1메서드 `start(buildType)`) — 이 프로세스가 어느 빌드에서 왔는지 한 번 알린다. `SessionRecorder.start()`와 같은 push 형상이고, 컴포지션 루트가 **첫 이벤트보다 먼저** 부른다(두 번째 호출부터 무시).
- **값은 `:app`이 준다** — 라이브러리 모듈은 debug/release 두 variant만 빌드하고 app의 benchmark buildType은 `matchingFallbacks = ["release"]`로 참여하므로, 이 모듈의 `BuildConfig.BUILD_TYPE`은 **benchmark 앱 빌드에서 `release`라고 답한다**. 진짜 build type을 아는 것은 `:app`뿐이라 seam이 값을 받는다.
- **두 자리에 나눠 싣고, 둘은 서로를 대신할 수 없다**: `traffic_type = internal`은 **기본 이벤트 파라미터**(release 제외 — GA4 데이터 필터가 읽는 유일한 자리) / `env = <buildType>`은 **user property**(세그먼트로 자르는 자리). 필터는 이벤트마다 `traffic_type`이 붙어야 동작하는데 SDK 자동 이벤트(`session_start`·`first_open` — 세션·사용자 수를 만드는 것들)에 기본 파라미터가 병합되는지는 실측 전까지 가정이고, user property는 측정 서비스가 앱 인스턴스 단위로 들고 있다가 **자동 이벤트 포함 모든 이벤트에 조인**하므로 그 가정 밖에 있다. **build type 이름을 이벤트 파라미터로는 싣지 않는다** — 측정기준 등록이 하나 더 늘고 필터가 읽는 것은 어차피 `traffic_type`이다.
- `environment/impl/EnvironmentTags`(internal, `android.*` 미의존 — `AnalyticsParams`와 같은 이유로 순수 테스트 대상)가 그 정책의 정본이다. 어댑터 `environment/impl/FirebaseAnalyticsEnvironment`는 `Bundle`·`android.util.Log`를 건드려 순수 JVM 테스트로 검증되지 않는다(모듈의 Bundle 어댑터 미검증 관례와 같은 이유) — 그래서 **무엇을 싣는지의 판정을 전부 `EnvironmentTags`로 내려** 테스트가 닿게 한다.
- **release에 `traffic_type`을 보내지 않는 것이 이 규칙의 핵심** — `traffic_type`은 GA4 내부 트래픽 데이터 필터가 매칭하는 파라미터이고 `internal` 값으로만 의미가 있다. **부재가 곧 "외부"**다. release에 `external`을 실으면 모든 프로덕션 이벤트에 쓸모없는 파라미터가 하나 늘 뿐이고, 필터를 값이 아니라 **존재 여부**로 잘못 걸어두면 프로덕션 데이터가 통째로 버려진다(부재는 매칭될 수 없다).
- **release의 빈 집합은 곧 해제다** — 호출부에서 `setDefaultEventParameters(null)`이 되어 기존 기본 파라미터를 지운다. 세 build type이 `applicationId`를 공유하므로 debug 위에 덮어 설치한 release가 직전 `traffic_type=internal`을 털어내는 경로가 이것이다(`setDefaultEventParameters`는 집합을 통째로 교체한다). **비는 것은 release 하나여야** 이 의미가 성립하고, 테스트가 그것을 고정한다.
- **자동 이벤트 병합은 실측 전까지 가정이다**: `setDefaultEventParameters`는 SDK 자동 이벤트(`first_open`·`session_start`·`user_engagement`)에 올라탈 수 있는 유일한 클라이언트 훅이고, SDK가 이 값을 호출마다 들고 있지 않고 측정 서비스 쪽 테이블(`default_event_params`, 키가 `app_id` 하나)에 영속한다는 정황이 있다. 그래도 **DebugView에서 `session_start`를 직접 열어 확인하기 전에는 필터를 사용 중(Active)으로 올리지 않는다** — 병합이 자동 이벤트에 닿지 않으면 내부 세션이 사용자·세션 수에 그대로 남는다.
- Hilt 바인딩은 `di/AnalyticsEnvironmentModule`, **src/main 단일** — 양 variant가 같은 Firebase 백엔드를 쓰므로 build type 분기가 없다(`SessionRecorderModule`과 같은 경우). 갈리는 것은 seam이 싣는 **값**뿐이다.

### 크래시 리포팅 (CrashReporter seam — AnalyticsHelper 1:1 미러)
- `CrashReporter` 인터페이스(`recordException(throwable)` + `log(message)` 브레드크럼). non-fatal 리포팅 seam(fatal 자동 캡처는 app 빌드 배선 소관).
- 구현 2종(모두 `internal`): `FirebaseCrashReporter`(src/main, `FirebaseCrashlytics` 위임), `StubCrashReporter`(src/debug, logcat only, Firebase 미접촉).
- **전송 페이로드 레닥션은 seam에서 default-deny**(release only): `FirebaseCrashReporter.recordException`이 `redactedForReport()`(`CrashReportRedaction.kt` — Firebase 미접촉 순수 함수)를 태워 **모든 `message`를 버리고**(cause 체인·suppressed 포함) 타입 FQCN·스택 트레이스만 보낸다. 예외 메시지는 실패 지점의 데이터를 담는다(역직렬화 예외의 JSON 조각 = 원격 응답 본문). 안전한 타입의 메시지만 통과시키는 규칙은 라이브러리 포맷 변경 한 번에 뚫리므로 기본이 폐기고, 기기를 떠나는 유일한 지점에서 막아야 새 호출부도 기본 안전이다.
- `RedactedThrowable`의 `message` = 원래 FQCN이라 콘솔 제목은 `RedactedThrowable: <원래 타입>`, 스택은 원본 그대로 옮긴다(**Crashlytics 그룹핑이 스택 프레임 기준**). cause 체인은 재귀 레닥션 — 순환 cause 가드 + 깊이 상한 8.
- `StubCrashReporter`(debug)는 **원문 유지** — logcat은 기기를 떠나지 않으므로 디버깅 충실도를 낮출 이유가 없다. 이 비대칭이 의도다.
- `log(message)` 브레드크럼은 레닥션 대상이 아니다 — 호출부가 쓰는 **상수 문자열만** 허용한다(변수·예외 메시지·응답 내용을 실으면 `recordException`에서 막은 유출을 브레드크럼으로 다시 연다).
- Hilt: `di/FirebaseCrashlyticsModule`(src/main, `FirebaseCrashlytics.getInstance()` 싱글턴 provide, lazy — `FirebaseAnalytics`와 달리 Context 인자 없음). @Binds 교체 모듈 `di/CrashReporterModule`은 **build type source set**에만: `src/debug` → Stub, `src/release` → Firebase (src/main에 두면 이중 바인딩). `AnalyticsModule`과 별도 파일(seam별 바인딩 분리).

### TTI (TtiTracker seam — `tti/` 패키지)
- `TtiTracker`(`@Singleton`, **public** — 소비 피처가 직접 주입): `start(trace)` / `stage(stage, metadata)`[가장 최근 열린 추적에 귀속] / `stage(trace, stage, metadata)` / `end(trace, outcome)` / `cancelAll()`[BOUNCE]. `stage`·`end`는 대상 추적이 없으면 no-op — 계측이 제품 경로를 깨지 않는다.
- **trace 이름은 소비 피처가 소유**(중앙 enum 없음, 문자열 계약). `TtiStage`·`TtiOutcome`·`TtiSnapshot`(+ 중첩 `Stage`)만 여기 있다.
- 시간은 `SystemClock.elapsedRealtime()`(monotonic — 기기 시각 변경에 안전), 시계는 **생성자 seam**이라 테스트가 Android 프레임워크를 타지 않는다(`@Inject` 생성자는 실 시계 위임).
- 버려진 추적 회수는 **타이머 없는 lazy sweep** — 모든 진입 메서드가 20s 넘은 것을 `TIMEOUT`으로 닫는다. 그래서 `TIMEOUT`의 `totalMs`는 임계값이 아니라 실제 경과다.
- 호출자가 임의 디스패처의 코루틴이므로 `TtiTracker`의 **전 메서드 `@Synchronized`**.
- sink seam `TtiReport`는 메서드 2개: `report(snapshot)`(완료된 추적) + `onStart(trace)`(**기본 no-op** — 추적이 열릴 때). 실시간으로 재야 하는 sink만 `onStart`를 override한다. Firebase `Trace`는 자기 `start()`~`stop()` 벽시계를 재므로 완료된 `TtiSnapshot`으로는 duration이 0이 된다. `TtiTracker.start()`는 같은 이름 재시작 시 **BOUNCE `report`를 새 `onStart`보다 먼저** 보낸다 — 이름을 키로 쓰는 sink가 살아 있는 항목을 덮어쓰지 않게(테스트가 고정).
- 구현 2종(모두 `internal`): `DebugTtiReport`(src/main, logcat `UntangleTTI` 한 줄, `onStart` 미override), `ReleaseTtiReport`(src/main, Firebase Performance **custom trace** 실전송 — `onStart`에서 열어 이름으로 보관, `report`에서 속성·메트릭을 붙여 `stop()`, 짝 없는 `report`는 조용히 무시). @Binds 교체 모듈 `di/TtiReportModule`은 **build type source set**에만: `src/debug` → Debug, `src/release` → Release (src/main에 두면 이중 바인딩). 바인딩만 `di/`이고 seam·구현은 `tti/`에 남는다.
- **release 페이로드 규칙**(`ReleaseTtiReport`): trace 이름은 영숫자+`_`로 정규화(`chat:brain_dump` → `chat_brain_dump`) — **이름이 곧 콘솔 지표 키**라 나중에 바꾸면 히스토리가 갈린다. attribute는 `outcome` 하나(`success`|`failure`|`bounce`|`timeout` — **모든 outcome을 stop한다**, 성공만 보내면 아픈 구간이 대시보드에서 사라진다). metric은 `session_ready_ms`·`response_ms`(`putMetric`) + `retry_count`(`incrementMetric` — RETRY는 한 추적에서 반복되므로 `putMetric`이면 2회가 1회로 보인다). duration은 trace 자체(별도 `total_ms` 없음). `Stage.metadata`는 올리지 않는다(키가 소비자 소유라 무한, attribute는 5개뿐). 한도 사용량 attribute 1/5 · metric 3/32.
- Hilt: `di/FirebasePerformanceModule`(src/main, `FirebasePerformance` 싱글턴 provide, lazy — `FirebaseAnalyticsModule` 형상). debug는 수집을 끄므로(app 매니페스트) 이 provider가 실제로 호출되지 않는다.

### 유입 경로 (attribution — Play Install Referrer)
- `InstallReferrer.fetch()`(public, `@Inject`, suspend) — `InstallReferrerClient`를 코루틴으로 감싼다. 응답 코드 → 결과 분류는 순수 함수 `classifyResponse`(internal, 테스트 대상): `OK`=Available(본문 조회가 던지거나 null이면 Transient) · `FEATURE_NOT_SUPPORTED`·`DEVELOPER_ERROR`=Terminal · 그 외 전부 Transient. `startConnection`이 던지는 기기(바인딩 거부 SecurityException)는 `SERVICE_UNAVAILABLE`과 같은 뜻으로 Transient. `finally`에서 `endConnection()` — 닫지 않으면 ServiceConnection이 샌다.
- **첫 답만 유효하다는 것은 이 모듈이 보장하지 않는다** — referrer는 설치 후 90일 보존·재설치 전 불변이고 그 뒤 응답은 문서에 없다. 1회 마커(`core:datastore` `untangle_install`)와 재시도 상한은 `:app` `InstallAttribution`이 쥔다.
- Firebase SDK도 같은 API를 **자동으로** 읽어 GA4 `first user source/medium`·BigQuery `traffic_source`를 채운다. 이 어댑터가 더하는 것은 수집이 아니라 분류 축(`referral`/`paid`/`store_organic`/`unknown`)과 iOS와의 공통 축이다 — 원본 referrer를 이벤트로 따로 싣지 않는 이유.

### 세션 리플레이 (SessionRecorder seam — Microsoft Clarity)
- `SessionRecorder`(public 인터페이스 4메서드): `start()` · `enterScreen(name)` / `exitScreen(name)` · `setUserId(id?)`. 구현은 `ClaritySessionRecorder`(src/main, `internal`, `@Singleton`) 하나 — `AnalyticsHelper`와 같은 이유로 no-op 구현이 없다.
- Hilt: `di/SessionRecorderModule`이 **src/main 단일 `@Binds`** — `AnalyticsModule`/`CrashReporterModule`과 달리 build type 분기가 없다. 양 variant 모두 실제로 수집하고 `logLevel`만 갈리며(debug=`Warning` / release=`None`) 그 분기는 구현 안의 `BuildConfig.DEBUG`가 처리한다(→ 이 모듈은 `buildConfig = true`, core:network 선례).
- **마스킹은 코드가 아니라 대시보드가 정한다(3.0.0+).** SDK 기본 모드는 **`Balanced`** = 입력 필드·숫자·이메일만 가림 → **일반 `Text`(할 일 제목·AI 응답)는 가려지지 않는다**. 이 앱의 요구("적어둔 내용 자체가 사용자의 머릿속")를 만족하려면 Clarity 대시보드 Settings > Masking을 **`Strict`**(모든 텍스트·이미지)로 두어야 한다. 코드가 하는 일은 `clarityUnmask`를 **쓰지 않는 것**뿐이다. 마스킹 변경은 **소급 적용되지 않고** 반영에 최대 1시간 걸린다 — 배포보다 먼저 맞춰야 한다.
- **초기화 제약**(SDK 계약): `Clarity.initialize`는 **스타트업 Activity의 `onCreate`에서만**(Application 클래스 아님) → app `MainActivity.onCreate`가 `start()`를 부른다. Activity 재생성이 재진입하므로 seam이 **1회 가드**를 갖는다. **전 API가 메인 스레드 전용**이라 구현의 모든 진입점이 메인 루퍼를 지난다(`setUserId` 호출부는 백그라운드 코루틴이다 — `core:auth` `TokenManager`).
- **수집 거부(옵트아웃, #209)**: `SessionRecordingPreference`(public 인터페이스, `enabled: Flow<Boolean>`, 미저장 기본 `true`)가 게이트다. **기본 바인딩이 없다** — 저장소를 아는 `feature:settings`가 `@Binds`로 채운다(core:network `TokenProvider`를 feature:login이 채우는 선례). 덕분에 core:analytics는 여전히 프로젝트 의존 0이고 `feature:settings`는 Clarity를 알지 못한다. 스위치 이름은 처리방침 §2-가의 항목명(**"화면 이용 기록"**)과 같은 말이며, **GA4·Crashlytics·Performance는 대상이 아니다**.
- **꺼져 있으면 초기화하지 않는다** — `pause()`가 아니라 `initialize` 자체를 건너뛴다. 초기화 후 일시정지는 SDK가 동작한 흔적(세션 생성·설정 fetch·업로드 잡)을 남기지만, 초기화하지 않은 프로세스는 Clarity 로그·잡이 **0**이다(에뮬 실측).
- **그래서 저장값을 동기로 읽는다**(`runBlocking` + 1s 타임아웃). SDK 3.8.3 바이트코드 확인: Clarity는 초기화 시점에 `Application.ActivityLifecycleCallbacks`를 등록하고 **`onActivityResumed`에서만** 캡처를 붙이며, 이미 resume된 액티비티에 대한 따라잡기는 **등록 이전에 관측한 "마지막 resume" 참조**가 있을 때만 동작한다. 콜드 스타트의 `onCreate→onStart→onResume`은 한 메인 스레드 메시지라 어떤 비동기 읽기도 그 뒤에 도착한다 = 초기화를 미루면 그 프로세스는 백그라운드에 갔다 돌아오기 전까지 아무것도 녹화하지 못한다. 실측 읽기 비용은 2~28ms(작은 전용 prefs 파일 1회). 타임아웃 만료는 "답을 듣지 못한" 상태라 **수집하지 않는 쪽**으로 내려간다(스토어가 답한 기본값 `true`와 구분한다).
- **알려진 비대칭:** 끄기는 즉시(`pause()`)·다음 실행부터는 완전(초기화 없음)이지만, **꺼진 채로 시작한 프로세스에서 다시 켜면** 초기화는 즉시 일어나도 캡처는 **다음 포그라운드 진입부터** 붙는다(위 resume 제약 — 에뮬 실측으로 확인). 사용자가 관측할 수 있는 표면이 없어 UI 문구는 두지 않는다.
- **끄기 전에 수집된 세션은 남는다** — SDK에 회수 API가 없다. 설정 화면 캡션이 이 사실을 밝힌다.
- **화면 이름은 이벤트가 아니라 상태**이고 바뀔 때마다 새 페이지가 열린다. 그래서 seam은 값이 아니라 **스택**을 받는다(core:ui `JankReporter`의 페이지 스택과 같은 문제·같은 해법): 챗 오버레이가 닫히면 그 아래 화면 이름으로 되돌아가야 이후 조작이 오버레이에 오귀속되지 않는다. 스택이 비는 찰나(이탈이 진입보다 먼저 처리된다)에는 **아무것도 보내지 않는다** — 리셋을 보내면 전환마다 액티비티 이름의 빈 페이지가 하나씩 낀다.
- 화면 이름 값은 **GA4 `screen_view`와 같은 snake_case 문자열**(`home`·`archive`·`settings`·`chat`·`chat_onboarding`·`splash`·`login`·`onboarding_name`)이고, 단일 발화 지점은 core:ui `TrackScreenViewEvent`다. 두 도구가 같은 화면을 다르게 부르면 대조가 성립하지 않는다.
- user id는 `AnalyticsHelper.setUserId`와 **같은 값**(서버 `LoginResponse.userId`)을 **같은 지점**에서 받는다(`core:auth` `TokenManager.syncAnalyticsIdentity`). UUID라 PII가 아니다. 초기화가 비동기고 녹화 세션은 앱 수명과 별개로 재개되므로 구현이 마지막 값을 들고 있다가 `setOnSessionStartedCallback`에서 다시 붙인다(안 하면 대부분의 세션에 id가 없다). Clarity엔 해제 API가 없어 로그아웃(null)은 다음 로그인이 덮을 때까지 남는다.
- **API 19~28 기기는 빌드·실행은 되지만 데이터를 보내지 못한다**(SDK 제약). 우리 `minSdk = 28`이라 Android 9 사용자 세션은 잡히지 않는다.
- **debug 세션도 같은 프로젝트에 섞인다** — project id가 양 variant 동일하고 구분 태그를 쓰지 않는다. GA4와 달리 세션 목록은 사람이 직접 읽는 화면이라 오염이 더 눈에 띈다. 분리 수단은 SDK에 있다(`setCustomTag` → 대시보드 필터 / 옵트아웃 게이트에 `BuildConfig.DEBUG`를 얹어 초기화 생략 / project id를 buildConfigField로 분기) — 어느 쪽도 아직 택하지 않았다.
- 스코프 밖: 커스텀 이벤트(`sendCustomEvent`)·커스텀 태그는 쓰지 않는다 — 이벤트 분류 체계는 GA4 소관이고 중복 계측은 두 벌의 진실을 만든다(위 build type 구분 태그는 계측이 아니라 세션 메타데이터라 이 금지의 취지 밖이다). 동의 배너(`consent()`)도 미배선(별도 판단).
- **법적 후속**: Microsoft 문서가 명시적으로 요구한다 — 세션 리플레이 도입 후 이용약관·개인정보 처리방침 갱신. 별도 이슈.

## 여기 두지 않는 것
- **Compose 확장(`logScreenView`·`TrackScreenViewEvent`·`LocalAnalyticsHelper`·`LocalSessionRecorder`)** → `core:ui`(파일: `AnalyticsExtensions.kt`). Compose 의존 분리 목적. 그 파일은 analytics-engineer 소유, 모듈은 foundation 소유(파일 단위 소유).
- **이벤트명·파라미터 키 상수** → 발화하는 쪽. 계측 seam은 분류 체계를 모른다.
- 화면/피처별 이벤트 빌더 → 단일 피처 전용이면 그 피처 로컬, 2+ 피처 공용이면 core:ui.
- 서버리스 전송 계층(client/Auth) → 실전송을 서버리스로 바꾸면 `core:network` 재사용(직접 OkHttp 중복 금지).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음**(내부 core 의존 0 — #23로 `core:model` 제거. #209의 옵트아웃도 이 불변을 지키려고 seam+외부 바인딩 형태를 골랐다: 저장소는 `feature:settings`가 안다). 외부: kotlinx-coroutines(설정 Flow 구독) + firebase-bom + firebase-analytics + firebase-crashlytics + firebase-perf + **clarity-compose** + **installreferrer**(Play Install Referrer)를 **`implementation`으로 캡슐화**(api 아님 → 피처로 전이 누설 금지 — Crashlytics·Performance·Clarity도 core:analytics 내부 detail로만). Performance Gradle 플러그인은 여기가 아니라 `:app`에 적용된다(자동 계측용 — custom trace는 플러그인 없이 동작).
- `clarity-compose`는 컴포지션 트리를 캡처하느라 compose-ui를 전이 의존으로 끌고 오지만 **이 모듈의 소스는 여전히 compose-free**다(정적 API만 호출하고 트리 접근은 SDK가 스스로 한다). 버전은 **고정**한다 — Microsoft 문서의 `3.+`는 커밋 없이 릴리스 빌드의 SDK가 바뀔 수 있어 쓰지 않는다.
- plugins: `untangle.android.library` + `untangle.android.hilt`.
- 금지: `core:common`/`ui`/`data` 등 다른 core·모든 feature·app 의존(계약: core↛상위). CompositionLocal용 `compose.runtime`은 확장이 core:ui에 있으므로 **여기 불필요**.

## 관례
- **Hilt 배선은 `di/` 패키지 한 곳**(`com.untangle.core.analytics.di`) — `@Provides` provider와 `@Binds` 교체 모듈이 전부 여기 모이고, build type 미러도 `src/{debug,release}/.../di/`다(`core:database`·`core:datastore`·`core:network` 선례). seam·구현은 각자 도메인의 `api/`·`impl/`(또는 `tti/`)에 남으므로 `di/` 목록만 읽으면 그래프 전체가 보인다. 배선이 다른 패키지의 `internal` 구현을 참조하지만 Kotlin `internal`은 Gradle 모듈 범위라 성립한다.
- 구현은 `internal`, 소비자엔 인터페이스만 노출 — **폴더가 그 경계를 표현한다**(§패키지 배치). 교체는 `@Binds`로 하되 **source set 분기는 백엔드가 실제로 갈릴 때만** 둔다(`AnalyticsHelper`·`CrashReporter`·`TtiReport`). `SessionRecorder`는 양 variant가 같은 백엔드를 쓰고 로그 레벨만 다르므로 src/main 단일 바인딩이다. 유일한 예외는 `TtiTracker`(교체 대상이 아니라 **수집 로직 자체**라 구현 클래스가 public이고, 교체되는 것은 그 뒤의 `TtiReport` sink다 — 생성자는 `internal`이라 clock seam은 모듈 밖으로 새지 않는다).
- 호출부는 wire 값을 **명시**한다: `status.name` 같은 도메인 심볼을 그대로 싣지 않는다(리네임이 분류 체계 의미를 조용히 바꾼다). 그래서 `AnalyticsParams`는 enum을 지원하지 않고 drop한다.
- `AnalyticsParams`의 25개 상한은 **호출부가 명시한 파라미터만** 센다 — 기본 파라미터(`traffic_type`)는 SDK가 병합하므로 debug·benchmark의 이벤트당 실효 예산은 24개다(release는 25).
- Firebase 이벤트명 제약: ≤40자, 영숫자+`_`, 첫 글자는 문자, 예약 접두사(`firebase_`/`google_`/`ga_`) 금지. 위반해도 이벤트는 전송되고 debug logcat에 경고만 남는다 — 클라이언트가 막으면 데이터가 0이 되지만, 보내면 Firebase가 판정한 결과를 DebugView에서 확인할 수 있다.
- **예약 접두사 금지에 예외는 없다** — GA4 표준 이벤트도 클라이언트가 쓰는 이름은 따로 있다(`screen_view`는 `screen_name`을 보내고 `firebase_screen` 컬럼은 SDK가 만든다). 컬럼 이름을 그대로 넘기면 SDK가 `Name starts with reserved prefix`로 거부한다(에뮬 실측).
- 소비 두 경로: (A) UI = `TrackScreenViewEvent()`/`LocalAnalyticsHelper.current`(core:ui), (B) ViewModel = `@Inject AnalyticsHelper`.
- 테스트: `AnalyticsParams`·`EnvironmentTags`가 `android.*`를 안 쓰므로 wire 규칙은 junit+truth 순수 테스트(Robolectric 불요). Bundle 쓰기(`AnalyticsBundle.kt`)·logcat은 그 규칙 바깥의 얇은 어댑터라 미검증.

## 관련 모듈
- 내부 core 의존 없음(#23, `core:model` 제거) — 계측 seam은 도메인 타입을 몰라도 된다.
- `:core:ui` — logXxx·TrackScreenViewEvent·LocalAnalyticsHelper 확장 위치(foundation 소유 모듈, 파일만 협조 편집). **매트릭스에 `core:ui → core:analytics`가 등록돼 있고**(#191) core:ui가 `api(projects.core.analytics)`로 선언한다 — 확장 시그니처가 `AnalyticsHelper`를 core:ui public API에 올리므로 소비자가 타입을 봐야 호출할 수 있다. `:app`은 `AnalyticsEnvironment`를 직접 주입받으므로 전이 노출에 기대지 않고 좌표를 명시한다(#218).
- `:core:network` — 실전송을 서버리스로 전환 시 전송 계층 공유(network-engineer 협의).
- `:feature:settings` — `SessionRecordingPreference`의 **유일한 바인딩 제공처**(#209). 이 모듈이 빠지면 앱 그래프가 컴파일되지 않는다(조용한 수집 재개보다 빌드 실패가 낫다).
- `feature:*` / `app` — 소비자(ViewModel 주입·TrackScreenViewEvent). analytics를 의존하되 Firebase는 못 본다. `:app`은 추가로 **`AnalyticsEnvironment.start(buildType)`의 유일한 호출처**다(benchmark를 구분할 수 있는 유일한 자리). 현재 `TtiTracker` 소비처는 `feature:chat`(AI 턴 4종) — feature convention이 이 모듈을 이미 주입하므로 추적 지점 추가에 build 변경이 없다.
