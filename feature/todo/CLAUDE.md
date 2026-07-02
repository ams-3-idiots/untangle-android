# :feature:todo — 할일(start destination) 화면 vertical slice (동작 미확정, 구조만)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 정리된 할일을 보여주는 **홈 화면**을 담는 세로 슬라이스. 원탭 네비게이션의 **start destination**(백스택 홈 = `TodoRoute`).
- 진입점 `TodoRoute(onNavigate)` — 백스택 목적지. `todoEntry`로 app entryProvider에 등록.
- 지금은 컴파일되는 placeholder(빈 MVI 골격). 여기서 Chat(오버레이)으로 진입하는 허브.

## 여기 두는 것
- `TodoRoute.kt` / `todoEntry` — **유일한 public** 진입점 + Nav3 entry helper.
- `presentation/` — `TodoScreen`·`TodoViewModel`·`TodoContract`. State/Intent/SideEffect는 **`TodoContract` 하나**로 통합(`TodoContract.State`/`.Intent`/`.SideEffect`). Intent는 예: `SheetSplit`·`OpenChatFab` → `TodoContract.SideEffect.Navigate(NavKey)` 방출. 화면 전용 컴포저블(`TodoRow`·옵션시트)은 `TodoScreen.kt` 내부 `private` 선언(공유 아톰은 core:designsystem).
- `domain/` — 할일 화면 전용 UseCase + **Repository 인터페이스**(`TodoRepository`가 여기 산다). UseCase는 이 인터페이스에만 의존.
- `data/` — Repository **구현**(`OfflineFirstTodoRepository`)이 하위 datasource들(local=core:database DAO, remote=**자기 Retrofit service**(core:network 제공 `Retrofit`로 생성, `Response<Dto>` 반환 → `checkResponse` 언랩), prefs=core:datastore DataStore)을 조합 + Entity/DTO↔domain 매핑 + 예외(`HttpResponseException`/`IOException`/기타)→도메인 에러 번역. 자기 service interface·DTO도 여기 소유. **구현·매핑만** — Hilt `@Module`은 여기 두지 않는다.
- `di/` — Hilt `@Module`. `TodoDataModule`(package `...feature.todo.di`)의 `@Binds`가 `OfflineFirstTodoRepository`(data) → `TodoRepository`(domain)를 바인딩(core 모듈들이 `di/`를 쓰는 것과 일관, [TEA-246]).

## 여기 두지 않는 것
- 다른 피처 import 금지 — `ChatRoute`는 `core:navigation`의 **NavKey**로만 참조(피처 클래스 아님). 이동 방식(오버레이 시트)은 app 라우터가 결정.
- Entity/DTO를 presentation/domain으로 누설 — **금지**. 매핑(ACL)은 이 피처 `data/` 안에서 끝낸다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` (#23로 `core:model` 제거 — `Todo`/`Priority` 등 도메인 타입은 이 피처 `domain/` 소유). `core:database`·`core:datastore`·`core:network`는 **실제 사용 시에만** 이 피처 build.gradle에 `projects.core.database` 등으로 명시 선언(현재 placeholder라 미선언).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). 겹치는 data 코드가 커지면 공유 Repository(core:data) 재도입 검토 — 지금은 YAGNI.

## 관례
- **Route만 public, 나머지 전부 `internal`**(계약 §4).
- ViewModel은 `core:common`의 `BaseViewModel` 상속. 이동은 `SideEffect.Navigate(ChatRoute())` → `TodoRoute`가 `onNavigate`로 hoist(피처는 백스택·오버레이 개폐 미소유).
- start destination이므로 앱 첫 화면. 여기서 방출한 `ChatRoute`는 app이 시트로 처리.

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · **Contract**(MVI, core:common Base 기반). State/Intent/SideEffect는 `TodoContract` 한 파일로 통합. 화면 전용 컴포저블은 Screen 파일 내부 `private` 선언(공유 stateful/atom은 core:ui / core:designsystem). **진입점 Route만 public, 나머지 전부 internal.**
- `domain/` — 이 화면 전용 규칙·조합 UseCase + **Repository 인터페이스**(`TodoRepository`). UseCase는 이 인터페이스에만 의존(구현은 모름). UI 없이 테스트 가능.
- `data/` — Repository **구현**(`OfflineFirstTodoRepository`)이 하위 datasource들(local=core:database DAO·Room·SSOT, remote=**자기 Retrofit service**(core:network 제공 `Retrofit`로 생성, `Response<Dto>` → `checkResponse` 언랩), prefs=core:datastore DataStore)을 **조합**. offline-first(Room=SSOT)·Entity/DTO↔domain 매핑·예외→도메인 에러 번역(`runCatching`)·sync를 구현이 담당. **ACL(Entity↔domain, DTO↔domain) 매핑을 여기서** 수행. 자기 service interface·`@Serializable` DTO도 이 패키지 소유(공유 network datasource·성공 래퍼·CallAdapter 없음, #25·TEA-250). **구현·매핑만 — Hilt `@Module`(`@Binds`)은 `di/`에 둔다.** ⛔ Entity/DTO/전송 예외를 presentation/domain으로 누설 금지.
- `di/` — Hilt `@Module`(`TodoDataModule`, package `...feature.todo.di`). `@Binds`로 `OfflineFirstTodoRepository`(data) → `TodoRepository`(domain) 바인딩. core 모듈들이 이미 `di/`를 쓰는 것과 일관 [TEA-246].

## 데이터 흐름 (write path)
Intent → `TodoViewModel.handleIntent` → UseCase(규칙) → **Repository(피처 data, 하위 datasource 조합) → core:database DAO(SSOT) + 자기 Retrofit service(core:network 제공 `Retrofit`, `Response` 반환 → `checkResponse` 언랩)(+ Entity/DTO↔domain 매핑)** → Room(SSOT).
화면 갱신은 리턴값이 아니라 **DAO가 노출한 Flow의 재방출**로(offline-first 단방향). presentation/domain엔 순수 **피처 domain 타입**(`Todo`/`Priority` 등)만 건너온다 — Entity/DTO는 `data/` 안에 갇힌다.

## 원격 데모 — mock 데이터로 실동작하는 sync 파이프라인 [TEA-256]

> **전부 예시/데모 지위** — 제품 동작·서버 계약 미확정. 실 서버 없이 TEA-250 파이프라인(service `Response<Dto>` → `checkResponse` → `runCatching` 번역 → Room 병합)을 debug 빌드에서 실제로 돌리기 위한 배선이다. 정본 절차: `api-dto-code-gen` 스킬(§10 포함).

- **remote 소유물** (`data/remote/`): `TodoSyncService`(`@GET("todos"): Response<TodoListDto>`) · 방어적 DTO `TodoListDto`/`TodoDto`(전 필드 nullable+기본값, `@SerialName` 명시) · `TodoDto.toEntity()`(null 방어: id/제목 없으면 그 항목만 skip, priority는 P4 fallback).
- **id 병합 스킴(데모 전용)**: 서버 id `"server-N"` → Room id `1_000_000 + N` 예약 대역으로 upsert — seed/로컬 행과 충돌 없음, refresh 멱등, **병합이지 교체가 아님**(기존 행 삭제 없음). 실 id 정합은 백엔드 계약 확정 시 재결정.
- **에러 번역 단일 지점**: `OfflineFirstTodoRepository.refreshTodos()`의 `runCatching { checkResponse(...) }`가 유일한 예외 번역 지점. `HttpResponseException`(→`matchErrorTypeOrNull<TodoErrorType>` 매칭 → `isCommonErrorHandling` 401/5xx/404 분기) / `IOException`→`OFFLINE` / 기타→`UNKNOWN` — 결과는 `domain/SyncError` **값**으로만 위로 전달. 각 분기 `Log.d("UntangleSync", ...)` 1줄(교보재).
- **domain**: `SyncError`(OFFLINE/SERVER/UNAUTHORIZED/UNKNOWN) · `TodoErrorType`(`HttpErrorType` 구현 예시, placeholder 키 `api.todo.unknown`) · `TodoRepository.refreshTodos(): SyncError?` · `RefreshTodosUseCase`.
- **presentation**: `TodoViewModel` init에서 **1회** refresh(init = 중복 방지 가드). 실패만 `SideEffect.ShowMessage`(스낵바, `TodoRoute`의 `SnackbarHost`) — 성공은 무알림(Room Flow 재방출이 화면 갱신, offline-first 교보재). 사용자 문구 매핑은 presentation(`SyncError.toUserMessage()`).
- **di**: `TodoNetworkModule`(`src/main`) — 공유 `Retrofit` 주입 → `retrofit.create(TodoSyncService)`. `TodoMockFixtureModule`(**`src/debug` 소스셋**) — `@Provides @IntoSet MockFixture(GET /todos, 200, delay 800ms)`. release엔 fixture 코드 자체가 없음.
- **에러 리허설**: fixture `statusCode`를 500→`SERVER`, 401→`UNAUTHORIZED`, 422+`bodyJson="api.todo.unknown"`→피처 에러 키 매칭, fixture 주석 처리→MISS→placeholder 실서버 실패→`OFFLINE`/`UNKNOWN`. 관찰: logcat `UntangleMock`(HIT/MISS) + `UntangleSync`(번역 분기) + okhttp BODY.
- **백엔드 확정 시**: `TodoMockFixtureModule`만 삭제 — service/DTO/Repository/에러 번역은 불변.

## 관련 모듈
- `:core:database`(할일 저장/조회 SSOT, 실사용 시 선언)·`:core:network`(전송 요소: 공유 `Retrofit`·`checkResponse`·`error/`·debug mock seam — 실사용으로 선언됨 [TEA-256])·`:core:navigation`(`TodoRoute` 홈·소비하는 `ChatRoute` 키)·`:app`(`todoEntry`를 start destination으로 조립).
