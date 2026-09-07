# :feature:login — Google 로그인 필수 게이트 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **로그인 화면 하나를 소유하는 피처다.** 게이트(무엇을 그릴지 고르는 판정)는 **app이 소유한다** — `MainActivityViewModel`이 `authState × userName × onboardingChatDone`을 조합해 Splash/Login/Onboarding/App을 고른다. 이 피처는 그중 `Login` 분기가 렌더하는 화면일 뿐이다.
- 진입점 `LoginRoute()` — 백스택 목적지도 오버레이도 아니라 `EntryProviderScope` helper가 없고 NavKey를 정의·소비하지 않는다. 루트가 직접 부른다.
- **토큰은 이 피처가 관리하지 않는다(2026-08-07).** 메모리 캐시·prefs 영속·콜드스타트 하이드레이션·401 갱신·강제 로그아웃은 전부 **`:core:auth`** 소유다. 이 피처가 토큰을 만지는 지점은 교환 응답을 `TokenManager.persist(AuthTokens)`로 넘기는 한 줄뿐이고, 그 뒤로는 토큰 문자열을 볼 수 없다. 게이트가 그리는 인증 상태도 `TokenManager.authState`를 그대로 읽는다.
- **로그아웃은 DataStore가 흐르게 한다(single source of truth)**: `:core:auth`가 계정 prefs(`core:datastore` `UserPreferencesDataSource.session`)를 **지속 관찰**하므로, 스토어가 비면(누가 비웠든) 인메모리 스냅샷이 null이 되고 `authState`가 `Unauthenticated`로 전환돼 게이트가 로그인 화면으로 복귀한다. ① **강제 로그아웃** — 갱신 실패 시 `:core:auth`의 `TokenManager`가 로컬만 비운다(서버는 이미 거절한 상태라 폐기를 시도하지 않는다). ② **수동 로그아웃** — `feature:settings`가 `AccountRepository.logout()`으로 `:core:auth`의 `TokenManager.signOut()`을 부른다(로컬 clear 먼저, 그 뒤 best-effort로 `auth/logout` 폐기). 로그아웃은 이 피처의 **UI 소유도 로직 소유도 아니다** — 이 피처는 관여하지 않는다.
- Google 로그인은 **Credential Manager**(androidx.credentials + googleid)로 idToken을 받아 백엔드(`POST auth/login`)에 교환한다. **`auth/refresh`는 여기 없다** — 로그인 프로토콜과 토큰 수명주기의 경계다.
- **게스트 시작**(#279 S1)은 로그인 화면의 주 CTA 버튼(`Intent.StartAsGuest`)이 트리거한다. 이 피처가 소유하는 것은 **버튼과 실패 문구 번역**뿐이다 — `POST auth/guest` 자체, "저장된 토큰이 있으면 호출하지 않는다"는 규칙, single-flight 보장은 전부 `:core:auth`의 `TokenManager.ensureGuestSession(): Result<Boolean>`이 소유한다(`true`=새로 발급, `false`=기존 세션이 있어 호출하지 않음). Google 로그인 제거는 이 issue의 범위가 아니다(S3) — 두 진입점이 나란히 존재한다.

## 공개 표면
- **`LoginRoute`만 public** (`presentation/login/`). 나머지(ViewModel·Screen·Contract·UseCase·Repository·RemoteDataSource·service·DTO)는 전부 `internal`. 과거의 `LoginGate`·`LoginGateViewModel`·`SplashScreen`은 게이트가 app으로 올라가며 **삭제**됐다(스플래시는 `app/ui/SplashScreen.kt`).

## 여기 두는 것
- ~~`LoginGate.kt`~~ · ~~`presentation/LoginGateViewModel.kt`~~ · ~~`presentation/SplashScreen.kt`~~ — **삭제**. 게이트 판정·스플래시는 app 소유다(`MainActivityViewModel`·`app/ui/SplashScreen.kt`). 게이트가 `content`로 넘기던 `onboardingChatPending`(온보딩 챗을 아직 한 번도 열지 않았으면 true, #131 · 의미 개정 #152)은 이제 `MainActivityViewModel`이 **`uiState`와 분리해** 노출한다 — 그 값을 상태에 실으면 `AnimatedContent` 전환으로 읽혀 NavDisplay 백스택이 유실된다(근거는 `app/CLAUDE.md`).
- `presentation/login/` — MVI: `LoginContract`·`LoginViewModel`[`BaseViewModel`]·`LoginScreen`[stateless]·`LoginRoute`[**유일한 public** · 스낵바 로컬 호스팅 — 루트가 app Scaffold 위에서 부르므로 자체 Scaffold]·`GoogleSignInHelper`[Credential Manager]. 화면 전용 컴포저블이 커지면 `presentation/component/`로 분리(#75 규약).
- `domain/` — `model/`(`LoginProvider`·`LoginFailure`/`LoginFailureReason`[`RATE_LIMITED`는 게스트 발급 429 전용]·`ProviderCredential`[idToken + displayName, #208 — 이름 프리필의 운반 타입]; **인증 상태 타입은 여기 없다** — `:core:auth`의 `AuthState`) · `usecase/`(`LoginWithGoogleUseCase`[교환 **앞에서** provider 이름을 온보딩 프리필 제안으로 기록 — #208]·`TestLoginUseCase`[#137 dev flavor 전용 수동 진입점 — `isAvailable`로 버튼 노출 여부까지 노출; 이 경로엔 provider 이름이 없어 제안을 **해제**한다]·`StartGuestSessionUseCase`[#279 — 이 경로에도 provider 이름이 없어 제안을 해제한 뒤 `LoginRepository.startGuestSession()`을 반환] — **게이트 신호 UseCase(`ObserveUserName`·`ObserveOnboardingChatDone`)는 삭제됐다**(게이트가 app으로 올라가며 app이 prefs를 직접 읽는다)) · `repository/`(**인터페이스** `LoginRepository` — `loginWithGoogle`·`testLogin`·`startGuestSession`).
- `data/remote/` — `dto/`(`@Serializable` 방어적 all-nullable `LoginResponseDto` + `toAuthTokens()` ACL — 한쪽 토큰만 온 응답을 여기서 실패로 만든다), `service/LoginService`(피처 소유 Retrofit, `POST auth/login` **하나**), `datasource/LoginRemoteDataSource`(service 호출 + `checkResponse` 언랩 seam).
- `data/repository/` — `LoginRepositoryImpl`(`runCatchingCancellable` **단일 에러 번역 지점** — HttpResponseException/IOException/기타 → 한국어 사용자 메시지 + 성공 시 `TokenManager.persist` → `login_completed`; `startGuestSession()`은 `TokenManager.ensureGuestSession()`을 부르고 `Result<Boolean>`의 `true`만 계측한다 — 토큰을 직접 `persist`하지 않는다, 커밋은 `:core:auth` 내부에서 끝난다), `TestLogin`(수동 로그인 seam 인터페이스 — 토큰을 **반환만** 한다; 구현 `TestLoginImpl`·요청 헬퍼 `acquireTestSession`은 `src/dev`).
- `data/di/` — `LoginServiceModule`(`@Provides` 공유 `Retrofit`→`LoginService`), `LoginRepositoryModule`(`@Binds` `LoginRepository`), `TestLoginModule`(**flavor 소스셋 2벌** — `src/dev`는 `TestLoginImpl`+`TestLoginService`, `src/prod`는 no-op `TestLogin`; variant마다 이 seam의 구현이 정확히 하나다). **`TokenProvider`/`TokenRefresher` 바인딩은 여기 없다** — `:core:auth` 소관.

## :core:auth 배선
- **이 피처가 `:core:auth`에 주는 것은 하나다**: 교환 결과(`TokenManager.persist(AuthTokens)`). **받는 것은 `authState` 하나**다(게이트는 app이 읽는다).
- **`TokenProvider`/`TokenRefresher` 실 바인딩은 더 이상 여기 없다** — `:core:auth`의 `AuthModule`이 제공한다. 이 피처는 OkHttp 스택을 모른다.
- `auth/login` 요청에는 **`AUTH_SKIP_HEADER`가 붙는다** — 교환은 아직 세션이 없을 때 나가는 요청이라 그 401이 `TokenAuthenticator`를 깨우면 갱신할 대상도 없이 강제 로그아웃 경로를 밟는다.
- **core:datastore 직접 소비는 계정 데이터뿐**: 이름 제안 쓰기(`setSuggestedName`)·게이트 신호 읽기(`userName`·`onboardingChatDone`). **토큰 키는 읽지도 쓰지도 않는다**(`:core:auth`만 만진다).

## 외부 선행조건
- **완료** — `res/values/strings.xml`의 `google_web_client_id`에 실제 OAuth **Web Client ID**(`app/src/prod/google-services.json`의 `oauth_client[client_type=3]`)가 배선됐다. prod Firebase 프로젝트 `untangle-a5c8e`에 Google 로그인 활성화 + package `untangle.ai.kr`의 **debug 키스토어 SHA-1 지문 등록** 완료(`336a2b57…4cf2`).
- **완료** — baseUrl은 core:network `BuildConfig.BASE_URL`(root `local.properties`의 실 백엔드, #120). auth 엔드포인트는 `/api/v1/auth/{login,refresh}` — 앞은 이 피처, 뒤는 `:core:auth` 소유.
- **완료** — dev flavor의 패키지 `untangle.ai.kr.dev`도 **prod Google Cloud 프로젝트**에 Android OAuth 클라이언트로 등록됐다(SHA-1 5종, 2026-09-03). Credential Manager가 보는 것은 `google_web_client_id`(prod Web 클라이언트 · `src/main` 단일값)와 Google Cloud의 패키지+지문 등록이지 `google-services.json`의 `oauth_client` 배열이 아니다 — dev json의 그 배열이 비어 있는 것은 **dev Firebase 프로젝트에 Google 로그인을 켜지 않았기 때문이고 의도된 상태다**(백엔드·audience도 prod 단일값을 공유한다).
- **남음** — OAuth 클라이언트는 **서명 인증서마다** 따로 등록해야 한다: prodRelease의 upload 키와 Play App Signing(Google 재서명) 지문을 각각 추가 등록해야 그 빌드에서 Google 로그인이 동작한다. dev flavor는 전 variant가 debug 키라 지문이 하나뿐이다. **dev 빌드의 Google 로그인 실기기 검증은 아직 하지 않았다**(#258 완료 기준 미체크).

## 테스트 로그인 (dev flavor 전용 — 개발 편의, 제품 계약 아님)
진입점은 **하나**다: 로그인 화면의 수동 버튼(`TestLogin`, #137). `POST auth/test-login` 지름길을 쓰고(요청 조립은 `src/dev` 소스셋 헬퍼 `acquireTestSession`), 토큰을 **반환만** 해서 `:core:auth`가 커밋한다(토큰 변이 단일 지점).

**콜드스타트 자동 우회(`AUTH_BYPASS`)는 2026-08-08 은퇴했다** — `:core:auth`에 public seam 하나와 buildType 바인딩 2벌을 두고 사던 값이 "debug에서 로그인 화면이 깜빡이지 않는 것" 하나였고, 이 버튼이 같은 목적을 그 피처 안에서 해결한다. 잃은 것은 앱을 켤 때 탭 한 번이다.

### 수동 진입점 — 로그인 화면 "개발 계정으로 로그인" 버튼(#137)
**이 버튼은 dev flavor에만 존재한다(devDebug·devRelease 둘 다).** prodRelease는 `TestLogin` 바인딩이 no-op(`isAvailable=false`)이고 `TestLoginImpl`·`TestLoginService`·`auth/test-login`·`TEST_KEY`가 아예 dex에 실리지 않는다.
- **목적**: 자동 우회를 꺼둔 채 실 Google 플로우를 기본으로 두면서도, 필요할 때 **한 탭으로** dev 세션에 들어간다(로그아웃 후 재진입·다른 기기/계정 상태 확인 등 자동 우회 1회 제한을 보완).
- **노출 규칙**: `TestLogin.isAvailable`이 `LoginContract.State.testLoginAvailable`로 흘러 **true일 때만 렌더**. dev 구현은 **`TEST_KEY` 존재만** 본다 — 키를 넣어 둔 개발 기기에서만 보인다. prod 바인딩은 `isAvailable=false`·`attempt()=null` no-op이라 버튼이 존재할 수 없다.
- **위계**: Google CTA **바로 아래**의 낮은 위계 텍스트 버튼(`UntangleButton` Text/Assistive/Small) — 실 CTA와 혼동되지 않게. 토큰만 사용.
- **흐름은 Google 경로와 동일 규약**: `Intent.TestSignIn` → `LoginStarted` → `TestLoginUseCase` → `LoginFinished`, 성공은 아무것도 하지 않고(게이트가 세션 관찰로 전환) 실패만 `SideEffect.ShowMessage` 스낵바(메시지 번역은 `LoginRepositoryImpl` 단일 지점).
- **prodRelease 안전성**: `TestLoginImpl`·`TestLoginService`·`TestLoginRequestDto`·`acquireTestSession`·`auth/test-login` 전부 `src/dev`에만 존재 — prodRelease APK dex 검증에서 `auth/test-login`·`TestLoginRequestDto`·`TestLoginService`·`TestLoginImpl`·`TEST_KEY` 5패턴 모두 0건. 단 `LoginScreen`/`LoginRepositoryImpl`이 `src/main`이라 **버튼 라벨·실패 메시지 문자열 리터럴은 prodRelease dex에 dead string으로 남는다**(도달 불가 분기 — 실행 경로·엔드포인트·키는 없음).

## 로그아웃 (DataStore 기반, Napzak식)
- **public 표면은 `LoginRoute`뿐이다** — 별도 `AuthController`(app-hoist 로그아웃 콜백) 같은 것은 없다. 로그아웃 UI/트리거는 이 피처가 소유하지 않는다.
- **수동 로그아웃**: `feature:settings`가 `AccountRepository.logout()` → `:core:auth`의 `TokenManager.signOut()`을 부른다 — 이 피처의 심볼은 하나도 거치지 않는다(feature ↛ feature). `signOut()`은 mutex 안에서 로컬을 먼저 비우고(강제 로그아웃과 같은 clear 경로) 그 뒤 refresh 토큰을 실어 `auth/logout`을 best-effort로 폐기한다(순서·실패 처리 계약은 `core/auth/CLAUDE.md`). 로컬 clear가 끝나는 즉시 인메모리 스냅샷 null → `authState`=`Unauthenticated` → 게이트가 로그인 화면으로 교체된다. app-hoist 콜백·재시작 없음.
- **강제 로그아웃**(갱신 실패/재사용 탐지)은 로컬만 비운다: `:core:auth`가 스토어를 비우고 관찰자가 반영한다(서버는 이미 거절한 상태라 폐기를 시도하지 않는다).
- **계정 데이터 동반 초기화(#129/#131)**: 토큰과 계정 키(이름 + **이름 제안**(#208) + 온보딩 챗 진입 플래그)가 **한 파일**이라 `clear()` 한 번이 전부를 비운다 — 다른 계정 재로그인 시 재온보딩(이름 스텝부터 온보딩 챗까지). **Revisit 마커(`lastRevisitDay`)는 예외로 남는다** — `clear()`가 그 키만은 지우지 않는다. 그 값이 뜻하는 "오늘 이 기기에서 회고를 이미 보여줬다"는 계정이 아니라 기기·날짜에 매인 사실이라, 함께 지우면 로그아웃 후 재로그인마다 같은 아침 회고가 다시 재생된다.
- **원격 revoke(`auth/logout`)는 이 피처에 없다** — 소유는 `:core:auth`다(`TokenManager.signOut()`이 호출). 이 피처가 아는 것은 그것을 부르는 쪽(`feature:settings`)이 있다는 사실뿐이고, 로그인 프로토콜(`auth/login`)과 토큰 수명주기(`auth/refresh`·`auth/logout`)의 경계가 여기서 갈린다(위 "역할" 참조).

## 계측 (`login_completed` · `login_failed`)
- **`login_completed`는 `LoginRepositoryImpl`에서만 발화**한다 — 언제나 세션이 커밋된 **뒤**다. 계정 경로는 private `commit(tokens, method)`가 `TokenManager.persist(tokens)`로 두 사본(메모리+prefs)을 세운 직후에, 게스트 경로는 커밋이 `:core:auth` 안에서 끝나므로 `ensureGuestSession()`이 성공을 돌려준 직후에 찍는다. `TokenManager` 자체는 어느 쪽에서도 계측을 하지 않는다(`:core:auth`는 계측을 모른다 — `core/auth/CLAUDE.md`). 두 경로 모두 401 rotation(`TokenManager.refreshBlocking`)을 지나지 않으므로 갱신마다 로그인 수가 부풀려지지 않는다. `method`는 **기본값이 없다** — 새 호출부는 셋 중 하나를 명시해야 한다. wire 값은 `google`(실 Google 로그인)·`dev`(로그인 화면 테스트 로그인 버튼)·`guest`(게스트 시작, #279) 셋이다 — `dev`는 dev flavor에서만 실제로 발화한다(prodRelease는 `TestLogin.isAvailable=false`라 이 경로에 도달하지 않는다). `guest`는 `TokenManager.ensureGuestSession()`이 `Result.success(true)`(새로 발급)를 준 경우에만 찍힌다 — 저장된 세션이 있어 호출되지 않은 `false`는 계측하지 않는다(찍으면 로그인 수가 부풀려진다).
- **`login_failed`의 `reason`은 `LoginFailureReason`의 `wire` 값이 전부**(고정 집합 — 서버 메시지를 그대로 싣지 않는다: 응답이 바뀌면 카디널리티가 늘고 분류 체계가 흔들린다). 분류는 두 곳에서만 붙는다: 서버 경로는 `LoginRepositoryImpl`의 단일 번역 지점이 `LoginFailure(reason, message)`로, Credential Manager 경로는 서버에 닿기 전이라 `toGoogleSignInReason()`이. `cancelled`(계정 선택 창 닫음)는 실패가 아니라 **시도 후 이탈**이라 별도 값으로 남긴다 — 실패율에 섞으면 백엔드가 고장난 것처럼 읽힌다.
- 발화는 `LoginViewModel.reportFailure()` 하나뿐 — 세 실패 경로(Google 서버 교환·테스트 로그인·Credential Manager)가 모두 이를 지나 **계측과 스낵바가 한쪽만 빠질 수 없다**.

### 계측 user id (`setUserId`) — 컴포지션 루트(`app`)가 동기화한다
- **id의 출처는 서버 계약 하나다**: `POST auth/login`의 `LoginResponse.userId`(UUID). 토큰 내부 구조(JWT claim)는 보지 않는다 — 서버 계약이 아닌 결합은 서버가 바꿔도 컴파일·테스트가 잡아주지 못한다. 이 피처는 그 값을 `AuthTokens.userId`에 실어 넘기는 것으로 역할이 끝난다.
- **`setUserId`/user property/Clarity 동기화는 `:core:auth`가 하지 않는다** — `TokenManager`는 `userId: StateFlow<String?>`만 노출한다(부르는 순간 토큰만 아는 모듈이 계측 벤더를 알게 되기 때문). 실제 배선은 `:app`의 `MainActivityViewModel`이 그 한 스트림을 관찰해서 한다 — 세션이 바뀌는 모든 경로(로그인·회전·하이드레이션·로그아웃 네 갈래)가 그 스트림 하나로 수렴하므로 배선 지점도 하나다. 승계 규칙(갱신 응답엔 userId가 없어 저장된 값을 유지)은 `TokenManager.persist()`의 계약이고 이 피처·app 어느 쪽도 다시 판단하지 않는다(`core/auth/CLAUDE.md`).
- **UUID 형태를 클라이언트가 검증하지 않는다.** 형태는 서버가 보장하는 로그인 정책이라 클라이언트가 한 번 더 판정할 근거가 없고, 유일한 실질 케이스였던 dev `test-login` 세션은 애초에 `userId`를 받지 않아 익명이다(그 세션의 GA 지표는 관심 대상이 아니다).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`(계측 seam — `LoginRepositoryImpl`·`LoginViewModel` 주입) + Hilt.
- 명시 선언: **`projects.core.auth`**(`TokenManager`·`AuthTokens`) · `projects.core.network`(전송 요소·`checkResponse`) · `projects.core.datastore`(계정 데이터 — 이름 제안·게이트 신호) · `libs.retrofit.core` · `libs.kotlinx.serialization.json`(service·DTO) · `libs.kotlinx.coroutines.android` · `libs.androidx.credentials`·`libs.androidx.credentials.play.services.auth`·`libs.googleid`(Google 로그인). serialization 플러그인.
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). DTO/전송 예외를 presentation/domain으로 누설 금지(ACL·에러 번역은 `data/`에서 종료).

## 관례
- **Gate만 public, 나머지 전부 `internal`**(계약 §4).
- 로그인 성공은 **전역 `authState`(`:core:auth`)를 뒤집을 뿐** — 네비게이션 효과 없음(게이트가 콘텐츠 교체). 실패만 `SideEffect.ShowMessage` 스낵바.
- ViewModel은 `core:common` `BaseViewModel` 상속(로그인). 게이트 VM은 상태만 반영하는 plain `ViewModel`.
- **토큰 타입을 import하지 않는다** — 이 피처가 아는 `:core:auth` 심볼은 `TokenManager`·`AuthTokens` 둘뿐이고, 그중 토큰 문자열이 드러나는 것은 커밋 직전의 `AuthTokens` 하나다(`AuthState`는 게이트를 가져간 app이 읽는다).
- 색/문구 하드코딩 금지 — 스크린은 `UntangleTheme` 토큰·한국어 카피.

## 관련 모듈
- **`:core:auth`**(토큰 수명주기 — 이 피처가 교환 결과를 넘기고 `authState`를 읽는다)·`:core:network`(전송 요소)·`:core:datastore`(계정 데이터)·`:core:designsystem`(스플래시/로그인 아톰: `TangleFace`·`UntangleButton`·`UntangleLoadingDots`)·`:app`(게이트 소유 — 이 피처의 `LoginRoute()`를 `Login` 분기에서 렌더).
```
