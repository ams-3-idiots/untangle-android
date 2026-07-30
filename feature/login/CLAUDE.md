# :feature:login — Google 로그인 필수 게이트 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **필수 로그인 게이트(#129) + 온보딩 챗 pending 신호(#131)**. app이 전체 UI를 `LoginGate(onboarding = { OnboardingNameRoute() }) { onboardingChatPending -> UntangleApp(...) }`로 감싸고, **세션이 있을 때만** 앱 콘텐츠를 그린다. 세션이 없으면 로그인 화면, 콜드 스타트 세션·이름 복원 중엔 스플래시, 세션은 있는데 **이름 미설정이면 `onboarding` 슬롯을 렌더**(완료 판정 SSOT = `core:datastore` `UserPreferencesDataSource.userName` 존재). **온보딩 이름 화면 자체는 feature:onboarding 소유** — 게이트는 *언제* 보여줄지만 결정하고, *무엇을* 그릴지는 app이 슬롯으로 주입한다(feature↛feature라 login은 onboarding을 import하지 않는다).
- 진입점 `LoginGate(onboarding, content)` — 다른 피처와 달리 **백스택 목적지도 오버레이도 아니다.** 전체 nav host **위에** 얹혀(chat의 `ChatSheet`가 NavDisplay entry가 아닌 것과 유사) 전역 세션 상태를 관찰하며 스플래시/로그인/온보딩 슬롯/앱 콘텐츠를 교체한다. 그래서 `EntryProviderScope` helper가 없고 NavKey를 정의·소비하지 않는다.
- **로그아웃은 DataStore가 흐르게 한다(single source of truth)**: `SessionManager`가 공유 세션 스토어(`core:datastore` `SessionPreferencesDataSource.session`)를 **지속 관찰**하므로, 스토어가 비면(누가 비웠든) 인메모리 스냅샷이 null이 되고 `loginState`가 `Unauthenticated`로 전환돼 게이트가 로그인 화면으로 복귀한다. 두 경로가 모두 이 게이트로 자동 흐른다: ① **강제 로그아웃** — refresh 재사용/실패 시 `SessionManager`가 세션 클리어. ② **수동 로그아웃** — `feature:settings`가 `core:datastore` 세션 스토어를 직접 비운다(§3-A 로그아웃 seam; app-hoist 콜백·재시작 없음). 로그아웃은 이 피처의 **UI 소유가 아니다** — 진입점은 설정 화면이고 이 피처는 스토어를 관찰만 한다.
- Google 로그인은 **Credential Manager**(androidx.credentials + googleid)로 idToken을 받아 백엔드(`POST api/v1/auth/login`)에 교환한다. AI 대화 전송처럼 이 피처가 실제 원격 통신을 소유한다.

## 공개 표면
- **`LoginGate`만 public** (루트 패키지 `com.untangle.feature.login`). 나머지(ViewModel·Screen·Route·UseCase·Repository·RemoteDataSource·service·DTO·SessionManager)는 전부 `internal`.

## 여기 두는 것
- `LoginGate.kt` — **유일한 public** 진입점. 네 상태(Loading→스플래시 / Unauthenticated→로그인 / Onboarding→`onboarding()` 슬롯[화면은 feature:onboarding 소유·app이 주입] / App→content)를 스위칭. `content`는 `onboardingChatPending: Boolean`을 받는다 — **온보딩 챗을 아직 한 번도 열지 않았으면 true**(#131 · 의미 개정 #152, DataStore `onboardingChatDone` 파생 — 세션·이름은 있는데 그 플래그가 false). true면 app이 온보딩 챗 시트를 강제 렌더(dismiss 불가)하고, feature:chat이 **시트 진입 시점**에 플래그를 영속하면 곧 false로 흐른다 — 이번 세션을 [홈으로 가기]까지 붙잡는 것은 app의 시트 래치 몫이고(`app/CLAUDE.md`), **강제는 최초 1회 세션으로 소진된다**(온보딩을 못 끝냈어도 다음 실행은 홈 직행 — 근거는 `feature:chat/CLAUDE.md` `[#152]`). 인메모리 세션 신호(#129 `justOnboarded` 폐기)가 아니라 프로세스 데스·재실행에도 유지.
- `presentation/` — `LoginGateViewModel`(게이트 신호만 노출, plain `ViewModel` — auth × userName × onboardingChatDone `combine` 3원 파생), `SplashScreen`, `login/`(MVI: `LoginContract`·`LoginViewModel`[`BaseViewModel`]·`LoginScreen`[stateless]·`LoginRoute`[스낵바 로컬 호스팅 — 게이트가 app Scaffold 위라 자체 Scaffold]·`GoogleSignInHelper`[Credential Manager]). 화면 전용 컴포저블이 커지면 `presentation/component/`로 분리(#75 규약).
- `domain/` — `model/`(`LoginState`·`LoginProvider`·`LoginErrorType`[`HttpErrorType` 구현]) · `usecase/`(`LoginWithGoogle`·`DevLogin`[#137 debug 전용 수동 진입점 — `isAvailable`로 버튼 노출 여부까지 노출]·`Logout`·`ObserveAuthState`·`ObserveUserName`[#129 게이트 신호 — 이름 **저장**(`SetUserName`)은 feature:onboarding 소유]·`ObserveOnboardingChatDone`[#131 게이트 신호 — **진입 기록**(시트를 연 순간 1회, #152)은 feature:chat 소유]) · `repository/`(**인터페이스** `LoginRepository`).
- `data/remote/` — `dto/`(`@Serializable` 방어적 all-nullable 응답 DTO), `service/LoginApi`(피처 소유 Retrofit, `Response<Dto>` 반환; refresh/logout에 `X-Untangle-Auth-Skip` 헤더), `datasource/LoginRemoteDataSource`(service 호출 + `checkResponse` 언랩 seam; logout은 204라 언랩 안 함).
- `data/repository/` — `InMemorySessionStore`(동기 토큰 스냅샷 + `loginState`), `SessionTokenProvider`(core:network **`TokenProvider` 실 바인딩**), `SessionManager`(**모든 토큰 수명주기의 단일 소유** — 로그인 persist·로그아웃 clear·single-flight refresh; core:network **`TokenRefresher` 실 바인딩**), `LoginRepositoryImpl`(`runCatching` **단일 에러 번역 지점** — HttpResponseException/IOException/기타 → 한국어 사용자 메시지).
- `data/di/` — `LoginServiceModule`(`@Provides` 공유 `Retrofit`→`LoginApi`), `LoginNetworkModule`(`@Binds` `TokenProvider`·`TokenRefresher`·`LoginRepository`).

## core:network / core:datastore 배선
- **core:network 실 바인딩 제공처**: core:network는 `TokenProvider`/`TokenRefresher` 기본 바인딩이 없다(로그인 필수 피처가 항상 제공). 이 피처의 `LoginNetworkModule`이 `SessionTokenProvider`(→`TokenProvider`)·`SessionManager`(→`TokenRefresher`)를 `@Binds`로 제공해 공유 OkHttp 스택을 완성한다. `@HiltAndroidApp` app(= feature:login 포함)에서 전체 그래프가 검증된다.
- **DI 사이클 없음**: `SessionManager → LoginRemoteDataSource → LoginApi → Retrofit`이지만, core:network가 `Retrofit`을 `dagger.Lazy<Call.Factory>`로 지연 빌드하므로 OkHttp `Authenticator`(=`TokenRefresher`=SessionManager)는 **첫 요청 때** 생성된다(싱글턴 생성 이후). Lazy가 사이클을 끊는다.
- **core:datastore 세션 저장 소비**: 영속 세션(access/refresh 토큰 + 절대 만료 시각)은 `SessionPreferencesDataSource`에 저장된다. `SessionManager`는 로그인/로그아웃/rotation에서 이 스토어에 쓰고(메모리 우선 기록으로 로그인 직후 stale 토큰 읽기 방지 후 prefs 갱신), **`session` Flow를 지속 관찰**한다 — 첫 방출은 콜드 스타트 하이드레이션, 이후 방출은 **외부 clear**(예: `feature:settings` 로그아웃)를 인메모리 스냅샷에 반영해 게이트를 로그인으로 되돌린다.

## 외부 선행조건
- **완료** — `res/values/strings.xml`의 `google_web_client_id`에 실제 OAuth **Web Client ID**(`app/google-services.json`의 `oauth_client[client_type=3]`)가 배선됐다. Firebase 프로젝트 `untangle-a5c8e`에 Google 로그인 활성화 + **debug 키스토어 SHA-1 지문 등록** 완료(`336a2b57…4cf2`).
- **완료** — baseUrl은 core:network `BuildConfig.BASE_URL`(root `local.properties`의 실 백엔드, #120). auth 엔드포인트는 `/api/v1/auth/{login,refresh,logout}`.
- **남음** — 인증서 지문은 **서명 인증서마다 다르다**: release 키스토어(아직 서명 구성 없음)와 Play App Signing(Google 재서명) 지문은 각각 Firebase에 **추가 등록**해야 그 빌드에서 로그인이 동작한다. 현재 등록된 debug 지문으로는 debug 빌드만 유효.

## debug 로그인 우회 (개발 편의 — 제품 계약 아님)
진입점은 **두 개**이고 서로 독립이다: 콜드스타트 **자동 우회**(`StartupAutoLogin`)와 로그인 화면의 **수동 버튼**(`DevLogin`, #137). 둘 다 같은 `POST auth/test-login` 지름길을 쓰고(요청 조립은 debug 소스셋 공용 헬퍼 `acquireTestSession`), 토큰을 **반환만** 해서 `SessionManager`가 `persist()`한다(토큰 변이 단일 지점).

### ① 자동 우회 — `StartupAutoLogin`
- **목적**: debug 빌드에서 매번 Google 로그인을 거치지 않고 앱을 연다. `StartupAutoLogin` seam(`data/repository/`)을 `SessionManager`가 **콜드스타트 첫 빈 세션 방출 시 1회** 조회하고, 세션을 얻으면 `persist()`한다(게이트가 Unauthenticated로 넘어가기 **전**에 시도 → 로그인 화면 깜빡임 없음).
- **바인딩은 buildType 분리**(core:analytics `@Binds` 선례): **release**=no-op(`{ null }` — 실 Google 로그인만이 유일 경로) / **debug**=`DebugStartupAutoLogin`(`POST auth/test-login`으로 **실 세션** 발급). 가짜 인증 상태가 아니라 서버 발급 토큰이라 chat AI·신고·401 rotation까지 프로덕션과 동일하게 동작한다.
- **스위치**: gitignore된 root `local.properties`의 `AUTH_BYPASS=true`(+`TEST_KEY`). **둘 다 debug buildType에만 `buildConfigField`로 방출** — release 아티팩트엔 필드도 클래스도 없다(dex 검증 0건). 기본값 `false`라 플래그를 안 넣으면 debug도 실 로그인 경로 그대로 → **로그인 플로우 테스트에 코드 수정 불필요**.
- **실패는 항상 로그인 화면으로 degrade**(오프라인·서버 다운·키 없음/오배치) — 예외를 삼키지 않고 `UntangleAuth` 태그로 로깅. 우회는 **프로세스당 1회**만 시도하므로 로그아웃 후에는 다시 로그인 화면이 뜬다(자동 재로그인 아님).

### ② 수동 진입점 — 로그인 화면 "개발 계정으로 로그인" 버튼(#137)
- **목적**: 자동 우회를 꺼둔 채 실 Google 플로우를 기본으로 두면서도, 필요할 때 **한 탭으로** dev 세션에 들어간다(로그아웃 후 재진입·다른 기기/계정 상태 확인 등 자동 우회 1회 제한을 보완).
- **노출 규칙**: `DevLogin.isAvailable`이 `LoginContract.State.devLoginAvailable`로 흘러 **true일 때만 렌더**. debug 구현은 **`TEST_KEY` 존재만** 본다 — **`AUTH_BYPASS`는 보지 않는다**(버튼 자체가 opt-in이라 자동 우회와 독립). release 바인딩은 `isAvailable=false`·`attempt()=null` no-op이라 버튼이 존재할 수 없다.
- **위계**: Google CTA **바로 아래**의 낮은 위계 텍스트 버튼(`UntangleButton` Text/Assistive/Small) — 실 CTA와 혼동되지 않게. 토큰만 사용.
- **흐름은 Google 경로와 동일 규약**: `Intent.DevSignIn` → `LoginStarted` → `DevLoginUseCase` → `LoginFinished`, 성공은 아무것도 하지 않고(게이트가 세션 관찰로 전환) 실패만 `SideEffect.ShowMessage` 스낵바(메시지 번역은 `LoginRepositoryImpl` 단일 지점).
- **release 안전성**: `DebugDevLogin`·`DebugTestLoginApi`·`acquireTestSession`·`auth/test-login`·`AUTH_BYPASS` 전부 debug 소스셋에만 존재 — release APK dex 검증 0건. 단 `LoginScreen`/`LoginRepositoryImpl`이 `src/main`이라 **버튼 라벨·실패 메시지 문자열 리터럴은 release dex에 dead string으로 남는다**(도달 불가 분기 — 실행 경로·엔드포인트·키는 없음).

## 로그아웃 (DataStore 기반, Napzak식)
- **public 표면은 `LoginGate`뿐이다** — 별도 `AuthController`(app-hoist 로그아웃 콜백) 같은 것은 없다(그 아이디어는 폐기됨). 로그아웃 UI/트리거는 이 피처가 소유하지 않는다.
- **수동 로그아웃 = DataStore clear**: `feature:settings`가 로그아웃 확정 시 `core:datastore` `SessionPreferencesDataSource.clear()`를 **직접** 호출한다(feature ↛ feature이므로 `feature:login` 심볼을 import하지 않는다). `SessionManager`가 그 스토어를 관찰하고 있으므로 clear → 인메모리 스냅샷 null → `loginState`=`Unauthenticated` → 게이트가 로그인 화면 교체. app-hoist 콜백·재시작 없음.
- **강제 로그아웃**(refresh 재사용/실패)도 같은 경로: `SessionManager`가 스토어를 비우고 관찰자가 반영. `SessionManager.logout()`(best-effort 원격 revoke 후 clear) 역량은 배선 완료·준비됨.
- **온보딩 뒤로가기 로그아웃도 같은 seam**: feature:onboarding의 `SignOutUseCase`가 세션 스토어를 직접 비우면(§3-A, settings 선례) `SessionManager` 관찰로 게이트가 로그인 화면 복귀 — login 심볼 import 없음.
- **user prefs 동반 초기화(#129/#131)**: 세션을 비우는 모든 경로(설정 수동 로그아웃·`SessionManager.logout()`·강제 로그아웃)가 `UserPreferencesDataSource.clear()`(온보딩 이름 + 온보딩 챗 진입 플래그 + Revisit 마커)를 함께 호출한다 — 다른 계정 재로그인 시 재온보딩(이름 스텝부터 온보딩 챗까지). (예외: 온보딩 뒤로가기는 이름이 아직 미저장인 화면이라 세션 clear만으로 충분.)
- 이 피처의 로그아웃 **역량**(`LogoutUseCase`/`repository.logout`/`SessionManager.logout`)은 원격 revoke가 필요한 경우를 위해 유지된다 — 현재 설정 화면의 로그아웃은 스토어 clear만으로 게이트를 뒤집는 최소 경로를 쓴다.

## 계측 (`login_completed` · `login_failed`)
- **`login_completed`는 `SessionManager.persist()`에서만 발화**한다 — 두 사본(메모리+prefs)이 모두 커밋된 뒤이자, 세션이 생기는 유일한 지점. `persist(dto, method)`의 `method`가 **null이면 로그인이 아니다**: 401 rotation도 같은 함수를 지나므로 무조건 찍으면 로그인 수가 부풀려진다. **새 호출부는 기본값 없이 둘 중 하나를 골라야 한다.** wire 값 `google`(실 로그인) / `dev`(로그인 화면 dev 버튼) / `auto`(콜드스타트 자동 우회) — 뒤 둘은 debug seam이라 release에선 나올 수 없다.
- **`login_failed`의 `reason`은 `LoginFailureReason`의 `wire` 값이 전부**(고정 집합 — 서버 메시지를 그대로 싣지 않는다: 응답이 바뀌면 카디널리티가 늘고 택소노미가 흔들린다). 분류는 두 곳에서만 붙는다: 서버 경로는 `LoginRepositoryImpl`의 단일 번역 지점이 `LoginFailure(reason, message)`로, Credential Manager 경로는 서버에 닿기 전이라 `toGoogleSignInReason()`이. `cancelled`(계정 선택 창 닫음)는 실패가 아니라 **시도 후 이탈**이라 별도 값으로 남긴다 — 실패율에 섞으면 백엔드가 고장난 것처럼 읽힌다.
- 발화는 `LoginViewModel.reportFailure()` 하나뿐 — 세 실패 경로(Google 서버 교환·dev 로그인·Credential Manager)가 모두 이를 지나 **계측과 스낵바가 한쪽만 빠질 수 없다**.

### 계측 user id (`setUserId`) — 서버 `LoginResponse.userId` 단일 출처
- **id의 출처는 서버 계약 하나다**: `POST auth/login`의 `LoginResponse.userId`(36자 UUID). 토큰 내부 구조(JWT claim)는 보지 않는다 — 서버 계약이 아닌 결합은 서버가 바꿔도 컴파일·테스트가 잡아주지 못한다. 추출은 `analyticsUserId()` 한 함수뿐이라 출처가 바뀌면 그 하나만 고친다.
- **`refresh`·debug `test-login` 응답엔 userId가 없다**(서버 스키마가 `TokenResponse`로 갈린다). 그래서 **저장된 값이 유일한 출처**다: `StoredSession.userId`로 세션과 함께 영속되고(`core:datastore` 세션 prefs, 키 `userId`), 프로세스 재시작 뒤에도 같은 값을 읽는다. 응답에 userId가 없는 경로는 `carriedUserId()`로 **기존 값을 승계**한다 — 부재를 그대로 덮으면 첫 rotation에서 식별자가 사라져 세션 도중 익명이 된다.
- **저장된 값이 없으면 익명**(`setUserId` 미호출): **dev 로그인(`test-login`) 세션은 영구 익명이고, 이는 의도된 결과다** — dev 세션은 분석 대상이 아니고 실사용자 데이터와 섞이지 않는 편이 낫다. 저장 이전에 만들어진 세션도 재로그인 전까지 익명이다(마이그레이션 경로 없음 — 서버가 `refresh`에 userId를 주지 않고 사용자 조회 엔드포인트도 없다. `/api/v1/me`는 DELETE 전용).
- **fail-closed**: UUID 형태가 아니면 `setUserId`를 **호출하지 않는다**(틀린 id는 서로 다른 사람의 이벤트를 한 사람으로 합치므로 없는 것보다 나쁘다). 이메일·공백이 걸러져 GA4 PII 정책 위반도 함께 막힌다. 경계는 `AnalyticsUserIdTest`가 고정한다.
- 배선은 `SessionManager.syncAnalyticsIdentity()` 하나를 두 곳에서 부른다: **`persist()`**(로그인 성공 — `login_completed`보다 먼저 불러 그 이벤트부터 id가 붙는다; rotation도 지나지만 승계된 같은 값이라 멱등) + **`prefs.session.collect`**(콜드스타트 하이드레이션 — 여기가 빠지면 재실행 후 모든 이벤트가 익명이 된다). GA4와 Clarity에 **같은 값을 같은 시점에** 넣는 지점이기도 하다.
- **로그아웃 네 경로(설정 수동·온보딩 뒤로가기·`logout()`·강제)는 개별 배선하지 않는다** — 전부 세션 스토어를 비우고 그 방출이 `collect`로 오므로 그 지점의 `setUserId(null)` 하나가 넷을 덮는다(계정 삭제도 같은 clear를 지나므로 `feature:settings` 수정 불요). 저장된 `userId` 키도 `clear()`가 함께 지운다 — 남으면 다음 사용자의 이벤트가 이전 사용자에게 붙는다. 세션은 있는데 저장된 식별자가 없는 경우엔 **지우지 않는다** — 그러면 익명이 로그아웃과 구분되지 않는다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`(계측 seam — `SessionManager`·`LoginViewModel` 주입) + Hilt.
- 명시 선언: `projects.core.network`(전송 요소 + Auth seam 제공처) · `projects.core.datastore`(세션 저장) · `libs.retrofit.core` · `libs.kotlinx.serialization.json`(service·DTO) · `libs.kotlinx.coroutines.android`(SessionManager scope/Mutex/runBlocking) · `libs.androidx.credentials`·`libs.androidx.credentials.play.services.auth`·`libs.googleid`(Google 로그인). serialization 플러그인.
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). DTO/전송 예외를 presentation/domain으로 누설 금지(ACL·에러 번역은 `data/`에서 종료).

## 관례
- **Gate만 public, 나머지 전부 `internal`**(계약 §4).
- 로그인 성공은 **전역 loginState를 뒤집을 뿐** — 네비게이션 효과 없음(게이트가 콘텐츠 교체). 실패만 `SideEffect.ShowMessage` 스낵바.
- ViewModel은 `core:common` `BaseViewModel` 상속(로그인). 게이트 VM은 상태만 반영하는 plain `ViewModel`.
- 색/문구 하드코딩 금지 — 스크린은 `UntangleTheme` 토큰·한국어 카피.

## 관련 모듈
- `:core:network`(전송 요소·Auth seam 계약 — 이 피처가 실 바인딩 제공)·`:core:datastore`(세션 영속)·`:core:designsystem`(스플래시/로그인 아톰: `TangleFace`·`UntangleButton`·`UntangleLoadingDots`)·`:feature:onboarding`(게이트 `onboarding` 슬롯이 렌더하는 이름 화면 소유 — 직접 의존 없음, 주입은 app)·`:app`(`LoginGate(onboarding, content)`로 `UntangleApp()`을 감싸 게이트 조립 + 슬롯 주입).
```
