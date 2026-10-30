# :core:auth — 토큰 수명주기

토큰 한 벌의 일생(커밋 · 동기 스냅샷 · 영속 사본 · 콜드스타트 하이드레이션 · 401 반응형 갱신)만 쥔다.
불변식 전량은 `TokenManagerTest`·`AuthTokenStoreTest`·`LegacyTokenMigrationTest`가, 각 지점의 근거는 그 자리 KDoc이 잠근다 — 여기엔 모듈 경계와 코드 한 자리에 적을 수 없는 제약만 둔다.

## 여기 두는 것
| | |
|---|---|
| 엔드포인트 | `POST auth/guest` · `POST auth/refresh` — 둘 다 **토큰 수명주기**다. 익명 발급엔 교환할 자격 증명이 없어 로그인 프로토콜이 아니고, 호출 조건(저장된 세션이 있으면 금지 · single-flight)이 토큰 캐시와 원자적이어야 해 그 mutex를 쥔 쪽만 지킬 수 있다 |
| 토큰 파일 | 세션 토큰 세 키(`accessToken`·`refreshToken`·`userId`)는 이 모듈의 `untangle_auth` 파일에 산다. 마이그레이션 경로를 빼면 토큰 문자열을 읽고 쓰는 곳이 여기뿐이다 |
| public | `TokenManager`(구체 클래스) · `AuthTokens` · `AuthState` · `AccountDeletionPreparer`(서버 계정 삭제 직전 서버 쪽 정리 계약 — `CacheCleaner`처럼 `@IntoSet` 등록, 빈 집합 선언은 `AuthModule`) |
| internal | `TokenMemoryCache`(=`TokenProvider` 구현) · `AuthTokenRefresher` · `local/`(`AuthTokenStore` · `authDataStore()` · `LegacyTokenMigration`) · `remote/` · `di/AuthModule.kt`(`AuthTokenStoreModule` 포함) |

토큰 파일의 DataStore와 키는 `local/`이 소유한다 — `TokenManager`는 `AuthTokenStore`만 쓰고, 파일을 여는 곳은 `AuthTokenStoreModule`뿐이다. 그 밖에는 api/impl로 가르지 않는다(구현 하나 · buildType 변형 0).

## 여기 두지 않는 것
- **로그인 프로토콜** — 화면·자격 증명 교환·`auth/login`은 `feature:login`. 교환 결과를 `persist(AuthTokens)`로 넘겨받을 뿐이다.
- **계측** — 세션이 바뀌는 네 경로가 여기로 수렴하는 것은 맞지만, 부르는 순간 토큰만 아는 모듈이 계측 벤더를 알게 된다. `userId: StateFlow<String?>`만 노출하고 `setUserId`·user property·Clarity 배선은 컴포지션 루트가 한다. `login_completed` 같은 제품 이벤트도 여기 없다 — 토큰 커밋에 붙이면 401을 많이 받는 사용자일수록 여러 번 로그인한 것으로 집계된다. 그래서 `core:analytics`를 의존하지 않는다.
- UI·엔티티 — `core:ui`/`designsystem`/`navigation`/`database` 의존 없음.

## 의존성
- **feature가 아니라 core다** — `feature:login:impl`이 이 모듈을 의존하고 settings·notice의 impl도 인증 상태를 읽어야 하는데, impl은 다른 feature의 impl을 의존할 수 없다.
- 의존 가능 core는 `core:common`·`core:network`·`core:cache`·`core:datastore`(마지막은 아래 소비처 표의 마이그레이션 전용)다. 그 밖의 core는 위 "여기 두지 않는 것"대로 금지다.
- `core:cache`는 등록된 삭제(`Set<CacheCleaner>`)를 실행하는 데만 쓴다. 받는 쪽이 프로젝트 의존 0이라 순환이 없다. 빈 집합 선언(`@Multibinds`)은 `di/AuthModule.kt`의 `AuthModule` 한 곳이다.

## 모듈 수준 제약
- 토큰 파일은 초기 하이드레이션에서 한 번 읽는다. 이후 토큰 변경은 `TokenManager`가 메모리와 파일에 직접 반영하므로, 늦은 파일 방출이 최신 메모리 세션을 덮지 않는다.
- **`core:network → core:auth` 엣지는 놓을 수 없다** — 이 모듈이 이미 `core:network`를 의존해 Gradle 프로젝트 순환이 되고 빌드가 실패한다. `TokenRefresher`/`TokenProvider` seam이 취향이 아니라 그 순환을 끊는 유일한 지점인 이유다. 런타임 사이클은 `core:network`가 Retrofit을 `dagger.Lazy<Call.Factory>`로 지연 빌드해 끊는다.
- **`AuthService`의 두 요청엔 `AUTH_SKIP_HEADER`가 반드시 붙는다**(Retrofit `@Headers`라 리터럴 중복). 세션이 없거나 갱신 중에 나가는 요청이라, 그 401이 다시 갱신을 깨우면 `refreshBlocking()`의 mutex 재진입 = 데드락이다.
- **`untangle_auth`의 파일 이름과 세 키 이름은 바꿀 수 없다** — 바꾸면 설치된 기기의 토큰이 사라져 게스트가 새 계정이 된다. 옛 이름 `untangle_session`도 쓰면 안 된다: `core:datastore`의 잔재 정리 마이그레이션이 그 이름의 파일을 지워 앱을 켤 때마다 세션이 사라진다.
- **한정자 없는 `DataStore<Preferences>`를 Hilt 그래프에 올리지 않는다** — `AuthTokenStoreModule`은 `AuthTokenStore`만 바인딩한다. 올리면 어느 모듈이든 토큰 파일을 주입받는다.
- **토큰 파일의 읽기 `IOException`은 세션 없음이 아니다** — 세션 없음으로 판정되면 채팅 기록이 지워지고 게스트가 새로 발급된다. 읽기가 실패하는 동안 `authState`는 `Loading`에 머물고, 빈 값으로 바꾸는 것은 손상된 파일뿐이다.
- **`forgetSession()`은 토큰 파일 → 인증 상태 → 등록된 삭제 순이고, 삭제가 모두 끝나야 돌아온다.** 발급·갱신·새 세션의 커밋과 같은 mutex로 직렬화한다. 삭제 실패는 호출자에게 전달하고 미완료 상태에서는 새 세션을 허용하지 않는다. `forgetSession(accountDeleted = true)`는 서버 계정 삭제 성공이 확인된 호출만 사용한다. `retryDeletedAccountCleanup()`은 이 확인이 있는 미완료 삭제만 서버 요청 없이 재시도한다. 강제 로그아웃의 미완료 삭제는 인증 실패·로그인 시작 경로에서 재시도한다. 토큰 파일 비우기가 실패하면 인증 상태와 저장소는 유지한다.
- **`prepareAccountDeletion()`은 세션 mutex 밖에서 돈다** — 등록된 `AccountDeletionPreparer`가 인증된 요청을 보내고, 그 401 갱신이 같은 mutex를 기다린다. 세션이 없으면 아무것도 부르지 않고, 구현의 실패는 버린다(기록은 구현 몫 — 이 모듈은 계측을 모른다). 호출자는 `DELETE me`를 보내기 전의 `feature:settings`뿐이다.
- **첫 하이드레이션이 세션 없음이면 등록된 삭제를 실행한다.** 토큰 파일을 비운 뒤 프로세스가 종료돼도 다음 시작이 남은 데이터를 정리한다. 로컬 삭제 실패 시 로그인 화면은 열되 새 세션은 차단하고 다음 로그인 시도에서 정리를 재시도한다. 토큰 파일 읽기 실패는 세션 없음으로 취급하지 않는다.
- 등록하지 않은 저장소는 세션이 사라져도 남는다. 등록은 그 저장소를 소유한 모듈 몫이다(`core/cache/CLAUDE.md`).

## 소비처
| 모듈 | 쓰는 것 |
|---|---|
| `:app` | `start()`(하이드레이션 기동, 멱등) · `userId`(계측 신원 배선) · `authState`(app 시작 조립의 초기 목적지·복원된 제품 스택 접근·세션 소실 이동 판정) |
| `:feature:notice` | `authState` — `Authenticated`가 아닐 때는 저장을 건너뛴다 |
| `:feature:notification` | `authState`(`Loading`을 벗어난 뒤에만 판정) · `userId` — FCM 토큰을 사용자 id가 있을 때만, 바뀔 때마다 서버에 다시 올리고, 토큰이 다른 계정 이름으로 살아 있으면 먼저 지운다 · `AccountDeletionPreparer` 구현 — 계정 삭제 직전 서버의 설치 등록을 해제한다 |
| `:sync` | `authState`(`Loading`을 넘긴 첫 값이 `Authenticated`일 때만 동기화, 서버 행을 쓰는 트랜잭션 안에서 다시 확인)·`userId` — 계정 전환 감지 |
| `:feature:login` | `ensureGuestSession(beforeCommit)` — 로컬 정리·게스트 응답 검증 뒤, 토큰 공개·저장 전에 로그인 소유의 샘플 시드를 실행한다. 훅은 세션 mutex 안에서 실행되므로 토큰 변이·인증 요청으로 재진입하지 않는다. 취소는 커밋 전에 전파하고, 발급·토큰 파일 읽기 실패는 결과의 실패로 돌려주며 로그인 ViewModel이 원인을 분류한다 · `persist(AuthTokens)` — 개발 세션의 토큰 커밋 |
| `:feature:settings` | 계정 삭제(`DELETE me`) 직전 `prepareAccountDeletion()`, 성공 뒤 `forgetSession(accountDeleted = true)`, 로컬 삭제 재시도는 `retryDeletedAccountCleanup()` |
| `:core:cache` | `CacheCleaner` — 세션 폐기와 세션 없는 콜드스타트에서 등록된 구현을 모두 실행한다 |
| `:core:network` | `TokenProvider`/`TokenRefresher`/`AUTH_SKIP_HEADER` 정의처 — 실 바인딩은 이 모듈이 채운다 |
| `:core:datastore` | `UserPreferencesDataSource.legacySession()`·`clearLegacySession()` — `LegacyTokenMigration`이 옛 계정 파일(`untangle_user`)의 토큰을 `untangle_auth`로 옮길 때만 쓴다. 두 API와 이 의존은 마이그레이션과 함께 사라진다 |
