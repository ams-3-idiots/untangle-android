# :core:auth — 토큰 수명주기

토큰 한 벌의 일생(커밋 · 동기 스냅샷 · 영속 사본 · 콜드스타트 하이드레이션 · 401 반응형 갱신)만 쥔다.
불변식 전량은 `TokenManagerTest`가, 각 지점의 근거는 그 자리 KDoc이 잠근다 — 여기엔 모듈 경계와 코드 한 자리에 적을 수 없는 제약만 둔다.

## 여기 두는 것
| | |
|---|---|
| 엔드포인트 | `POST auth/guest` · `POST auth/refresh` — 둘 다 **토큰 수명주기**다. 익명 발급엔 교환할 자격 증명이 없어 로그인 프로토콜이 아니고, 호출 조건(저장된 세션이 있으면 금지 · single-flight)이 토큰 캐시와 원자적이어야 해 그 mutex를 쥔 쪽만 지킬 수 있다 |
| public | `TokenManager`(구체 클래스) · `AuthTokens` · `AuthState` |
| internal | `TokenMemoryCache`(=`TokenProvider` 구현) · `AuthTokenRefresher` · `remote/` · `di/AuthModule` |

패키지는 평면이다 — api/impl로 가르지 않는다(구현 하나 · buildType 변형 0).

## 여기 두지 않는 것
- **로그인 프로토콜** — 화면·자격 증명 교환·`auth/login`은 `feature:login`. 교환 결과를 `persist(AuthTokens)`로 넘겨받을 뿐이다.
- **계측** — 세션이 바뀌는 네 경로가 여기로 수렴하는 것은 맞지만, 부르는 순간 토큰만 아는 모듈이 계측 벤더를 알게 된다. `userId: StateFlow<String?>`만 노출하고 `setUserId`·user property·Clarity 배선은 컴포지션 루트가 한다. `login_completed` 같은 제품 이벤트도 여기 없다 — 토큰 커밋에 붙이면 401을 많이 받는 사용자일수록 여러 번 로그인한 것으로 집계된다. 그래서 `core:analytics`를 의존하지 않는다.
- UI·엔티티 — `core:ui`/`designsystem`/`navigation`/`database` 의존 없음.

## 모듈 수준 제약
- **`core:network → core:auth` 엣지는 놓을 수 없다** — 이 모듈이 이미 `core:network`를 의존해 Gradle 프로젝트 순환이 되고 빌드가 실패한다. `TokenRefresher`/`TokenProvider` seam이 취향이 아니라 그 순환을 끊는 유일한 지점인 이유다. 런타임 사이클은 `core:network`가 Retrofit을 `dagger.Lazy<Call.Factory>`로 지연 빌드해 끊는다.
- **`AuthService`의 두 요청엔 `AUTH_SKIP_HEADER`가 반드시 붙는다**(Retrofit `@Headers`라 리터럴 중복). 세션이 없거나 갱신 중에 나가는 요청이라, 그 401이 다시 갱신을 깨우면 `refreshBlocking()`의 mutex 재진입 = 데드락이다.

## 소비처
| 모듈 | 쓰는 것 |
|---|---|
| `:app` | `start()`(하이드레이션 기동, 멱등) · `authState`(루트 게이트) · `userId`(계측 신원 배선) |
| `:feature:chat` | `authState` — `Unauthenticated`면 채팅 기록을 비우고 `Loading`은 거른다 |
| `:feature:login` | `ensureGuestSession()` — 실패를 `LoginFailure`로 분류 |
| `:feature:settings` | 계정 삭제(`DELETE me`) 뒤 `forgetSession()` |
| `:core:network` | `TokenProvider`/`TokenRefresher`/`AUTH_SKIP_HEADER` 정의처 — 실 바인딩은 이 모듈이 채운다 |
| `:core:datastore` | `UserPreferencesDataSource` — 토큰 영속 사본(계정 데이터와 한 파일) |
