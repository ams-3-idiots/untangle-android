# :feature:login — 게스트 시작 화면 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **세션 시작 화면 하나를 소유하는 피처다.** 계정 로그인 진입점은 없다 — 인증 경로는 게스트 하나이고, 이 화면의 유일한 CTA "시작하기"가 그 트리거다. 모듈 이름만 `login`으로 남아 있다.
- **콜드스타트 자동 발급이 아니다.** 발급은 언제나 탭 뒤에 나간다. 화면이 남는 이유는 아래 고지 때문이다.
- **`LegalConsentNotice`는 반드시 남는다**(`presentation/component/`). 만 14세 하한(개인정보 보호법 제22조의2)을 앱 안에서 알리는 **유일한 표면**이라, 화면을 없애면 고지가 함께 사라진다. 이 화면을 자동 발급으로 대체하려는 변경은 먼저 그 고지를 놓을 다른 표면을 만들어야 한다.
- 게이트(무엇을 그릴지 고르는 판정)는 **app이 소유한다** — `MainActivityViewModel`이 `authState × userName × onboardingChatDone`을 조합해 Splash/Login/Onboarding/App을 고른다. 이 피처는 그중 `Login` 분기가 렌더하는 화면일 뿐이다.
- 진입점 `LoginRoute()` — 백스택 목적지도 오버레이도 아니라 `EntryProviderScope` helper가 없고 NavKey를 정의·소비하지 않는다. 루트가 직접 부른다.
- **토큰은 이 피처가 관리하지 않는다.** 메모리 캐시·prefs 영속·콜드스타트 하이드레이션·401 갱신·강제 로그아웃은 전부 **`:core:auth`** 소유다. `POST auth/guest` 자체, "저장된 토큰이 있으면 호출하지 않는다"는 규칙, single-flight 보장도 전부 `TokenManager.ensureGuestSession(): Result<Boolean>`이 소유한다(`true`=새로 발급, `false`=기존 세션이 있어 호출하지 않음). **이 피처는 토큰 문자열을 한 번도 보지 않는다** — 버튼과 실패 문구 번역·계측만 소유한다.
- **로그아웃은 이 피처의 UI 소유도 로직 소유도 아니다.** `feature:settings`가 `:core:auth`의 `TokenManager.signOut()`을 부르고, 스토어가 비면 `authState`가 `Unauthenticated`로 전환돼 게이트가 이 화면으로 복귀한다.

## 공개 표면
- **`LoginRoute`만 public** (`presentation/login/`). 나머지(ViewModel·Screen·Contract·UseCase·Repository)는 전부 `internal`.

## 여기 두는 것
- `presentation/login/` — MVI: `LoginContract`[Intent는 `StartAsGuest` **하나**]·`LoginViewModel`[`BaseViewModel`]·`LoginScreen`[stateless]·`LoginRoute`[**유일한 public** · 스낵바 로컬 호스팅 — 루트가 app Scaffold 위에서 부르므로 자체 Scaffold].
- `presentation/component/LegalConsentNotice` — 법정 고지. 문장은 한 리소스에 두고 링크 라벨만 인자로 끼운다(조각으로 쪼개면 어순이 한국어에 묶인다). 구간 탐색 불변식은 `LegalConsentNoticeTest`가 지킨다.
- `domain/` — `model/`(`LoginFailure`/`LoginFailureReason`[`VALIDATION`·`SERVER`·`OFFLINE`·`RATE_LIMITED`·`UNKNOWN` 다섯 — **전부 게스트 발급 실패에서 도달 가능한 값이다**; 인증 상태 타입은 여기 없다 — `:core:auth`의 `AuthState`]) · `usecase/StartGuestSessionUseCase`(이름 제안을 해제한 뒤 `LoginRepository.startGuestSession()`을 반환) · `repository/LoginRepository`(**인터페이스** — `startGuestSession()` 하나).
- `data/remote/dto/ProblemDto` — RFC7807 problem body. **이 피처엔 Retrofit service도 RemoteDataSource도 없다** — 이 DTO는 발급 실패 응답 본문을 파싱하는 데만 쓰인다(에러 본문 파싱은 피처 소유라는 계약).
- `data/repository/LoginRepositoryImpl` — `runCatching` 없이 `ensureGuestSession()`의 `Result`를 접는다. 두 가지만 한다: 발급 성공 시 `login_completed` 발화, 예외 → 사용자 문구 **단일 번역 지점**(`toFailure()`).
- `data/di/LoginRepositoryModule` — `@Binds` `LoginRepository`. **`TokenProvider`/`TokenRefresher` 바인딩은 여기 없다** — `:core:auth` 소관.

## :core:auth 배선
- **이 피처가 `:core:auth`에 주는 것은 없다.** 부르는 것은 `TokenManager.ensureGuestSession()` 하나이고, 커밋(메모리+prefs)은 그 안에서 끝난다.
- 인증 상태(`authState`)는 게이트를 가져간 **app이 읽는다** — 이 피처는 읽지 않는다.
- **core:datastore 직접 소비는 이름 제안 해제 한 줄뿐이다**(`setSuggestedName(null)` — 남아 있는 제안이 온보딩 이름 화면에 프리필되지 않게). 토큰 키는 읽지도 쓰지도 않는다.

## 계측 (`login_completed` · `login_failed`)
- **`login_completed`는 `LoginRepositoryImpl`에서만 발화**하고 `method`는 **`guest` 하나**다. `ensureGuestSession()`이 `Result.success(true)`(새로 발급)를 준 경우에만 찍는다 — 저장된 세션이 있어 호출되지 않은 `false`는 계측하지 않는다(찍으면 로그인 수가 부풀려진다). 401 rotation은 이 경로를 지나지 않으므로 갱신마다 수가 부풀지 않는다. `TokenManager` 자체는 계측을 모른다(`core/auth/CLAUDE.md`).
- **`login_failed`의 `reason`은 `LoginFailureReason`의 `wire` 값이 전부**(고정 집합 — 서버 메시지를 그대로 싣지 않는다: 응답이 바뀌면 카디널리티가 늘고 분류 체계가 흔들린다). 분류가 붙는 곳은 `LoginRepositoryImpl.toFailure()` 한 곳뿐이다.
- 발화는 `LoginViewModel.reportFailure()` 하나뿐 — **계측과 스낵바가 한쪽만 빠질 수 없다**.

### 계측 user id (`setUserId`) — 컴포지션 루트(`app`)가 동기화한다
- **`setUserId`/user property/Clarity 동기화는 `:core:auth`가 하지 않는다** — `TokenManager`는 `userId: StateFlow<String?>`만 노출한다(부르는 순간 토큰만 아는 모듈이 계측 벤더를 알게 되기 때문). 실제 배선은 `:app`의 `MainActivityViewModel`이 그 한 스트림을 관찰해서 한다 — 세션이 바뀌는 모든 경로가 그 스트림 하나로 수렴하므로 배선 지점도 하나다.
- **id의 출처는 서버 계약 하나다**: 발급 응답의 `userId`. 토큰 내부 구조(JWT claim)는 보지 않는다 — 서버 계약이 아닌 결합은 서버가 바꿔도 컴파일·테스트가 잡아주지 못한다. 승계 규칙(갱신 응답엔 userId가 없어 저장된 값을 유지)은 `TokenManager.persist()`의 계약이고 이 피처도 app도 다시 판단하지 않는다.
- **UUID 형태를 클라이언트가 검증하지 않는다.** 형태는 서버가 보장하는 정책이라 클라이언트가 한 번 더 판정할 근거가 없다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`(계측 seam — `LoginRepositoryImpl`·`LoginViewModel` 주입) + Hilt.
- 명시 선언: **`projects.core.auth`**(`TokenManager`) · `projects.core.network`(**에러 계약만** — `HttpResponseException`·`isCommonErrorHandling`; Retrofit·`checkResponse`는 쓰지 않는다) · `projects.core.datastore`(이름 제안 해제) · `libs.kotlinx.serialization.json`(`ProblemDto` 파싱) · `libs.kotlinx.coroutines.android`. serialization 플러그인.
- **`buildConfig`를 켜지 않는다** — 이 모듈엔 빌드 시 주입할 값이 없다. 빌드 타입/플레이버 소스셋도 없다(`src/main`·`src/test`뿐).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). DTO/전송 예외를 presentation/domain으로 누설 금지(ACL·에러 번역은 `data/`에서 종료).

## 관례
- **`LoginRoute`만 public, 나머지 전부 `internal`**(계약 §4).
- 세션 시작 성공은 **전역 `authState`(`:core:auth`)를 뒤집을 뿐** — 네비게이션 효과 없음(게이트가 콘텐츠 교체). 실패만 `SideEffect.ShowMessage` 스낵바.
- ViewModel은 `core:common` `BaseViewModel` 상속.
- 색/문구 하드코딩 금지 — 스크린은 `UntangleTheme` 토큰·한국어 카피.

## 관련 모듈
- **`:core:auth`**(세션 발급·토큰 수명주기 — 이 피처는 `ensureGuestSession()`만 부른다)·`:core:network`(에러 계약)·`:core:datastore`(이름 제안)·`:core:designsystem`(아톰: `TangleFace`·`UntangleButton`·`UntangleLoadingDots`)·`:app`(게이트 소유 — 이 피처의 `LoginRoute()`를 `Login` 분기에서 렌더).
