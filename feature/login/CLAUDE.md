# :feature:login:api · :impl — 인트로 3장 vertical slice

> 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈 고유의 제약만 적는다.

## 역할
- **인트로 3장 Pager를 소유한다.** 1·2장은 "다음", 3장이 "시작하기"(게스트 발급)·`LegalConsentNotice`·dev 계정 버튼을 맡는다. 계정 로그인 진입점은 없고 시작하기가 모든 빌드의 유일한 실 경로다 — 모듈 이름 `login`만 남아 있다. 뒤로 가기는 장을 되돌리지 않고 앱을 닫으며 건너뛰기는 없다.
- 장 인덱스의 정본은 `LoginContract.State.page`이고 `NextTapped`·`PageSettled`로만 움직인다. 발급 중에는 둘 다 무시하고 화면도 스와이프를 막는다.
- 발급은 언제나 탭 뒤에 나간다(콜드스타트 자동 발급 아님). **고지가 3장에 있어야 하는 이유는 `LegalConsentNotice`다** — 만 14세 하한(개인정보 보호법 제22조의2)을 앱 안에서 알리는 유일한 표면이라, 발급을 자동화하려면 고지를 놓을 다른 표면을 먼저 만들어야 한다.
- **dev flavor에만 보조 진입점 "개발 계정으로 시작하기"가 있다.** `POST auth/test-login`은 멱등이라 QA가 몇 번을 눌러도 계정이 쌓이지 않고, 주 CTA의 `auth/guest`는 누를 때마다 계정을 하나씩 만든다. **주 CTA를 이 버튼으로 바꾸지 말 것** — QA가 실 발급 경로를 한 번도 안 타면 그 경로의 회귀를 못 잡는다.
- **게스트 시작하기는 발급 전에 설명용 할 일을 넣는다**(`LoginViewModel`이 `SeedSampleTasksUseCase` → `startGuestSession` 순서로 부른다). 세션 저장 성공 뒤 완료 콜백이 할 일 탭을 열므로 뒤에 넣으면 빈 홈이 먼저 보여 채팅이 자동으로 열린다. 시드 실패는 `CrashReporter`로만 보고하고 발급은 진행한다. dev 경로는 시드하지 않는다(서버에 할 일이 이미 있을 수 있다). 고정 id + `insertIfAbsent`라 발급 실패 뒤 재시도해도 행이 늘지 않고, 문구는 저장 시점의 리소스 값으로 고정된다.
- **온보딩 완료 = 완료 대기가 켜진 뒤 사용자가 직접 만든 첫 상위 할 일**(`OnboardingCompletion`). 판정은 `TaskDao.observeOwnTaskCreatedAfter` 한 쿼리라 생성 경로(todo·chat·widget)를 보지 않는다. 대기가 없거나 전송 기록이 있으면 관찰하지 않는다.
- **소비처는 `:app` 하나.** `loginEntry(navigator)`가 login api의 `LoginNavKey` 키를 화면 진입점 `LoginRoute(onLoginCompleted)`에 연결한다. 화면은 성공만 콜백으로 알리고, entry가 `removePreStartRoutes`로 시작 전 화면을 걷는다 — 로그인은 늘 `replaceAll(LoginNavKey)`로 들어와 탭 스택이 비어 있으므로 시작 탭 루트가 보인다. app은 프로세스 시작 시 `OnboardingCompletion.start()`도 부른다.
- **로그아웃은 없다** — 게스트 전용에선 돌아갈 계정이 없어 순수 파괴적이다. 세션이 사라지는 경로 둘은 모두 이 피처 밖이다: `feature:settings`의 앱 초기화(`DELETE /me` → `forgetSession()`)와 갱신이 **서버에 거절**됐을 때(`core:auth`의 `forceLogout()`). 로그인 목적지가 열리면 사용자는 시작하기로 새 세션을 받는다.

## :core:auth 경계 — 토큰은 이 피처를 지나지 않는다
- 메모리 캐시·prefs 영속·하이드레이션·401 갱신·강제 로그아웃은 전부 `:core:auth` 소유다. `POST auth/guest` 호출, "저장된 토큰이 있으면 호출하지 않는다", single-flight도 `TokenManager.ensureGuestSession(): Result<Boolean>`이 쥔다(`true`=새로 발급, `false`=기존 세션이 있어 호출 안 함).
- 게스트 경로는 토큰 문자열을 한 번도 보지 않는다. **토큰을 만지는 유일한 줄은 dev 경로의 `TokenManager.persist()`**(`LoginRepositoryImpl.commit()`).
- `authState`는 `feature:splash`가 세션 판정에 읽고 app이 결과를 목적지 이동에 잇는다 — 이 피처는 읽지 않는다. `core:datastore`는 `InstallPreferencesDataSource`의 온보딩 완료 마커만 쓴다(설치 수명이라 로그아웃·앱 초기화 뒤에도 완료가 두 번 나가지 않는다). 세션 키는 보지 않는다.

## 여기 두는 것
| 경로 | 제약 |
|---|---|
| `presentation/login/` | public `LoginRoute`·`loginEntry`(로그인 키 등록과 성공 콜백) · 자체 Scaffold·스낵바 로컬 호스팅 · `LoginContract`·`LoginViewModel`(`LoginFailure` → 사용자 문구 매핑: 서버 사유가 있으면 그대로, 없으면 `reason`별 리소스)·stateless `LoginScreen` |
| `presentation/component/IntroPage` | 인트로 한 장(`IntroPage`) · 페이지 점(`PageDots`) · 장 데이터(`IntroPage` 클래스, `INTRO_PAGES`). Pager와 하단 버튼은 `LoginScreen` 소유 |
| `presentation/component/LegalConsentNotice` | 법정 고지. 문장은 한 리소스에 두고 **링크 라벨만 인자로** 끼운다(조각으로 쪼개면 어순이 한국어에 묶인다) |
| `domain/` | `LoginFailure`/`LoginFailureReason` · `LoginRepository`·`SampleTaskRepository` **인터페이스** · `SeedSampleTasksUseCase`(심을 할 일 목록과 "완료 대기 기록 → 삽입" 순서를 정의한다. 문구는 `SampleTaskText` 키로만 들고 리소스 해석은 data가 한다). 세션 시작은 usecase 없이 ViewModel이 `LoginRepository`를 직접 부른다 |
| `data/repository/LoginRepositoryImpl` | 세션 시작 성공 계측 + 예외 → `LoginFailure` **단일 번역 지점**(`toFailure()`) — 문구는 고르지 않는다 |
| `data/repository/SampleTaskRepositoryImpl` | 받은 목록을 한 트랜잭션에 `insertIfAbsent`(`is_sample = true`, 알림 꺼짐; 상위 행은 `planned_for = null`이라야 할 일 탭에 보이고 하위 행은 논리적 오늘)하고 완료 대기를 기록한다. 무엇을 심는지는 정하지 않는다 |
| `OnboardingCompletion` | 온보딩 완료 관찰기(`@Singleton`, `start()` 멱등) |
| `data/repository/TestLogin` | dev 세션 seam(`isAvailable`·`attempt(): AuthTokens?`). 구현은 flavor 소스셋마다 하나 |
| `data/remote/dto/ProblemDto` | RFC7807 본문 — 발급 실패 응답 파싱 전용(에러 본문 파싱은 피처 소유) |
| `data/di/LoginRepositoryModule` | `@Binds LoginRepository`·`SampleTaskRepository`. **`TokenProvider`/`TokenRefresher` 바인딩은 여기 없다**(`:core:auth` 소관) |

여기 두지 않는 것: 인증 상태 타입(`AuthState`는 `:core:auth`) · 토큰 저장 · 로그아웃 진입점.

## flavor 소스셋 — dev 진입점을 스토어 아티팩트에서 지우는 장치
- **`buildType`이 아니라 flavor로 가른다**: `src/debug`로 가르면 `devRelease`에 dev 경로가 들어가지 않아 QA가 릴리스 축을 검증할 수 없다.
- `src/dev` — `TestLoginService` · `TestLoginResponseDto`(+`toAuthTokens()` ACL — `:core:auth`의 응답 DTO는 `internal`이라 안 보인다) · `TestLoginImpl`(가용성=`BuildConfig.TEST_KEY` 존재, 호출이 하나뿐이라 RemoteDataSource 층 없이 service 호출+`checkResponse`로 끝내고 실패는 `null`로 degrade) · `TestLoginModule` · `strings.xml`.
- `src/prod` — no-op `TestLogin`(`isAvailable = false`) + 같은 두 문자열 키를 **빈 값**으로만 선언(`src/main`의 참조가 두 flavor에서 모두 해석돼야 하고, 값을 채우면 개발 계정 문구가 스토어 `resources.arsc`에 실린다).
- 스토어 아티팩트에 dev 경로가 없는지 확인할 때는 **APK 엔트리 raw 스캔**으로 한다 — `dexdump`는 Retrofit 애노테이션 메타데이터를 놓쳐 거짓 0을 낸다.

## 계측 (`login_completed` · `login_failed` · `login_link_tapped` · `intro_page_viewed` · `onboarding_completed`)
- `login_completed`는 `LoginRepositoryImpl`에서만 발화하고 `method`는 `guest`(스토어 빌드에서 나올 수 있는 유일한 값)·`dev` 둘이다. 게스트는 `ensureGuestSession()`이 `true`(새로 발급)를 준 경우에만 찍는다 — `false`까지 찍으면 로그인 수가 부풀려진다. 401 rotation은 이 경로를 지나지 않는다.
- `login_failed`의 `reason`은 `LoginFailureReason.wire` 값이 전부다(고정 집합 — 서버 메시지를 그대로 실으면 카디널리티가 늘고 분류 체계가 흔들린다). 분류는 `toFailure()` 한 곳에서만 붙는다.
- 실패 발화 지점은 `LoginViewModel.reportFailure()` 하나 — **계측과 스낵바는 한쪽만 빠질 수 없다**.
- 약관·개인정보 링크 탭 계측은 `LoginViewModel`, URL 열기는 `LegalConsentNotice`가 소유한다. `LinkAnnotation.Url`에 클릭 콜백을 달면 Compose 기본 URL 열기를 대체하므로, 콜백에서 `LocalUriHandler`로 주소를 열어야 한다.
- `intro_page_viewed`(`page` = "1"~"3")는 `PageSettled` 처리 한 곳에서만 보내고, 같은 장에 다시 오면 다시 보낸다. `screen_view(login)`은 app의 공통 top-key 매핑이 소유하며 `LoginRoute`는 따로 보내지 않는다.
- `onboarding_completed`(`elapsed_ms` = 완료 대기 시각 → 전송 시각)는 `OnboardingCompletion`에서만 발화하고 `trackTutorialCompleted()`를 함께 부른다. `saved_count`는 싣지 않는다.
- `setUserId`·user property는 이 피처가 하지 않는다 — `:app`이 `TokenManager.userId` 한 스트림을 관찰해 배선한다.

## 의존성
- api는 키 `LoginNavKey`(`data object : NavKey`)와 `Navigator.navigateToLogin()`(= `replaceAll(LoginNavKey)`, 시작 전 화면이라 탭 스택과 오버레이를 모두 비운다)을 내놓는다.
- impl 명시 선언: `projects.feature.login.api`(자기 키) · `projects.core.auth`(`TokenManager`·`AuthTokens`) · `projects.core.network`(`HttpResponseException`·`isCommonErrorHandling` + dev 경로의 `Retrofit`·`checkResponse`) · `projects.core.database`(`TaskDao`·`TransactionRunner`) · `projects.core.datastore`(`InstallPreferencesDataSource`) · `libs.kotlinx.serialization.json` · `libs.kotlinx.coroutines.android` · **`devImplementation(libs.retrofit.core)`**(Retrofit service가 dev 진입점 하나뿐이라 prod 컴파일 클래스패스에 올리지 않는다). `libs.lottie.compose`(인트로 목업). 나머지 core는 feature convention이 주입한다.
- **`buildConfig`를 켠다** — `TEST_KEY`는 gitignore된 `local.properties`에서 읽어 **`productFlavors { getByName("dev") }`에만** `buildConfigField`로 넣는다. 소스에 하드코딩하지 않는다(서버가 refresh 토큰을 회전시켜 하드코딩한 토큰은 한 번 쓰면 죽는다). `prod`에 달면 스토어 빌드에 키가 실린다.

## 관례
- 인트로 애니메이션은 `res/raw/login_intro_1..3.lottie`(dotLottie, `RawRes`가 zip을 풀어 읽는다)이다 — 모듈 리소스가 한 이름공간으로 합쳐지므로 `login_intro_` 접두를 지킨다. Lottie 로드가 실패하면 목업 영역만 비고 제목·설명·버튼은 그려진다.
- impl은 `LoginRoute`(컴포저블)·`loginEntry`·`OnboardingCompletion`만 public, 나머지 전부 `internal`.
- 세션 시작 성공은 저장이 끝난 뒤 `SideEffect.LoginCompleted`를 한 번 내고, Route가 완료 콜백으로 바꾼다. 진행 중 들어온 게스트·dev 시작 요청은 무시한다. 실패는 완료를 알리지 않고 `SideEffect.ShowMessage`로 스낵바를 띄운다.
