# :feature:plan:api · :impl — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. api는 계획 탭 스택의 바닥에 놓이는 탭 키 `PlanNavKey(request: PlanRequest?)`와 요청 `PlanRequest`(`ShowToday`·`AddToday`·`OpenTask`·`ShowDay`)를 내놓는다. 요청 `id`는 진입마다 `newRequestId()`로 새로 만든다. 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- **다른 feature의 impl을 모른다.** 다른 feature 화면으로는 `planEntry`가 그 api의 키로만 나가고, 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유한다.

## 여기 두는 것
- **public은 `PlanRoute`와 `planEntry`**, 나머지는 전부 `internal`. 스낵바 호스트는 app이 소유해 콜백으로 받는다. 화면 이동은 ViewModel의 의도 효과를 `PlanRoute`가 콜백으로 올리고 `planEntry`가 목적지 api의 `Navigator` 확장 함수에 잇는다.
- **헤더(`PlanHeader`)의 + 는 입력 시트를 고른 날짜(`selectedDay`)로 연다** — 오늘로 열면 다른 날을 보는 사용자에게 보이지 않는 곳에 할 일이 생긴다.
- **`PlanViewModel`은 entry 범위다** — 탭을 오가거나 요청이 실린 키로 바뀌어도 탭 스택에서 빠지지 않아 ViewModel과 화면 상태가 남고, 시작 전 화면으로 전체를 바꿀 때만 정리된다.

## 데이터
- 하루 목록은 `TaskDao.observePlanDay`(`PlanDayRow`) 한 스트림을 `toPlanTasks()`로 옮기고, 부모와 자식을 따로 관찰해 합치지 않는다. 스트림이 전날 배정 행도 싣기 때문에 날짜로 거르는 일은 `placeBlocks`·`anytimeUiState`·`planListUiState`가 한다.
- 하위 작업은 같은 스트림의 자식 행을 `PlanTask.subtasks`에 `sort_order` 순으로 담는다(스트림은 만든 순서로 내서 그대로 담으면 수정 시트와 순서가 갈린다).
- 체크는 `transitionStatusOfPlannedParent`로 쓴다. 날짜 인자는 화면의 `day`가 아니라 그 할 일의 `plannedFor`다 — 전날 행에 `day`를 넘기면 WHERE에 걸리지 않아 체크가 무시된다.
- 생성은 `PlanRepository.addTask` 한 번이다. `TransactionRunner` 안에서 `upsert`(`plannedFor`·`plannedTime`은 null) 뒤 `TaskDao.setPlannedDateTime`으로 날짜·시각을 쓴다 — 쓰는 길이 둘이 되면 한쪽이 날짜만 바꿔 옛 시각이 새 날짜와 함께 서버로 간다. 지난 `remindAt`은 null로 쓰고 `AddedPlanTask.isReminderRejected`로 알린다.
- 놓기는 `PlanRepository.placeTask` 한 번이다. `TransactionRunner` 안에서 `getTask`로 행을 다시 읽고(없으면 아무것도 쓰지 않고 null) 날짜·시작 시각·`remind_at`·소요시간·끌어 놓은 시각을 같은 `now`로 쓴다 — 나눠 쓰면 두 쓰기 사이에 동기화가 돌아 중간 값이 서버로 올라간다.
- 알림은 `ReminderMove` 두 갈래다. `Shift`는 시작 시각이 실제로 바뀔 때만 `remind_at`을 같은 만큼 옮기고 옮긴 시각이 지났으면 지운다(놓기 결과로 알리지 않는다). 놓기 실행 취소는 `Restore`로 지난 알림도 이동 전 값으로 복원한다. 일반 일정 변경의 지난 알림 거절 규칙은 적용하지 않는다.
- 목록 보기의 펼친 카드는 `untangle_plan`의 할 일 id 집합(`planExpandedTaskIds`)이다. `observeExpandedTaskIds`가 active이고 지워지지 않은 id만 내고 나머지는 그 자리에서 저장에서 뺀다 — 지우고 완료하는 쓰기가 여러 모듈에 흩어져 있다. 빼기(`removeExpandedTaskIds`)는 키가 없으면 쓰지 않아 세션 폐기 뒤 늦게 온 관찰 결과가 옛 계정의 id를 되살리지 않는다.
- 캘린더 일정은 `EventRepository`가 `EventDao`의 사본 표만 읽는다(기기 캘린더와 `core:calendar`는 모른다). `calendar_link` 행이 없거나 그날이 `event_sync_state` 기간 밖이면 연결한 캘린더의 회차는 읽지 않는다. 연동을 끌 때 남긴 회차(`is_retained`)는 그와 관계없이 `observeRetainedEventsOverlapping`으로 함께 읽고 행에 옮겨 둔 색(`retained_color`)으로 그린다. 종일 일정의 시각은 UTC 날짜라 앞뒤 하루를 넓혀 읽고 날짜로 거른다.
- 소요시간은 `EstimatedMinutesWrite` 두 갈래다. `Keep`은 쓰지 않아 끌고 있는 사이 동기화가 바꾼 값을 옛 값이 덮지 않고, `Set`은 트랜잭션 안에서 다시 읽은 값과 다를 때만 쓰며 `edited_at`을 찍는다. 옮기기만 하는 놓기는 `Keep`, 소요시간·하위 합이 없는 할 일을 타임라인에 놓을 때만 `Set(60)`이다.

## 입력 시트
- 열림 상태와 날짜·시작 시각·알림 간격·소요시간은 `PlanContract.State.add`가 쥐고, 제목·메모 초안은 `core:ui` `AddTaskSheet` 안 `rememberSaveable`이 쥔다. 시트가 닫히면 초안이 사라지는 것이 의도라 `AddClosed`가 `addSheetKey`를 올려 시트를 새로 만든다.
- 저장 결과 문구(`ShowMessage`)는 시트를 닫은 뒤에 낸다 — 시트가 별도 window라 먼저 내면 스낵바가 가려진다.
- 날짜 칩은 입력 시트 위에 `core:ui`의 `DateSheet`를 띄운다. 확정만 `Intent.ConfirmAddSchedule`로 반영되고, "없음"(`ConfirmAddSchedule(null, null, null)`)은 날짜 없는 할 일을 만든다.

## 언제든지 줄
- 고른 날에 배정된 시각 없는 상위 할 일을 담는다(`anytimeUiState`). 미완료는 `anytimeOrder`(`sort_order` 하나)로 놓아 목록 아무 때나 섹션과 같은 순서다 — 알림·중요도로 정렬하면 끌어 놓은 자리가 되돌아간다. 할 일이 없어도 줄을 항상 그린다 — 끌기를 시작할 때 레이아웃이 밀리면 안 된다.
- 종일 일정(`AnytimeUiState.events`)은 걸친 날마다 할 일 위에 놓고, 남은 개수에는 세지 않는다.
- 접힘 값(`State.anytimeCollapsed`)은 메모리에만 둔다. 옛 키 `planAnytimeCollapsed`는 기기에 남아 있으므로 다른 뜻으로 쓰지 않는다.

## 캘린더 일정
- 시각이 있는 일정은 할 일과 같은 `placeBlocks`로 칸을 나누고, 칸 순서는 할 일의 끌어 놓은 시각(없으면 만든 시각)과 일정의 시작 시각을 함께 비교한다(`timelineOrder`). 일정은 놓기·체크·선택·수정 시트 경로에 들어가지 않는다.
- 블록 key는 할 일 `task:<id>`, 일정 `event:<eventId>:<originalStart>`로 접두를 나눈다 — 같은 Compose key 공간에 놓인다.
- 누르면 읽기 전용 시트(`openEventKey`)를 열고, 그 회차가 사본에서 사라지면 닫는다. 남긴 회차는 그리기만 하고 누를 수 없다(`OpenEvent`가 버리고 카드도 누르기를 끈다). 캘린더 앱 열기는 `PlanRoute`가 `ACTION_VIEW`로 낸다.

## 목록 보기
- `PlanScreen`은 `viewMode`가 `LIST`이면 언제든지 줄·타임라인 대신 `PlanListView`를 그린다. 저장값 셋(`PreferencesLoaded` 한 이벤트)과 그날 할 일(`isDayLoaded`)을 모두 읽기 전에는 본문을 그리지 않는다 — 나눠 도착하면 탭 전환 도중 본문이 여러 번 다시 배치된다.
- 목록 카드의 할 일 체크(`ToggleDone`, 목록 보기에서 완료로 바꿀 때만)는 할 일 탭과 같이 `TASK_COMPLETION_HOLD_MS`(todo `COMPLETION_HOLD_MS`와 같은 값) 동안 `completingTaskIds`에 두어 제자리에서 바뀐 뒤 쓴다. 캘린더 보기의 체크와 완료 되돌리기는 바로 쓴다.
- 하위 작업 체크(`CheckSubtask`)도 `SUBTASK_COMPLETION_HOLD_MS` 동안 `completingSubtaskIds`에 두었다가 쓰고, 그동안 다시 누르면 취소한다.
- 아무 때나 섹션의 미완료 카드만 길게 눌러 끌어 순서를 바꾼다(선택 모드·체크 중 제외). 끄는 동안의 순서는 `PlanListView`가 들고, 놓으면 `Intent.ReorderAnytime`이 `PlanRepository.reorder`로 바로 쓴다(할 일 탭 보관함과 같다).

## 선택 모드
- **선택 모드는 `State.selectedIds`(null = 아님)이고 저장하지 않는다.** `PlanRoute`는 탭을 떠날 때(구성 변경 제외) `EndSelection`을 보내고, app에는 Boolean 하나(`onSelectionModeChange`)만 알린다.
- 선택 중에는 저장된 보기와 상관없이 목록으로 그린다(`State.shownViewMode`) — `setViewMode`도 `plan_view_changed`도 없다.
- **고르는 대상은 `State.selectableTasks`다** — `plannedFor == day`인 카드(전날에서 넘어온 조각은 빠진다). `DayLoaded`·`PreferencesLoaded`마다 `pruneSelection`이 고른 집합을 줄이고, 고를 할 일이 없어지면 모드를 끝낸다. 날짜 고르기·완료·펼침·열기·놓기·추가 등은 `handleIntent`가 버린다(`isIgnoredInSelection`).
- `MoveTasks`·`DeleteTasks`와 채팅은 선택 모드를 **먼저** 끝낸다. 채팅은 `State.selectionChatIds`를 앞에서 `CHAT_TASK_LIMIT`개까지 `ChatRequest.AttachTasks`로 넘긴다(`source = plan_select`). 외부 진입도 선택을 끝낸다.

## 수정 시트
- `SavePlanEditUseCase`는 `SaveTodoEditUseCase`의 사본이다(저장 의미를 바꾸면 양쪽을 함께 고친다). 다른 점은 저장 직전 `getTaskDetail`로 행을 다시 읽는다는 것이다(null이면 아무것도 쓰지 않는다). 그래서 부모 완료는 방금 읽은 `plannedFor`로 `setTaskDone`을 부르고, 날짜·시작 시각·알림은 origin에서 바뀐 칸만 초안 값으로, 나머지는 다시 읽은 행 값으로 `setSchedule` 한 번에 쓴다(할 일 탭은 다시 읽지 않고 초안 값을 쓴다). 쓰기 순서 제약은 그 파일 주석에 있다.
- `getTaskDetail(id)`가 null이면(지워짐·보관·하위 행·날짜 없음·깨진 `planned_for`) 시트를 열지 않는다. `setSchedule`은 `edited_at`을 찍지 않는다.
- 알림은 그 할 일의 `plannedFor` 날짜 위의 시작 시각 − 간격이다(`presentation/util/EditSchedule.kt`) — 오늘 위에 놓으면 다른 날 할 일의 알림이 오늘로 옮겨지거나 거부된다. 날짜 시트의 알림 줄은 이 알림을 보여 주지 않아 거기서 "없음"을 골라도 지워지지 않는다(수정 시트의 ✕로 끈다).
- 저장·삭제는 `NonCancellable`로 마친다. 저장·쪼개기·작업 시작은 `commitEditAndClose`로 시트를 바로 닫고 이동은 쓰기 뒤에 낸다.
- 외부 진입은 `PlanRoute`의 `LaunchedEffect(request?.id)`가 `PlanViewModel.onExternalRequest`로 보낸다. 키는 처리 뒤에도 남아 복원마다 요청이 다시 들어오므로 처리를 마친 마지막 id를 `SavedStateHandle`에 기록해 거른다(`OpenTask`는 읽기가 끝난 뒤 기록).
- 외부 요청은 일정 시트를 먼저 닫는다. `OpenToday`·`OpenAddToday`·`ShowDay`는 열린 시트를 초안 저장 없이 닫고 날짜를 고른다.

## 블록 끌기
- 끄는 상태 `BlockDragState`는 ViewModel이 아니라 `PlanRoute`가 `remember`로 쥔다. 놓을 때만 `Intent.DropTask`가 가고, null(블록을 줄에 놓음)은 `droppedAt`을 유지한다(`Keep`). 들기와 조절은 동시에 진행하지 않는다(`isGesturing`).
- 길이 조절은 `Intent.ResizeTask`가 `placeTask(Set(분), Shift, Keep)`를 한 번 쓴다 — 끌어 놓은 시각을 찍지 않아 칸 순서가 그대로다. 자정을 넘겨 끝나는 블록에는 아래쪽 점이 없다(`hasBottomHandle`) — 두면 길이가 몇 시간씩 줄어든다.
- 선택된 블록은 길게 누르지 않아도 slop을 넘겨 끌면 옮겨져 그 위에서는 타임라인이 스크롤되지 않는다(`awaitDragOrLongPress`). 전날 조각은 선택되지 않고(`isSelectable`) 완료한 블록은 선택·길이 조절만 된다(`isDraggable`).
- `State.pendingStarts`는 놓았지만 아직 방출되지 않은 시작 시각이고, `pendingDroppedAt`은 저장될 놓은 시각이라 방출 전후 칸 순서가 같다. `pendingResizes`는 따로 시작·길이를 덮는다. `DayLoaded`는 방출의 시작과 길이가 둘 다 같을 때만 뺀다. 쓰기 실패와 행 없음은 `DropReverted`·`ResizeReverted`가 그 놓기의 값일 때만 빼고 `SideEffect.DropFailed`·`ResizeFailed`를 낸다. 일괄 옮기기는 쓰기 전에 두 대기 값을 지운다(`PendingPlacementsCleared`) — 남으면 옮긴 값의 방출을 덮는다.
- 놓기로 언제든지 줄 높이가 바뀌면 놓기 직후(`BlockDragState.dropResizePending`) 처음 바뀐 높이만 `timelineShiftPx`로 보정한다(`DayTimeline`). 첫 진입·접기·날짜 전환은 보정하지 않고, `PlanRoute`는 `DropFailed`와 `Placed`·`ToAnytime` 실행 취소에서도 표시를 켠다.
- 실행 취소는 놓기·`MoveTasks`·`DeleteTasks` 가운데 마지막 동작 하나(`lastAction`)만 들고 쓰기가 성공한 뒤에만 `SideEffect.ShowUndo`를 낸다. 동작 id(`actionSeq`)는 쓰기를 보내는 순간 매기고 그때 앞 기록을 비운다. `Intent.Undo(actionId)`는 id가 같을 때만 `NonCancellable`로 되돌린다. 새 동작과 수정 시트 저장(`commitEdit`)이 기록을 비울 때는 `SideEffect.DismissUndo`로 스낵바도 닫는다.

## 외부 진입 링크 (`PlanEntryLinks`)
- `PlanEntryLinks`가 `core:deeplink`의 `PlanLinks`와 `EntryLinkHandler`를 한 클래스로 구현한다. **링크 패턴을 하나 더하는 일은 이 파일 하나에서 끝난다.** 경로 규칙의 정본은 `navigation-conventions` §B.1이다.
- 옛 넷(`untangle-widget`·`untangle-reminder` scheme)은 게시된 알림과 위젯이 들고 있어 받기만 한다.
- `source`와 진입 값은 패턴에 적지 않고 URI 원문에서 읽으며, 출처는 그 출처가 만드는 링크에서만 복원한다(규칙은 `PlanEntryLinksTest`). 빈 할 일 ID는 **맞춘 결과에서 거른다** — 생성자에서 검사하면 앱이 죽는다.

## engagement 신호
`PlanEngagementRepository`가 `EngagementDao`에 쓴다. `PlanViewModel`이 추가·수정 시트가 하나라도 열린 동안 activity 행(source `plan_sheet:<저장소 인스턴스 UUID>`, kind `editing`)을 켜고 `onCleared`에서 끈다 — source가 ViewModel마다 달라야 늦게 도는 앞 ViewModel의 정리가 새 ViewModel의 행을 지우지 않는다. `today_tasks_viewed`는 `todayViewPending`이 켜진 뒤 오늘의 첫 `DayLoaded`에서 한 번 남긴다(조건은 `PlanViewModelTest`). 쓰기 실패는 CrashReporter에만 남긴다.

## 계측
- 생성 성공 시 `task_created`를 `source="plan"`·`is_today`·`has_start_time`으로 보낸다. `is_today`는 저장 시점의 논리적 오늘과 비교한다.
- `task_status_changed`·`task_detail_viewed`·`todo_edit_opened`·`task_edited`는 `source="plan"`을 싣는다. `reminder_*`와 시트에서 더한 하위 할 일의 `task_created`(`source="manual"`)는 할 일 탭과 같은 값이라 출처를 가를 수 없다.
- 호출은 `PlanViewModel`이 쓰기를 부른 자리에서만 한다. 진입 이벤트(`widget_opened`·`widget_add_opened`·`reminder_opened`·`push_opened`(`campaign_type`·`notification_id`))만 예외로 `logPlanEntry`가 요청당 한 번 기록하고, 할 일 열기에서는 `task_detail_viewed`보다 앞이다.

## Route·화면 상태
- 마지막에 본 보기·목록 섹션 접힘·펼친 카드는 `untangle_plan`에 저장하고(서버로 보내지 않는다) 화면 상태는 스토어 관찰로만 바뀐다 — 토글은 쓰기만 한다. 목록 아무 때나 섹션의 접힘(`planListAnytimeCollapsed`, 저장)은 타임라인 언제든지 줄의 접힘(메모리)과 다른 값이다.
- 날짜 줄(`WeekStrip`)의 보이는 주는 State로 따로 두지 않고 고른 날(`selectedDay`)에서 `State.weekDaysOf(day)`로 파생한다. 멈출 때마다 `Intent.ShowWeek(monday)`로 알리고 `showWeek`가 판정하며, 블록을 끄는 동안(`isGesturing`)은 넘어가지 않는다.
- 목록 섹션(`planListUiState`)은 타임라인과 같은 판정(`isAnytimeOn`·`isPlacedOn`)으로 고르고 끝 시각은 `blockMinutes`로 정한다 — 따로 두면 같은 날 두 보기가 다른 할 일과 다른 끝을 보인다. 파생 값은 `PlanViewModelTest`가 잠근다.

## 의존성
- 자기 api · `chat`·`notice`·`settings`·`timer`의 api와 `core:database`·`core:datastore`·`core:cache`(`untangle_plan`을 세션 폐기 삭제에 등록)·`core:deeplink`(api도 `Source` 때문에 쓴다)를 쓰고, 그 밖의 명시 선언은 `androidx.activity.compose`(스낵바를 entry보다 오래 띄우는 `lifecycleScope`)뿐이다. 금지: 위 api 외 `feature:*`, `app`.
