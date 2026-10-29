# :feature:plan:api · :impl — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. api는 계획 탭 스택의 바닥에 놓이는 탭 키 `PlanNavKey(request: PlanRequest?)`와 요청 `PlanRequest`(`ShowToday`·`AddToday`·`OpenTask`·`ShowDay`)를 내놓는다. 요청 `id`는 진입마다 `newRequestId()`로 새로 만든다. 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- `app → feature:plan:impl` — **다른 feature의 impl을 모른다.** 다른 feature 화면으로는 `planEntry`가 그 api의 키로만 나가고, 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유하며 `feature:todo`의 타입에 기대지 않는다.
- 화면 계측(`screen_view plan`)은 app이 목적지 단위로 하고 이 모듈은 보내지 않는다.

## 여기 두는 것
- **public은 `PlanRoute`와 `planEntry`**, 나머지는 전부 `internal`. 스낵바 호스트는 app이 소유해 콜백으로 받는다. 화면 이동은 ViewModel의 의도 효과를 `PlanRoute`가 콜백으로 올리고 `planEntry`가 목적지 api의 `Navigator` 확장 함수에 잇는다. api는 자기 키로 가는 `navigateToPlanDay`를 둔다.
- **헤더(`PlanHeader`)의 + 는 입력 시트를 날짜 줄에서 고른 날짜(`selectedDay`)로 연다** — 오늘로 열면 다른 날을 보는 사용자에게 보이지 않는 곳에 할 일이 생긴다. ⋯ 메뉴는 `core:ui` `HeaderMenu`로 "작업 선택"(고를 할 일이 있을 때만)·"소식"·"설정" 순서다.
- **`PlanViewModel`은 entry 범위다** — 계획 탭 entry는 탭을 오가거나 요청이 실린 키로 바뀌어도 계획 탭 스택에서 빠지지 않아 ViewModel과 화면 상태가 남는다. 시작 전 화면으로 전체를 바꿀 때만 정리된다.

## 데이터
- `PlanRepositoryImpl`은 하루 목록을 `TaskDao.observePlanDay`(`PlanDayRow`) 한 스트림을 `toPlanTasks()`로 `PlanTask`에 옮긴다. 부모와 자식을 따로 관찰해 합치지 않는다. 스트림이 전날 배정 행도 싣고, 날짜로 거르는 일은 `placeBlocks`·`anytimeUiState`·`planListUiState`가 한다.
- 하위 작업은 같은 스트림의 자식 행을 `PlanTask.subtasks`에 `sort_order` 순으로 담는다. 스트림은 행을 만든 순서로 내므로 그대로 담으면 수정 시트와 순서가 갈린다. `subtaskCount`·`completedSubtaskCount`는 이 목록에서 센다 — 체크 계측(`task_status_changed`)이 보내는 값이라 화면과 다른 행에서 세면 어긋난다.
- 날짜 줄의 점은 하루 목록과 다른 스트림이다. `observeDaysWithTasks`(`TaskDao.observeDaysWithParents`)가 고른 날이 속한 주의 앞뒤 한 주에서 상위 할 일(active·done, 완료만 있어도)이 있는 날짜만 낸다.
- 화면을 그리려고 정하는 값(블록 길이 등)은 domain에 두지 않는다 — `PlanTask`는 `estimatedMinutes`·`subtaskMinutesSum`만 싣는다.
- 체크는 `transitionStatusOfPlannedParent`로 쓴다. 날짜 인자는 화면의 `day`가 아니라 그 할 일의 `plannedFor`다 — 전날 행에 `day`를 넘기면 WHERE에 걸리지 않아 체크가 무시된다.
- 생성은 `PlanRepository.addTask` 한 번이다. `TransactionRunner` 안에서 `nextSortOrder`·`upsert`(`plannedFor`·`plannedTime`은 null로 넣는다) 뒤 `TaskDao.setPlannedDateTime`으로 날짜·시각을 쓴다 — 날짜·시각을 쓰는 길이 둘이 되면 한쪽이 날짜만 바꿔 옛 시각이 새 날짜와 함께 서버로 간다. 지난 `remindAt`은 null로 쓰고 `AddedPlanTask.isReminderRejected`로 거절을 돌려주며 할 일은 만든다.
- 놓기는 `PlanRepository.placeTask` 한 번이다. `TransactionRunner` 안에서 `getTask`로 행을 다시 읽고(없으면 아무것도 쓰지 않고 null) 날짜·시작 시각(`setPlannedDateTime`)·`remind_at`·소요시간·끌어 놓은 시각을 같은 `now`로 쓴다 — 나눠 쓰면 두 쓰기 사이에 동기화가 돌아 중간 값이 서버로 올라가고, 끌어 놓은 시각을 따로 쓰면 하루 목록이 두 번 방출한다.
- 알림은 `ReminderMove` 두 갈래다. `Shift`는 시작 시각이 실제로 바뀔 때만 `remind_at`을 같은 만큼 옮기고 옮긴 시각이 지났으면 지우며 `PlacedPlanTask.isReminderDropped`로 알린다. 놓기 실행 취소는 `Restore`로 지난 알림도 이동 전 값으로 복원한다. 일반 일정 변경의 지난 알림 거절 규칙은 적용하지 않는다.
- 목록 보기의 펼친 카드는 `untangle_plan`의 할 일 id 집합(`planExpandedTaskIds`)이다. `observeExpandedTaskIds`가 저장된 id를 `TaskDao.observeActiveIdsAmong`으로 관찰해 active이고 지워지지 않은 id만 내고, 나머지는 그 자리에서 저장에서 뺀다 — 지우고 완료하는 쓰기가 plan·todo·chat·timer·widget·`:sync`에 흩어져 있어 경로마다 빼면 하나를 놓친다. 빼기(`removeExpandedTaskIds`)는 키가 없으면 쓰지 않는다: 세션 폐기가 파일을 비운 뒤 늦게 온 관찰 결과가 옛 계정의 id를 되살리지 않는다. 관찰은 `PlanViewModel`이 살아 있는 동안만 돌고, 꺼져 있던 사이의 변화는 다음 구독의 첫 방출에서 걸러진다.
- 소요시간은 `EstimatedMinutesWrite` 두 갈래다. `Keep`은 `setEstimatedMinutes`를 부르지 않아 끌고 있는 사이 동기화가 바꾼 값을 호출자의 옛 값이 덮지 않는다. `Set`은 트랜잭션 안에서 다시 읽은 값과 다를 때만 쓰고 `edited_at`을 찍는다. 옮기기만 하는 놓기는 `Keep`이고, 소요시간·하위 합이 없어 기본 길이로 그려지는 할 일을 타임라인에 놓을 때만 `Set(60)`이다.

## 입력 시트
- 열림 상태와 날짜·시작 시각·알림 간격·소요시간 값은 `PlanContract.State.add`(`PlanAddUiState`)가 쥐고, 제목·메모 초안은 `core:ui` `AddTaskSheet` 안 `rememberSaveable`이 쥔다(할 일 탭과 같은 시트). 시트가 닫히면 초안이 사라지는 것이 의도라 State로 올리지 않고, `AddClosed`가 `addSheetKey`를 올려 시트를 새로 만든다.
- 저장 결과 문구(`ShowMessage`)는 시트를 닫은 뒤에 낸다 — 시트는 별도 window라 먼저 내면 app의 스낵바가 그 뒤에 깔린다.
- 날짜 칩은 입력 시트를 닫지 않고 그 위에 `core:ui`의 `DateSheet`를 띄운다. 열림은 `PlanAddSheet`의 `dateSheetOpen`(`rememberSaveable`)이 쥐고 `AddTaskSheet`의 `overlay`로 그리며, 확정(✓·빠른 선택)만 `Intent.ConfirmAddSchedule`로 `State.add`에 반영된다. 날짜 시트의 "없음"은 `ConfirmAddSchedule(null, null, null)`이고 날짜 없는 할 일을 만든다.
- 고른 알림 간격은 `State.add.remindBeforeMinutes`에 담기고 `submitAdd`가 `remindAt`으로 바꾼다. 저장소가 거절하지 않았을 때만 `reminder_set`을 남긴다.

## 언제든지 줄
- 고른 날(`day`)에 배정된 시각 없는 상위 할 일을 담는다(`anytimeUiState`, null 없음). 줄은 할 일이 없어도 항상 그린다 — 끌기를 시작할 때 레이아웃이 밀리거나 가려지면 안 된다. 블록을 끄는 동안 줄 전체가 점선 놓을 자리(Figma J-3)이며 줄 크기는 같다.
- 접힘 값(`State.anytimeCollapsed`)은 `selectedDay`처럼 ViewModel 메모리에만 두고 기기에 저장하지 않는다. 계획 탭 entry가 새로 생기면 접힌 채 시작하고, 탭을 오가는 동안은 펼친 상태가 남는다. 옛 키 `planAnytimeCollapsed`는 기기에 남아 있으므로 다른 뜻으로 다시 쓰지 않는다.

## 목록 보기
- `PlanScreen`은 `viewMode`가 `LIST`이면 언제든지 줄·타임라인 대신 `PlanListView`를 그린다. 저장값 셋(보기·목록 섹션 접힘·펼친 카드, `PreferencesLoaded` 한 이벤트로 함께 온다)과 그날 할 일(`isDayLoaded`)을 모두 읽기 전에는 본문을 그리지 않고 헤더·주간 줄만 보인다 — 나눠 도착하면 탭 전환 도중 본문이 여러 번 다시 배치된다. 목록은 그날 할 일을 아무 때나·계획됨·완료됨 섹션으로 나누고 할 일이 없는 섹션은 머리줄까지 숨긴다(`PlanListUiState.sections`). 빈 날 안내는 세 섹션이 모두 비었을 때만이다(`isEmptyDay`) — 섹션이 접혀 있어도 할 일이 있으면 내지 않는다.
- 카드를 누르면 수정 시트(`OpenTask`), 체크는 상위 완료(`ToggleDone`), 꺾쇠(`core:ui` `ExpandChevron`)는 펼침(`ToggleTaskExpanded`)이다. 완료한 카드에는 꺾쇠·진행 숫자가 없다(`PlanListCard.progress`가 null).
- 목록 카드의 할 일 체크(`ToggleDone`, `viewMode == LIST`이고 완료로 바꿀 때만)는 할 일 탭과 같다. `TASK_COMPLETION_HOLD_MS`(0.2초, todo `COMPLETION_HOLD_MS`와 같은 값) 동안 `completingTaskIds`에 두어 카드가 섹션을 옮기지 않고 제자리에서 체크·취소선·옅은 제목(`PlanListCard.isCompleting`)으로 바뀐 뒤 `setDone`으로 쓰고, 그동안 같은 카드를 다시 누르면 쓰지 않고 취소한다. 쓰기 방출이 오면 `DayLoaded`가 id를 빼고, 카드는 할 일 탭 목록과 같은 `animateItem` 스프링으로 완료됨 섹션으로 움직인다. 캘린더 보기의 체크와 완료 되돌리기는 바로 쓴다. 쓰기가 실패하면 id를 빼고 `plan_snackbar_check_failed`를 낸다.
- 펼친 카드는 남은 하위 작업만 보인다. 하위 작업 체크(`CheckSubtask`)는 `SUBTASK_COMPLETION_HOLD_MS` 동안 `completingSubtaskIds`에 두어 체크된 채 보인 뒤 `setSubtaskDone`으로 쓰고, 그동안 같은 행을 다시 누르면 쓰지 않고 취소한다. 완료 방출이 오면 `DayLoaded`가 id를 빼고 `PlanListView`가 떠난 행을 체크된 채 접는다. 쓰기가 실패하면 id를 빼 행이 체크 없이 남고 `plan_snackbar_check_failed`를 낸다.

## 선택 모드
- **선택 모드는 `State.selectedIds`(null = 아님)이고 저장하지 않는다** — 화면 상태가 다시 만들어지면 끝난다. `PlanRoute`는 탭을 떠날 때(구성 변경 제외) `EndSelection`을 보내고, app에는 "선택 중인가" Boolean 하나(`onSelectionModeChange`)만 알리며 `onDispose`에서 false로 되돌린다.
- 선택 중에는 저장된 보기와 상관없이 목록으로 그린다(`State.shownViewMode`) — `viewMode`를 쓰지 않으므로 `setViewMode`도 `plan_view_changed`도 없다. 헤더는 `core:ui` `SelectionHeader`, 하단 바 자리는 `SelectionActionBar`이고 날짜 줄은 흐리게 막는다(`WeekStrip(enabled = false)`).
- **고르는 대상은 `State.selectableTasks`다** — 펼친 묶음의 카드 가운데 `plannedFor == day`인 할 일(전날에서 넘어온 조각은 빠진다). `DayLoaded`·`PreferencesLoaded`마다 `pruneSelection`이 고른 집합을 줄이고, 고를 할 일이 없어지면 모드를 끝낸다. 선택 중 카드는 체크 자리에 장식 선택 표시를 그리고 꺾쇠·하위 작업 체크를 막는다. 날짜 고르기·완료·펼침·열기·보기 바꾸기·놓기·조절·추가는 `handleIntent`가 버린다(`isIgnoredInSelection`).
- 날짜 옮기기·삭제는 `MoveTasks`·`DeleteTasks`를 그대로 쓰고, 이 둘과 채팅은 선택 모드를 **먼저** 끝낸다. 채팅은 `State.selectionChatIds`(아무 때나 목록 순서 먼저, 그다음 시작 시각 순, 샘플 제외)를 앞에서 `CHAT_TASK_LIMIT`(10)개까지 `ChatRequest.AttachTasks`로 넘긴다(`source = plan_select`). 시작은 떠 있는 실행 취소를 닫고(`discardUndo`), 외부 진입도 선택을 끝낸다.

## 보기 전환
- 끄는 상태는 `PlanRoute`가 쥐므로 보기 버튼은 누른 순간의 `isGesturing`을 `Intent.ChangeViewMode(mode, isDragging)`에 싣는다.
- 카드는 `planCardBounds(taskId)`로 짝을 맞추므로 한 보기 안에 같은 할 일의 카드는 하나다. 전환 중 카드는 오버레이에 그려져 스크롤 클립을 벗어나므로 스크롤 안 카드는 `PlanCardViewport`로 다시 자른다.

## 수정 시트
- 시트는 `core:ui`의 `EditSheet`이고 할 일 탭·채팅과 같이 쓴다. 하위 할 일 순서(미완료 → 최근 완료)는 `PlanScreen`이 정한다.
- `SavePlanEditUseCase`는 `SaveTodoEditUseCase`의 사본이다(저장 의미를 바꾸면 양쪽을 함께 고친다). 다른 점은 저장 직전 `getTaskDetail`로 행을 다시 읽는다는 것이다(null이면 아무것도 쓰지 않는다). 그래서 부모 완료는 방금 읽은 `plannedFor`로 `setDone`을 부르고, 날짜·시작 시각·알림은 origin에서 바뀐 칸만 초안 값으로, 나머지는 다시 읽은 행 값으로 `setSchedule` 한 번에 쓴다(할 일 탭은 다시 읽지 않고 초안 값을 쓴다). 쓰기 순서 제약은 그 파일 주석에 있다.
- `PlanRepository.getTaskDetail(id)`가 null이면(지워짐·보관·하위 행·날짜 없음·깨진 `planned_for`) 시트를 열지 않는다. `setSchedule`은 트랜잭션 하나로 쓰고 `edited_at`은 찍지 않는다.
- 일정 초안 규칙은 `core:ui`의 `ScheduleDraft`이고 `presentation/util/EditSchedule.kt`는 `PlanTaskDetail`과 그 값을 오가는 어댑터다. 알림은 그 할 일의 `plannedFor` 날짜 위의 시작 시각 − 간격이다 — 오늘 위에 놓으면 다른 날 할 일의 알림이 오늘로 옮겨지거나 지난 시각이라 거부된다. 날짜 시트의 알림 줄은 이 알림을 보여 주지 않아서, 거기서 알림 "없음"을 골라도 지워지지 않는다(수정 시트의 알림 줄 ✕로 끈다).
- 저장·삭제는 `NonCancellable`로 끝까지 마친다. 저장·쪼개기·작업 시작은 `commitEditAndClose`로 시트를 바로 닫고 이동은 쓰기가 끝난 뒤에 낸다.
- 외부 진입(알림·위젯·채팅 저장 안내)은 `PlanRoute` 컴포저블의 `LaunchedEffect(request?.id)`가 `PlanViewModel.onExternalRequest`로 보낸다. 키는 처리 뒤에도 남아 복원마다 요청이 다시 들어오므로, ViewModel이 처리를 마친 마지막 id를 `SavedStateHandle`에 기록해 거르고, `OpenTask`는 읽기가 끝난 뒤 기록한다.
- `OpenToday`·`OpenAddToday`·`ShowDay`는 열린 시트를 초안 저장 없이 닫고 날짜(앞의 둘은 처리 순간의 오늘)를 고른다. `OpenTask`는 `getTaskDetail`이 null이면 아무것도 하지 않고 할 일 탭으로도 넘기지 않으며, 찾은 경우에만 입력 시트를 닫고 그 날짜로 옮겨 수정 시트를 연다.

## 블록 끌기
- 끄는 상태 `BlockDragState`는 ViewModel이 아니라 `PlanRoute`가 `remember`로 쥐는 화면 상태다. 놓을 때만 `Intent.DropTask`가 가고, null(블록을 줄에 놓음)은 `droppedAt`을 유지한다(`Keep`). 들기와 조절은 동시에 진행하지 않는다(`isGesturing`).
- 길이 조절은 `Intent.ResizeTask`가 `placeTask(Set(분), Shift, Keep)`를 한 번 쓴다 — 끌어 놓은 시각을 찍지 않아 칸 순서가 그대로다. 자정을 넘겨 끝나는 블록에는 아래쪽 점이 없다(`hasBottomHandle`) — 두면 끝이 24:00 안으로 들어와 길이가 몇 시간씩 줄어든다.
- 선택된 블록은 길게 누르지 않아도 slop을 넘겨 끌면 옮겨진다(`awaitDragOrLongPress`) — 그래서 선택된 블록 위에서는 세로로 끌어도 타임라인이 스크롤되지 않는다. 끄는 동안 점은 `BlockDragOverlay`의 들린 블록에 그린다.
- 전날 조각은 선택되지 않고(`isSelectable`) 완료한 블록은 선택·길이 조절만 되어(`isDraggable`) `blockSelectGesture`로 선택한다. `ResizeHandle`은 down을 소비해 빈 곳 탭(선택 해제)과 스크롤이 받지 않게 한다.
- `State.pendingStarts`는 놓았지만 아직 방출되지 않은 시작 시각이다(null은 줄에 놓은 것)이고 `pendingResizes`는 따로 시작·길이를 덮는다. `DayLoaded`는 방출의 시작과 길이가 둘 다 같을 때만 뺀다. 쓰기 실패와 행 없음은 `DropReverted(taskId, startTime)`가 그 놓기의 값일 때만 항목을 빼고 `SideEffect.DropFailed(taskId)`를 내며, `PlanRoute`가 그 할 일의 놓은 상태만 지운다(길이 조절은 `ResizeReverted`·`ResizeFailed`로 같되 줄 높이가 바뀌지 않아 아래 보정 표시는 켜지 않는다). 일괄 옮기기는 옮기는 할 일의 두 대기 값을 쓰기 전에 지운다(`PendingPlacementsCleared`) — 남으면 옮긴 값의 방출을 계속 덮는다.
- 놓기로 언제든지 줄 높이가 바뀌면 놓기 직후(`BlockDragState.dropResizePending`) 처음 바뀐 높이만 `timelineShiftPx`로 보정해 타임라인 화면 위치를 지킨다(`DayTimeline`). 첫 진입·접기·날짜 전환은 보정하지 않는다. 되돌림도 보정하도록 `PlanRoute`가 `DropFailed`와 `Placed`·`ToAnytime` 실행 취소(`Undo` 전)에서 표시를 켠다.
- 실행 취소는 ViewModel이 놓기·일괄 옮기기(`MoveTasks`)·일괄 삭제(`DeleteTasks`) 가운데 마지막 동작 하나(`lastAction`)만 들고 쓰기가 성공한 뒤에만 `SideEffect.ShowUndo(actionId, UndoMessage)`를 낸다(놓기로 지난 알림이 빠진 것은 안내하지 않는다). 일괄 동작의 개수는 고른 수가 아니라 저장소가 실제로 쓴 할 일 수이고(`setSchedules` 결과, `PlanDeletion.ids`), 쓴 할 일이 없으면 기록도 안내도 남기지 않는다. 동작 id(`actionSeq`)는 세 동작이 함께 쓰며 쓰기를 보내는 순간 매기고 그때 앞 기록을 비우므로, 쓰기가 진행 중인 동안 앞 스낵바의 실행 취소는 쓰지 않는다. `Intent.Undo(actionId)`는 id가 같을 때만 `NonCancellable`로 되돌린다: 놓기는 놓기 전 넷을 `placeTask` 한 번(알림은 `Restore` 갈래)으로 쓰고 대기 값은 넣지 않으며, 일괄 옮기기는 `setSchedules`가 같은 트랜잭션에서 읽어 돌려준 쓰기 전 날짜·시작 시각·알림(`PlanScheduleChange.before`)을 `setSchedules` 한 번으로 — 화면 상태는 앞선 놓기의 방출 전일 수 있다 —, 일괄 삭제는 `restoreAll`로 되살린다. 실패하거나 되돌린 행이 하나도 없으면 `SideEffect.UndoFailed`를 낸다. 일괄 쓰기는 할 일 탭 저장소와 같은 `TaskDao` 호출·거절 규칙으로 쓴다(`PlanRepositoryImplTest`가 값을 잠근다). 새 동작과 수정 시트 저장(`commitEdit`)이 기록을 비울 때는 `SideEffect.DismissUndo`로 떠 있는 스낵바도 닫는다 — 시트 값을 실행 취소가 덮지 않고, 누를 곳 없는 버튼이 남지 않는다.

## 외부 진입 링크 (`PlanEntryLinks`)
- `PlanEntryLinks`(`@Singleton`)가 `core:deeplink`의 `PlanLinks`와 `EntryLinkHandler`를 한 클래스로 구현하고 `PlanEntryLinkModule`이 묶는다. **링크 패턴을 하나 더하는 일은 이 파일 하나에서 끝난다.** 형식과 해석은 `PlanEntryLinksTest`가 잠그고 경로 규칙의 정본은 `navigation-conventions` §B.1이다.
- `patterns`는 새 셋(`untangle://plan`·`untangle://plan/tasks/add`·`untangle://plan/tasks/{taskId}`)이 앞, 옛 넷(`untangle-widget`·`untangle-reminder` scheme)이 뒤다. 게시된 알림과 그려진 위젯이 들고 있어 받기만 하고 만들지 않는다.
- `source`와 진입 값(`remaining`·`widget_kind`·`reservation_id`·`campaign_type`·`notification_id`·`is_sample`)은 패턴에 적지 않고 URI 원문에서 읽는다(빠진 링크가 맞지 않게 된다). 출처는 그 출처가 만드는 링크에서만 복원한다 — 위젯은 셋 모두, 알림(`notification`)은 할 일 링크, 푸시(`push`)는 오늘·오늘 할 일 추가 링크이고 `push`는 `campaign_type`·`notification_id` 중 하나라도 없으면 출처 없음이다. `widget_kind`가 없으면 오늘 위젯이고, 값은 검사하지 않고 그대로 계측에 싣는다(종류 목록은 `feature:widget` 소유). 이 이름들은 서로, 그리고 패턴 변수와 겹치지 않게 짓는다. 빈 할 일 ID는 **맞춘 결과에서 거른다** — 생성자에서 검사하면 앱이 죽는다.

## 계측
- 생성 성공 시 `task_created`를 `source="plan"`·`is_today`·`has_start_time`으로 보낸다. 두 키는 이 경로에만 실리고, `is_today`는 시트를 연 때가 아니라 저장 시점의 논리적 오늘과 비교한다.
- 체크·목록 카드의 하위 작업 체크·수정 시트의 `task_status_changed`(부모·하위 토글 포함, 하위 행은 `parent_id`를 싣는다)·`task_detail_viewed`·`todo_edit_opened`·`task_edited`는 `source="plan"`을 싣는다. `reminder_set`·`reminder_updated`·`reminder_cancelled`와 시트에서 더한 하위 할 일의 `task_created`(`source="manual"`)는 할 일 탭과 같은 값이라 출처를 가를 수 없다.
- 호출은 `PlanViewModel`이 쓰기를 부른 자리에서만 한다. 진입 이벤트(`widget_opened`·`widget_add_opened`·`reminder_opened`·`push_opened`(`campaign_type`·`notification_id`))만 예외로, 요청을 처리한 이 모듈이 `logPlanEntry`로 요청당 한 번 기록한다 — 할 일 열기는 `task_detail_viewed`·`todo_edit_opened`보다 앞이다. `widget_add_opened`는 `add_target=today`를 싣는다(할 일 탭 추가 시트는 `inbox`, `feature:todo`의 `logTodoEntry`).

## Route·화면 상태
- 고른 날짜는 ViewModel 메모리에만 두고 기기에 저장하지 않는다.
- 마지막에 본 보기(`viewMode`)·목록 섹션 접힘(`collapsedListSections`)·펼친 카드(`expandedTaskIds`)는 `untangle_plan`에 저장하고(서버로 보내지 않는다) 화면 상태는 스토어 관찰로만 바뀐다 — 토글은 쓰기만 하고 실패하면 상태가 그대로다. 저장값이 없으면 캘린더, 완료됨만 접힘(`PlanListSection.DEFAULT_COLLAPSED`)이다. 섹션 접힘과 펼침은 날짜·보기와 무관한 값 하나씩이다.
- 목록 아무 때나 섹션의 접힘(`planListAnytimeCollapsed`, 저장)은 타임라인 언제든지 줄의 접힘(메모리)과 다른 값이다 — 한쪽을 접어도 다른 쪽은 그대로다.
- 완료한 할 일은 펼침 집합에 넣지 않고(`ToggleTaskExpanded` 무시) 목록 카드도 접힌다(`PlanListCard.isExpanded`). 완료를 취소하면 접힌 채로 돌아온다.
- 초기 스크롤은 레이아웃 전에 계산해 `ScrollState`의 초기값으로 준다 — 레이아웃 뒤에 `scrollTo`하면 첫 프레임이 0시에서 그려진 뒤 점프한다.
- 날짜 줄(`WeekStrip`)은 `HorizontalPager`이고 보이는 주를 State로 따로 두지 않는다 — 고른 날(`selectedDay`)이 정본이라 `State.weekDaysOf(day)`로 파생한다. 멈출 때마다(같은 페이지여도) `Intent.ShowWeek(monday)`로 알리고 `showWeek`가 판정한다. 블록을 끌거나 길이를 조절하는 동안(`isGesturing`)은 넘어가지 않는다. 연월 누르기는 날짜가 이미 오늘이어도 넘김을 멈추고 오늘의 주로 돌아간다. 선택 모드 진입·종료 때는 고른 날짜의 주로 맞춘다.
- 배치·언제든지 줄(`anytime`)·목록 섹션(`list`)·스크롤 판정은 `PlanContract.State`의 파생 값이고 `PlanViewModelTest`가 잠근다. 컴포저블에 판정을 옮기지 않는다.
- 목록 섹션(`planListUiState`)은 할 일을 언제든지 줄·타임라인 배치와 같은 판정(`isAnytimeOn`·`isPlacedOn`)으로 고르고, 계획됨 카드의 끝 시각은 `blockMinutes`로 정한다. 목록용 판정·길이를 따로 두면 같은 날 두 보기가 다른 할 일과 다른 끝을 보인다. 아무 때나·완료됨은 `toPlanTasks()`가 낸 순서를 그대로 쓰고, 계획됨만 시작 시각 순으로 다시 놓는다(알림 시각은 넣지 않는다).

## 의존성
- 자기 api · 이동 대상 `chat`·`notice`·`settings`·`timer`의 api와 `core:database`·`core:datastore`·`core:cache`(`untangle_plan`을 세션 폐기의 삭제로 등록)·`core:deeplink`(외부 진입 링크, `PlanEntryLinks`)를 쓴다. api도 `Source` 때문에 `core:deeplink`를 쓴다. 링크 타입이 `@Serializable`이라 kotlin serialization 플러그인을 쓴다. 그 밖의 명시 선언은 `androidx.activity.compose`(`LocalActivity` — 스낵바를 entry보다 오래 띄우는 `lifecycleScope`)뿐이다.
- 금지: 위 api 외 `feature:*`, `app`.
