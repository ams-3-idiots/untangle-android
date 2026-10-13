# :core:auth — 토큰 수명주기

토큰 한 벌의 일생(커밋 · 동기 스냅샷 · 영속 사본 · 콜드스타트 하이드레이션 · 401 반응형 갱신)만 쥔다.
불변식 전량은 `TokenManagerTest`·`AuthTokenStoreTest`·`LegacyTokenMigrationTest`가, 각 지점의 근거는 그 자리 KDoc이 잠근다 — 여기엔 모듈 경계와 코드 한 자리에 적을 수 없는 제약만 둔다.

## 여기 두는 것
| | |
|---|---|
| 엔드포인트 | `POST auth/guest` · `POST auth/refresh` — 둘 다 **토큰 수명주기**다. 익명 발급엔 교환할 자격 증명이 없어 로그인 프로토콜이 아니고, 호출 조건(저장된 세션이 있으면 금지 · single-flight)이 토큰 캐시와 원자적이어야 해 그 mutex를 쥔 쪽만 지킬 수 있다 |
| 토큰 파일 | 세션 네 키(`accessToken`·`refreshToken`·`userId`·`sessionInstanceId`)는 이 모듈의 `untangle_auth` 파일에 산다. `sessionInstanceId`는 비민감 로컬 값이고, 마이그레이션 경로를 빼면 토큰 문자열을 읽고 쓰는 곳은 여기뿐이다 |
| public | `TokenManager`(구체 클래스: 인증 상태·세션 인스턴스 식별자 포함) · `AuthTokens` · `AuthState` |
| internal | `TokenMemoryCache`(=`TokenProvider` 구현) · `AuthTokenRefresher` · `local/`(`AuthTokenStore` · `authDataStore()` · `LegacyTokenMigration`) · `remote/` · `di/AuthModule.kt`(`AuthTokenStoreModule` 포함) |

토큰 파일의 DataStore와 키는 `local/`이 소유한다 — `TokenManager`는 `AuthTokenStore`만 쓰고, 파일을 여는 곳은 `AuthTokenStoreModule`뿐이다. 그 밖에는 api/impl로 가르지 않는다(구현 하나 · buildType 변형 0).

## 여기 두지 않는 것
- **로그인 프로토콜** — 화면·자격 증명 교환·`auth/login`은 `feature:login`. 교환 결과를 `persist(AuthTokens)`로 넘겨받을 뿐이다.
- **계측** — 세션이 바뀌는 네 경로가 여기로 수렴하는 것은 맞지만, 부르는 순간 토큰만 아는 모듈이 계측 벤더를 알게 된다. `userId: StateFlow<String?>`만 노출하고 `setUserId`·user property·Clarity 배선은 컴포지션 루트가 한다. `login_completed` 같은 제품 이벤트도 여기 없다 — 토큰 커밋에 붙이면 401을 많이 받는 사용자일수록 여러 번 로그인한 것으로 집계된다. 그래서 `core:analytics`를 의존하지 않는다.
- UI·엔티티 — `core:ui`/`designsystem`/`navigation`/`database` 의존 없음.

## 의존성
- **feature가 아니라 core다** — `feature:login`이 이 모듈을 의존해야 하는데 `feature ↛ feature`다.
- 의존 가능 core는 `core:common`·`core:network`·`core:datastore`(마지막은 아래 소비처 표의 마이그레이션 전용)다. 그 밖의 core는 위 "여기 두지 않는 것"대로 금지다.

## 모듈 수준 제약
- **`core:network → core:auth` 엣지는 놓을 수 없다** — 이 모듈이 이미 `core:network`를 의존해 Gradle 프로젝트 순환이 되고 빌드가 실패한다. `TokenRefresher`/`TokenProvider` seam이 취향이 아니라 그 순환을 끊는 유일한 지점인 이유다. 런타임 사이클은 `core:network`가 Retrofit을 `dagger.Lazy<Call.Factory>`로 지연 빌드해 끊는다.
- **`AuthService`의 두 요청엔 `AUTH_SKIP_HEADER`가 반드시 붙는다**(Retrofit `@Headers`라 리터럴 중복). 세션이 없거나 갱신 중에 나가는 요청이라, 그 401이 다시 갱신을 깨우면 `refreshBlocking()`의 mutex 재진입 = 데드락이다.
- **`untangle_auth`의 파일 이름과 네 키 이름은 바꿀 수 없다** — 바꾸면 설치된 기기의 토큰 또는 세션 수명 판정이 사라진다. 옛 이름 `untangle_session`도 쓰면 안 된다: `core:datastore`의 잔재 정리 마이그레이션이 그 이름의 파일을 지워 앱을 켤 때마다 세션이 사라진다. `sessionInstanceId`는 첫 커밋에서 만들고 토큰 회전·콜드스타트에서는 보존하며, 세션 폐기 뒤 새 커밋에서만 바꾼다. 키가 없던 설치본은 첫 하이드레이션에서 생성해 같은 파일에 기록한다.
- **한정자 없는 `DataStore<Preferences>`를 Hilt 그래프에 올리지 않는다** — `AuthTokenStoreModule`은 `AuthTokenStore`만 바인딩한다. 올리면 어느 모듈이든 토큰 파일을 주입받는다.
- **토큰 파일의 읽기 `IOException`은 세션 없음이 아니다** — 세션 없음으로 판정되면 채팅 기록이 지워지고 게스트가 새로 발급된다. 읽기가 실패하는 동안 `authState`는 `Loading`에 머물고, 빈 값으로 바꾸는 것은 손상된 파일뿐이다.
- **`forgetSession()`은 토큰 파일만 비운다** — 계정 키(피드백 마커·계획 탭 접힘 값·할 일 탭 완료 숨김 값)는 앱 초기화 몫이라, refresh가 거절돼 세션이 사라지는 경로에서는 남는다.

## 소비처
| 모듈 | 쓰는 것 |
|---|---|
| `:app` | `start()`(하이드레이션 기동, 멱등) · `authState`(루트 게이트) · `userId`(계측 신원 배선) |
| `:feature:chat` | `authState` — `Unauthenticated`면 채팅 기록을 비우고 `Loading`은 거른다 |
| `:feature:notice` | `authState`·`sessionInstanceId` — 인증 해제 때 저장소를 비우고 끝난 세션의 늦은 응답과 이전 세션 저장값을 거절한다 |
| `:feature:login` | `ensureGuestSession()` — 발급·토큰 파일 읽기 실패를 `LoginFailure`로 분류 |
| `:feature:settings` | 계정 삭제(`DELETE me`) 뒤 `forgetSession()` |
| `:core:network` | `TokenProvider`/`TokenRefresher`/`AUTH_SKIP_HEADER` 정의처 — 실 바인딩은 이 모듈이 채운다 |
| `:core:datastore` | `UserPreferencesDataSource.legacySession()`·`clearLegacySession()` — `LegacyTokenMigration`이 옛 계정 파일(`untangle_user`)의 토큰을 `untangle_auth`로 옮길 때만 쓴다. 두 API와 이 의존은 마이그레이션과 함께 사라진다 |
