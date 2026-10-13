---
name: module-dependency-contract
description: "Untangle 멀티모듈의 의존성 그래프와 모듈 경계 규칙의 정본(single source of truth). 어떤 모듈이 어떤 모듈에 의존해도 되는지, vertical slice + 공통 API는 core 원칙, 피처 간 격리 규칙을 정의한다. 모듈을 추가/수정하거나 build.gradle.kts에 의존성을 선언하거나 의존성 위반을 검증할 때 반드시 이 계약을 따른다. '의존성', '모듈 경계', 'feature가 뭘 의존', 'core 규칙' 관련 작업 시 사용."
---

# 모듈 의존성 계약 (Single Source of Truth)

Untangle의 모든 모듈 의존성은 이 계약을 따른다. 컴파일이 통과해도 이 규칙을 어기면 아키텍처 위반이다. 검증은 이 계약 기준으로 리뷰와 `gradle-build-check` 스킬이 맡는다.

## 1. 불변 규칙 (절대 위반 금지)

```
의존 방향:  app  →  feature/*  →  core/*
            app  →  :sync      →  core/*   (피처와 같은 높이, 피처가 아닌 별도 층)
```

1. **`feature ↛ feature`** — 어떤 피처도 다른 피처를 의존하지 않는다. 피처 간 이동은 `core:navigation`의 NavKey로만.
2. **`core ↛ feature`, `core ↛ app`** — core는 상위 계층을 절대 모른다.
3. **`feature ↛ app`** — 피처는 app을 모른다.
4. **`app`만이 `feature/*`와 `:sync`를 의존한다.**
5. **공통 도메인 버킷 금지(원칙) — 도메인은 피처 소유.** 전 피처가 공유하는 순수 도메인 타입 모듈(`core:model`)은 두지 않는다(2026-07-02 제거, #23). 도메인/모델의 공통 사용을 지양한다 — `core`/`common`에 공통이 몰리면 결합도가 급격히 커지고 "쉬운 선택"을 유도한다. 각 피처는 자기 도메인 객체를 자기 `domain/` 패키지에 `internal`로 정의·사용한다(피처끼리 동일 모델을 강제 공유하지 않는다). 정말 여러 피처가 공유해야 하는 도메인(예: User)이라면 `core`/`common`이 아니라 `:feature:<name>:common:domain` 같은 **스코프된 서브모듈**로 두고 다른 피처가 **제한적으로** 접근한다(User처럼 singleton 관리가 아니라면 굳이 공통 제공할 필요도 없다). **예외 없음 — 값 enum도 피처 소유다.** 여러 피처가 같은 뜻의 enum(예: `Importance`·`TaskStatus`)을 쓰더라도 각자 자기 `domain/model/`에 `internal`로 정의한다. "순수하고 안정적이니 leaf에 얹어도 된다"는 논리는 **그 leaf를 공통 도메인 버킷으로 만드는 첫 걸음**이고(전 모듈이 의존하므로 한 번 얹히면 어디서든 쉽게 집어 쓴다), 그러면 이 규칙이 애초에 막으려던 결합이 그대로 생긴다. **중복은 의도된 비용**이다. 두 피처가 맞춰야 하는 것은 enum 타입이 아니라 **저장 표현**(`tasks` 스키마의 정수 코드·소문자 문자열)이고, 그 왕복은 각 피처 `data/mapper/`의 explicit `when`이 소유한다 — 폴백이 갈리는 지점은 주석·테스트로 고정한다. 피처끼리 서로의 타입을 보지 않으므로 **변환 브리지는 존재할 수 없다**. compose 결합(도메인 enum → 색 토큰)도 core로 올리지 않는다 — `core:ui`는 도메인 타입을 볼 수 없으므로, 매핑은 그 enum을 소유한 피처 `presentation/component/`의 `internal` 확장이 갖고 `core:designsystem`은 도메인을 모르는 **순수 색 슬롯**만 노출한다.
6. **피처는 `core:database`/`core:datastore`/`core:network`를 직접 의존할 수 있다** — 피처는 자기 `data/repository/` 패키지의 **Repository 구현**이 하위 datasource들을 **조합(compose)**한다: local datasource=`core:database`의 DAO(주입), remote datasource=`data/remote/datasource`의 **RemoteDataSource**(피처 소유 Retrofit service(`data/remote/service`)를 호출해 `checkResponse`로 언랩; service·DTO는 `core:network`가 제공하는 구성된 `Retrofit`로 `data/remote/`에서 생성, `@GET ...: Response<FeatureDto>` + 피처 소유 DTO), prefs datasource=`core:datastore`의 DataStore(내부 패키지 구조는 §4·§4-D). `core:network`는 **전송 요소**(구성된 `Retrofit` + OkHttp 인터셉터[공통 Header·Auth 토큰 seam·logging] + kotlinx `Converter` + 언랩 헬퍼 `checkResponse` + `error/` 에러 타입[`HttpResponseException`·`HttpResponseStatus`·`isCommonErrorHandling`; 에러 **본문 파싱은 피처 소유** — `HttpErrorType` seam·`matchErrorTypeOrNull`은 2026-08-07 제거] + `TokenProvider`·`TokenRefresher` auth seam(401 재시도는 internal `TokenAuthenticator`=OkHttp `Authenticator`; **기본 바인딩은 없다** — no-op(release)·debug `TEST_KEY` 부트스트랩(#120)을 모두 폐기했고 실 바인딩은 **`core:auth`**가 제공한다[2026-08-07 이전엔 `feature:login`, #113]))만 제공하고 **서버와 직접 대화하지 않는다** — 공유 network datasource(`UntangleNetworkDataSource`)·공통 성공 래퍼(`NetworkResponse<data>`)·공유 DTO(`NetworkItem`)·결과 래퍼/CallAdapter(`ApiResult`)는 없다(2026-07-02, #25 재설계 + TEA-250 에러 방식 전환; 성공 본문은 피처 자신의 DTO라 공통 envelope 없음, 실패는 `checkResponse`가 던지는 `HttpResponseException`(비2xx)과 표준 전파되는 `IOException`(오프라인/전송)으로 돌아오며 피처 Repository가 `runCatching`으로 구분·번역한다). 이 Repository 구현이 offline-first(Room=SSOT)·Entity↔domain·DTO↔domain ACL 매핑·동기화를 담당하고, 피처 `domain/usecase`(UseCase)가 `domain/repository` 인터페이스에 의존한다. **공유(core 레벨) Repository 계층은 현재 없다**(`core:data` 제거, YAGNI) — NIA `OfflineFirst*Repository` 패턴을 core:data가 아닌 각 피처 `data/repository/`에 둔 형태다. 여러 피처가 같은 데이터 접근을 중복하기 시작하면 그때 `core:data`(공통 Repository API)를 재도입한다. 단, **미사용 의존은 선언하지 않는다** — 실제로 datasource를 쓸 때 build.gradle.kts에 추가한다.
7. **피처 `domain/`(model·usecase·repository 인터페이스)은 `core:common`을 의존하지 않는다 — Gradle이 막지 못하는 패키지 경계다.** `core:common` 유틸(예: 논리적 하루 `logicalToday`/`logicalTodayKey`, 시각 스탬프 `utcNowIsoMillis`)이 필요한 계산은 domain이 아니라 `data/repository/` 구현이 맡고, domain은 그 결과(도메인 타입·`Boolean` 등)만 받는다 — 이 값들은 `planned_for`·시각 스탬프 컬럼·prefs에 쓰거나 조회하려고 만드는 **저장 값**이기 때문이다. **화면 입력·표시용 변환**(피커가 고른 벽시계 시각 → `Instant`, 저장 `Instant` → 화면 시각)은 presentation이 소유한다. **검증**: `grep -rn "^import com.untangle.core.common" feature/*/src/main/kotlin/**/domain`(결과가 있으면 위반).

> **이번 개정(2026-07-01, core:data 제거)으로도 유지되는 불변:** `app → feature/* → core/*` 방향, `feature ↛ feature`, `core ↛ feature/app`, vertical slice 가시성(진입점 Route만 `public`). 바뀐 것은 규칙 6 하나뿐 — 피처의 데이터 접근 경로가 `core:data`(공유 Repository) 경유에서 **피처 `data/`의 Repository가 하위 datasource(core:database DAO / core:network가 제공한 `Retrofit`로 만든 피처 소유 Retrofit service / core:datastore DataStore)를 직접 조합**하는 방식으로 반전됐다.

> **2026-07-02 (#23): `core:model` 제거.** 전 피처 공유 순수 도메인 타입 버킷은 더 이상 없다 — 도메인/모델 공통화가 결합도를 키우고 "쉬운 선택"을 유도하므로 폐기(§1.5, Principle A). `Todo`/`Priority`는 `feature:todo/domain`으로 이관(`internal`). 7개 core 모듈(common·ui·navigation·analytics·datastore·database·network) + feature convention plugin의 `core:model` 의존이 전부 제거됐다. 도메인은 이제 **피처 소유가 기본**이며, 진짜 공유가 필요한 도메인만 `:feature:<name>:common:domain` 스코프 서브모듈로 제한적으로 제공한다. 함께 DataStore 소유 원칙(§3-A, Principle B)을 명문화했다.

> **2026-07-02 (#25): `core:network` 재설계 — 전송 요소 제공자로.** `core:network`는 이제 **서버와 대화하지 않고**, 피처에 주입되는 **공유 전송 요소를 선언·관리**한다: 구성된 `Retrofit` 싱글톤(baseUrl + OkHttp[공통 Header 인터셉터 + Auth 토큰 seam + logging] + kotlinx `Converter`), 공개 `TokenProvider` auth seam(기본 no-op). **제거:** network datasource(`UntangleNetworkDataSource`)·공통 성공 래퍼(`NetworkResponse<data>`)·공유 DTO(`NetworkItem`) — NIA식 "3중 datasource" 구조와 `.data` 언랩은 없다. **각 피처가 자기 서버 통신을 소유한다:** `implementation(projects.core.network)` 추가 → 공유 `Retrofit` 주입 → 자기 `data/`에 **자기 Retrofit service interface**와 DTO를 정의. **매트릭스 행/열은 불변**(core:network는 여전히 core:common만 의존, 피처는 여전히 core:network를 의존 가능) — 바뀐 것은 *무엇을 제공하고 피처가 원격을 어떻게 얻는가*의 프로즈뿐(§1.6·§2·§3). (당시 함께 도입된 `ApiResult<T>` sealed 타입 + 에러 `CallAdapter`는 TEA-250으로 대체 — 아래 참조.)

> **2026-07-02 (TEA-250): 에러 처리 전환 — CallAdapter 제거, AndroidArchi 방식(언랩 헬퍼 + 예외) 도입.** #25의 `ApiResult<T>` sealed 타입과 에러 `CallAdapter`를 폐기했다. 이제 피처 service는 **`Response<FeatureDto>`를 반환**하고(`@GET ...: Response<FeatureDto>`), 피처 `data/`가 `core:network`의 공개 top-level 헬퍼 **`checkResponse(response)`**(변환 람다 오버로드 `checkResponse(response) { body -> ... }` 포함)로 언랩한다: 2xx+body→body 반환, 비2xx→**`HttpResponseException`**(`error/` 패키지: `status: HttpResponseStatus`·`rawCode`·`errorRequestUrl`·에러 본문=`cause?.message`) throw. **오프라인/전송 실패(`IOException`)는 어디서도 매핑하지 않고 표준 예외로 그대로 전파**된다 — 피처 Repository가 `runCatching`으로 `HttpResponseException`/`IOException`/기타를 구분해 자기 도메인 에러로 번역하는 단일 지점이다. 피처별 에러 enum은 `HttpErrorType`(공개 interface, `type` 키 관례 `api.<feature>.<reason>`)을 구현하고 `matchErrorTypeOrNull<E>()`로 매칭하며, 401/404/5xx 공통 정책 신호는 `isCommonErrorHandling()`. **매트릭스 행/열 불변** — 바뀐 것은 전송 요소의 에러 계약 프로즈뿐.

> **`:sync` — 피처가 아닌 최상위 모듈.** 서버 동기화는 최상위 `sync/`(Gradle `:sync`, 패키지·namespace `com.untangle.sync`)가 소유한다: `app → :sync → core:common · core:database · core:network · core:auth · core:datastore`. 피처와 같은 높이지만 피처가 아닌 별도 층이다. sync 전용 API는 `:sync`만 알고, `:sync`가 Room(SSOT)을 갱신하며, 피처는 Room `Flow`만 관찰하고 sync를 전혀 모른다. **규칙** — ① app만 `:sync`를 의존한다. 피처와 core는 `:sync`를 의존하지 않는다. ② `:sync`는 피처와 app을 의존하지 않고, 피처와 공유하는 것은 `tasks`·`focus_records` 테이블뿐이다. ③ `:sync`가 의존할 수 있는 core는 common·datastore·database·network·auth이고, 다른 core를 더하려면 아래 매트릭스를 먼저 고친다. ④ `:sync`는 core가 아니므로 core 사이 엣지 금지 규칙(core 모듈이 `core:common` 대신 internal 사본을 두는 원칙)의 대상이 아니다 — `core:common`을 계속 의존한다(`toUtcIsoMillis`·`utcNowIsoMillis`). ⑤ `feature/` 아래에는 사용자가 보거나 조작하는 표면(화면·알림·위젯)이 있는 모듈만 둔다. 그런 표면이 없는 백그라운드 계층은 feature 밖에 둔다. 화면이 없다는 것만으로는 feature 밖으로 옮길 이유가 되지 않는다(notification·widget은 알림·위젯 표면이 있어 feature 아래에 남는다).

> **2026-09-09 (#313): `feature:notification` 모듈 신설 — 화면 없는 피처.** 로컬 알림의 알람 예약·재동기화·게시·계측·시스템 수신자(부팅 완료·앱 업데이트·정확 알람 권한 변경)를 소유한다: `app → feature:notification → core:database · core:datastore · core:common · core:analytics`. 게시(`ReminderNotifier`/`SystemReminderNotifier`)·게시 직전 행 재검사와 발화(`ReminderPublisher`)·이벤트 택소노미(`ReminderAnalytics`)도 이 모듈 소유다 — `reminder_shown`(게시하는 자리)은 internal, **`reminder_opened`만 public**이고 알림 인텐트를 받는 `app`이 그것만 부른다. **`feature:todo`를 모른다** — `TaskDao`로 `tasks` 행을 직접 읽고 `TaskEntity` 컬럼(`status`·`deleted_at`·`parent_id`·`remind_at`)으로만 예약 대상을 판정하며 피처의 도메인 모델을 보지 않는다. **역방향도 없다** — `feature:todo`는 이 모듈을 의존하지 않고 알람의 존재도 모른다(쓰기 경로가 예약을 부르지 않고, 예약은 `tasks` 변경 관찰에서 저장된 상태로부터 매번 다시 계산된다). **`untangle.android.feature` 플러그인은 쓰지 않는다** — 화면·Route·NavKey가 없어 그 플러그인이 붙이는 Compose·Nav3·`core:ui`·`core:designsystem`·`core:navigation`·`core:analytics`가 전부 미사용 의존이 되고, 그것은 §1.6(미사용 의존 미선언)과 어긋난다. `app`에 두지 않는 이유는 app이 제품 데이터 계층을 직접 만지지 않기 때문이고(§2 예외는 게이트 판정 신호·설치 마커까지), `feature:todo`에 두지 않는 이유는 알림이 필요로 하는 것이 전부 `tasks` 컬럼이라 피처에 두면 알림이 todo 화면 코드의 변경에 끌려가기 때문이다.

> **2026-09-16 (#403): `feature:timer` 모듈 신설 — 집중 타이머.** 할 일 하나로 시간을 재는 화면과 그 시간을 흘리는 foreground service를 소유한다: `app → feature:timer → core:database`(나머지 다섯은 `untangle.android.feature` plugin이 붙인다). **`feature:todo`를 모른다** — `TaskDao`로 `tasks` 행을 직접 읽고 제목·하위 작업·체크 여부 셋만 자기 `domain/model`(`TimerTask`)로 옮긴다(`Todo`는 메모·알림 시각까지 들고 있어 필요보다 넓고, 그 모델을 공유하면 todo의 편집 관심사가 타이머로 샌다). **역방향도 없다** — `feature:todo`는 `core:navigation`의 `TimerRoute(taskId)`로만 타이머를 연다. `feature:notification`과 달리 **`untangle.android.feature` plugin을 쓴다** — 화면과 Nav3 목적지가 있기 때문이다. **세션 상태의 소유자는 service가 아니라 프로세스 범위 `@Singleton` 홀더다**(U8) — service는 세션 **수명의 앵커**이고, `bindService`/`Binder`를 기각한 근거는 사본 하나라는 목적이 싱글턴으로도 달성되는 반면 `ServiceConnection`·결합 시점 관리·Compose `DisposableEffect` 래핑이 따라온다는 것이다. **진입점은 `timerEntry()`(Nav3) 하나**다. 세션은 디스크에 남기지 않는다 — 상태의 소유자는 프로세스 싱글턴 `SessionLocalDataSource`이고 프로세스가 죽으면 세션도 사라지는 것이 의도된 동작이다(세션 영속은 철회, 현재 제약은 `feature/timer/CLAUDE.md`가 정본). 알림 채널은 이 모듈이 자기 것으로 만든다(`feature:notification`의 채널을 쓰지 않는다 — 사용자가 끄고 켜는 축이 다르다).

> **2026-08-07 (#243): `core:common` 공유 도메인 enum 예외 철회 — 도메인=피처 소유가 예외 없이 복원됐다.** `Importance`·`TaskStatus`가 `core:common`(`model/`)에서 **각 피처 `domain/model/`의 `internal` enum으로 환원**됐고(todo·chat 각각 정의), `core:ui`의 `UntangleColors.priority(Importance)` 확장도 각 피처 `presentation/component/PriorityColorMapping.kt`로 내려갔다. 근거: 예외의 전제("순수 값 enum이니 leaf에 얹어도 결합이 안 생긴다")가 성립하지 않는다 — 전 모듈이 의존하는 leaf에 도메인 어휘가 놓이면 그 자체로 공통 도메인 버킷이 되고, core:ui가 도메인 타입을 보게 되는 파생 결합까지 따라온다. 대가는 두 피처의 enum 중복이며 **의도된 비용**이다(§1.5, #92의 "피처별 중복 = 강한 디커플링" 선호로 복귀). **매트릭스·방향 불변** — core:common은 여전히 전 모듈이 의존하는 leaf고 화살표가 사라지지도 생기지도 않았다. §1.5·§3(결정 규칙·표) 개정.
>
> **2026-07-11 (#108·#110): 데이터 레이어 책임 재배치.** **의존성 매트릭스·방향은 불변**(그래프/매트릭스 변경 아님): ① ~~최소 공유 도메인 enum의 `core:common` 승격~~ — **#243에서 철회**(위 항목), §1.5는 예외 없는 "도메인=피처 소유"다. ② **공유 시각 스탬프 유틸**(`utcNowIsoMillis()`/`TIMESTAMP_FORMAT`)이 `core:common`(`time/`)으로 승격 — todo·chat Repository·seed 콜백이 각자 복사하던 동일 구현 통합(#92의 피처-소유 timestamp 결정 개정, §3). ③ **비즈니스 조합은 UseCase가 소유** — Repository는 raw 도메인 스트림을 얇게 위임(datasource 위임 + ACL만)하고, `combine`/`groupBy`/섹션 빌드는 domain UseCase로(§4-B, NIA `UserDataRepository` 참조). 매트릭스 행/열·`app → feature/* → core/*`·`feature ↛ feature`·`core ↛ feature/app`·진입점 Route만 `public`은 전부 불변.
>
> **2026-09-15 (#386): 규칙 7 신설 — 피처 domain의 core:common 의존 금지, #108 부분 조정.** §4-B의 "Repository는 raw 스트림 위임 + ACL 매핑까지만"은 core:common 유틸이 필요한 **저장 값 계산**(오늘 날짜 키, 저장 시각 변환, 그 값에 의존하는 판정)까지 넓어진다 — 여러 스트림의 비즈니스 조합(`combine`/`groupBy`/섹션)은 여전히 UseCase 소유로 불변이다. **적용**: `feature:todo`(2026-09-15) — 오늘 날짜 키·보관 직전 스냅샷·피드백 요청 날짜 판정·알림 시각 변환·지난 시각 거부를 Repository 구현으로, 리셋 계측을 `RevisitViewModel`로(계측 호출은 ViewModel 소유), `toEditDraft`·`toReminderTime`을 presentation으로 옮겨 todo `domain`은 core:common·core:analytics를 모두 import하지 않는다. `feature:login`(#430) — 실패 문구 매핑을 `LoginViewModel`로 옮겨 `LoginFailure`는 `reason`과 서버 사유 문자열만 싣는다.
>
> **2026-09-23 (#446): `feature:sync` 모듈 신설 — 화면 없는 피처.** 서버 동기화(할 일 다섯 API와 집중 기록 업로드, 실행 순서, 충돌 처리)를 소유한다: `app → feature:sync → core:database · core:network · core:auth · core:datastore · core:common`. **`core:sync`가 아닌 이유** — 충돌을 어떻게 다루고 무엇을 먼저 보내는지는 전송 요소가 아니라 제품 규칙이고, `core/database/CLAUDE.md`가 "Repository · 동기화 · 비즈니스 규칙"을 core에 두지 않는다고 이미 적었다. **`feature:todo`에 두지 않는 이유** — 다음 배포 단위가 `focus_records`(타이머의 데이터)를 올리므로 화면 피처 하나가 다른 피처의 데이터를 서버로 보내는 주인이 되고, 2026-07-09에 todo에서 원격 계층을 걷어낸 결정(#92)을 같은 자리에 되돌리는 것이 된다. **`app`에 두지 않는 이유** — app은 제품 데이터 계층을 직접 만지지 않는다(#313과 같은 판정). **`tasks`를 쓰는 다섯 피처(todo·chat·login·timer·settings)는 이 모듈을 모른다** — 어느 방향으로도 엣지가 없고 공유하는 것은 `tasks`·`focus_records` 테이블뿐이다. 미전송 판정이 행의 `updated_at`에 있어 피처가 동기화에 변경을 알릴 필요가 없기 때문이다. **`untangle.android.feature` 플러그인은 쓰지 않는다** — 화면·Route·NavKey가 없어 그 플러그인이 붙이는 Compose·Nav3·`core:ui`·`core:designsystem`·`core:navigation`이 전부 미사용 의존이 된다(§1.6). 진입점은 `TaskSync.start()` 하나이고 나머지는 전부 `internal`이다. `core:auth`는 계정 식별자와 인증 상태만 읽고 **토큰 문자열은 읽지 않는다** — `Authorization` 헤더와 401 재시도는 `core:network` 인터셉터가 맡는다. 에러 본문 파싱(409의 `code`)은 피처 소유이고 `core:network`로 올리지 않는다. 2026-10-06 (#569)에 최상위 `:sync`로 옮겼다 — 위 `:sync` 단락이 현재 규칙이다.

## 2. 모듈별 허용 의존성 매트릭스

`✓` = 의존 허용. 빈칸 = 금지. 가로(소비자)가 세로(생산자)를 의존.

<!-- learn-eval 2026-10-01 -->
빌드에서 의존을 지워도 ✓는 지우지 않는다 — 허용은 지금 쓰는지와 다르고, 빈칸으로 바꾸면 계약을 금지로 바꾸는 별개의 결정이 된다(#498).

| 소비자 \ 생산자 | common | designsystem | ui | navigation | deeplink | analytics | datastore | database | network | auth |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **core:common** | — | | | | | | | | | |
| **core:designsystem** | | — | | | | | | | | |
| **core:ui** | ✓ | ✓ | — | | | ✓ | | | | |
| **core:navigation** | | | | — | | | | | | |
| **core:deeplink** | | | | | — | | | | | |
| **core:analytics** | | | | | | — | | | | |
| **core:datastore** | ✓ | | | | | | — | | | |
| **core:database** | ✓ | | | | | | | — | | |
| **core:network** | ✓ | | | | | | | | — | |
| **core:auth** | ✓ | | | | | | ✓ | | ✓ | — |
| **feature:login** | ✓ | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | ✓ | ✓ |
| **feature:chat** | ✓ | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | ✓ | ✓ |
| **feature:todo** | ✓ | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | ✓ | |
| **feature:settings** | ✓ | ✓ | ✓ | ✓ | | ✓ | ✓ | ✓ | ✓ | ✓ |
| **feature:notification** | ✓ | | | | ✓ | ✓ | ✓ | ✓ | | |
| **feature:timer** | ✓ | ✓ | ✓ | ✓ | | ✓ | | ✓ | | |
| **feature:plan** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | | |
| **feature:widget** | ✓ | ✓ | | | ✓ | | | ✓ | | |
| **sync** | ✓ | | | | | | ✓ | ✓ | ✓ | ✓ |
| **app** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | | | ✓ |
| **baselineprofile** | | | | | | | | | | |

> **`core:model` 열/행은 제거됐다(#23).** 공유 순수 도메인 타입 모듈이 없어졌다 — 도메인은 피처 `domain/` 소유가 기본, 진짜 공유는 `:feature:<name>:common:domain` 스코프 서브모듈로만(§1.5·§3). 이 매트릭스의 core 토대 leaf는 이제 `core:common`(MVI base)·`core:designsystem`이며, `core:navigation`/`core:analytics`/`core:deeplink`는 내부 의존 0(외부 nav3/compose.runtime만).

> **2026-10-13 (#638): `core:deeplink` 신설 — 외부 진입 링크 계약.** 알림·위젯(출처)이 만드는 링크를 목적지 피처가 탭 키로 바꾸는 인터페이스만 둔다: `EntrySource`(출처 이름)·`PlanLinks`(계획 탭으로 가는 링크 만들기)·`EntryLinkHandler`(링크 → 탭 키, app이 Hilt `Set`으로 모은다). 구현은 목적지 피처가 갖는다(`feature:plan`의 `PlanEntryLinks`). 소비자는 `feature:plan`(구현·Hilt 바인딩)·`feature:widget`·`feature:notification`(`PlanLinks`로 링크 생성)·`app`(핸들러 집합으로 탭 키 변환)이고, **`feature:widget`·`feature:notification`의 `navigation` 칸은 빈칸 그대로다.** 출처가 계획 탭 키를 직접 만들려면 `core:navigation`에 의존해야 하는데 이 매트릭스가 금지하므로, 출처는 `PlanLinks`에 출처와 진입 값을 넘겨 링크만 받는다. 인터페이스를 목적지 피처의 하위 모듈이 아니라 `core`에 두어 외부 진입 계약을 한곳에 둔다. 핸들러끼리 패턴의 scheme·host가 겹치면 안 된다(Hilt 집합에 순서가 없다 — app의 `EntryLinkHandlersTest`가 잠근다). 내부 의존은 0이고 `navigation3-runtime`을 `api`로 노출한다(`match`가 `NavKey`를 돌려준다). 불변식 정본: `navigation-conventions` §B.

> **2026-08-07: `:core:auth` 신설 — 토큰 수명주기를 로그인에서 분리.** `feature:login`이 화면·Google 자격 증명 교환과 **토큰 관리**(메모리 캐시·prefs 영속·콜드스타트 하이드레이션·401 single-flight 갱신·강제 로그아웃·`TokenProvider`/`TokenRefresher` 바인딩)를 함께 들고 있던 것을 갈랐다. 새 모듈이 `feature:auth`가 **아닌** 이유는 §1.1(`feature ↛ feature`) 때문이다 — 로그인이 그것을 의존해야 하므로 core여야 한다. **엔드포인트 소유 경계(2026-09-07 현재)**: `auth/guest`·`auth/refresh` 둘 다 `core:auth`다 — 계정 로그인 제거(#281)로 `auth/login`·`auth/logout`이 앱에서 사라졌다. 익명 발급이 `core:auth`인 이유는 교환할 자격 증명이 없어 프로토콜이 아니고, 호출 조건(저장된 토큰이 있으면 금지·single-flight)이 토큰 캐시와 **원자적**이어야 하기 때문이다. **로그아웃 진입점은 없다** — 게스트 전용에선 돌아갈 계정이 없어 순수 파괴적이라 제거했고, 남은 파괴적 경로는 `feature:settings`의 앱 초기화(`DELETE /me` → `forgetSession()`) 하나다. 신규 셀: `core:auth` → common·datastore·network, `feature:login → core:auth`(교환 결과 커밋), `feature:settings → core:auth`(로그아웃 = `signOut()` · 계정 삭제 = `forgetSession()`), `app` → core:auth·**core:datastore**. **방향 규칙은 불변**(core→core 하강 + feature→core + app→core).

> **`app → core:datastore`는 기존 조항의 명시적 예외다.** 계약은 "app은 조립 전용이라 데이터 계층을 직접 의존하지 않는다"고 적어 왔는데, 루트가 설치 수명 마커와 알림 권한 요청 횟수를 읽어야 한다. `app → core:datastore`는 루트가 소유하는 상태 전용이다 — 설치 수명 계측 마커(`untangle_install`, 유입 경로를 설치당 1회 읽었다는 기록)와 알림 권한 요청 횟수(`untangle_settings`)까지다. 제품 데이터의 저장·조회·동기화는 여전히 피처 몫이라, 이 셀을 근거로 Room이나 원격을 집어 쓰는 것은 위반이다.

> **로그인 게이트는 이제 컴포지션 루트가 소유한다.** `feature:login`의 public `LoginGate`(nav host 위 슬롯 게이트)를 폐기하고 `app`의 `MainActivityViewModel`+`MainActivity`가 `authState`로 Splash/Login/App을 고른다(NIA `MainActivityViewModel` 형상). 무엇을 그릴지 고르는 일은 조립이고, 그 판단에 필요한 신호(`authState`)는 어느 한 피처의 것이 아니다. `feature:login`의 public 표면은 `LoginGate` → **`LoginRoute`**로 바뀌었다. **계측은 여기 없다** — `userId: StateFlow<String?>`만 노출하고 GA4·리플레이 배선은 컴포지션 루트가 그 스트림을 관찰해 처리한다(그래서 `core:auth → core:analytics` 엣지가 없다). 콜드스타트 자동 우회 seam도 두지 않는다 — debug 편의 하나에 프로덕션 모듈의 public API를 쓰지 않는다(`feature:login`의 dev 버튼이 같은 목적을 그 피처 안에서 해결).

> **2026-07-29 (#191): `core:ui → core:analytics` 허용(신규 셀).** Compose 계측 확장(`TrackScreenViewEvent`·`LocalAnalyticsHelper`·`logXxx`)은 `core:analytics`가 아니라 **`core:ui`에 둔다** — 계측 seam을 compose-free로 유지하기 위한 배치이고(§3), 그러면 `core:ui`가 `AnalyticsHelper` 타입을 알아야 한다. **방향 규칙 준수**: core→core 하강이며 `core ↛ feature/app`을 건드리지 않는다. **순환 없음**: `core:analytics`의 프로젝트 의존은 **0**(외부 firebase-bom/analytics/crashlytics만, convention plugin `untangle.android.library`+`untangle.android.hilt`도 프로젝트 의존을 주입하지 않는다) — 그래프의 sink라 어떤 모듈이 이를 의존해도 사이클이 생길 수 없다. **`api`로 선언한다**: `LocalAnalyticsHelper: ProvidableCompositionLocal<AnalyticsHelper>`와 확장 시그니처가 `AnalyticsHelper`를 `core:ui`의 **public API에 노출**하므로 소비자 컴파일에 그 타입이 필요하다 — `androidx.metrics.performance`(JankStats)를 `api`로 노출하는 기존 선례와 같은 이유이며, 특히 `app`은 `core:analytics`를 직접 선언하지 않으므로(조립만) 이 전이 노출이 없으면 컴포지션 루트에서 `LocalAnalyticsHelper`를 제공할 수 없다. 피처 쪽은 feature convention plugin이 이미 `core:analytics`를 주입하므로 이 셀과 무관하게 seam을 직접 본다(ViewModel 주입 경로).

**피처는 필요 시 `core:database`/`core:datastore`/`core:network`를 직접 의존한다.** AI 구체화/분해를 포함한 모든 영속화·원격 접근은 피처 자신의 `data/repository/` 패키지의 **Repository 구현**이 하위 datasource(local=`core:database` DAO / remote=`data/remote/datasource`의 **RemoteDataSource**(피처 소유 service(`data/remote/service`, `Response<FeatureDto>` 반환) 호출 + `checkResponse` 언랩; service·DTO는 `core:network` 제공 `Retrofit`로 `data/remote/`에서 생성) / prefs=`core:datastore` DataStore)를 **조합**해 처리한다(offline-first·Entity/DTO↔domain ACL 매핑·동기화는 이 Repository가 담당; 내부 패키지 구조는 §4). **공유(core 레벨) Repository 계층(`core:data`)은 현재 없다.** 네 피처(login·chat·todo·settings)의 허용 의존성은 동일하다(신설 `feature:login`[#113]도 기존 셀만 사용 — `core:network`[인증 API service + 실 `TokenProvider`/`TokenRefresher` 바인딩 제공]·`core:datastore`[`SessionPreferencesDataSource` 세션 저장]는 이미 허용된 셀이라 **매트릭스 규칙은 불변**이다). **미사용 의존은 선언하지 않는다** — 실제로 datasource를 쓸 때만 build.gradle.kts에 추가한다(매트릭스는 "허용"이지 "필수"가 아니다). **예외적으로 `feature:settings`(#91)는 아직 소스가 비었지만 자체 신고/피드백 전송 계층을 소유할 것이 확정돼 있어 `core:network` + retrofit + kotlinx-serialization을 선제 선언한다**(병렬 wave에서 implementer가 빌드 토대를 건드리지 않고 `data/remote/`를 배선하도록). **`core:database`도 이제 선언한다(#150)** — 계정 삭제(`DELETE me`)가 성공하면 이 기기의 `tasks`(할 일·하위작업)까지 지워야 해서 `AccountRepositoryImpl`이 `TaskDao`를 직접 조합한다(이미 허용된 셀 = todo/chat 선례. 과거 "오프라인 영속화 불필요 → 미선언" 판정은 그 소비처가 생기며 해소). **`feature:todo`도 `core:network`를 선언한다** — 홈의 피드백 요청 시트가 `POST report`를 자기 `data/remote/`(`ReportService`·`ReportRemoteDataSource`)로 보낸다. 할 일 데이터의 정본은 여전히 Room이고 서버 sync는 없다(#92의 offline-only가 지키려던 것은 그 사실이지 원격 의존 자체의 금지가 아니다). 같은 report 전송 코드가 chat·settings·todo 세 모듈에 있는 것은 피처 소유의 의도된 중복이며, 네 번째가 생기면 `core:data` 재도입을 다시 판단한다. **`feature:plan`은 `core:datastore`를 선언한다(#525)** — 언제든지 줄의 접힘 값 하나를 사용자 스토어(`UserPreferencesDataSource`)에 둔다. **`core:deeplink`도 선언한다(#638)** — 외부 진입 링크의 패턴과 해석을 구현해 `PlanLinks`·`EntryLinkHandler`로 내놓는다.

`app`은 위 core 외에 피처 여덟(`login`·`chat`·`todo`·`plan`·`settings`·`timer`·`notification`·`widget`)과 피처가 아닌 `:sync`를 의존한다(유일한 피처·`:sync` 의존자. `UntangleApplication`은 `TaskSync.start()` 하나만 부른다. `feature:login`는 app `MainActivity`가 `LoginGate { UntangleApp() }`로 전체를 최상위 래핑하므로 의존[#113]; `feature:settings`는 todo 홈 오버플로 "설정" → `SettingsRoute` 백스택 entry로 배선[#91]). app은 **조립 전용**이라 `database`/`network`를 직접 의존하지 않는다. 다섯 번째 피처 `feature:notification`도 여기서 의존한다(#313 — 프로세스 시작 시 `tasks` 관찰을 켜고 알림 탭 링크는 `core:deeplink`의 핸들러 집합으로 알아본다). **화면이 없어 Route가 아니라 `TaskReminders.start()` 하나가 진입점**이고, 그래서 `untangle.android.feature` 플러그인을 쓰지 않는다. `feature:notification` 행의 `core:analytics`는 게시·탭 이벤트 계측(`ReminderAnalytics`)을 위해 선언돼 있다. 매트릭스는 여전히 "허용"이지 "필수"가 아니다 — 허용 셀이라도 실제 소비처가 생기기 전까지는 미선언으로 남는 셀도 있다. **`core:datastore`도 선언한다(#326)** — 리마인더 토글(`SettingsPreferencesDataSource.reminderEnabled`)이 `tasks` 행과 나란한 예약 판정 입력이라, 꺼져 있으면 예약 대상이 없고 켜지면 저장된 시각이 그대로 다시 걸린다. 기존에 허용돼 있던 `feature → core:datastore` 셀을 쓰는 것이라 규칙 변경이 아니다(아래 app 행의 datastore 예외와는 무관하다). app 행의 `core:datastore`는 **루트가 소유하는 상태 전용**으로만 열린 예외이며(설치 수명 마커·알림 권한 요청 횟수), 저장·조회·동기화는 여전히 피처 몫이라 이 셀을 근거로 Room이나 원격을 집어 쓰는 것은 위반이다. 여섯 번째 피처 `feature:timer`도 여기서 의존한다(#403 — `entryProvider`에 `timerEntry()`를 얹고, `MainActivity.onCreate`가 `TimerSessionRestore.restore()`를 부른다. 복원이 `Application.onCreate`가 아니라 Activity 자리인 이유는 백그라운드에서 foreground service를 올리면 시스템이 거부하기 때문이다). 일곱 번째 피처 `feature:widget`은 화면 Route 없이 `TodayTasksWidgetUpdates.start()`로 `tasks` 변경을 관찰해 Glance를 갱신하고, `core:common`의 논리적 오늘·`core:database`의 `TaskDao`·`core:designsystem`의 색과 `+` 글리프·`core:deeplink`의 `PlanLinks`(앱을 여는 링크)를 쓴다. `app`은 프로세스 시작 시 이 진입점만 호출하며 위젯 데이터를 직접 읽지 않는다. `feature:chat`은 `ChatHistoryWipe`가 `core:auth`의 `authState`를 관찰해(`Unauthenticated`면 대화 DB wipe) 세션 소실을 판정하므로 `core:datastore`는 선언하지 않는다(매트릭스 ✓는 허용이다).

### 2-A. `:baselineprofile` — 제품 그래프 밖의 계측 모듈 [TEA-252]

`:baselineprofile`은 `com.android.test` 계측 모듈로, **제품 의존 그래프(`app → feature/* → core/*`) 밖**에 위치한다. 위 매트릭스 행이 전부 빈칸인 이유:

- **app을 의존하지 않고, app도 이를 의존하지 않는다.** `targetProjectPath = ":app"`은 "app을 계측 대상으로 삼는다"는 AGP 배선이지 컴파일 의존이 아니다. app 쪽의 `"baselineProfile"(project(":baselineprofile"))` 선언도 `androidx.baselineprofile` 플러그인이 만든 **프로파일 아티팩트 소비 전용 컨피규레이션**이며 컴파일 클래스패스에 오르지 않는다(= 그래프 화살표 아님).
- **어떤 프로젝트 모듈도 의존할 수 없다.** `com.android.test` 모듈은 외부 라이브러리(uiautomator·benchmark-macro-junit4·test-runner·junit)만 의존한다. 이 제약 때문에 core:ui 등의 testTag 상수를 import하지 못하고 문자열을 복제한다(드리프트 주의 — `performance-measurement` §B-4).
- **역방향 금지:** `feature/*`·`core/*`가 `:baselineprofile`을 알면(참조·의존 모두) 위반이다. app조차 `implementation`으로는 참조하지 않는다.
- 빌드 배선(카탈로그 별칭 `benchmark`/`uiautomator`/`profileinstaller`/`testRunner` versions, `androidx-benchmark-macro-junit4`·`androidx-test-uiautomator`·`androidx-profileinstaller`·`androidx-test-runner` libraries, `android-test`·`androidx-baselineprofile` plugins + settings include + 루트 `apply false` 등록)은 디스패치 파일 목록에 있으면 `implementer`가 고친다. 벤치마크/생성기 테스트 클래스와 실행 절차 = `performance-measurement` 스킬(§B) 소관.

## 3. "어디에 두는가" 결정 규칙

새 코드/타입을 어디에 둘지 판단할 때:

> **2개 이상의 피처가 읽거나 쓰면 → `core`. 한 피처만 쓰면 → 그 피처의 `data`/`domain` 패키지.**
> **전송 요소(구성된 Retrofit·인터셉터[Header·Auth]·`checkResponse` 언랩 헬퍼·`error/` 에러 타입·`TokenProvider` seam·baseUrl)는 항상 `core:network`. "무엇을 요청하는 service interface·DTO"는 피처 `data/remote/`(service·dto·RemoteDataSource)가, 예외→도메인 에러 번역은 피처 `data/repository/`가 소유(§4).**
> **도메인 타입은 예외 — 공유돼도 `core`/`common`으로 올리지 않는다(Principle A).** 기본은 각 피처 `domain/`(그 피처 전용, `internal`). 정말 여러 피처가 공유하는 도메인만 `:feature:<name>:common:domain` 스코프 서브모듈로 두고 제한적으로 접근한다. **값 enum도 예외가 아니다** — 같은 뜻을 두 피처가 각자 정의하고, 맞추는 것은 타입이 아니라 저장 표현이다(§1.5).
> **비즈니스 조합(여러 스트림 `combine`/`groupBy`/섹션)은 UseCase — Repository가 아니다(#108).** Repository는 raw 도메인 스트림을 얇게 위임(datasource 위임 + ACL)하고, 조합은 domain UseCase가 소유한다(§4-B).

| 무엇 | 위치 | 근거 |
|---|---|---|
| 피처 도메인 타입(`Todo`/`Priority`/enum 등) | 그 피처 `domain/model/`(전용, `internal`) | 공통 도메인 버킷 폐기 — 도메인은 피처 소유(§1.5·§4). 공유 `core:model` 없음(#23) |
| 여러 피처가 진짜 공유하는 도메인(예: User) | `:feature:<name>:common:domain` 스코프 서브모듈(제한적 접근) | `core`/`common`이 아니라 스코프 서브모듈로. singleton 관리(예: User)가 아니면 공통 제공도 지양 |
| 여러 피처가 같은 뜻으로 쓰는 값 enum(`Importance`/`TaskStatus`) | **각 피처 `domain/model/`**(각자 정의, `internal`) | 도메인은 피처 소유 — 값 enum도 예외 없음(§1.5, #243). 맞추는 것은 타입이 아니라 **저장 표현**(`tasks`의 정수 코드·소문자 문자열)이고 왕복은 각 피처 `data/mapper/`의 explicit `when`이 소유 |
| 도메인 enum → 색/문구 매핑 | 그 enum을 소유한 피처 `presentation/component/`(`internal` 확장) | `core:ui`는 도메인 타입을 볼 수 없고 `core:designsystem`은 순수 색 슬롯(`priorityHigh/Medium/Low`)만 노출한다(#243) |
| 여러 피처가 쓰는 시각 스탬프 유틸(`utcNowIsoMillis`) | `core:common`(`time/`) | 공유 순수 유틸(#108) — todo·chat Repository·seed 콜백이 복사하던 동일 구현 통합(#92 피처-소유 timestamp 개정) |
| 여러 스트림의 비즈니스 조합(`combine`/`groupBy`/섹션) | 피처 `domain/usecase/` | Repository는 raw 스트림만 얇게 위임(#108, §4-B) — 조합은 UseCase 층(NIA `UserDataRepository`) |
| Item 저장·조회·동기화 | 피처 `data/repository/` 패키지 **Repository 구현** | 하위 datasource(local=`core:database` DAO·remote=`data/remote/datasource`의 **RemoteDataSource**(피처 소유 service `data/remote/service` 호출 + `checkResponse` 언랩)·prefs=`core:datastore` DataStore)를 **조합**; offline-first·Entity/DTO↔domain ACL 매핑·sync는 이 Repository가 담당. 인터페이스는 `domain/repository`, 구현은 `data/repository/`(§4-B). 공유(core) Repository 없음 |
| Room Entity/DAO/DB | `core:database` | 공유 영속화(피처 `data/repository/`의 Repository 구현이 local datasource=DAO로 소비). 현 단계 기반이 Database 중심이라 공유 유지(§3-A) |
| 전송 요소(구성된 Retrofit·인터셉터[Header/Auth]·`checkResponse` 언랩 헬퍼·`error/` 에러 타입·`TokenProvider` seam) | `core:network` | 공유 전송 요소만 제공; 실제 서버 통신(피처 소유 Retrofit service interface·DTO·RemoteDataSource)은 피처 `data/remote/`가, 예외→도메인 에러 번역은 피처 `data/repository/`가 소유(#25·TEA-250·§4) |
| 진짜 공유 prefs(계정·기기·설치 수명) | `core:datastore`(최소) | 진짜 공유만 최소한 유지(§3-A, Principle B). **실체화됨**: `UserPreferencesDataSource` — 계정 수명을 공유하는 키(피드백 마커·계획 탭 접힘·동기화 기록)를 `untangle_user` **한 파일**에 모은다. **세션 토큰은 여기 없다** — `core:auth`가 자기 `untangle_auth` 파일에 internal로 소유한다. 계정 키 읽기·쓰기는 각 피처 |
| 토큰 수명주기(메모리 캐시·갱신·강제 로그아웃) | `core:auth` | 로그인 **화면·프로토콜**과 토큰 **관리**는 다른 관심사다(2026-08-07). 피처는 토큰 문자열을 얻을 수 없고(토큰 파일과 그 저장소 타입이 이 모듈 internal이다), 요청에 붙이는 일은 core:network seam이 한다 |
| 피처 전용 prefs | 그 피처 `data/repository/`(로컬 seam으로 조합) | 피처 전용 저장은 피처 소유(도메인과 같은 "피처 소유" 원칙) |
| 앱 초기화 시 계정 prefs 지우기 | 토큰은 `core:auth` `TokenManager.forgetSession()`, 피드백 마커는 `core:datastore` `UserPreferencesDataSource.clearFeedbackPrompt()` | 토큰과 계정 키가 다른 파일이라 한 번의 `edit`으로 지울 수 없어, 앱 초기화가 마커 → 세션 순으로 부른다(§3-A) |
| 외부 진입 링크(알림·위젯 → 계획 탭)의 만들기·해석 인터페이스 | `core:deeplink`(구현은 목적지 피처 — `feature:plan`의 `PlanEntryLinks`) | 출처가 탭 키를 만들려면 `core:navigation` 의존이 필요한데 금지다(§2). 진입을 더해도 목적지 피처만 고친다(#638) |
| 한 피처 전용 화면 로직 | `feature:chat/presentation` 등 | 그 피처만 사용 (예시) |
| 한 피처 전용 도메인 로직 | `feature:todo/domain` 등 | 그 피처만 사용 (예시) |
| 한 피처 전용 입력 처리 | `feature:chat` 등 | 그 피처만 사용 (예시) |
| 여러 피처가 쓰는 컴포넌트 | `core:ui` | 공유 UI |
| Compose 계측 확장(`TrackScreenViewEvent`·`LocalAnalyticsHelper`·`logXxx`) | `core:ui`(`AnalyticsExtensions.kt`) | 계측 **seam**(`AnalyticsHelper`)은 `core:analytics`에 compose-free로 두고, **Compose 결합분만** core:ui가 소유(#191). 그래서 `core:ui → core:analytics` 셀이 열려 있다(`api` — §2 노트). ViewModel 주입 경로는 이 확장을 거치지 않고 seam을 직접 쓴다 |
| 한 피처 전용 컴포넌트 | 그 피처 `presentation/component/` | 피처 소유(§4-C) |

> **재도입 신호:** 같은 데이터 접근(예: Item 저장/조회 + ACL 매핑)이 2개 이상 피처 `data/repository/`에서 중복되기 시작하면 → `core:data`(공통 Repository) 재도입 신호. 지금은 중복이 없어 YAGNI로 두지 않는다. 재도입 시 피처는 다시 `core:database`/`core:network` 직접 의존을 걷고 `core:data` 경유로 전환한다.

### 3-B. 모듈은 자기 관심사만 안다 — 값을 노출하고 배선은 루트로 [2026-08-08, #245]

매트릭스가 **허용**한다고 그 엣지를 놓아도 된다는 뜻은 아니다. 새 의존을 긋기 전에 한 번 더 묻는다: **이 모듈이 상대를 알아야만 하는가, 아니면 값만 내주면 되는가?**

- **"여기가 그 변화를 관찰하는 유일한 지점"은 *관찰*의 근거지 *그 일을 대신 해줄* 근거가 아니다.** `core:auth`는 세션이 바뀌는 모든 경로가 수렴하는 지점이 맞지만, 그렇다고 GA4·Clarity를 직접 부르면 **토큰만 아는 모듈이 계측 벤더를 알게 된다**. → `userId: StateFlow<String?>`만 노출하고 배선은 컴포지션 루트가 그 한 스트림을 관찰해 처리한다. 수렴 이점은 그대로면서 엣지가 사라진다.
- **debug 편의를 위해 프로덕션 모듈에 public API를 두지 않는다.** seam이 사는 값과 그것이 남기는 공개 표면을 저울질한다 — 같은 목적을 소비 피처 **안에서** 해결할 수 있으면 그쪽이다(`StartupAuthBootstrap` 은퇴, 동일 목적 dev 버튼은 `feature:login` 안에 있다).
- **초기화·수명 결정은 컴포지션 루트가 한다.** *언제* 시작할지는 루트가(`start()` 호출), *어떻게* 할지는 소유 모듈이. 생성자 부수효과로 관찰을 걸면 시작 시점이 "누가 먼저 주입하느냐"에 달린다.
- **판정 절차는 `justify-or-remove` 스킬**이 정본이다.

### 3-A. DataStore 소유 원칙 + 계정 초기화 좌표 (Principle B)

DataStore도 도메인과 같은 "피처 소유" 원칙을 따른다. 공통화 지양이 기본이되, `core:database`만 예외적으로 공유한다.

- **`core:database`는 공유 유지.** 현 단계 기반이 Database 중심이라 공유 persistence로 수용한다(피처 `data/repository/`의 Repository 구현이 local datasource=DAO로 소비).
- **피처 `data/local/` 셀.** 그 피처만 읽고 쓰는 **로컬 데이터 자리**다 — 사용자의 정보가 저장되고 조회되는 곳이며, 영속(자기 Room DB)이든 프로세스 수명의 메모리 보관이든 여기 속한다. **이것이 있으면 소비자는 보관 클래스를 직접 주입받지 않고 `data/repository/`를 거쳐 도메인 타입으로 받는다** (`data/local` → `data/repository` → 도메인 타입 → presentation·service). presentation이 repository를 직접 부르는 것은 괜찮고 UseCase는 그 피처에 필요할 때만 둔다 — 지켜야 할 것은 계층 개수가 아니라 `data/`에서 나오는 그 방향이다(2026-09-16 `feature:timer`: `data/local/SessionLocalDataSource`를 `SessionRepository`가 감싸고, ViewModel·Service 둘 다 repository만 본다. `core:database`의 DAO를 `TaskRepository`가 감싸는 것과 같은 모양이라 피처 밖 local이든 안 local이든 소비 경로가 같다). 그 피처만 읽고 쓰며 `tasks`와 조인하지 않는 영속화는 피처 `data/local/`이 **자기 Room DB**로 소유한다(`untangle.android.room` 플러그인을 피처에 적용, 스키마는 그 모듈 `schemas/`에 export). 첫 사례 `feature:chat` `ChatDatabase`(대화 기록·세션 포인터 — `core:database`에 두면 chat만 쓰는 테이블이 공유 SSOT에 섞인다). **다른 피처가 그 테이블을 필요로 하는 순간 `core:database`로 올린다**(`feature ↛ feature`라 피처 DB를 다른 피처가 읽을 길이 없다). 그래서 계정 삭제 wipe처럼 여러 피처의 저장소를 한 번에 비우는 경로는 피처 DB를 직접 지울 수 없다 — 그 경로는 인증 상태 관찰(§3-A 로그아웃 seam)로 각 피처가 스스로 비우는 형상으로 푼다. 첫 사례는 `feature:chat`의 public `ChatHistoryWipe`(`start()`가 `TokenManager.authState`를 관찰하다 `Unauthenticated`이면 `ChatDatabase.clearAllTables()`, `Loading`(하이드레이션 전)은 거른다. 상태 판정이라 프로세스 데스에도 다음 실행의 하이드레이션 뒤 마저 비운다) — 시작점은 app(`UntangleApplication.onCreate`), 판정은 피처(#345). 계정 삭제뿐 아니라 강제 로그아웃(refresh 401/403 거절)에서도 같은 경로로 비워진다. **`Clearable` 멀티바인딩 좌표는 도입하지 않는다** — 구현이 `feature:chat` 하나뿐이라 지금은 YAGNI(`justify-or-remove`); 피처 전용 DB가 둘 이상 생기면 재판정한다.
- **`core:datastore`는 진짜 공유(계정·기기·설치 수명)만 최소한** 유지한다. 피처 전용 prefs(초안·화면 설정 등)는 각 피처 `data/repository/`(로컬 seam으로 조합)가 소유한다 — `core:datastore`에 몰아넣지 않는다. 계정 수명을 공유하는 키(피드백 마커·계획 탭 접힘·동기화 기록)는 `UserPreferencesDataSource`가 `untangle_user` 한 파일에 모은다. **세션 토큰은 계정 수명이어도 여기 두지 않는다** — `core:datastore`를 의존하는 모듈은 누구나 읽을 수 있어 "피처는 토큰 문자열을 얻을 수 없다"를 컴파일러가 지켜 주지 못한다. 토큰은 `core:auth`가 `untangle_auth` 파일에 두고 저장소 타입을 internal로 막으며, Hilt에는 `AuthTokenStore`만 올린다. 기기 설정(`untangle_settings`)은 계정보다 오래 살아 별도 파일이다.
- **계정 초기화 seam은 `core:auth`를 지난다**: `feature:settings`의 앱 초기화는 `clearFeedbackPrompt()` → `TokenManager.forgetSession()` 순으로 부르고, `forgetSession()`이 토큰 파일을 비우면서 인메모리 토큰도 버린다 → `authState` 전환 → 로그인 게이트 복귀(settings는 `feature:login`을 의존하지 않는다, feature↛feature 유지. 별도 `AuthController`·app-hoist `onLogout` 없음, #113). 마커가 세션보다 앞이다 — 세션이 먼저 사라진 직후 죽으면 이 경로를 다시 돌 기회가 없어 마커가 다음 계정에 남는다. refresh 거절로 세션이 사라지는 경로에서는 마커가 남는다.
- **지금은 계정 초기화 좌표가 둘이고 호출자는 하나다.** 토큰은 `core:auth`의 `forgetSession()`, `untangle_user`의 마커는 `core:datastore`의 `clearFeedbackPrompt()`이고, 호출 순서는 앱 초기화(`AccountRepositoryImpl.wipeLocalData`)가 정한다. 호출자가 하나라 멀티바인딩 좌표(`Clearable` 류)를 둘 이유가 없다. **피처 전용 prefs가 실제로 생기는 순간 이 판단은 다시 해야 한다** — 그때는 지울 파일이 피처마다 생겨 앱 초기화가 모두를 알 수 없다. 판정은 `justify-or-remove`로 하고, 없앨 수 없는 이유가 생기기 전에는 좌표를 만들지 않는다.

## 4. Vertical Slice 내부 규칙 (피처 모듈) [TEA-258]

피처 내부는 **패키지**(모듈 아님)로 self-contained하며, `presentation/`·`data/`·`domain/`을 형제로 두고 데이터 레이어(`data/`)를 역할별로 `remote{dto,service,datasource}`·`di`·`repository`(구현)로 나눈다(2026-07-02 [TEA-258] 정식화 + 후속 개정 — 이전의 평면 `presentation/domain/data` + `di/`를 재편; `data/remote/`·`data/repository/`는 `data/` 하위로 모으고, `di/`는 `data/`의 **직계 자식**(=`data/remote/`·`data/repository/`의 형제)으로 둔다). 진입점 `Route`는 피처 루트 패키지에 남아 유일한 `public`이고, 나머지는 전부 `internal`이다.

```
feature/<name>/
  <Name>Route.kt              # public 진입점 — 루트 패키지 유지(SSOT). entry 헬퍼 + ViewModel 연결
  presentation/               # (불변) Contract·Screen·ViewModel — MVI. §4-A·§4-C
  data/                       # 데이터 레이어 — remote(원격 seam) + repository(구현) + di(Hilt @Module)
    remote/
      dto/                    # @Serializable DTO + DTO→Entity 매퍼
      service/                # 피처 소유 Retrofit service (@GET…: Response<Dto>)
      datasource/             # RemoteDataSource — service 호출 + checkResponse 언랩만 담당하는
                              # 얇은 seam. Repository에 DTO를 돌려준다
    di/                       # ServiceModule(@Provides: 공유 Retrofit → 피처 service) +
                              # RepositoryModule(@Binds: domain 인터페이스 → repository 구현).
                              # remote/·repository/의 형제
    repository/               # Repository 구현 (offline-first; local+remote 조합, ACL/merge 소유,
                              #                     runCatching 예외→도메인 에러 번역 단일 지점)
  domain/                     # data/·presentation/의 형제
    model/                    # 도메인 값 타입 + 피처 에러 타입 (예: Todo·Priority·SyncError·TodoErrorType)
    usecase/                  # UseCase — domain/repository 인터페이스에만 의존
    repository/               # Repository 인터페이스 (도메인 계약)
  # local datasource = core:database DAO — 피처 패키지가 아니라 core 소유. Repository에 주입된다
```

- **presentation/·data/·domain/ = 패키지**(모듈 아님)로 self-contained. `data/`는 `data/remote/`·`di/`·`data/repository/`를 묶는다. (피처 내부 `presentation/`은 공유 UI 모듈 `core:ui`와 별개.)
- **local datasource는 피처 패키지가 아니다** — `core:database`의 DAO가 local datasource이며 `data/repository/` 구현에 직접 주입된다(피처는 `data/remote/`만 소유; local은 core 소유 seam).
- **Hilt `@Module`은 `data/di/`** [TEA-258, TEA-246 계승]. `ServiceModule`(공유 `Retrofit` → 피처 service `@Provides`) + `RepositoryModule`(domain Repository 인터페이스 ← `data/repository/` 구현 `@Binds`). `data/repository/`·`data/remote/{dto,service,datasource}`는 구현·매퍼·seam만, `@Module`은 `data/di/`에.
- **진입점 Route(예: `TodoRoute`)만 `public`.** ViewModel·UseCase·Repository(인터페이스·구현)·RemoteDataSource·service·DTO·매퍼·`XxxContract`·Screen은 전부 `internal`.
- 이유: 피처의 내부 구현을 외부(app 포함)에 노출하지 않아야 변경이 모듈 안에 갇힌다. app은 Route만 알면 된다.
- **이것은 내부 패키지 관례의 리네임일 뿐이다** — 모듈 경계·의존성 매트릭스(§2)·`app → feature/* → core/*` 방향·`feature ↛ feature`·`core ↛ feature`·피처의 `core:database`/`datastore`/`network` 직접 의존·진입점 Route만 `public`·`checkResponse`/`HttpResponseException` 에러 계약(TEA-250)·Repository의 단일 `runCatching` 번역 지점은 **전부 불변**이다(그래프/매트릭스 변경 없음).


### 4-A. presentation — Contract·UiState 배치, State 모양, 네이밍 [TEA-246 · #381]
- 화면당 `internal interface XxxContract` **하나**를 두고, 그 안에 nested 타입을 중첩한다:
  - `data class State(...) : BaseContract.State`
  - `sealed interface Intent : BaseContract.Intent`
  - `sealed interface Event : BaseContract.ReducerEvent` — `reduce(state, event)`의 입력
  - `sealed interface SideEffect : BaseContract.SideEffect`
- ViewModel은 `BaseViewModel<XxxContract.State, XxxContract.Intent, XxxContract.Event, XxxContract.SideEffect>`를 상속한다.
- **개별 `XxxState.kt`/`XxxIntent.kt`/`XxxSideEffect.kt` 파일을 만들지 않는다.**

**배치**
- 처음에는 `presentation/XxxContract.kt` 한 파일에 둔다. 하위 UI 모델(`XxxUiState`)이나 코드 상수가 생기면 `presentation/contract/`로 옮긴다. 화면이 여럿인 피처는 `presentation/<screen>/contract/`에 둔다.
- **`contract/state/`**: State가 싣는 `XxxUiState`와 그 매퍼(`toUiState()`). 파일은 타입마다 하나다.
- **`contract/constants/`**: 리소스가 될 수 없는 코드 상수(직렬화 상태에 저장되는 문구, 서버로 보내는 문구). 분석 이벤트 키는 여기 두지 않고 `XxxAnalytics.kt`가 소유한다.
- **UI 모델·매퍼·상수를 Screen·ViewModel 파일이나 presentation 루트의 별도 파일(`XxxMessage.kt` 류)에 두지 않는다** — 한 파일에 모델·매퍼·상수·문구가 함께 쌓인다.
- 실례: `feature/chat/src/main/kotlin/com/untangle/feature/chat/presentation/contract/`(`ChatContract.kt` · `state/SessionHistoryUiState.kt`·`ReportTargetUiState.kt` · `constants/PresetMessages.kt`).

**State 모양**
- 필드는 Screen이나 ViewModel이 **읽을 때만** 둔다. 다른 값에서 계산되는 값은 필드가 아니라 `get()` 프로퍼티로 둔다 — 저장한 파생 값은 원본과 어긋난다.
- **한 대상은 nullable 필드 하나**로 든다. id 필드와 객체 필드로 나누지 않는다 — 두 필드는 서로 어긋나는 상태를 만든다.
- 같은 출처(한 조회·한 구독)가 함께 채우는 값은 하위 `XxxUiState` 하나로 묶는다.
- 같은 조회 결과를 두 필드에 두지 않는다.

**네이밍**
- UI 모델은 `XxxUiState`, 도메인에서 UI로 바꾸는 매퍼는 `toUiState()`.
- State의 Boolean은 **`is`로 시작**한다. 진행 중이면 `isLoading`, 노출 여부면 `isXxxVisible`이다(`get()` 프로퍼티 포함).
- 같은 개념은 도메인과 State에서 같은 이름을 쓴다.
- ViewModel 주입 필드는 타입명을 camelCase로 쓴다(`chatRepository: ChatRepository`). 파일명은 그 파일의 주 선언을 따른다.

### 4-B. Repository — 인터페이스=`domain/repository`, 구현=`data/repository/` [TEA-258]
- Repository **인터페이스**는 피처 `domain/repository/`에 둔다. domain UseCase(`domain/usecase/`)는 이 인터페이스에만 의존한다(구현을 모른다).
- Repository **구현체**는 피처 `data/repository/` 패키지에 둔다. 구현체가 하위 datasource — local=`core:database` DAO(주입) + remote=`data/remote/datasource`의 **RemoteDataSource** — 를 **조합**하고 offline-first(Room=SSOT)·Entity/DTO↔domain ACL 매핑·예외(`HttpResponseException`/`IOException`/기타)→도메인 에러 번역(`runCatching` **단일 지점**)·동기화를 담당한다.
- 이를 domain 인터페이스에 바인딩하는 `@Binds` `RepositoryModule`은 `data/di/`에 둔다(§4).
- 의존 방향: `domain/usecase → domain/repository 인터페이스 ← data/repository/ 구현체(@Binds)`.
- **비즈니스 조합은 UseCase가 소유한다 — Repository는 얇게 유지한다(#108, NIA `UserDataRepository` 참조).** Repository 구현은 하위 datasource별 **raw 도메인 스트림을 그대로 위임**(DAO Flow → domain 매핑)하고 **ACL 매핑 + core:common 유틸이 필요한 저장 값 계산**까지 책임진다(ACL 매퍼는 `data/mapper/`로 추출 — 예: `TaskMapper.kt`; 저장 값 계산은 §1.7, #386으로 #108을 부분 조정). 여러 스트림을 `combine`하거나 `groupBy`·섹션으로 묶는 **비즈니스 조합은 Repository가 아니라 domain UseCase**로 옮긴다. 여기서 "조합"(datasource merge, offline-first local+remote)과 "비즈니스 리스트 조합"(여러 도메인 스트림 combine/section)은 구분한다 — 전자는 Repository, 후자는 UseCase.
- **thin pass-through UseCase는 두지 않는다(#108).** Repository 메서드를 그대로 위임만 하는 UseCase(예: 과거 `ArchiveTodoUseCase`/`RestoreTodoUseCase`/`DeleteTodoUseCase`)는 삭제하고 ViewModel이 `Repository`를 직접 주입한다(NIA 스타일). UseCase는 **조합·규칙 등 실제 로직이 있을 때만** 둔다.
- **UseCase는 다른 UseCase를 주입받지 않는다(#385).** 두 곳 이상이 쓰는 규칙은 Repository 메서드로 내리고(예: `TodoRepository.setRemindAt` — 지난 시각 거부), 한 UseCase만 쓰는 규칙은 그 UseCase 안에 둔다. 위 조합 조항과 나뉘는 기준: 여러 스트림을 묶는 조합은 UseCase, 여러 호출처가 공유하는 단일 읽기·쓰기 규칙은 Repository다. UseCase끼리 호출하면 규칙이 어느 층에 있는지 가려져 같은 정규화가 두 층에 중복된다.

### 4-D. data/remote/ + data/di/ — RemoteDataSource seam + service/dto/di [TEA-258]
- **`data/remote/service/`**: 피처 소유 Retrofit service interface(`@GET …: Response<Dto>`). `core:network`가 제공한 공유 `Retrofit`로 생성(`data/di/`의 `ServiceModule`).
- **`data/remote/dto/`**: `@Serializable` DTO + DTO→Entity(및 DTO→domain) 매퍼. ACL은 `data/remote/`·`data/repository/`에 갇힌다 — presentation/domain으로 누설 금지.
- **`data/remote/datasource/`**: **RemoteDataSource** — service 호출 + `checkResponse` 언랩만 담당하는 얇은 seam으로, `data/repository/`에 DTO를 돌려준다. **에러 번역(when-분기)은 여기 두지 않는다** — Repository의 `runCatching` 한 곳이 유일한 번역 지점이다(§4-B, TEA-250 계약 불변). 예외(`HttpResponseException`/`IOException`)는 그대로 전파.
- **`data/di/`**: `ServiceModule`(공유 `Retrofit`→피처 service `@Provides`) + `RepositoryModule`(`@Binds`). `di/`는 `data/remote/`·`data/repository/`의 형제(`data/`의 직계 자식).
- **local datasource는 `data/remote/`가 아니다** — `core:database` DAO가 local datasource이며 `data/repository/` 구현에 직접 주입된다(core 소유).

### 4-C. 화면 전용 컴포저블은 `presentation/component/` 서브패키지에 `internal` sibling 파일 [TEA-246 · #75]
- 한 화면에서만 쓰는(비공유) 컴포저블은 그 화면의 `presentation/component/` 서브패키지에 **논리 그룹별 sibling 파일**(예: `TodoCard.kt`·`HomeSections.kt`·`TodoSheets.kt`·`AttributePicker.kt`)로 두고 전부 **`internal`**로 선언한다(진입점 Route만 `public`). `XxxScreen.kt`에는 화면 조립(진입 composable)만 남긴다.
- 파일이 작을 땐 `XxxScreen.kt` 내부에 두어도 되지만, **파일이 커지면 분리**한다(#75 계기: `TodoScreen.kt` 1184줄 → Screen 151줄 + component 4파일). 별도 모듈이 아니라 같은 피처 내부 패키지다(모듈 경계·매트릭스 불변).
- **경계 불변:** 이 컴포저블들은 presentation 계층이라 **피처 domain 타입(예: `Todo`·`Subtask`) 참조는 정상**(presentation→domain 단방향)이되, **Entity/DTO 누설은 금지**한다(ACL은 `data/`에 갇힌다, §4-D). 새 `public` 심볼 0 — Route만 `public`.
- **여러 화면/피처가 공유하는 컴포넌트만** `core:designsystem`(무상태 디자인 요소)·`core:ui`(공유 stateful 컴포넌트)로 승격한다.
- 근거(#75): 단일 Screen 파일이 1000줄+로 비대해지면 탐색·리뷰가 어렵다 — 논리 그룹 sibling 파일이 가시성(전부 `internal`)과 vertical slice 경계를 유지하면서 가독성을 회복한다.

## 5. 위반 탐지 방법 (QA용)

각 모듈 `build.gradle.kts`의 `dependencies` 블록에서 `implementation(project(":..."))` / `projects.*` 선언을 수집해 §2 매트릭스와 대조한다. 매트릭스에 없는 화살표가 있으면 위반. Gradle로는 `./gradlew :{module}:dependencies --configuration debugCompileClasspath`로도 확인 가능.

## 6. 새 모듈 추가 시 절차

1. 이 매트릭스에 새 행/열을 추가하고 허용 의존성을 정한다(§3 규칙으로 판단).
2. `implementer`가 `settings.gradle.kts`에 include + 필요 카탈로그 별칭 등록.
3. 담당 엔지니어가 모듈 디렉토리 + `build.gradle.kts`(convention plugin + 허용된 의존성만) 작성.
4. 리뷰와 `gradle-build-check`로 §5를 검증한다.

> 이 파일이 의존성의 정본이다. 충돌하는 다른 문서가 있으면 이 파일이 우선한다.
