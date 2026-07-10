# :feature:chat — AI 생각정리 bottom sheet vertical slice (AI 대화=mock, 담기=실 저장)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 캡처한 생각을 AI로 풀어주는 **대화 화면**을 담는 세로 슬라이스.
- 진입점 `ChatSheet(itemId, onShowMessage, onDismiss)` — 다른 두 피처와 달리 **백스택 목적지가 아니라 네비게이션 leaf**. app 소유 `ModalBottomSheet`의 *content*로만 렌더(NIA SettingsDialog 스타일). 그래서 `EntryProviderScope` helper가 없고 `ChatRoute`는 백스택에 add되지 않는다.
- [#84] **AI 분해 transcript는 여전히 mock 스크립트**지만, **담기(`Commit`)는 실제 `TaskEntity` 저장**으로 전환 — chat이 첫 데이터 레이어를 가진다. 담긴 결과는 Today(홈) 목록에 반영된다. BD/빠른추가 → 최상위 할일, 쪼개기 → 대상 할일의 하위(리스트 순서=실행 순서). Split 대상 picker는 실제 활성 할일(`observeActive()`)을 노출.
- [#95] **`tasks` 스키마 재배선** — core:database가 모바일 공동 확정 `tasks` DDL(`TaskEntity`/`TaskDao`)로 교체되어 담기 경로를 계약에 맞게 재배선(UI 동작 등가). 핵심: **id = UUID String**(`SplitCandidate.id`·`splitTargetId`·`ChatRoute.itemId` 전부 String — 구 `toLongOrNull` 파싱 제거), **시각 스탬프 = UTC ISO-8601 밀리초 고정 포맷**(피처 소유 헬퍼, todo와 중복 유지 — 강한 디커플링), **리스트 순서 = `sort_order` gap 슬롯**(`nextSortOrder(parentId)` base + i×1024 — 구 자동증가 id 오름차순 의존 대체), 구 `raw` → **`sourceExcerpt`** 컬럼.
- [#84 연장] **확정 카드 수정 = 상세 시트** — 확정 "수정 카드"의 corner 연필이 **인라인 제목 편집 대신 core:ui `UntangleDetailSheet`를 연다**(제목·메모·우선순위·예상시간 편집). 편집값은 `State.cardDrafts`(id별 `CardDraft`)에 쌓이고 **담기 시 그 값으로 저장**(`CommittedTask`에 `memo`·`importance` 추가 → `TaskEntity`; 하드코딩 MEDIUM 제거). 상세 시트는 자체 window(`ModalBottomSheet`)라 Chat 오버레이 위에 nested. `Importance`↔`PriorityLevel` 매핑은 `presentation/component/ImportanceBridge.kt`(feature↛feature — 자기 enum+브리지 소유).
- [#100] **AI 아바타 + 대화형 인사/칩 배치(Figma 정본 `214:10177`)** — 위 UI 시리즈 후속(#96~#98 소비 위에 정본 비주얼 마무리). **AI 말풍선 좌측 `TangleFace` 탱글 아바타**(40dp, 원형 clip) — `ChatTranscript`의 `AiRow` 스캐폴드가 모든 AI 턴(인사·모드안내·타이핑 `UntangleLoadingDots`)에 아바타를 붙인다. **인사+퀵칩 상단 대화형 배치** — `ChatTranscript.GreetingTurn`(인사 버블+아바타 + 인라인 `ModeChipsRow` 4칩)이 LazyColumn의 **첫 AI 턴(item 0)**으로 렌더; 하단 고정 `IdleGreetingPanel`(`ChatBottomBar`)·큰 "AI Co-Planner" 헤더(`ChatHeader`) 제거, 활성 모드 칩=`UntangleChipStyle.Primary`(violet)·리셋은 모드 활성 시 컴팩트 상단바(Box 아이콘버튼). 기존(로딩점·Split Box 체크·빈 Split 마스코트·담기 실저장) 회귀 0. **모드 진입 시(칩 선택) 정본 패턴**(Figma 189:13470): `chatScript`가 각 모드 앞에 [우측 유저 말풍선 = `ChatMode.chipLabel()`] + [`ChatMessage.ModeSwitch` = "✨ {라벨} 모드 전환" 라벨] + [AI 안내]를 4모드 **일관** 프리픽스로 추가(칩 라벨 단일 출처=`chipLabel()`, ModeChipsRow도 소비). QuickAdd 안내 카피 정본화("해야 할 일을 한 문장으로…").

## 여기 두는 것
- `ChatSheet.kt` — **유일한 public** 진입점. 시트 state는 app이 소유, chat은 content만 제공.
- `presentation/` — `ChatScreen`·`ChatViewModel`·`ChatContract` + **`component/`**(화면 전용 컴포저블). State/Intent/SideEffect는 **`ChatContract` 하나**로 통합(`ChatContract.State`/`.Intent`/`.SideEffect`; 일회성 효과 = `Dismiss` + `CommitDone(message)`[#84 담기 성공→스낵바 후 dismiss]). 화면 전용 컴포저블(챗 버블·확정 "수정 카드"·모드 칩 패널·타이핑 인디케이터·입력 스트립 등)은 `presentation/component/` 서브패키지의 **`internal` sibling 파일**(`ChatHeader.kt`=헤더/컨텍스트 카드·`ChatTranscript.kt`=transcript 디스패치+말풍선+타이핑+처리 배지·`ChatConfirmation.kt`=확정 UI+CommitBar+WhatNow 픽·`ChatBottomBar.kt`=진입 인사/모드 칩 패널+Split 옵션 행+입력 스트립·`ChatCardDetailSheet.kt`=확정 카드 상세 시트(core:ui `UntangleDetailSheet` 소비, #84 연장)·`ImportanceBridge.kt`=`Importance↔PriorityLevel` 매핑; #75)로 분리 — `ChatScreen.kt`엔 화면 조립(진입 composable)+0개 담기 재확인 다이얼로그+상세 시트 렌더만 남는다(공유 아톰은 core:designsystem, 공유 stateful은 core:ui `UntangleInputBar`·`UntangleCheckRow`·`UntangleDetailSheet`). 대화 transcript 모델/리듀서(`ChatMessage`·`SuggestionCard`·`chatScript`·`SPLIT_ANSWERS` 등)는 컴포저블이 아니라 `presentation/` 루트의 `ChatMessage.kt` 유지(이동 대상 아님). ViewModel은 `ChatRepository`를 직접 주입받아 담기 write·Split 후보·컨텍스트 제목을 처리(mock 스크립트 = AI transcript뿐).
- `domain/` — `model/`(`Importance`·`TaskStatus`[저장은 정수 코드 1|2|3·소문자 `'active'|'done'|'archived'`, ACL의 explicit `when` 매핑 — 구 enum name 저장 폐기 #95, todo와 동일 관례]·`SplitCandidate`[활성 할일 후보, id=UUID String]·`CommittedTask`[담기 도메인 입력값 — `title`·`memo`·`importance`·`estimatedMinutes`, #84 연장]) · `repository/`(**Repository 인터페이스** `ChatRepository` — `observeSplitCandidates()`·`getSplitTargetTitle(id)`·`commit(items, parentId, rawInput)`). `usecase/`는 현재 비어 있음(ViewModel이 `ChatRepository`를 직접 주입 — 얇은 조작이라 UseCase 불필요, `ChatUseCase` placeholder 폐기 #84).
- `data/repository/` — Repository **구현** `ChatRepositoryImpl`(`LocalTodoRepository` 구조 미러)이 core:database `TaskDao`(local SSOT, 주입)를 조합: `observeActive()`→`SplitCandidate` 매핑(read), `getTask(id)?.title`, 담기=`CommittedTask`→`TaskEntity`(id=UUID 생성·importance/memo=카드 상세 draft[정수 코드 저장]·status=`'active'`·sourceExcerpt=userText·parentId·createdAt=updatedAt=now, #84 연장·#95) 순차 upsert(`nextSortOrder(parentId)` base + i×1024 = 리스트 순서 보존 — 구 자동증가 id 의존 대체). **ACL(Entity↔domain)·UUID 생성·시각 스탬프가 이 파일에서 종료**. 원격은 아직 없음(`data/remote/` 연기).
- `data/di/` — `ChatRepositoryModule`(`TodoRepositoryModule` 미러): `@Binds` `ChatRepositoryImpl`→`ChatRepository`.
- `data/remote/`(**연기**) — 백엔드가 없어 아직 배선하지 않는다(AI 분해는 mock). 실 AI/원격이 생기면 `service/`·`dto/`·`datasource/`(RemoteDataSource)와 형제 패키지 `data/di/`(ServiceModule)를 todo와 동일 레이아웃으로 채운다(계약 §4·§4-D).

## 여기 두지 않는 것
- **AI/원격 접근을 특별대우하지 않는다.** 원격(AI 구체화·분해 포함)은 이 피처 `data/repository/` **Repository 구현**이 `data/remote/datasource`의 **RemoteDataSource**(자기 Retrofit service `data/remote/service`(`@GET …: Response<Dto>`)를 호출해 `checkResponse`로 언랩)를 통해 DTO를 받고, DTO↔domain 매핑·예외→도메인 에러 번역(`runCatching` 단일 지점)을 `data/repository/`에서 끝낸다(현재 미배선 — `data/remote/` 연기). core:network는 전송 요소(구성된 `Retrofit`·인터셉터[Header/Auth]·`checkResponse`·`error/` 타입·`TokenProvider` seam)만 제공 — CallAdapter/결과 래퍼·공유 network datasource·공통 성공 래퍼 없음(#25·TEA-250). Retrofit/OkHttp raw 타입·DTO·전송 예외는 `data/remote/`·`data/repository/` 밖으로 누설 금지.
- 다른 피처 import 금지. 시트 개폐 결정(오버레이 라우팅)은 chat이 아니라 app 라우터.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` (#23로 `core:model` 제거 — 도메인 타입은 이 피처 `domain/` 소유). **`core:database`는 `implementation(projects.core.database)`로 명시 선언**(담기 SSOT·Split 후보 실사용 — TaskDao 직접 소비, 계약 허용 셀 = todo 선례, #84). `core:network`(AI/원격)·`core:datastore`는 **실제 사용 시에만** 선언(현재 미사용 — `data/remote/` 연기).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). Entity/DTO를 presentation/domain으로 누설 금지(ACL은 `data/repository/`에서 종료). (겹치는 원격 코드 커지면 공유 core:data 재도입 검토 — 지금은 YAGNI.)

## 관례
- **Sheet만 public, 나머지 전부 `internal`**(계약 §4). `presentation/` 전부 internal 유지.
- ViewModel은 `core:common`의 `BaseViewModel` 상속. chat은 네비게이션 leaf라 이동 없음 — `SideEffect` = `Dismiss`(Close/AcceptPick/0개 닫기) + `CommitDone(message)`(담기 성공 → app 스낵바 후 dismiss). 스낵바는 `onShowMessage`로 hoist, dismiss는 `onDismiss`로 hoist.
- `itemId: String?` = **할일 id 문자열**(§5 (b) 쪼개기 진입, null = 새 대화). ViewModel이 이 id로 대상 할일 제목을 조회해 컨텍스트 카드에 렌더하고, 담긴 하위 할일의 parentId로 사용. app이 `ChatRoute.itemId`에서 전달.

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · **Contract**(MVI, core:common Base 기반) · **`component/`**(화면 전용 컴포저블). State/Intent/SideEffect는 `ChatContract` 한 파일로 통합. 화면 전용 컴포저블은 `presentation/component/` 서브패키지의 `internal` sibling 파일로(파일이 커지면 분리, #75; 공유 stateful/atom은 core:ui / core:designsystem). Repository 인터페이스=`domain/repository`·구현=`data/repository/`(@Binds는 `data/di`) — 담기 경로는 실배선됨(#84), 원격(AI)만 `data/remote/` 연기. **진입점 Sheet만 public, 나머지 전부 internal.**
- `domain/` — `model/`(`Importance`·`TaskStatus`·`SplitCandidate`·`CommittedTask`) · `repository/`(Repository 인터페이스 `ChatRepository`). `usecase/`는 비어 있음(ViewModel이 Repository 직접 주입). UI 없이 테스트 가능.
- `data/repository/` — Repository **구현** `ChatRepositoryImpl`이 core:database `TaskDao`(local SSOT, 주입)를 조합. offline-first(Room=SSOT)·Entity↔domain 매핑을 구현이 담당. **ACL(Entity↔domain)·UUID 생성·시각 스탬프·sort_order 슬롯(#95)을 여기서** 끝낸다. Hilt `@Module`은 `data/di`. ⛔ Entity를 presentation/domain으로 누설 금지. (원격 붙으면 DTO↔domain·예외→도메인 에러 번역[`runCatching` 단일 지점]도 여기.)
- `data/remote/`(**연기**) — `service/`(자기 Retrofit service, `@GET…: Response<Dto>`) · `dto/`(`@Serializable` DTO + 매퍼) · `datasource/`(RemoteDataSource — service 호출 + `checkResponse` 언랩). 형제 패키지 **`data/di/`**(ServiceModule; 공유 network datasource·성공 래퍼·CallAdapter 없음, #25·TEA-250). 백엔드 없어 미배선 — 실 AI/원격이 생기면 todo와 동일 레이아웃으로 채운다.

## 데이터 흐름 (write path, 담기 #84)
Intent(`Commit`) → `ChatViewModel.onCommit`(체크·수정 반영·순서 정렬) → **`ChatRepository`(`data/repository/`, `TaskDao` 조합; `CommittedTask`→`TaskEntity` ACL + UUID·시각 스탬프·sort_order #95)** → Room(SSOT). 완료 후 단일 `CommitDone(message)` 방출 → `ChatSheet`가 스낵바(`onShowMessage`) + `onDismiss` 처리.
읽기(Split 후보)는 `observeSplitCandidates()`(=`observeActive()` Flow의 ACL)로 재방출. presentation/domain엔 순수 **피처 domain 타입**(`SplitCandidate` 등)만 건너온다 — `TaskEntity`는 `data/repository/` 안에 갇힌다. *(AI 분해 자체는 여전히 mock 스크립트 — presentation `chatScript`.)*

## 관련 모듈
- `:core:database`(담기 SSOT·Split 후보, 실사용으로 선언 #84)·`:core:network`(AI/원격, 실사용 시 선언 — 현재 연기)·`:core:navigation`(`ChatRoute(itemId)` 오버레이 키)·`:app`(`ChatSheet`를 `ModalBottomSheet` content로 조립, entry 아님).
