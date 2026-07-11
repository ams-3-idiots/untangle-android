# :feature:auth — Google 로그인 필수 게이트 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- **필수 로그인 게이트**. app이 전체 UI를 `AuthGate { UntangleApp() }`로 감싸고, **세션이 있을 때만** 앱 콘텐츠를 그린다. 세션이 없으면 로그인 화면, 콜드 스타트 세션 복원 중엔 스플래시.
- 진입점 `AuthGate(content)` — 다른 피처와 달리 **백스택 목적지도 오버레이도 아니다.** 전체 nav host **위에** 얹혀(chat의 `ChatSheet`가 NavDisplay entry가 아닌 것과 유사) 전역 세션 상태를 관찰하며 스플래시/로그인/앱 콘텐츠를 교체한다. 그래서 `EntryProviderScope` helper가 없고 NavKey를 정의·소비하지 않는다.
- **강제 로그아웃 경로가 이 게이트로 자동 흐른다**: refresh 재사용/실패 → `SessionManager`가 세션 클리어 → `authState`가 `Unauthenticated`로 전환 → 로그인 화면 복귀.
- Google 로그인은 **Credential Manager**(androidx.credentials + googleid)로 idToken을 받아 백엔드(`POST api/v1/auth/login`)에 교환한다. AI 대화 전송처럼 이 피처가 실제 원격 통신을 소유한다.

## 공개 표면
- **`AuthGate`만 public** (루트 패키지 `com.untangle.feature.auth`). 나머지(ViewModel·Screen·Route·UseCase·Repository·RemoteDataSource·service·DTO·SessionManager)는 전부 `internal`.

## 여기 두는 것
- `AuthGate.kt` — **유일한 public** 진입점. 세 상태(Loading→스플래시 / Unauthenticated→로그인 / Authenticated→content)를 스위칭.
- `presentation/` — `AuthGateViewModel`(게이트 신호만 노출, plain `ViewModel`), `SplashScreen`, `login/`(MVI: `LoginContract`·`LoginViewModel`[`BaseViewModel`]·`LoginScreen`[stateless]·`LoginRoute`[스낵바 로컬 호스팅 — 게이트가 app Scaffold 위라 자체 Scaffold]·`GoogleSignInHelper`[Credential Manager]). 화면 전용 컴포저블이 커지면 `presentation/component/`로 분리(#75 규약).
- `domain/` — `model/`(`AuthState`·`AuthProvider`·`AuthErrorType`[`HttpErrorType` 구현]) · `usecase/`(`LoginWithGoogle`·`Logout`·`ObserveAuthState`) · `repository/`(**인터페이스** `AuthRepository`).
- `data/remote/` — `dto/`(`@Serializable` 방어적 all-nullable 응답 DTO), `service/AuthApi`(피처 소유 Retrofit, `Response<Dto>` 반환; refresh/logout에 `X-Untangle-Auth-Skip` 헤더), `datasource/AuthRemoteDataSource`(service 호출 + `checkResponse` 언랩 seam; logout은 204라 언랩 안 함).
- `data/repository/` — `InMemorySessionStore`(동기 토큰 스냅샷 + `authState`), `SessionTokenProvider`(core:network **`TokenProvider` 실 바인딩**), `SessionManager`(**모든 토큰 수명주기의 단일 소유** — 로그인 persist·로그아웃 clear·single-flight refresh; core:network **`TokenRefresher` 실 바인딩**), `AuthRepositoryImpl`(`runCatching` **단일 에러 번역 지점** — HttpResponseException/IOException/기타 → 한국어 사용자 메시지).
- `data/di/` — `AuthServiceModule`(`@Provides` 공유 `Retrofit`→`AuthApi`), `AuthNetworkModule`(`@Binds` `TokenProvider`·`TokenRefresher`·`AuthRepository`).

## core:network / core:datastore 배선
- **core:network 실 바인딩 제공처**: core:network는 `TokenProvider`/`TokenRefresher` 기본 바인딩이 없다(로그인 필수 피처가 항상 제공). 이 피처의 `AuthNetworkModule`이 `SessionTokenProvider`(→`TokenProvider`)·`SessionManager`(→`TokenRefresher`)를 `@Binds`로 제공해 공유 OkHttp 스택을 완성한다. `@HiltAndroidApp` app(= feature:auth 포함)에서 전체 그래프가 검증된다.
- **DI 사이클 없음**: `SessionManager → AuthRemoteDataSource → AuthApi → Retrofit`이지만, core:network가 `Retrofit`을 `dagger.Lazy<Call.Factory>`로 지연 빌드하므로 OkHttp `Authenticator`(=`TokenRefresher`=SessionManager)는 **첫 요청 때** 생성된다(싱글턴 생성 이후). Lazy가 사이클을 끊는다.
- **core:datastore 세션 저장 소비**: 영속 세션(access/refresh 토큰 + 절대 만료 시각)은 `SessionPreferencesDataSource`에 저장되고 `SessionManager`가 유일한 소비자. 메모리 우선 기록(로그인 직후 stale 토큰 읽기 방지) 후 prefs 갱신.

## 외부 선행조건 (교체 필요)
- `res/values/strings.xml`의 `google_web_client_id`는 **placeholder(`REPLACE_WITH_WEB_CLIENT_ID`)**. Firebase 콘솔에서 Google 로그인 활성화 후 발급되는 OAuth **Web Client ID**(app `google-services.json`의 `oauth_client`)로 교체해야 실제 로그인이 동작한다.
- 백엔드 auth 엔드포인트(`/api/v1/auth/{login,refresh,logout}`)와 baseUrl(현재 core:network placeholder `https://example.com/`)이 확정돼야 E2E 동작.

## 로그아웃 UI (연기)
- 로그아웃 **역량**(`LogoutUseCase`/`repository.logout`/`SessionManager.logout`)은 배선 완료·준비됨. **수동 로그아웃 버튼은 feature:todo에 넣지 않았다**(그 모듈은 다른 브랜치에서 재설계 중). 강제 로그아웃 경로(refresh 재사용/실패)는 완전 배선됨. `LogoutUseCase`는 현재 UI 미참조일 수 있다 — 설정 화면 확정 후 배선.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` + Hilt.
- 명시 선언: `projects.core.network`(전송 요소 + Auth seam 제공처) · `projects.core.datastore`(세션 저장) · `libs.retrofit.core` · `libs.kotlinx.serialization.json`(service·DTO) · `libs.kotlinx.coroutines.android`(SessionManager scope/Mutex/runBlocking) · `libs.androidx.credentials`·`libs.androidx.credentials.play.services.auth`·`libs.googleid`(Google 로그인). serialization 플러그인.
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). DTO/전송 예외를 presentation/domain으로 누설 금지(ACL·에러 번역은 `data/`에서 종료).

## 관례
- **Gate만 public, 나머지 전부 `internal`**(계약 §4).
- 로그인 성공은 **전역 authState를 뒤집을 뿐** — 네비게이션 효과 없음(게이트가 콘텐츠 교체). 실패만 `SideEffect.ShowMessage` 스낵바.
- ViewModel은 `core:common` `BaseViewModel` 상속(로그인). 게이트 VM은 상태만 반영하는 plain `ViewModel`.
- 색/문구 하드코딩 금지 — 스크린은 `UntangleTheme` 토큰·한국어 카피.

## 관련 모듈
- `:core:network`(전송 요소·Auth seam 계약 — 이 피처가 실 바인딩 제공)·`:core:datastore`(세션 영속)·`:core:designsystem`(스플래시/로그인 아톰: `TangleFace`·`UntangleButton`·`UntangleLoadingDots`)·`:app`(`AuthGate`로 `UntangleApp()`을 감싸 게이트 조립).
```
