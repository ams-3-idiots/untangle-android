# :core:auth — 토큰 수명주기 (메모리 캐시 · 영속 · 401 갱신 · 폐기)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
**토큰만 관리한다.** 로그인 화면도, 자격 증명 교환도, 로그아웃 UI도 여기 없다. 이 모듈이 쥐는 것은 토큰 한 벌의 일생 — 커밋 · 동기 스냅샷 · 영속 사본 · 콜드스타트 하이드레이션 · 401 반응형 갱신 · 서버 세션 폐기 — 이고, 바깥에서 **토큰 문자열을 꺼낼 방법은 없다**(요청에 붙이는 일은 `core:network`의 seam이 한다).

`feature:auth`가 아니라 `core:auth`인 이유는 계약 §1.1(`feature ↛ feature`)이다 — `feature:login`이 이걸 의존해야 하므로 core여야 한다.

## 엔드포인트 소유 경계
| 엔드포인트 | 소유 | 이유 |
|---|---|---|
| `POST auth/login` | `feature:login` | 로그인 **프로토콜**(provider·idToken·기기 정보)이다. 응답은 [TokenManager.persist]로 넘어온다 |
| `POST auth/refresh` | **여기** | 토큰 **수명주기**다. 갱신은 mutex를 쥔 채 블로킹하므로 호출자를 고를 수 없다 |
| `POST auth/logout` | **여기** | 폐기가 **본문의 refresh 토큰**으로 세션을 식별하는데 그 토큰은 이 모듈 밖으로 나가지 않는다. **언제** 로그아웃할지는 설정 화면이 정하고(`TokenManager.signOut()` 호출), **어떻게**는 여기가 안다 |

## 여기 두는 것 (평면 — api/impl 분리 없음)
- `TokenManager`(public `@Singleton` **구체 클래스**) — `start()` · `authState` · `persist(AuthTokens)` · `signOut()` + internal `refreshBlocking()`. **인터페이스를 두지 않는다**: 구현이 하나뿐이고 buildType 변형도 없다. `core:analytics`의 `api/impl` 분리(#230)는 벤더 교체(Firebase↔Stub)가 근거였고 여기엔 그 축이 없어 같은 관례를 따르지 않는다.
- `TokenMemoryCache`(internal) — AtomicReference 동기 스냅샷 + `authState`. **`core:network`의 `TokenProvider`를 직접 구현한다** — 매 요청 `token()`을 읽어 가는 것이 이 캐시의 존재 이유라, 위임만 하는 어댑터를 하나 더 두면 같은 말을 두 번 하는 셈이다.
- `AuthTokenRefresher`(internal) — `TokenRefresher` → `TokenManager.refreshBlocking` 위임. **이건 남긴다**(위 어댑터를 없앤 것과 어긋나 보이지만 목적이 다르다): `TokenRefresher`를 public `TokenManager`의 상위 타입으로 얹으면 그 타입을 컴파일하는 모든 소비자(컴포지션 루트 포함)의 클래스패스에 `core:network`가 올라와야 한다. 전송 계층 타입을 공개 표면에서 떼어내는 것이 이 클래스의 존재 이유다.
- `AuthTokens` · `AuthState`(public) · `StartupAuthBootstrap`(public seam) · `remote/`(internal: `AuthService`·`AuthRemoteDataSource`·DTO) · `di/AuthModule`.

## 불변식
- **토큰 변이 지점은 `TokenManager` 하나다**: `persist()`(로그인·부트스트랩·갱신 전부 여기로 수렴) · `signOut()`(사용자 로그아웃) · `forceLogout()`(갱신 실패) · 저장소 관찰(외부 clear). 순서는 **메모리 먼저, 그다음 영속 사본** — 뒤집으면 로그인 직후 나가는 요청이 아직 비어 있는 스냅샷을 읽는다.
- **하이드레이션은 `start()`가 건다 — 생성자가 아니다.** 생성자에 관찰을 걸면 "누가 이 싱글턴을 먼저 주입하느냐"에 시점이 달리고, 아무도 주입하지 않으면 아예 돌지 않는다. 부르는 곳은 컴포지션 루트(`MainActivityViewModel.init`)이고 **멱등**이다(중복 수집이면 방출마다 캐시를 두 번 쓰고 계측 신원도 두 번 나간다).
- **`authState`의 기준은 access가 아니라 refresh 토큰**이다. access는 만료돼도 갱신되지만 refresh가 없으면 그 세션은 되살릴 수 없다.
- **갱신은 single-flight**(`Mutex`): 동시 401은 합쳐지고, 다른 스레드가 이미 회전시켰으면(`current != stale`) 네트워크 없이 그 토큰을 재사용한다. 두 번이 나가면 소비된 refresh 토큰 재사용이라 서버가 도난으로 보고 로그아웃시킨다.
- **`refreshBlocking()`은 `runBlocking`을 쓴다** — OkHttp `Authenticator`가 메인스레드 밖에서 동기 호출하므로 허용된다. 그래서 `auth/refresh`·`auth/logout` 요청에는 `AUTH_SKIP_HEADER`가 **반드시** 붙는다: 그 401이 다시 갱신을 깨우면 mutex 재진입 = 데드락이다.
- **응답에 한쪽 토큰만 오면 커밋하지 않고 강제 로그아웃**한다. `persist()`의 `require`를 여기서 앞당기지 않으면 Authenticator 안에서 던져 인증 실패가 아니라 크래시가 된다.
- **취소는 실패가 아니다**(`runCatchingCancellable`) — 삼켜서 `forceLogout()`으로 접으면 서버가 거절한 적도 없는데 정상 사용자가 쫓겨난다.
- **`userId` 부재는 "모른다"이지 "없다"가 아니다** — 갱신 응답엔 없어 `persist()`가 저장된 값을 승계한다. 덮으면 첫 회전에서 계측 신원이 사라진다.
- **콜드스타트 우회는 프로세스당 1회**: 무장 해제는 세션이 있든 없든 **첫 방출 뒤**다. "첫 빈 방출" 기준이면 세션이 있는 콜드스타트에서 무장한 채 남아 로그아웃 직후 조용히 재로그인한다.
- **제품 이벤트를 찍지 않는다.** 토큰 커밋에 `login_completed`를 붙이면 401을 많이 받는 사용자일수록 여러 번 로그인한 것으로 집계된다 — 그 이벤트는 `feature:login` 소유다. 여기서 하는 계측은 **신원 동기화**(`setUserId`·`app_user_id` user property·Clarity)뿐이고, 세션이 바뀌는 유일한 지점이라 여기가 맞다. 로그아웃 모든 경로가 저장소 clear → 관찰로 수렴하므로 **경로별 중복 배선을 두지 않는다**.

## `signOut()` — 폐기 → clear
1. 캐시에서 refresh 토큰을 **먼저 붙잡는다**. 로컬을 먼저 비우면 무엇을 폐기할지 알 수 없다.
2. `POST auth/logout` **best-effort**, 상한 3초. 서버에 닿지 못했다고 로그인 상태로 남기면 **오프라인에서 로그아웃을 할 수 없다**. 상한이 없으면 느린 왕복이 화면 전환을 붙잡는다.
3. 메모리 + `UserPreferencesDataSource.clear()`(계정 수명 공유 키 전부).

전체가 `withContext(NonCancellable)` 안이다 — clear가 인증 게이트를 뒤집어 호출자 스코프를 걷어내므로, 취소 가능한 자리면 자기가 유발한 전환에 자신이 잘린다. 그 안이라 삼킬 외부 취소가 없어 폐기 실패는 `runCatching`으로 받는다.

**`forceLogout()`은 폐기하지 않는다** — 갱신이 거절된 직후라 그 refresh 토큰은 이미 서버가 무효로 본 것이다. 폐기 요청을 한 번 더 보내도 같은 거절을 받는다.

## `StartupAuthBootstrap`
저장된 세션이 비었을 때 콜드스타트 1회 조회되는 훅. **seam은 여기, 바인딩은 밖**(`feature:login`이 buildType별로 제공 — core:network가 `TokenProvider`를 정의하고 바인딩이 밖에서 오는 것과 같은 형상). 하이드레이션 타이밍을 아는 쪽이 seam을 갖고, 무엇을 시도할지는 로그인이 정한다. 게이트가 미인증으로 넘어가기 **전에** 불려 로그인 화면이 깜빡이지 않는다. **기본 바인딩은 두지 않는다** — 없으면 Hilt가 app 조립에서 실패한다(무음 no-op보다 낫다).

## DI 사이클 없음
`TokenManager → AuthRemoteDataSource → AuthService → Retrofit`인데 그 Retrofit의 `Authenticator`가 `AuthTokenRefresher → TokenManager`다. core:network가 `Retrofit`을 `dagger.Lazy<Call.Factory>`로 지연 빌드해 Authenticator가 **첫 요청에서야** 생성되므로 Lazy가 사이클을 끊는다.

**`core:network → core:auth`는 놓을 수 없다** — 이 모듈이 이미 core:network를 의존하므로 Gradle 프로젝트 순환이 되어 빌드가 실패한다. `TokenRefresher` 인터페이스는 취향이 아니라 그 순환을 끊는 유일한 지점이다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존: `core:common`(`runCatchingCancellable`) · `core:network`(seam·`checkResponse`·공유 `Retrofit`) · `core:datastore`(영속 사본) · `core:analytics`(신원 동기화) + retrofit·kotlinx-serialization·coroutines + Hilt.
- 금지: 모든 `feature:*`·`app`(core↛상위). `core:ui`/`designsystem`/`navigation`/`database`도 의존하지 않는다 — 이 모듈엔 UI도 엔티티도 없다.

## 관련 모듈
- `:core:network` — `TokenProvider`/`TokenRefresher`/`AUTH_SKIP_HEADER` 계약의 정의처. 이 모듈이 실 바인딩을 채운다.
- `:core:datastore` — `UserPreferencesDataSource`(토큰 영속 + 계정 데이터, 한 파일).
- `:app` — `MainActivityViewModel`이 `start()`를 부르고 `authState`로 루트를 그린다.
- `:feature:login` — `auth/login` 교환 결과를 `persist()`로 넘기고 `StartupAuthBootstrap`을 바인딩한다.
- `:feature:settings` — 로그아웃 진입점. `signOut()`을 부른다.
