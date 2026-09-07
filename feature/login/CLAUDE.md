# :feature:login — 시작 화면 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **세션 시작 화면 하나를 소유하는 피처다.** 계정 로그인 진입점은 없다 — 주 CTA "시작하기"(게스트 발급)가 모든 빌드의 유일한 실 경로다. 모듈 이름만 `login`으로 남아 있다.
- **dev flavor에는 보조 진입점 "개발 계정으로 시작하기"가 하나 더 있다.** `POST auth/test-login`은 **멱등**이라(같은 `sub`를 돌려준다) QA가 몇 번을 눌러도 서버에 계정이 쌓이지 않는다 — 주 CTA의 `auth/guest`는 누를 때마다 계정을 하나씩 만든다. **주 CTA를 이 버튼으로 바꾸지 말 것** — QA가 실 발급 경로를 한 번도 안 타면 그 경로의 회귀를 못 잡는다.
- **콜드스타트 자동 발급이 아니다.** 발급은 언제나 탭 뒤에 나간다. 화면이 남는 이유는 아래 고지 때문이다.
- **`LegalConsentNotice`는 반드시 남는다**(`presentation/component/`). 만 14세 하한(개인정보 보호법 제22조의2)을 앱 안에서 알리는 **유일한 표면**이라, 화면을 없애면 고지가 함께 사라진다. 이 화면을 자동 발급으로 대체하려는 변경은 먼저 그 고지를 놓을 다른 표면을 만들어야 한다.
- 게이트(무엇을 그릴지 고르는 판정)는 **app이 소유한다** — `MainActivityViewModel`이 `authState × userName × onboardingChatDone`을 조합해 Splash/Login/Onboarding/App을 고른다. 이 피처는 그중 `Login` 분기가 렌더하는 화면일 뿐이다.
- 진입점 `LoginRoute()` — 백스택 목적지도 오버레이도 아니라 `EntryProviderScope` helper가 없고 NavKey를 정의·소비하지 않는다. 루트가 직접 부른다.
- **토큰 수명주기는 이 피처가 관리하지 않는다.** 메모리 캐시·prefs 영속·콜드스타트 하이드레이션·401 갱신·강제 로그아웃은 전부 **`:core:auth`** 소유다. `POST auth/guest` 자체, "저장된 토큰이 있으면 호출하지 않는다"는 규칙, single-flight 보장도 전부 `TokenManager.ensureGuestSession(): Result<Boolean>`이 소유한다(`true`=새로 발급, `false`=기존 세션이 있어 호출하지 않음). 게스트 경로에서 이 피처는 토큰 문자열을 한 번도 보지 않는다.
- **토큰을 만지는 유일한 지점은 dev 경로의 `TokenManager.persist()` 호출 한 줄이다**(`LoginRepositoryImpl.commit()`). `auth/test-login` 응답을 `AuthTokens`로 좁혀 넘기고, 저장·캐싱·갱신은 그 뒤 `:core:auth` 안에서 끝난다.
- **로그아웃은 존재하지 않는다** — 게스트 전용에선 돌아갈 계정이 없어 순수 파괴적이라 진입점째 제거했다. 세션이 사라지는 경로는 둘뿐이고 둘 다 이 피처 밖이다: `feature:settings`의 앱 초기화(`DELETE /me` → `forgetSession()`)와 갱신이 **서버에 거절**됐을 때(`core:auth`의 `forceLogout()`). 어느 쪽이든 저장소가 비면 `authState`가 `Unauthenticated`로 전환돼 게이트가 이 화면으로 복귀하고, 사용자는 시작하기로 새 세션을 받는다.

## 공개 표면
- **`LoginRoute`만 public** (`presentation/login/`). 나머지(ViewModel·Screen·Contract·UseCase·Repository)는 전부 `internal`.

## 여기 두는 것
- `presentation/login/` — MVI: `LoginContract`[Intent는 `StartAsGuest`·`StartAsDev` 둘 · `State.devSessionAvailable`은 `LoginRepository.isDevSessionAvailable` 초기값]·`LoginViewModel`[`BaseViewModel`]·`LoginScreen`[stateless — dev 버튼은 `devSessionAvailable`일 때만 그리고 `Text`/`Assistive`/`Small` 낮은 위계]·`LoginRoute`[**유일한 public** · 스낵바 로컬 호스팅 — 루트가 app Scaffold 위에서 부르므로 자체 Scaffold].
- `presentation/component/LegalConsentNotice` — 법정 고지. 문장은 한 리소스에 두고 링크 라벨만 인자로 끼운다(조각으로 쪼개면 어순이 한국어에 묶인다). 구간 탐색 불변식은 `LegalConsentNoticeTest`가 지킨다.
- `domain/` — `model/`(`LoginFailure`/`LoginFailureReason`[`VALIDATION`·`SERVER`·`OFFLINE`·`RATE_LIMITED`·`DEV_UNAVAILABLE`·`UNKNOWN` 여섯 — `DEV_UNAVAILABLE`만 dev flavor 전용이고 나머지는 게스트 발급 실패에서 도달 가능하다; 인증 상태 타입은 여기 없다 — `:core:auth`의 `AuthState`]) · `repository/LoginRepository`(**인터페이스** — `startGuestSession()`·`isDevSessionAvailable`·`startDevSession()`, `LoginViewModel`이 직접 주입해 부른다. **usecase 층은 두지 않는다**).
- `data/remote/dto/ProblemDto`(`src/main`) — RFC7807 problem body. 발급 실패 응답 본문을 파싱하는 데만 쓰인다(에러 본문 파싱은 피처 소유라는 계약).
- `data/repository/LoginRepositoryImpl` — 게스트는 `ensureGuestSession()`의 `Result`를 접고, dev는 seam이 준 토큰을 `commit()`한다. 계측 발화 + 예외 → 사용자 문구 **단일 번역 지점**(`toFailure()`).
- `data/repository/TestLogin`(`src/main`) — dev 세션 seam 인터페이스. `isAvailable`·`attempt(): AuthTokens?`뿐이고, 구현은 flavor 소스셋에 하나씩 있다.
- `data/di/LoginRepositoryModule` — `@Binds` `LoginRepository`. **`TokenProvider`/`TokenRefresher` 바인딩은 여기 없다** — `:core:auth` 소관.

### flavor 소스셋 — dev 진입점을 스토어 아티팩트에서 지우는 장치
`buildType`이 아니라 **flavor**로 가르는 이유: `src/debug`로 가르면 `devRelease`에 dev 경로가 들어가지 않아 QA가 릴리스 축을 검증할 수 없다.
- `src/dev` — `data/remote/service/TestLoginService`(+`TestLoginRequestDto`; `POST auth/test-login`, auth-skip 센티널) · `data/remote/dto/TestLoginResponseDto`(+`toAuthTokens()` ACL — `:core:auth`의 응답 DTO는 `internal`이라 안 보인다) · `data/repository/TestLoginImpl`(가용성=`BuildConfig.TEST_KEY` 존재, service 호출+`checkResponse` 언랩까지 여기서 끝난다 — 호출이 하나뿐이라 RemoteDataSource 층을 두지 않는다; 실패는 로그만 남기고 `null`로 degrade) · `data/di/TestLoginModule`(`@Binds` + `Retrofit.create`) · `res/values/strings.xml`(`login_dev_start`·`login_error_dev_unavailable`).
- `src/prod` — `data/di/TestLoginModule`(no-op `TestLogin`, `isAvailable = false`) · `res/values/strings.xml`(위 두 키를 **빈 값**으로만 선언 — `src/main`의 참조가 두 flavor에서 모두 해석돼야 하고, 값을 채우면 개발 계정 문구가 스토어 `resources.arsc`에 실린다).
- 실측(prodRelease APK 전체 엔트리 raw 스캔): `auth/test-login`·`TestLoginService`·`TEST_KEY`(이름·값)·`개발 계정` **0건**. devRelease/devDebug에는 전부 present. `dexdump`는 Retrofit 애노테이션 메타데이터를 놓치므로 **raw 스캔**으로 확인한다.

## :core:auth 배선
- **이 피처가 `:core:auth`에 주는 것은 dev 경로의 `AuthTokens` 하나뿐이다.** 게스트는 `TokenManager.ensureGuestSession()`만 부르고 커밋(메모리+prefs)이 그 안에서 끝나며, dev는 `persist(tokens)`로 그 커밋 지점을 직접 지난다.
- 인증 상태(`authState`)는 게이트를 가져간 **app이 읽는다** — 이 피처는 읽지 않는다.
- **core:datastore를 소비하지 않는다.** 토큰 키는 읽지도 쓰지도 않는다.

## 계측 (`login_completed` · `login_failed`)
- **`login_completed`는 `LoginRepositoryImpl`에서만 발화**하고 `method`는 `guest`(스토어 빌드에서 나올 수 있는 유일한 값)와 `dev`(dev flavor seam 전용) 둘이다. 게스트는 `ensureGuestSession()`이 `Result.success(true)`(새로 발급)를 준 경우에만 찍는다 — 저장된 세션이 있어 호출되지 않은 `false`는 계측하지 않는다(찍으면 로그인 수가 부풀려진다). 401 rotation은 이 경로를 지나지 않으므로 갱신마다 수가 부풀지 않는다. `TokenManager` 자체는 계측을 모른다(`core/auth/CLAUDE.md`).
- **`login_failed`의 `reason`은 `LoginFailureReason`의 `wire` 값이 전부**(고정 집합 — 서버 메시지를 그대로 싣지 않는다: 응답이 바뀌면 카디널리티가 늘고 분류 체계가 흔들린다). 분류가 붙는 곳은 `LoginRepositoryImpl.toFailure()` 한 곳뿐이다.
- 발화는 `LoginViewModel.reportFailure()` 하나뿐 — **계측과 스낵바가 한쪽만 빠질 수 없다**.

### 계측 user id (`setUserId`) — 컴포지션 루트(`app`)가 동기화한다
- **`setUserId`/user property/Clarity 동기화는 `:core:auth`가 하지 않는다** — `TokenManager`는 `userId: StateFlow<String?>`만 노출한다(부르는 순간 토큰만 아는 모듈이 계측 벤더를 알게 되기 때문). 실제 배선은 `:app`의 `MainActivityViewModel`이 그 한 스트림을 관찰해서 한다 — 세션이 바뀌는 모든 경로가 그 스트림 하나로 수렴하므로 배선 지점도 하나다.
- **id의 출처는 서버 계약 하나다**: 발급 응답의 `userId`. 토큰 내부 구조(JWT claim)는 보지 않는다 — 서버 계약이 아닌 결합은 서버가 바꿔도 컴파일·테스트가 잡아주지 못한다. 승계 규칙(갱신 응답엔 userId가 없어 저장된 값을 유지)은 `TokenManager.persist()`의 계약이고 이 피처도 app도 다시 판단하지 않는다.
- **UUID 형태를 클라이언트가 검증하지 않는다.** 형태는 서버가 보장하는 정책이라 클라이언트가 한 번 더 판정할 근거가 없다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`(계측 seam — `LoginRepositoryImpl`·`LoginViewModel` 주입) + Hilt.
- 명시 선언: **`projects.core.auth`**(`TokenManager`·`AuthTokens`) · `projects.core.network`(에러 계약 `HttpResponseException`·`isCommonErrorHandling` + dev 경로의 `Retrofit`·`checkResponse`) · `libs.kotlinx.serialization.json` · `libs.kotlinx.coroutines.android` · **`devImplementation(libs.retrofit.core)`**(Retrofit service가 dev 진입점 하나뿐이라 prod 컴파일 클래스패스에 올리지 않는다). serialization 플러그인.
- **`buildConfig`를 켠다** — `TEST_KEY`를 `local.properties`에서 읽어 **`productFlavors { getByName("dev") }`에만** `buildConfigField`로 넣는다. 값은 gitignore된 `local.properties`에 있고 소스에 하드코딩하지 않는다(서버가 refresh 토큰을 회전시켜 하드코딩한 토큰은 한 번 쓰면 죽는다). `prod`에 달면 스토어 빌드에 키가 실린다.
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). DTO/전송 예외를 presentation/domain으로 누설 금지(ACL·에러 번역은 `data/`에서 종료).

## 관례
- **`LoginRoute`만 public, 나머지 전부 `internal`**(계약 §4).
- 세션 시작 성공은 **전역 `authState`(`:core:auth`)를 뒤집을 뿐** — 네비게이션 효과 없음(게이트가 콘텐츠 교체). 실패만 `SideEffect.ShowMessage` 스낵바.
- ViewModel은 `core:common` `BaseViewModel` 상속.
- 색/문구 하드코딩 금지 — 스크린은 `UntangleTheme` 토큰·한국어 카피.

## 관련 모듈
- **`:core:auth`**(세션 발급·토큰 수명주기 — 이 피처는 `ensureGuestSession()`과 dev 경로의 `persist()`를 부른다)·`:core:network`(에러 계약 + dev 경로의 `Retrofit`·`checkResponse`)·`:core:designsystem`(아톰: `TangleFace`·`UntangleButton`·`UntangleLoadingDots`)·`:app`(게이트 소유 — 이 피처의 `LoginRoute()`를 `Login` 분기에서 렌더).
