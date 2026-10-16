# :core:analytics — 계측 · 크래시 · TTI · 세션 리플레이 seam

> 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 이 모듈의 역할·제약만 담는다.

## 역할
소비자는 아래 다섯 seam만 알고 구체 백엔드(Firebase/Clarity/Airbridge/logcat)는 모른다.

| seam | 무엇을 받나 | 경계 |
|---|---|---|
| `AnalyticsHelper` | 제품 이벤트(`logEvent`·`setUserId`·`setUserProperty`) | 이벤트명·파라미터 키는 발화하는 쪽 소유 |
| `CrashReporter` | 앱이 살아남는 **non-fatal** 실패 | fatal(uncaught) 자동 캡처는 `:app` 빌드 배선(Crashlytics 플러그인) |
| `TtiTracker` | "사용자가 기다린 구간" 단계별 계측 | 프레임 성능(JankStats)은 `core:ui`. 운영 규약 정본은 `.claude/skills/performance-measurement` §C |
| `SessionRecorder` | 화면 이름·user id (Microsoft Clarity) | `AnalyticsHelper`와 **같은 값·같은 지점**을 받아야 두 데이터가 조인된다 |
| `AttributionTracker` | MMP 어트리뷰션 이벤트(Airbridge) | 표준 이벤트뿐 — 커스텀 이벤트·딥링크는 스코프 밖(요금제 제약) |

## 패키지·소스셋 배치
도메인별로 `api/`(소비 표면)와 `impl/`(백엔드)를 가른다 — **`impl/`엔 public 심볼이 없다**. 폴더가 곧 가시성 경계라 `api/` 시그니처에 `impl/` 타입이 나오면 그것만으로 위반이다.

| 패키지 | api | impl |
|---|---|---|
| `event` | `AnalyticsHelper` | `AnalyticsParams`·`AnalyticsBundle`·`FirebaseAnalyticsHelper`(src/main) + `StubAnalyticsHelper`(src/debug) |
| `crash` | `CrashReporter` | `CrashReportRedaction`·`FirebaseCrashReporter`(src/main) + `StubCrashReporter`(src/debug) |
| `replay` | `SessionRecorder`·`SessionRecordingPreference` | `ClaritySessionRecorder`(src/prod) + `StubSessionRecorder`(src/dev) |
| `attribution` | `AttributionTracker` | `AirbridgeAttributionTracker`(src/prod) + `StubAttributionTracker`(src/dev) |
| `tti` | 나누지 않는다(아래) | |
| `di` | Hilt 배선 전부 | |

- `attribution`의 `InstallReferrer`는 교체 백엔드가 없어 api/impl로 나누지 않는다. `tti`는 `TtiTracker`가 교체 대상이 아니라 **수집 로직 자체**여서 api/impl 경계가 그 안을 가로지른다(교체되는 것은 뒤의 `TtiReport` sink).
- **debug 전용 구현은 `src/debug/<도메인>/impl/`** — 패키지 이름이 src/main과 같아 한 빌드에서 합쳐진다(형제를 import 없이 본다).
- **release 전용 구현은 `src/main`에 남긴다** — `src/release`로 내리면 유닛 테스트 태스크가 없다(`testDevDebugUnitTest`만 생성된다). `FirebaseCrashReporter`·`ReleaseTtiReport`가 그 예다. 대가는 없다 — 바인딩 없는 variant에서 R8이 클래스째 제거한다.

### variant와 @Binds 교체
빌드되는 variant는 **devDebug · devRelease · prodRelease** 셋이다(`prodDebug`는 convention plugin이 태스크째 비활성화).

| seam | 교체 축 | 바인딩 |
|---|---|---|
| `AnalyticsHelper`(`di/AnalyticsModule`) | build type | `src/debug`→Stub · `src/release`→Firebase |
| `CrashReporter`(`di/CrashReporterModule`) | build type | `src/debug`→Stub · `src/release`→Firebase |
| `TtiReport`(`di/TtiReportModule`) | build type | `src/debug`→`DebugTtiReport` · `src/release`→`ReleaseTtiReport` |
| `SessionRecorder`(`di/SessionRecorderModule`) | **flavor** | `src/dev`→Stub · `src/prod`→Clarity |
| `AttributionTracker`(`di/AttributionTrackerModule`) | **flavor** | `src/dev`→Stub · `src/prod`→Airbridge, 단 `BASE_URL`이 dev 서버면 Stub(`@Provides`) |

- **@Binds 교체 모듈은 절대 `src/main`에 두지 않는다** — 이중 바인딩이 된다. `@Provides` provider(`FirebaseAnalyticsModule`·`FirebaseCrashlyticsModule`·`FirebasePerformanceModule`)만 src/main.
- 축이 셋은 build type, `SessionRecorder`·`AttributionTracker`는 flavor인 이유: 갈리는 것이 로그 수준이 아니라 **SDK의 존재 여부**다(`clarity-compose`·`airbridge-sdk`가 `prodImplementation`).
- Firebase 프로젝트는 flavor가 갈라(`app/src/<flavor>/google-services.json`) 프로덕션 지표와 안 섞인다. 측정기준 등재부는 `docs/analytics/ga4-dimensions.md`.

## 여기 두는 것

### 계측 (`event/`)
- `AnalyticsParams`(internal) — GA4 wire 규칙의 단일 집행 지점, 한도는 `AnalyticsParamsTest`가 잠근다. 위반은 **그 파라미터만** drop하고 이벤트는 살린다. **`android.*`를 쓰지 않아야** 순수 테스트가 돌므로 Bundle 쓰기는 `AnalyticsBundle.kt`(미검증 어댑터)에 둔다.
- **no-op 구현은 없다** — `core:ui` `LocalAnalyticsHelper`가 fallback 없이 provider를 요구한다. 계측은 완결성이 곧 가치라 provider 누락은 무음 데이터 소실이 아니라 첫 프레임 실패여야 한다.
- **호출부는 wire 값을 명시한다** — `status.name` 같은 도메인 심볼을 그대로 싣지 않는다(리네임이 분류 체계 의미를 조용히 바꾼다). 그래서 `AnalyticsParams`는 enum을 지원하지 않고 drop한다.
- **예약 접두사(`firebase_`/`google_`/`ga_`)는 GA4 컬럼 이름이라도 쓰지 않는다** — SDK가 거부한다(표준 이벤트의 클라이언트 이름은 `AnalyticsParams` KDoc). 이벤트 이름 규칙 위반은 막지 않고 전송한 뒤 debug logcat에 경고만 남긴다 — 막으면 데이터가 0이 되고, 보내면 Firebase 판정을 DebugView에서 볼 수 있다.

### 크래시 (`crash/`)
- 전송 페이로드 레닥션은 **seam에서 default-deny**(release only): `FirebaseCrashReporter`가 모든 예외 `message`를 버리고(cause·suppressed 포함) 타입 FQCN과 스택만 보낸다. 근거·동작은 `CrashReportRedaction.kt` KDoc과 `CrashReportRedactionTest`·`FirebaseCrashReporterTest`에 있다.
- `StubCrashReporter`(debug)는 **원문 유지** — logcat은 기기를 떠나지 않는다. 이 비대칭이 의도다.
- `log(message)` 브레드크럼은 레닥션 대상이 아니다 — **호출부가 상수 문자열만 실어야 한다.** 변수·예외 메시지·응답 내용을 실으면 `recordException`에서 막은 유출을 브레드크럼으로 다시 연다(테스트가 잡지 못하는 호출부 규율).

### TTI (`tti/`)
- `TtiTracker`는 **public**(소비 피처가 직접 주입) — "구현은 internal" 관례의 유일한 예외다. 생성자는 `internal`이라 clock seam은 모듈 밖으로 새지 않는다.
- **trace 이름은 소비 피처가 소유한다**(중앙 enum 없음, 문자열 계약). 이름이 곧 Firebase Performance 콘솔의 지표 키라 **바꾸면 히스토리가 갈린다**(정규화·페이로드는 `ReleaseTtiReport` KDoc, 열림/닫힘·BOUNCE·sweep 동작은 `TtiTrackerTest`).
- 계측이 제품 경로를 깨지 않는다 — 대상 추적이 없는 `stage`·`end`는 no-op이다.
- Performance Gradle 플러그인은 여기가 아니라 `:app`에 있다(자동 계측용 — custom trace는 플러그인 없이 동작).

### 유입 경로 (`attribution/`)
- `InstallReferrer`는 **referrer 문자열을 해석하지 않는다** — utm 파싱·분류는 발화하는 `:app`의 것. 응답 코드 매핑은 `classifyResponse`와 `ClassifyResponseTest`.
- **"첫 답만 유효하다"는 이 모듈이 보장하지 않는다** — referrer는 설치 후 90일 보존·재설치 전 불변이고 그 뒤 응답은 문서에 없다. 1회 마커(`core:datastore` `untangle_install`)와 재시도 상한은 `:app` `InstallAttribution`이 쥔다.
- Firebase SDK가 **같은 API를 자동으로** 읽어 GA4 `first user source/medium`을 채운다 — 이 어댑터는 분류 축과 iOS 공통 축을 더할 뿐이라 원본 referrer를 이벤트로 따로 싣지 않는다.
- `AttributionTracker`(Airbridge)의 `setUserId`는 `AnalyticsHelper`와 같은 값을 받는다. 토큰은 `local.properties`의 `AIRBRIDGE_APP_TOKEN`→prod `BuildConfig`뿐(비면 `preProdReleaseBuild` 실패), 같은 파일의 `BASE_URL` 호스트가 `dev-api.gbstudio.kr`이면 `AIRBRIDGE_ENABLED=false`라 prod도 `StubAttributionTracker`를 쓴다(iOS `isDevelopment` 분기와 같은 기준), `start()`는 `Application.onCreate` 최우선(SDK 계약)이고 자동 트래킹을 꺼 둔 채 초기화한다 — 에어브릿지 GA4 커넥션은 SDK가 `ga4_app_instance_id` 기기 alias로 `FirebaseAnalytics.appInstanceId`를 넘겨야 성립해서, id를 받은 콜백에서 alias를 건 뒤 `startTracking()`을 부른다(id를 못 얻어도 설치 귀속을 잃지 않게 `startTracking()`은 늘 부른다). 그래서 `startTracking()` 전에 부른 이벤트는 수집되지 않을 수 있다. `trackSignUp`은 `feature:login`이 새 게스트 발급 시에만(dev 계정 제외), `trackTutorialCompleted()`는 `feature:login`(`OnboardingCompletion`)이 부른다.

### 세션 리플레이 (`replay/` — Microsoft Clarity)
테스트가 없어 SDK 바이트코드·에뮬 실측에 근거한 제약은 이 절이 유일한 출처다. 구현 국소 사항은 `ClaritySessionRecorder` KDoc.

- **마스킹은 코드가 아니라 대시보드가 정한다(3.0.0+).** SDK 기본 `Balanced`는 입력 필드·숫자·이메일만 가려 **일반 텍스트(할 일 제목·AI 응답)가 노출된다**. Clarity 대시보드 Settings > Masking을 **`Strict`**로 두어야 하고, 코드가 하는 일은 `clarityUnmask`를 쓰지 않는 것뿐이다. 변경은 **소급 적용되지 않고** 반영에 최대 1시간 걸린다 — 배포보다 먼저 맞춰야 한다.
- **초기화는 스타트업 Activity의 `onCreate`에서만** 가능하다(SDK 계약) → `app` `MainActivity.onCreate`가 `start()`를 부른다.
- **수집 거부 게이트는 `SessionRecordingPreference`** — 바인딩은 `feature:settings`가 채우고 그쪽은 Clarity를 모른다. 스위치가 끄는 것은 세션 리플레이 하나 — **GA4·Crashlytics·Performance는 대상이 아니다**.
- **꺼져 있으면 `pause()`가 아니라 초기화 자체를 건너뛴다.** 일시정지는 SDK 동작 흔적(세션 생성·fetch·업로드 잡)을 남기지만, 초기화 안 한 프로세스는 Clarity 잡이 0이다(에뮬 실측). 그래서 저장값을 동기로 읽는다 — 근거·타임아웃 fail-closed 규칙은 `ClaritySessionRecorder.start()` KDoc.
- **알려진 비대칭**: 꺼진 채로 시작해 다시 켜면 초기화는 즉시 일어나도 캡처는 **다음 포그라운드 진입부터** 붙는다(에뮬 실측, UI 문구 없음). **끄기 전에 수집된 세션은 남는다** — SDK에 회수 API가 없고, 설정 화면 캡션이 이 사실을 밝힌다.
- 화면 이름은 `core:ui` `TrackScreenViewEvent`가 두 seam에 함께 넘기고(목록은 `app` `ui/UntangleApp`의 `analyticsScreenName()` 하나), user id는 `app/MainActivityViewModel`이 `TokenManager.userId`를 `AnalyticsHelper`와 **같은 지점에서** 넘긴다. UUID라 PII가 아니며, Clarity엔 해제 API가 없어 세션 소실(null)은 다음 값이 덮을 때까지 남는다.
- **dev flavor에는 SDK 자체가 없어** 대시보드에 개발 세션이 섞이지 않는다 — project id는 하나고 구분 태그를 달지 않는다.
- **`src/prod`는 prodRelease에서만 컴파일된다** — `LOG_LEVEL`의 `BuildConfig.DEBUG` 분기는 도달할 수 없어, 초기화를 들여다보려면 그 상수를 직접 고친다. `buildConfig = true`는 이 분기와 `AIRBRIDGE_APP_TOKEN` 필드 때문이다.
- **API 19~28 기기는 빌드·실행은 되지만 데이터를 보내지 못한다**(SDK 제약). `minSdk = 28`이라 Android 9 사용자 세션은 잡히지 않는다.
- 스코프 밖: 커스텀 이벤트(`sendCustomEvent`)·커스텀 태그(분류 체계는 GA4 소관 — 중복 계측은 두 벌의 진실), 동의 배너(`consent()`).
- **법적 후속(미완)**: Microsoft 문서가 세션 리플레이 도입 후 이용약관·개인정보 처리방침 갱신을 요구한다.

## 여기 두지 않는 것
- **Compose 확장**(`logScreenView`·`TrackScreenViewEvent`·`LocalAnalyticsHelper`·`LocalSessionRecorder`) → `core:ui`의 `AnalyticsExtensions.kt`. 이 모듈을 compose-free로 두려는 분리다.
- **이벤트명·파라미터 키 상수** → 발화하는 쪽. 계측 seam은 분류 체계를 모른다.
- 화면/피처별 이벤트 빌더 → 단일 피처 전용이면 그 피처 로컬, 2+ 피처 공용이면 `core:ui`.

## 의존성
- **프로젝트 의존 0**(다른 core도 없음) — 옵트아웃처럼 저장소가 필요한 게이트는 seam으로 두고 바깥에서 바인딩한다.
- 외부 SDK는 전부 `implementation`/`prodImplementation`이다 — `api`로 올리면 Firebase·Clarity·Airbridge가 피처로 전이 누설된다.
- `clarity-compose`가 compose-ui를 전이로 끌고 오지만 **이 모듈 소스는 여전히 compose-free**다(정적 API만 호출, 트리 접근은 SDK가 한다). 버전은 **고정** — Microsoft 문서의 `3.+`는 커밋 없이 릴리스 빌드의 SDK를 바꿀 수 있다.

## 관례
- **Hilt 배선은 `di/` 한 곳**(소스셋 미러 포함) — `di/` 목록만 읽으면 그래프 전체가 보인다. seam·구현은 각자 도메인의 `api/`·`impl/`(또는 `tti/`)에 남는다.
- source set 분기는 **백엔드가 실제로 갈릴 때만** 둔다.
- 소비 두 경로: (A) UI = `TrackScreenViewEvent()`/`LocalAnalyticsHelper.current`(core:ui), (B) ViewModel = `@Inject AnalyticsHelper`.

## 관련 모듈
- `core:ui` — 확장 위치. `core:ui → core:analytics`를 `api(projects.core.analytics)`로 선언한다(확장 시그니처가 `AnalyticsHelper`를 core:ui public API에 올린다). `:app`은 전이 노출에 기대지 않고 좌표를 직접 선언한다.
- `feature:settings` — `SessionRecordingPreference`의 **유일한 바인딩 제공처**. 이 모듈이 빠지면 앱 그래프가 컴파일되지 않는다(조용한 수집 재개보다 빌드 실패가 낫다).
- `feature:*` / `app` — 소비자(ViewModel 주입·`TrackScreenViewEvent`). `TtiTracker` 소비처는 `feature:chat`이며, feature convention이 이 모듈을 이미 주입하므로 추적 지점 추가에 build 변경이 없다.
