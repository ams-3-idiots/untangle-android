# :core:auth — 토큰 수명주기 (메모리 캐시 · 영속 · 401 갱신 · clear)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
**토큰만 관리한다.** 로그인 화면도, 자격 증명 교환도, **계측도** 여기 없다. 이 모듈이 쥐는 것은 토큰 한 벌의 일생 — 커밋 · 동기 스냅샷 · 영속 사본 · 콜드스타트 하이드레이션 · 401 반응형 갱신 — 이고, 바깥에서 **토큰 문자열을 꺼낼 방법은 없다**(요청에 붙이는 일은 `core:network`의 seam이 한다).

`feature:auth`가 아니라 `core:auth`인 이유는 계약 §1.1(`feature ↛ feature`)이다 — `feature:login`이 이걸 의존해야 하므로 core여야 한다.

## 엔드포인트 소유 경계
| 엔드포인트 | 소유 | 이유 |
|---|---|---|
| `POST auth/guest` | **여기** | 익명 발급엔 교환할 자격 증명이 없어 로그인 **프로토콜**이 아니다. 호출 조건(저장된 토큰이 있으면 금지 · single-flight)이 토큰 캐시와 **원자적**이어야 하므로 그 mutex를 쥔 쪽만 지킬 수 있다 |
| `POST auth/refresh` | **여기** | 토큰 **수명주기**다. 갱신은 mutex를 쥔 채 블로킹하므로 호출자를 고를 수 없다 |

## 여기 두는 것 (평면 — api/impl 분리 없음)
- `TokenManager`(public `@Singleton` **구체 클래스**) — `start()` · `authState` · **`userId`** · `ensureGuestSession()` · `persist(AuthTokens)` · `forgetSession()` + internal `refreshBlocking()`. **인터페이스를 두지 않는다**: 구현이 하나뿐이고 buildType 변형도 없다. `core:analytics`의 `api/impl` 분리(#230)는 벤더 교체(Firebase↔Stub)가 근거였고 여기엔 그 축이 없어 같은 관례를 따르지 않는다.
- `TokenMemoryCache`(internal) — AtomicReference 동기 스냅샷 + `authState`. **`core:network`의 `TokenProvider`를 직접 구현한다** — 매 요청 `token()`을 읽어 가는 것이 이 캐시의 존재 이유라, 위임만 하는 어댑터를 하나 더 두면 같은 말을 두 번 하는 셈이다.
- `AuthTokenRefresher`(internal) — `TokenRefresher` → `TokenManager.refreshBlocking` 위임. **이건 남긴다**(위 어댑터를 없앤 것과 어긋나 보이지만 목적이 다르다): `TokenRefresher`를 public `TokenManager`의 상위 타입으로 얹으면 그 타입을 컴파일하는 모든 소비자(컴포지션 루트 포함)의 클래스패스에 `core:network`가 올라와야 한다. 전송 계층 타입을 공개 표면에서 떼어내는 것이 이 클래스의 존재 이유다.
- `AuthTokens` · `AuthState`(public) · `remote/`(internal: `AuthService`·`AuthRemoteDataSource`·DTO) · `di/AuthModule`.

## 불변식
- **토큰 변이 지점은 `TokenManager` 하나다**: `persist()`(로그인·갱신 전부 여기로 수렴) · `forgetSession()`(계정 삭제) · `forceLogout()`(갱신 실패) · 저장소 관찰(외부 clear). 순서는 **메모리 먼저, 그다음 영속 사본** — 뒤집으면 로그인 직후 나가는 요청이 아직 비어 있는 스냅샷을 읽는다.
- **하이드레이션은 `start()`가 건다 — 생성자가 아니다.** 생성자에 관찰을 걸면 "누가 이 싱글턴을 먼저 주입하느냐"에 시점이 달리고, 아무도 주입하지 않으면 아예 돌지 않는다. 부르는 곳은 컴포지션 루트(`MainActivityViewModel.init`)이고 **멱등**이다(중복 수집이면 같은 방출을 두 번 처리한다).
- **`authState`의 기준은 access가 아니라 refresh 토큰**이다. access는 만료돼도 갱신되지만 refresh가 없으면 그 세션은 되살릴 수 없다.
- **갱신은 single-flight**(`Mutex`): 동시 401은 합쳐지고, 다른 스레드가 이미 회전시켰으면(`current != stale`) 네트워크 없이 그 토큰을 재사용한다. 두 번이 나가면 소비된 refresh 토큰 재사용이라 서버가 도난으로 보고 로그아웃시킨다.
- **`refreshBlocking()`은 `runBlocking`을 쓴다** — OkHttp `Authenticator`가 메인스레드 밖에서 동기 호출하므로 허용된다. 그래서 `auth/refresh` 요청에는 `AUTH_SKIP_HEADER`가 **반드시** 붙는다: 그 401이 다시 갱신을 깨우면 mutex 재진입 = 데드락이다.
- **응답에 한쪽 토큰만 오면 커밋하지 않고 강제 로그아웃**한다. `persist()`의 `require`를 여기서 앞당기지 않으면 Authenticator 안에서 던져 인증 실패가 아니라 크래시가 된다.
- **취소는 실패가 아니다**(`runCatchingCancellable`) — 삼켜서 `forceLogout()`으로 접으면 서버가 거절한 적도 없는데 정상 사용자가 쫓겨난다.
- **갱신 실패 중 세션을 비우는 것은 서버 거절(401·403)뿐이다** — 오프라인·429·5xx는 토큰의 유효성에 대해 아무 말도 하지 않는다. 넓게 잡으면 네트워크가 잠깐 끊긴 사용자가 계정을 잃는데, 게스트에는 재로그인이 없어 **복구가 곧 새 계정**이고 서버에 쌓인 대화와 계측 신원이 영구히 끊긴다. 거절이 아닌 실패는 `null`을 돌려 그 요청만 실패시키고 세션은 남긴다 — 다음 401이 다시 시도한다.
- **`userId`의 출처는 발급 응답 하나다** — `auth/guest`만 싣고 `auth/refresh`엔 없다(실측 2026-09-07). 그래서 부재는 "없다"가 아니라 "모른다"이고 `persist()`가 저장된 값을 승계한다. 덮으면 첫 회전에서 계측 신원이 사라진다.
- **익명 발급(`auth/guest`)은 멱등하지 않다** — 부를 때마다 새 계정이 생긴다. 그래서 `ensureGuestSession()`은 **갱신과 같은 mutex**를 쓴다: "세션 유무 검사"와 "발급"이 한 임계 구역이라야 동시 호출 둘이 계정 둘을 만들지 않는다. 락을 따로 두거나 검사를 락 밖에 두면 그 원자성이 깨진다. 발급 요청에 `AUTH_SKIP_HEADER`가 붙는 이유도 같다 — 세션이 없을 때 나가는 요청이라 그 401이 갱신을 깨우면 이 mutex에 재진입한다.
- **이미 세션이 있는 사용자에게 `auth/guest`는 절대 나가지 않는다** — 나가면 그 사용자는 조용히 새 계정이 되어 서버에 쌓인 이전 대화와 계측 신원을 함께 잃는다. 그래서 검사는 캐시만 보지 않고 **저장 사본까지** 본다(`hasSession()`): `start()`의 하이드레이션이 첫 방출을 내기 전에는 이미 로그인한 사용자도 스냅샷이 비어 있어, 캐시만 보는 가드는 그 창에서 통과한다. 게이트가 `Loading` 동안 로그인 화면을 띄우지 않아 지금은 그 창에 호출자가 없지만, **가드의 정확성을 호출 시점에 기대지 않는다.** 저장 사본 읽기가 던지면 발급하지 않고 실패한다 — 세션 유무를 모르는 채로 발급하면 기존 사용자를 덮을 수 있다.
- **계측을 전혀 하지 않는다.** 세션이 바뀌는 모든 경로(로그인·회전·하이드레이션·로그아웃 네 갈래)가 여기로 수렴하는 것은 맞지만, 그건 *관찰 지점*의 근거지 *GA4를 부를* 근거가 아니다 — 부르는 순간 토큰만 아는 모듈이 계측 벤더를 알게 된다. **`userId: StateFlow<String?>`만 노출**하고 `setUserId`·`app_user_id` user property·Clarity 배선은 컴포지션 루트(`MainActivityViewModel`)가 그 한 스트림을 관찰해 처리한다(수렴 이점은 그대로, 엣지는 사라짐). `login_completed` 같은 제품 이벤트도 여기 없다 — 토큰 커밋에 붙이면 401을 많이 받는 사용자일수록 여러 번 로그인한 것으로 집계된다.

## `forgetSession()` — 로컬 clear
**영속 사본이 먼저, 캐시가 나중**(커밋의 역순). 뒤집으면 `prefs.clear()`가 던져도 캐시는 이미 비어 로컬 초기화가 성공한 것처럼 보이는데, 파일에 남은 토큰을 다음 콜드스타트가 되살린다.

`withContext(NonCancellable)` 안이다 — clear가 인증 게이트를 뒤집어 호출자 스코프를 걷어내므로, 취소 가능한 자리면 자기가 유발한 전환에 자신이 잘린다.

계정 삭제(`feature:settings`)가 직접 부르고, `forceLogout()`(갱신 실패)도 이 지점을 지난다. **세션이 애초에 없었으면 아무것도 지우지 않는다**: 미인증 요청의 401도 여기 닿으므로 지울 세션이 없는데 이름·온보딩 상태만 날아가면 안 된다.

## DI 사이클 없음
`TokenManager → AuthRemoteDataSource → AuthService → Retrofit`인데 그 Retrofit의 `Authenticator`가 `AuthTokenRefresher → TokenManager`다. core:network가 `Retrofit`을 `dagger.Lazy<Call.Factory>`로 지연 빌드해 Authenticator가 **첫 요청에서야** 생성되므로 Lazy가 사이클을 끊는다.

**`core:network → core:auth`는 놓을 수 없다** — 이 모듈이 이미 core:network를 의존하므로 Gradle 프로젝트 순환이 되어 빌드가 실패한다. `TokenRefresher` 인터페이스는 취향이 아니라 그 순환을 끊는 유일한 지점이다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존: `core:common`(`runCatchingCancellable`) · `core:network`(seam·`checkResponse`·공유 `Retrofit`) · `core:datastore`(영속 사본) + retrofit·kotlinx-serialization·coroutines + Hilt. **`core:analytics`는 의존하지 않는다**(위 참조).
- 금지: 모든 `feature:*`·`app`(core↛상위). `core:ui`/`designsystem`/`navigation`/`database`도 의존하지 않는다 — 이 모듈엔 UI도 엔티티도 없다.

## 관련 모듈
- `:core:network` — `TokenProvider`/`TokenRefresher`/`AUTH_SKIP_HEADER` 계약의 정의처. 이 모듈이 실 바인딩을 채운다.
- `:core:datastore` — `UserPreferencesDataSource`(토큰 영속 + 계정 데이터, 한 파일).
- `:app` — `MainActivityViewModel`이 `start()`를 부르고, `authState`로 루트를 그리며, `userId`를 관찰해 계측 신원을 배선한다.
- `:feature:login` — 게스트 진입은 `ensureGuestSession()`을 불러 실패를 사용자 문구로 번역한다.
- `:feature:settings` — 계정 삭제(`DELETE /me`) 뒤 `forgetSession()`을 불러 로컬을 비운다.
- `:feature:onboarding` — 세션을 건드리지 않는다.
