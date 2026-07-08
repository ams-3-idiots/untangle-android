# :feature:todo — 할 일(홈, start destination) 화면 vertical slice [TEA-295 실구현]

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 정리된 할 일을 보여주는 **홈 화면**을 담는 세로 슬라이스. 원탭 네비게이션의 **start destination**(백스택 홈 = `TodoRoute`).
- 진입점 `TodoRoute(onNavigate, onShowSnackbar)` — 백스택 목적지. `todoEntry`로 app entryProvider에 등록. 스낵바는 **직접 호스팅하지 않고** app 소유 host에 `onShowSnackbar: suspend (String, String?) -> Boolean`로 hoist(NIA 형태, issue #71).
- [TEA-295] 홈 화면 실구현: 3섹션(활성 "할 일"/완료/보관함) + 카드(중요도 배지·예상 시간·하위작업 진행률·"↳ 다음") + 수동 추가 시트 + 활성 카드 **탭·롱프레스 둘 다** 옵션 시트(수정/나중에/삭제 — 탭은 [#80] iOS PR #34 역반영). 여기서 Chat(오버레이)으로 진입하는 허브. **제품 동작·AI·원격은 여전히 미확정 예시 지위**([TEA-246]) — mock 동기화·데모 seed 기반.
- [TEA-295 후속, issue #61] §4-B 3건: **카드 컴팩트화**(아이콘서클 28·제목 subtitle1·체크 24·트랙 4·카드 간 space2) · **하위할일 인라인 펼침**(진행률 행 탭=펼침 토글, chevron 180° 회전, 하위 체크 실토글 — `State.expandedIds`) · **수정 시트**(`EditTodoSheet` — 제목 인라인 편집·[메모|중요도|예상 시간] 칩 편집·[할 일 쪼개기]="준비 중" 스낵바·하위 작업 목록+추가, 필드 변경 **즉시 반영** `updateDetails`). 새 NavKey 아님(todo 내부 시트) — Route public 시그니처·testTag 3종 불변.
- [TEA-295 2차 후속, issue #61] §4-C 3건(같은 브랜치): **① 카드 재구성** — 선행 아이콘서클·"높음·n분" 메타 행 삭제, 제목 아래 초소형 시간 캡션(caption2), 중요도=**체크서클 색**(`UntangleCheckbox`의 신설 `color` 파라미터=`colors.priority(level).leftBorder`); 진행률/인라인 펼침/취소선 유지. **② 수정 시트** — [메모] 칩 제거→인라인 메모 필드 상시 노출, 칩 [⚑ 우선순위][⏰ 걸리는 시간]→[사진4] 드롭다운(`AttributeDropdownMenu`, 선택 즉시 `UpdateDetails`). **③ 추가 시트** — 칩 [우선순위][걸리는 시간][⋯], 제목 draft를 시트로 hoist하여 core:ui `UntangleInputBar`를 **controlled 소비**(value/onValueChange 확장), [⋯]=draft 있으면 즉시 insert(`AddTodoUseCase(importance)`, 반환 rowid) 후 그 항목 수정 시트로 전환(`AddThenEdit`→`EditOpened(newId)`). NavKey/entry/DI·Route 시그니처·testTag 3종 불변.

## 여기 두는 것
- `TodoRoute.kt` / `todoEntry` — **유일한 public** 진입점 + Nav3 entry helper.
- `presentation/` — `TodoScreen`·`TodoViewModel`·`TodoContract`. State/Intent/SideEffect는 **`TodoContract` 하나**로 통합(`TodoContract.State`/`.Intent`/`.SideEffect`; 상태 전이는 `Event`+`reduce`/`dispatch`만 — #71). Intent는 예: `ToggleDone`·`OpenAddSheet`·`SubmitNewTodo(title,importance,estimatedMinutes)`·`AddThenEdit(§4-C ③ [⋯])`·`ToggleExpand`·`ToggleSubtask`·`EditTarget`·`UpdateDetails`·`AddSubtask`·`SplitTodo`·`OpenChatFab` → `TodoContract.SideEffect.Navigate(NavKey)`/`ShowMessage` 방출. State의 `editTargetId`는 id로만 저장하고 파생 `editTarget`이 3섹션에서 **live 해석**(Room 재방출→시트 자동 갱신, 삭제 시 자동 dismiss; [⋯] 핸드오프도 이 경로로 새 rowid 시트 렌더). 화면 전용 컴포저블(`TodoCard`·`SectionHeader`·`AddTodoSheet`·옵션시트·`EditTodoSheet`·`SubtaskRow`·`AddSubtaskField` + §4-C 공용 `ImportancePickerChip`·`EstimatePickerChip`·`AttributeDropdownMenu`)은 `presentation/component/` 서브패키지의 **`internal` sibling 파일**(`TodoCard.kt`=카드·`HomeSections.kt`=헤더/섹션/빈 상태·`TodoSheets.kt`=추가/옵션/수정 시트·`AttributePicker.kt`=드롭다운/칩; #75)로 분리 — `TodoScreen.kt`엔 화면 조립(진입 composable)+testTag 3종만 남는다(공유 아톰은 core:designsystem — `UntangleCheckbox`는 `color` 파라미터로 중요도 색; 공유 stateful은 core:ui `UntangleInputBar`(controlled 소비)·**`UntangleCheckRow`**(하위 행 — TEA-326 소비 확정)). 구 `ImportanceBadge`·데모 아이콘 순환은 §4-C ①에서 제거.
- `domain/` — `model/`(도메인 값 타입 `Todo`/`Importance`/`TaskStatus`/`SubtaskProgress`/`Subtask`/`TodoHome` + 에러 타입 `SyncError`/`TodoErrorType`) · `usecase/`(홈 화면 전용 UseCase: `ObserveHomeTodos`·`AddTodo`·`AddSubtask`·`ToggleTodo`(+`(id,isDone)` 오버로드)·`UpdateTodo`·`ArchiveTodo`·`RestoreTodo`·`DeleteTodo`·`RefreshTodos`) · `repository/`(**Repository 인터페이스** `TodoRepository`가 여기 산다). UseCase는 이 인터페이스에만 의존.
- `data/repository/` — Repository **구현**(`OfflineFirstTodoRepository`)이 하위 datasource들(local=core:database DAO(주입), remote=`data/remote/datasource`의 **RemoteDataSource**, prefs=core:datastore DataStore)을 조합 + Entity/DTO↔domain 매핑 + 예외(`HttpResponseException`/`IOException`/기타)→도메인 에러 번역(`runCatching` **단일 지점**). **구현·매핑만** — Hilt `@Module`은 여기 두지 않는다.
- `data/remote/` — `service/`(자기 Retrofit service `@GET…: Response<Dto>`) · `dto/`(`@Serializable` DTO + DTO→Entity 매퍼) · `datasource/`(**RemoteDataSource** — service 호출 + `checkResponse` 언랩만, DTO를 `data/repository/`에 반환). **`data/di/`**(`remote/`·`repository/`의 형제) — Hilt `@Module`: `TodoServiceModule`이 공유 `Retrofit`→service `@Provides`, `TodoRepositoryModule`이 `@Binds`로 `OfflineFirstTodoRepository`(repository) → `TodoRepository`(domain) 바인딩; debug 소스셋의 mock @Module도 여기, [TEA-258].

## 여기 두지 않는 것
- 다른 피처 import 금지 — `ChatRoute`는 `core:navigation`의 **NavKey**로만 참조(피처 클래스 아님). 이동 방식(오버레이 시트)은 app 라우터가 결정.
- Entity/DTO를 presentation/domain으로 누설 — **금지**. 매핑(ACL)은 이 피처 `data/remote/`·`data/repository/` 안에서 끝낸다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` (#23로 `core:model` 제거 — `Todo`/`Importance`/`TaskStatus` 등 도메인 타입은 이 피처 `domain/` 소유). `core:database`·`core:network`는 이 피처 build.gradle에 `projects.core.database`/`projects.core.network`로 **명시 선언**(홈 SSOT·mock sync 실사용). `core:datastore`는 미사용(미선언).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). 겹치는 `data/repository/` 코드가 커지면 공유 Repository(core:data) 재도입 검토 — 지금은 YAGNI.

## 관례
- **Route만 public, 나머지 전부 `internal`**(계약 §4).
- ViewModel은 `core:common`의 `BaseViewModel` 상속. 이동은 `SideEffect.Navigate(ChatRoute())` → `TodoRoute`가 `onNavigate`로 hoist(피처는 백스택·오버레이 개폐 미소유).
- start destination이므로 앱 첫 화면. 여기서 방출한 `ChatRoute`는 app이 시트로 처리.

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · **Contract**(MVI, core:common Base 기반) · **`component/`**(화면 전용 컴포저블). State/Intent/SideEffect는 `TodoContract` 한 파일로 통합. 화면 전용 컴포저블은 `presentation/component/` 서브패키지의 `internal` sibling 파일로(파일이 커지면 분리, #75; 공유 stateful/atom은 core:ui / core:designsystem). domain 타입 참조는 정상(presentation→domain)이되 Entity/DTO 누설 금지. **진입점 Route만 public, 나머지 전부 internal.**
- `domain/` — `model/`(도메인 값 타입 `Todo`/`Importance`/`TaskStatus`/`SubtaskProgress`/`TodoHome` + 에러 타입 `SyncError`/`TodoErrorType`) · `usecase/`(이 화면 전용 규칙·조합 UseCase) · `repository/`(**Repository 인터페이스** `TodoRepository`). UseCase는 이 인터페이스에만 의존(구현은 모름). UI 없이 테스트 가능.
- `data/repository/` — Repository **구현**(`OfflineFirstTodoRepository`)이 하위 datasource들(local=core:database DAO·Room·SSOT(주입), remote=`data/remote/datasource`의 **RemoteDataSource**, prefs=core:datastore DataStore)을 **조합**. offline-first(Room=SSOT)·Entity/DTO↔domain 매핑·예외→도메인 에러 번역(`runCatching` **단일 지점**)·sync를 구현이 담당. **ACL(Entity↔domain, DTO↔domain) 매핑을 여기·`data/remote/`에서** 수행. **구현·매핑만 — Hilt `@Module`(`@Binds`)은 `data/di`에 둔다.** ⛔ Entity/DTO/전송 예외를 presentation/domain으로 누설 금지.
- `data/remote/` — `service/`(자기 Retrofit service, `@GET…: Response<Dto>`) · `dto/`(`@Serializable` DTO + DTO→Entity 매퍼) · `datasource/`(**RemoteDataSource** — service 호출 + `checkResponse` 언랩만, DTO를 `data/repository/`에 반환; 공유 network datasource·성공 래퍼·CallAdapter 없음, #25·TEA-250). **`data/di/`**(`remote/`·`repository/`의 형제) — Hilt `@Module`: `TodoServiceModule` `@Provides`(공유 `Retrofit`→service) + `TodoRepositoryModule` `@Binds`; debug 소스셋 mock @Module도 여기. core 모듈들이 이미 `di/`를 쓰는 것과 일관 [TEA-258·TEA-246 계승].

## 데이터 흐름 (write path)
Intent → `TodoViewModel.handleIntent` → UseCase(규칙) → **Repository(피처 `data/repository/`, 하위 datasource 조합) → core:database DAO(SSOT) + RemoteDataSource(`data/remote/datasource` — 자기 Retrofit service 호출 + `checkResponse` 언랩; service는 core:network 제공 `Retrofit`로 생성)(+ Entity/DTO↔domain 매핑)** → Room(SSOT).
화면 갱신은 리턴값이 아니라 **DAO가 노출한 Flow의 재방출**로(offline-first 단방향). presentation/domain엔 순수 **피처 domain 타입**(`Todo`/`Importance`/`TaskStatus`/`TodoHome` 등)만 건너온다 — Entity/DTO는 `data/remote/`·`data/repository/` 안에 갇힌다.
- **홈 관찰(read path, TEA-295 + §4-B 후속)**: `observeHome()`가 DAO **5스트림**(`observeActive`/`observeDone`/`observeArchived`/`observeSubtaskProgress`/`observeSubtasks()`)을 `combine`으로 조합하고 `parentId`로 진행률(`SubtaskProgress`)·첫 미완료 하위 제목(`nextStep`)·**하위 실 행 리스트(`Todo.subtasks`, `groupBy(parentId)`)**를 각 부모에 조인해 `TodoHome`(active/done/archived) 도메인 값을 방출. 중요도 정렬(높음→낮음)은 DAO `CASE`가 소유. 쓰기 seam: `add(parentId?)`(하위 추가)·`updateDetails`(수정 시트 부분 편집 — status/raw/parentId 보존). DAO의 파라미터형 `observeSubtasks(parentId)`는 **미소비**(수정 시트는 홈 스트림 live 해석으로 충분).
- **중요도/상태 ACL**: Entity `importance`/`status`는 enum `name` String. 피처 `Importance{HIGH,MEDIUM,LOW}`·`TaskStatus{ACTIVE,DONE,ARCHIVED}`의 `name`이 canonical 문자열과 일치 → `valueOf`/`.name` 왕복. 화면 중요도 색은 `PriorityLevel.entries[importance.ordinal]` 브리지(designsystem).

## 원격 데모 — mock 데이터로 실동작하는 sync 파이프라인 [TEA-256]

> **전부 예시/데모 지위** — 제품 동작·서버 계약 미확정. 실 서버 없이 TEA-250 파이프라인(service `Response<Dto>` → `checkResponse` → `runCatching` 번역 → Room 병합)을 debug 빌드에서 실제로 돌리기 위한 배선이다. 정본 절차: `api-dto-code-gen` 스킬(§10 포함).

- **remote 소유물** (`data/remote/`): `TodoSyncService`(`data/remote/service`, `@GET("todos"): Response<TodoListDto>`) · 방어적 DTO `TodoListDto`/`TodoDto`(`data/remote/dto`, 전 필드 nullable+기본값, `@SerialName` 명시; TEA-295 스키마: `importance`(3단계)+`estimated_minutes`, 구 `priority`/`done` 제거) · `TodoDto.toEntity()`(`data/remote/dto`, null 방어: id/제목 없으면 그 항목만 skip, importance는 MEDIUM fallback·status는 ACTIVE 고정) · **RemoteDataSource**(`data/remote/datasource`, service 호출 + `checkResponse` 언랩 → DTO 반환).
- **id 병합 스킴(데모 전용)**: 서버 id `"server-N"` → Room id `1_000_000 + N` 예약 대역으로 upsert — seed/로컬 행과 충돌 없음, refresh 멱등, **병합이지 교체가 아님**(기존 행 삭제 없음). 실 id 정합은 백엔드 계약 확정 시 재결정.
- **에러 번역 단일 지점**: `OfflineFirstTodoRepository.refreshTodos()`(`data/repository/`)의 `runCatching { remoteDataSource.getTodos() }`가 유일한 예외 번역 지점(service 호출+`checkResponse` 언랩은 RemoteDataSource가 수행, 예외는 그대로 전파). `HttpResponseException`(→`matchErrorTypeOrNull<TodoErrorType>` 매칭 → `isCommonErrorHandling` 401/5xx/404 분기) / `IOException`→`OFFLINE` / 기타→`UNKNOWN` — 결과는 `domain/SyncError` **값**으로만 위로 전달. 각 분기 `Log.d("UntangleSync", ...)` 1줄(교보재).
- **domain**: `SyncError`(OFFLINE/SERVER/UNAUTHORIZED/UNKNOWN, `domain/model`) · `TodoErrorType`(`HttpErrorType` 구현 예시, placeholder 키 `api.todo.unknown`, `domain/model`) · `TodoRepository.refreshTodos(): SyncError?`(`domain/repository`) · `RefreshTodosUseCase`(`domain/usecase`).
- **presentation**: `TodoViewModel` init에서 **1회** refresh(init = 중복 방지 가드). 실패 라우팅은 **오프라인 인지**([#83] iOS PR #36 역반영, offline-first): **OFFLINE=웜 전용 스낵바**(`syncError` 미저장·콜드 미표시 — 로컬 Room=SSOT라 오프라인에도 홈 정상; 빈 콜드부팅은 무알림)·**server/auth/unknown**만 웜게이팅(빈→콜드 `UntangleErrorState`·웜→스낵바). 스낵바는 `SideEffect.ShowMessage` → `TodoRoute`가 app hoist 콜백 `onShowSnackbar(message, null)`로 위임(스낵바 host는 app Scaffold 소유, issue #71 — 피처는 host 미소유) — 성공은 무알림(Room Flow 재방출이 화면 갱신, offline-first 교보재). 콜드 매핑 `SyncError.toColdContent()`(OFFLINE→null)·사용자 문구 `SyncError.toUserMessage()`는 presentation 소유.
- **data/di**: `TodoServiceModule`(`src/main`) — 공유 `Retrofit` 주입 → `retrofit.create(TodoSyncService)`; `TodoRepositoryModule` — `@Binds` `OfflineFirstTodoRepository`→`TodoRepository`. `TodoMockFixtureModule`(**`data/di`의 `src/debug` 소스셋**) — `@Provides @IntoSet MockFixture(GET /todos, 200, delay 800ms)`. release엔 fixture 코드 자체가 없음.
- **에러 리허설**: fixture `statusCode`를 500→`SERVER`, 401→`UNAUTHORIZED`, 422+`bodyJson="api.todo.unknown"`→피처 에러 키 매칭, fixture 주석 처리→MISS→placeholder 실서버 실패→`OFFLINE`/`UNKNOWN`. 관찰: logcat `UntangleMock`(HIT/MISS) + `UntangleSync`(번역 분기) + okhttp BODY.
- **백엔드 확정 시**: `TodoMockFixtureModule`만 삭제 — service/DTO/Repository/에러 번역은 불변.

## 관련 모듈
- `:core:database`(할일 저장/조회 SSOT, 실사용 시 선언)·`:core:network`(전송 요소: 공유 `Retrofit`·`checkResponse`·`error/`·debug mock seam — 실사용으로 선언됨 [TEA-256])·`:core:navigation`(`TodoRoute` 홈·소비하는 `ChatRoute` 키)·`:app`(`todoEntry`를 start destination으로 조립).
