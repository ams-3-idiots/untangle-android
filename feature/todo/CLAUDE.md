# :feature:todo — 할 일(홈, start destination) 화면 vertical slice [TEA-295 실구현 · offline-only #92]

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 정리된 할 일을 보여주는 **홈 화면**을 담는 세로 슬라이스. 원탭 네비게이션의 **start destination**(백스택 홈 = `TodoRoute`).
- 진입점 `TodoRoute(onNavigate, onShowSnackbar)` — 백스택 목적지. `todoEntry`로 app entryProvider에 등록. 스낵바는 **직접 호스팅하지 않고** app 소유 host에 `onShowSnackbar: suspend (String, String?) -> Boolean`로 hoist(NIA 형태, issue #71).
- **offline-only(#92)**: todo는 서버 sync 없이 **Room = 단일 진실 공급원(SSOT)** 으로만 동작한다. (원격 통신은 chat[AI]만 담당 — 과거 데모 원격 스캐폴딩[TEA-256]은 #92에서 제거.) 제품 동작·AI는 여전히 미확정 예시 지위([TEA-246]) — 데모 seed 기반.
- [TEA-295] 홈 화면 실구현: 3섹션(활성 "할 일"/완료/보관함) + 카드(중요도·예상 시간·**메모**·하위작업 진행률·"↳ 다음") + 수동 추가 시트 + 활성 카드 **탭·롱프레스 둘 다** 옵션 시트(수정/나중에/삭제 — 탭은 [#80] iOS PR #34 역반영). 여기서 Chat(오버레이)으로 진입하는 허브.
- [TEA-295 후속, issue #61] §4-B 3건: **카드 컴팩트화** · **하위할일 인라인 펼침**(진행률 행 탭=펼침 토글, chevron 180°, 하위 체크 실토글 — `State.expandedIds`) · **수정 시트**(제목 인라인 편집·[메모|중요도|예상 시간] 편집·[할 일 쪼개기]·하위 작업 목록+추가, 필드 변경 **즉시 반영** `updateDetails`). 새 NavKey 아님(todo 내부 시트) — Route public 시그니처·testTag 3종 불변.
- [TEA-295 2차 후속, issue #61] §4-C 3건: **① 카드 재구성**(중요도=**체크서클 색** `UntangleCheckbox.color`=`colors.priority(level).strong`) · **② 수정 시트**(인라인 메모 상시 노출·[⚑ 우선순위][⏰ 걸리는 시간] `AttributeDropdownMenu`) · **③ 추가 시트**([우선순위][걸리는 시간][⋯], `UntangleInputBar` **controlled 소비**, [⋯]=즉시 insert 후 수정 시트 전환 `AddThenEdit`→`EditOpened(newId)`).
- [#84 연장] **상세 시트 core:ui 이관** — 수정 시트(`EditTodoSheet`)와 picker 드롭다운을 **도메인-free 공유 셸로 이관**: `EditTodoSheet`는 core:ui `UntangleDetailSheet`(header X·체크·inline 제목/메모·chip row = 셸 소유; 피처는 `headerMenu`={나중으로,삭제} + `content`=[할 일 쪼개기]+하위작업 슬롯 주입)를 소비, picker chip은 core:ui `PriorityPickerChip`/`EstimatePickerChip`(`PriorityLevel?`/`Int?`) 소비. `Importance`↔`PriorityLevel` 매핑만 `presentation/component/ImportanceBridge.kt`로 보존.
- [#92] **memo 완전 배선** — memo는 이제 1급 필드: 추가 시트 입력(`AddTodoSheet` 선택형 memo 필드) → 생성 경로(`AddTodoUseCase`/`TodoRepository.add`/`TaskEntity.memo`)로 저장, 수정 시트 편집, **홈 카드 노출**(제목 아래 뮤트 2줄). (과거엔 생성 경로에 memo가 없어 편집으로만 저장 가능했음.)
- [#95] **`tasks` 스키마 재배선** — core:database가 모바일(Android·iOS) 공동 확정 `tasks` DDL(`TaskEntity`/`TaskDao`)로 교체되어 이 피처를 계약에 맞게 재배선(UI 동작 등가). 핵심: **id = UUID String**(생성은 `LocalTodoRepository` — `add`가 생성 UUID를 반환해 AddThenEdit이 소비), **시각 스탬프 = UTC ISO-8601 밀리초 고정 포맷**(피처 소유 헬퍼 `utcNowIsoMillis` — insert=created/updated, 콘텐츠 편집=edited+updated, status 변경=updated만), **삭제 = soft delete**(`softDelete`, 하드 DELETE 없음), **삽입 순서 = `sort_order` gap 슬롯**(insert 전 `nextSortOrder(parentId)` 발급), 구 `raw` → **`sourceExcerpt`**(도메인 필드명도 리네임).
- [#99] **홈 IA 전면 개편(Figma 정본 [1안])** — 위 [TEA-295]의 status 리스트를 **importance 카테고리 홈**으로 교체: 활성 할일을 **3섹션**(지금 할 일=High **펼침 기본**/이어서 할 일=Medium/나중에 할 일=Low, 각 chevron 토글+count — `HomeSection` enum, presentation 버킷팅 `active.filter{importance}`, `State.expandedSections` 기본 `{NOW}`) + **하단 완료 섹션 유지**. 제목 카피 분기(빈 "어떤 것부터 해야 할지 함께 정리해볼까요?"/있음 "가장 중요한 일부터 시작해보세요"). 카드 **우선순위 = leading 체크서클 색**(Figma 201:10255 — ⚑ 배지 아닌 **왼쪽 체크서클 tint** `colors.priority(level).strong`: 높음red/중간yellow/낮음green; 진행행=체크보드+n/m+`UntangleProgressBar`+dot+시간, "다음 작업"=회색 pill `background.gray`/`shapes.xs`. 초기 배지안[#99]에서 사용자 결정으로 circle-only 전환). **"다음 작업 ▸ {next}" 행에 펼침 chevron**(탭=하위목록 인라인 펼침, `onToggleExpand`).
- [#99 후속] **상세 시트 정본 재구현(Figma 196:18938) + 기본 우선순위 Low** — core:ui `UntangleDetailSheet`를 정본 레이아웃으로(헤더=제목 인라인편집+⋯ / **⚑배지 pill+시간 pill 탭→드롭다운**[196:21754 ⚑높음red·중간yellow·낮음green] / **메모 인라인 필드** / 하위 작업 섹션=진행 "n/m"·추가 행·**사각 체크(Checkbox_b)+드래그핸들 ≡** 리스트). API 하위호환 유지(chat 소비). 시트 높이 잘림=`skipPartiallyExpanded`+내부 스크롤. **기본 Low**: `AddTodoUseCase.importance` 기본값·`AddTodoSheet` 폴백·`LocalTodoRepository.toImportance()` 미지정 폴백을 MEDIUM→**LOW**(우선순위 미지정 자동 Low). 추가 시트 메모=`MemoToggleChip`→탭 시 하단 노출. 헤더 [⋯]→**[≡] 햄버거** 드롭다운 {보관함, 설정}(설정=준비중 스낵바). **보관함 별도 화면**(백스택 destination) 신설 — `core:navigation` `ArchiveRoute` NavKey + app `archiveEntry` + `presentation/archive/`(`ArchiveScreen`·`ArchiveViewModel`·`ArchiveContract`) + `ObserveArchivedUseCase`(기존 `TaskDao.observeArchived` 재사용, DAO/스키마 무변경). `TodoHome`에서 `archived` 분리(홈은 active/done만). navigation-conventions 준수: 뒤로가기=`Navigate(TodoRoute)` clear-to-root(피처는 중립 `navigate`만·`goBack`은 app 셸).

## 여기 두는 것
- `TodoRoute.kt` / `todoEntry` — **유일한 public** 진입점 + Nav3 entry helper.
- `presentation/` — `TodoScreen`·`TodoViewModel`·`TodoContract`. State/Intent/SideEffect는 **`TodoContract` 하나**로 통합(상태 전이는 `Event`+`reduce`/`dispatch`만 — #71). `TodoScreen`은 얇은 조립(진입 composable)+testTag 3종만; body 분기(로딩/빈/리스트)는 `TodoLoadingBody`/`TodoEmptyBody`/`TodoListBody`로 추출(#92 — sync 제거로 콜드 에러/오프라인 분기 소멸). 화면 전용 컴포저블은 `presentation/component/` 서브패키지의 **`internal` sibling 파일**(`TodoCard.kt`[+`TodoCardTrailing`/`TodoProgressRow`/`TodoSubtaskList` 추출]·`HomeSections.kt`·`TodoSheets.kt`·`ImportanceBridge.kt`; #75·#84·#92). 공유 아톰은 core:designsystem(`UntangleCheckbox.color`), 공유 stateful은 core:ui(`UntangleInputBar`·`UntangleCheckRow`·`UntangleDetailSheet`·`PriorityPickerChip`/`EstimatePickerChip`).
- `domain/` — `model/todo/`(도메인 값 타입 `Todo`/`Importance`/`TaskStatus`/`SubtaskProgress`/`Subtask`/`TodoHome` — #92에서 `model/todo/` 서브패키지로 그룹핑) · `usecase/`(홈 화면 전용: `ObserveHomeTodos`·`AddTodo`(+memo)·`AddSubtask`·`ToggleTodo`[+`(id, currentlyDone)` 하위작업 오버로드]·`UpdateTodo`·`ArchiveTodo`·`RestoreTodo`·`DeleteTodo`) · `repository/`(**Repository 인터페이스** `TodoRepository`). UseCase는 이 인터페이스에만 의존.
- `data/repository/` — Repository **구현**(`LocalTodoRepository`)이 로컬 datasource(core:database `TaskDao`, 주입)를 조합 + Entity↔domain ACL 매핑(+ #95 계약 책임: UUID id 생성·시각 스탬프·`nextSortOrder` 슬롯 발급·soft delete). **로컬 전용**(원격/전송 예외 번역 없음 — offline-first가 아니라 offline-only). **구현·매핑만** — Hilt `@Module`은 `data/di`.
- `data/di/` — Hilt `@Module`: `TodoRepositoryModule`이 `@Binds`로 `LocalTodoRepository`(구현) → `TodoRepository`(domain) 바인딩. (원격 제거로 `TodoServiceModule`·debug mock @Module 없음.)

## 여기 두지 않는 것
- 다른 피처 import 금지 — `ChatRoute`는 `core:navigation`의 **NavKey**로만 참조(피처 클래스 아님). 이동 방식(오버레이 시트)은 app 라우터가 결정.
- Entity를 presentation/domain으로 누설 — **금지**. 매핑(ACL)은 이 피처 `data/repository/` 안에서 끝낸다.
- 원격/네트워크 코드 — 없음. todo는 offline-only(#92). 원격이 필요해지면(백엔드 확정) `data/remote/` + core:network를 재도입하되 정본 절차는 `api-dto-code-gen` 스킬.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` (#23로 `core:model` 제거 — 도메인 타입은 이 피처 `domain/` 소유). `core:database`는 build.gradle에 `projects.core.database`로 **명시 선언**(홈 SSOT). **`core:network`·retrofit·kotlinx.serialization는 #92에서 제거**(원격 계층 삭제 — 매트릭스 규칙[feature→core:network 허용]은 불변, todo가 사용만 중단). `core:datastore`는 미사용(미선언).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4).

## 관례
- **Route만 public, 나머지 전부 `internal`**(계약 §4).
- ViewModel은 `core:common`의 `BaseViewModel` 상속. 이동은 `SideEffect.Navigate(ChatRoute())` → `TodoRoute`가 `onNavigate`로 hoist(피처는 백스택·오버레이 개폐 미소유).
- start destination이므로 앱 첫 화면. 여기서 방출한 `ChatRoute`는 app이 시트로 처리.

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · **Contract**(MVI, core:common Base 기반) · **`component/`**(화면 전용 컴포저블). State/Intent/SideEffect는 `TodoContract` 한 파일로 통합. 화면 전용 컴포저블은 `presentation/component/`의 `internal` sibling 파일로(#75). domain 타입 참조는 정상(presentation→domain)이되 Entity 누설 금지. **진입점 Route만 public.**
- `domain/` — `model/todo/`(도메인 값 타입) · `usecase/`(이 화면 전용 규칙·조합 UseCase) · `repository/`(**Repository 인터페이스** `TodoRepository`). UseCase는 인터페이스에만 의존(구현은 모름). UI 없이 테스트 가능.
- `data/repository/` — Repository **구현**(`LocalTodoRepository`)이 core:database `TaskDao`(Room·SSOT, 주입)를 **조합**. offline-only·Entity↔domain 매핑. **ACL(Entity↔domain) 매핑 + UUID 생성·시각 스탬프·sort_order 슬롯·soft delete(#95)를 여기서** 수행. **구현·매핑만 — Hilt `@Module`(`@Binds`)은 `data/di`.** ⛔ Entity를 presentation/domain으로 누설 금지.
- `data/di/` — Hilt `@Module`: `TodoRepositoryModule` `@Binds`(`LocalTodoRepository`→`TodoRepository`). core 모듈들이 `di/`를 쓰는 것과 일관.

## 데이터 흐름
**Write path**: Intent → `TodoViewModel.handleIntent` → UseCase(규칙) → **Repository(`data/repository/LocalTodoRepository`) → core:database `TaskDao`(SSOT)**(+ Entity↔domain 매핑·UUID·시각 스탬프·sort_order, #95) → Room(SSOT). 화면 갱신은 리턴값이 아니라 **DAO Flow의 재방출**로(offline 단방향). presentation/domain엔 순수 **피처 domain 타입**만 건너온다 — Entity는 `data/` 안에 갇힌다.
- **홈 관찰(read path, TEA-295 + §4-B 후속)**: `observeHome()`가 DAO **5스트림**(`observeActive`/`observeDone`/`observeArchived`/`observeSubtaskProgress`/`observeSubtasks()`)을 `combine`으로 조합하고 `parentId`로 진행률(`SubtaskProgress`)·첫 미완료 하위 제목(`nextStep`)·하위 실 행 리스트(`Todo.subtasks`)를 각 부모에 조인해 `TodoHome`(active/done/archived) 도메인 값을 방출. 중요도 정렬(높음→낮음)은 DAO `CASE`가 소유. 쓰기 seam: `add(memo?, parentId?): String`(생성 UUID 반환)·`updateDetails`(수정 시트 부분 편집 — status/sourceExcerpt/parentId 보존, edited_at+updated_at 스탬프)·`delete`=soft delete.
- **memo(#92)**: 생성 경로 `AddTodoUseCase(memo=…)`→`TodoRepository.add(memo=…)`→`TaskEntity.memo`(core:database, 기존 컬럼). 정규화(trim·blank→null)는 `AddTodoUseCase`/`UpdateTodoUseCase`가 담당. 읽기 시 `TaskEntity.toDomain()`이 `Todo.memo`로 왕복.
- **중요도/상태 ACL(#95)**: Entity `importance`는 **정수 코드** 1(HIGH)|2(MEDIUM)|3(LOW), `status`는 **소문자** `'active'|'done'|'archived'`. 피처 `Importance{HIGH,MEDIUM,LOW}`·`TaskStatus{ACTIVE,DONE,ARCHIVED}`와의 왕복은 `LocalTodoRepository`의 **explicit `when` 매핑**(구 `valueOf`/`.name` 왕복 폐기). 읽기 시 `importance NULL`(미지정)→MEDIUM 폴백(현재 NULL을 쓰는 경로 없음 — AI/서버 도입 시 nullable 승격 검토). 화면 중요도 색은 `ImportanceBridge`의 explicit `when` 브리지(`Importance.toPriorityLevel()`/`PriorityLevel.toImportance()`, designsystem `PriorityLevel`).

## 관련 모듈
- `:core:database`(할일 저장/조회 SSOT, 명시 선언)·`:core:designsystem`/`:core:ui`(공유 아톰·stateful 컴포넌트)·`:core:navigation`(`TodoRoute` 홈·소비하는 `ChatRoute` 키)·`:app`(`todoEntry`를 start destination으로 조립).
