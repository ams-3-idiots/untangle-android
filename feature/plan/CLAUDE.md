# :feature:plan — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. `PlanRoute`(`core:navigation`)는 `TodoRoute` 위에 push되는 백스택 목적지이고, 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- `app → feature:plan` — **다른 feature 모듈을 모른다.** 다른 피처 화면으로는 NavKey로만 나가고, 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유하며 `feature:todo`의 타입에 기대지 않는다.
- 화면 계측(`screen_view plan`)은 app이 목적지 단위로 하고 이 모듈은 보내지 않는다.

## 여기 두는 것
- **public은 `planEntry(onNavigate, onShowSnackbar, pendingTodoId, onPendingTodoConsumed, onOpenTodoFromReminder)` 하나**, 나머지는 전부 `internal`. 스낵바 호스트와 화면 이동(`onNavigate(NavKey)`)은 app이 소유하므로 피처에 두지 않고 콜백으로 받는다. `pendingTodoId`는 `todoEntry`처럼 `State<String?>`로 받는다.
- **헤더(`PlanHeader`)의 + 는 입력 시트를 날짜 줄에서 고른 날짜(`selectedDay`)로 연다** — 오늘로 열면 다른 날을 보는 사용자에게 보이지 않는 곳에 할 일이 생긴다. ⋯ 메뉴는 "설정" 하나이고, 드롭다운은 `feature:todo` `HomeHeader`와 같은 치수의 private 사본이라(`feature ↛ feature`) 한쪽 모양을 바꾸면 다른 쪽도 맞춘다.
- **`PlanViewModel`은 `LocalActivity`를 owner로 받아 Activity 범위로 만든다** — 탭 전환이 `PlanRoute` 엔트리를 pop하므로 엔트리 범위 owner면 탭을 오갈 때마다 ViewModel이 새로 만들어져 화면 상태가 사라진다. 엔트리 범위로 되돌리지 않는다.

## 데이터
- ViewModel은 `domain/repository/PlanRepository` 인터페이스만 본다. 구현 `PlanRepositoryImpl`(`data/repository`)이 하루 목록은 `TaskDao.observePlanDay`(`PlanDayRow`) 한 스트림을 `toPlanTasks()`로 `PlanTask`에 옮긴다. 부모와 자식을 따로 관찰해 합치지 않는다. 스트림이 전날 배정 행도 싣고, 날짜로 거르는 일은 `placeBlocks`와 `anytimeUiState`가 한다. 스트림은 `created_at` 순이라 `toPlanTasks()`가 상위 할 일을 할 일 탭 순서로 정렬한다 — 정본은 `TaskDao.observeHome`·`TodoHomeUiState.toUiState`이고 feature 간 의존 금지라 복제했으니 한쪽을 바꾸면 같이 바꾼다.
- 날짜 줄의 점은 하루 목록과 다른 스트림이다. `observeDaysWithTasks`(`TaskDao.observeDaysWithParents`)가 이번 주 7일 가운데 상위 할 일(active·done, 완료만 있어도)이 있는 날짜만 낸다. 일주일치 행을 하루 목록 조회로 읽지 않는다.
- 화면을 그리려고 정하는 값은 domain에 두지 않는다. `PlanTask`는 블록 길이를 모르고 `estimatedMinutes`와 `subtaskMinutesSum`만 싣는다. 이 계산은 `presentation/util`에 역할별 파일(`BlockMinutes`·`BlockPlacement`·`TimelineGeometry`·`BlockDrop`·`BlockResize`)로 모으고, 컴포저블은 `presentation/component`에 둔다.
- `placeBlocks`의 기본 칸 순서(`dropOrder`)는 `droppedAt ?: createdAt`, `id`다. 언제든지 줄은 `droppedAt`을 쓰지 않는다.
- 체크는 `transitionStatusOfPlannedParent`로 쓴다. `status`·`completed_at`·`updated_at`만 바꾸고 `edited_at`은 그대로다. 날짜 인자는 화면의 `day`가 아니라 그 할 일의 `plannedFor`다 — 전날 행에 `day`를 넘기면 WHERE에 걸리지 않아 체크가 무시된다.
- 생성은 `PlanRepository.addTask` 한 번이다. `TransactionRunner` 안에서 `nextSortOrder`·`upsert`(`plannedFor`·`plannedTime`은 null로 넣는다) 뒤 `TaskDao.setPlannedDateTime`으로 날짜·시각을 쓴다 — 날짜·시각을 쓰는 길이 둘이 되면 한쪽이 날짜만 바꿔 옛 시각이 새 날짜와 함께 서버로 간다. 지난 `remindAt`은 null로 쓰고 `AddedPlanTask.isReminderRejected`로 거절을 돌려주며 할 일은 만든다(할 일 탭의 `setRemindAt` 검사와 별개다).
- 놓기는 `PlanRepository.placeTask` 한 번이다. `TransactionRunner` 안에서 `getTask`로 행을 다시 읽고(없으면 아무것도 쓰지 않고 null) 날짜·시작 시각(`setPlannedDateTime`)·`remind_at`·소요시간·끌어 놓은 시각을 같은 `now`로 쓴다 — 나눠 쓰면 두 쓰기 사이에 동기화가 돌아 중간 값이 서버로 올라가고, 끌어 놓은 시각을 따로 쓰면 하루 목록이 두 번 방출한다. `PlacedPlanTask`는 쓰기 직전 같은 트랜잭션에서 읽은 놓기 전 값(`startTimeBefore`·`estimatedMinutesBefore`·`remindAtBefore`·`droppedAtBefore`, 마지막은 `TaskDao.getDroppedAt`)을 싣는다.
- 알림은 `ReminderMove` 두 갈래다. `Shift`는 시작 시각이 실제로 바뀔 때만 `remind_at`을 시작 시각이 움직인 만큼 옮기고(시작 시각이나 `remind_at`이 없으면 쓰지 않는다) 옮긴 시각이 지났으면 지우며 `PlacedPlanTask.isReminderDropped`로 알린다. `Set`은 계산 없이 받은 값을 쓰되 지난 시각이고 행의 `remind_at`과 다르면 null로 쓰고 `isReminderDropped`로 알린다. 행과 같으면 지났어도 그대로 둔다(`setSchedule`과 같은 규칙) — 실행 취소가 그 사이 지난 알림을 되살리지 않고, 놓기가 건드리지 않은 지난 알림은 지우지 않는다.
- 소요시간은 `EstimatedMinutesWrite` 두 갈래다. `Keep`은 `setEstimatedMinutes`를 부르지 않는다 — 끌고 있는 사이 동기화가 바꾼 값을 호출자가 들고 있던 옛 값이 덮지 않게 한다. `Set`은 트랜잭션 안에서 다시 읽은 행의 값과 다를 때만 쓰고 `edited_at`을 찍는다. 옮기기만 하는 놓기는 `Keep`이라 `edited_at`을 건드리지 않는다.

## 입력 시트
- 입력 시트의 열림 상태와 날짜·시작 시각·알림 간격·소요시간 값은 `PlanContract.State.add`(`PlanAddUiState`)가 쥐고, 제목·메모 초안은 `PlanAddSheet` 안 `rememberSaveable`이 쥔다. 시트가 닫히면 제목·메모 초안이 사라지는 것이 의도라 State로 올리지 않는다.
- 저장 결과 문구(`ShowMessage`)는 시트를 닫은 뒤에 낸다 — 시트는 별도 window라 먼저 내면 app의 스낵바가 그 뒤에 깔린다.
- 날짜 칩은 입력 시트를 닫지 않고 그 위에 별도 `ModalBottomSheet` 창인 `DateSheet`를 띄운다. 열림은 `PlanAddSheet`의 `dateSheetOpen`(`rememberSaveable`)이 쥐고, 초안(`DateSheetDraft`)과 표시 월은 날짜 시트 안 `rememberSaveable`이 쥔다. 확정(✓·빠른 선택)만 `Intent.ConfirmAddSchedule(day, startTime, remindBeforeMinutes)`로 `State.add`에 반영된다.
- `DateSheet`는 `LocalDate`·`LocalTime`·`Int?`만 주고받는다 — 할 일 탭이 둘째 소비자가 되면 `core:ui`로 올릴 수 있어야 해서 이 모듈의 State 타입을 시그니처에 올리지 않는다. 고른 알림 간격은 `State.add.remindBeforeMinutes`에 담기고, `submitAdd`가 시작 시각과 간격이 모두 있을 때만 `remindAt`(그 날 시작 시각 − 간격, 자정을 넘으면 전날)으로 바꾼다. 저장소가 거절하지 않았을 때만 `reminder_set`을 남긴다.
- 날짜 원·숫자·요일 라벨은 이번 주 줄과 달력이 `DayCircle.kt` 하나를, 시각 라벨은 `clockLabel` 하나를 쓴다(컴포저블과 `Context.clockLabel`이 같은 키 선택을 쓴다).
## 언제든지 줄
- 고른 날(`day`)에 배정된 시각 없는 상위 할 일을 담는다(`anytimeUiState`, null 없음). 줄은 할 일이 없어도 항상 그린다 — 끌기를 시작할 때 레이아웃이 밀리거나 가려지면 안 된다.
- 블록을 끄는 동안 줄 전체가 점선 놓을 자리(Figma J-3)이며 줄 크기는 같다.- 접힘 값은 `selectedDay`와 달리 기기에 저장한다. 저장소는 `core:datastore`의 `UserPreferencesDataSource`(`untangle_user`)다.

## 수정 시트
- 블록이나 언제든지 카드를 짧게 누르면 `Intent.OpenTask(id)`이다. 블록을 길게 눌렀다 움직이지 않고 떼면 시트 대신 선택되고, 선택은 `BlockDragState.selectedTaskId`가 쥔다. `PlanViewModel`이 `state.edit: PlanEditUiState?`로 시트를 쥐고 `PlanScreen`이 `EditTaskSheet`를 그린다.
- `EditTaskSheet.kt`는 속성 카드를 뺀 나머지가 `feature:todo`의 `EditTodoSheet`의 의도된 사본이다(`feature ↛ feature`). 할 일 탭 시트(Figma `733:12338`)의 그 부분이 바뀌면 이 사본도 함께 고친다. 속성 카드는 Figma M-2~M-5(`1745:43652`)이고 소요시간은 `core:ui`의 `DurationWheelPopup`이다. 일정 세 줄은 날짜 시트와 같은 컴포저블(`ScheduleRows.kt`)이며 줄 높이·알림 메뉴 위치만 `ScheduleRowSpec`이 가른다.
- `SavePlanEditUseCase`도 `SaveTodoEditUseCase`의 사본이다. 다른 점은 넷이다: 저장 직전 `getTaskDetail`로 다시 읽어 null이면 아무것도 쓰지 않고, 부모 완료는 방금 읽은 `plannedFor`로 `setDone`(상태 가드 전이)을 부르며, 새 하위 할 일의 `planned_for`는 부모의 날짜다(할 일 탭은 논리적 오늘). 날짜·시작 시각·알림은 origin에서 바뀐 칸만 초안 값으로, 나머지는 다시 읽은 행 값으로 `setSchedule` 한 번에 쓴다(할 일 탭은 알림 끄기뿐).
- `PlanRepository.getTaskDetail(id)`가 null이면(지워짐·보관·하위 행·깨진 `planned_for`) 시트를 열지 않는다. `setSchedule`은 날짜·시작 시각·알림을 트랜잭션 하나로 쓰고 `edited_at`은 찍지 않는다. 삭제는 soft delete다.
- 일정 초안 규칙은 `presentation/util/EditSchedule.kt`이고 `PlanViewModelTest`가 잠근다. 알림은 그 할 일의 `plannedFor` 날짜 위의 시작 시각 − 간격이다 — 오늘 위에 놓으면 다른 날 할 일의 알림이 오늘로 옮겨지거나 지난 시각이라 거부된다. 날짜·시작 시각을 바꾸면 알림이 같은 간격으로 따라가고(`withSchedule`), 시작 시각 없이 걸린 알림은 끄기만 된다(`withReminderBefore`). 날짜 시트는 이 알림을 보여 주지 않아서, 거기서 "없음"을 골라도 지워지지 않는다(수정 시트의 알림 줄 ✕로 끈다). `withSchedule`은 날짜 시트가 넘긴 간격을 **옮기기 전** 간격과 비교한다 — 옮긴 뒤 간격과 비교하면 그 알림이 시작 시각을 얻는 순간 지워진다.
- 저장·삭제는 `NonCancellable`로 끝까지 마친다. 저장·쪼개기·작업 시작은 `commitEditAndClose`로 시트를 바로 닫고, 쪼개기·작업 시작의 이동은 쓰기가 끝난 뒤에 낸다 — 열린 `ModalBottomSheet`는 자체 window라 챗 오버레이 위를 덮고, 챗은 진입 때 제목을 한 번만 읽는다.
- `PlanRoute`가 컴포지션을 떠날 때 `Intent.CloseAdd`와 `Intent.CloseEdit`(확인 없이 초안 폐기)을 보낸다(회전은 제외). 안 닫으면 Activity 범위 ViewModel의 `state.edit`이 남아 다시 열 때 낡은 시트가 뜬다.
- 알림 진입은 `pendingTodoId` → `Intent.OpenFromReminder(id)`다. `getTaskDetail`이 null이면 `SideEffect.OpenTodoFromReminder(id)`로 할 일 탭에 넘긴다. 날짜 줄은 이번 주에 고정이라 이번 주 밖 날짜로 옮기면 날짜 줄에 선택 칸이 없다.

## 블록 끌기
- 끄는 상태 `BlockDragState`는 ViewModel이 아니라 `PlanRoute`가 `remember`로 쥐는 화면 상태다. 놓을 때만 `Intent.DropTask(taskId, startTime: LocalTime?)`가 가고, null(블록을 줄에 놓음)은 `droppedAt`을 유지한다(`Keep`). 이 객체가 선택과 길이 조절 상태(`Resizing`·`placedResize` 래치)도 함께 들며 들기와 조절은 동시에 진행하지 않는다(`isGesturing`).
- 길이 조절은 `Intent.ResizeTask(taskId, startTime, minutes)`가 `placeTask(Set(분), Shift, Keep)`를 한 번 쓴다 — 끌어 놓은 시각을 찍지 않아 칸 순서가 그대로다. `resizeBlock`(`BlockResize.kt`)은 끄는 점만 15분에 맞춘다. 자정을 넘겨 끝나는 블록에는 아래쪽 점이 없다(`hasBottomHandle`) — 두면 끝이 24:00 안으로 들어와 길이가 몇 시간씩 줄어든다.
- 전날 조각은 선택되지 않고(`isSelectable`) 완료한 블록은 선택·길이 조절만 되어(`isDraggable`) `blockSelectGesture`로 선택한다. `ResizeHandle`은 카드 clip 밖, 블록 영역의 직접 자식으로 그리고 down을 소비해 빈 곳 탭(선택 해제)과 스크롤이 받지 않게 한다.
- `State.pendingStarts: Map<String, LocalTime?>`는 놓았지만 아직 방출되지 않은 시작 시각이다(null은 줄에 놓은 것). 파생값 `blocks`·`anytime`이 반영하고, 시각을 받은 항목은 칸 순서 맨 뒤에 세워 방출 때 칸이 바뀌지 않게 한다(쓰기가 `droppedAt`을 가장 늦게 찍는다). 쓰기 실패와 행 없음은 `DropReverted(taskId, startTime)`가 그 놓기의 값일 때만 항목을 빼고 `SideEffect.DropFailed(taskId)`를 내며, `PlanRoute`가 그 할 일의 놓은 상태만 지운다(길이 조절은 `ResizeReverted`가 빼고 `SideEffect.ResizeFailed`를 내며 `PlanRoute`가 조절 래치만 지운다 — 줄 높이가 바뀌지 않으므로 아래 보정 표시를 켜지 않는다).
- `State.pendingResizes`는 `pendingStarts`와 따로 시작·길이를 덮고 칸 순서 비교자에는 넣지 않는다. `DayLoaded`는 방출의 시작과 길이가 둘 다 같을 때만 빼고(아래쪽 점은 시작이 그대로다) `TaskDropped`와 `TaskResized`는 같은 id의 상대 대기 값을 지운다.
- `DayTimeline`의 effect는 놓은 자리 표시(`placedStartMinute`)를 방출 값에서 그 할 일의 `startTime`이 null이거나 놓은 분과 같을 때 지운다. 카드를 놓은 직후는 `startTime`이 아직 null이라 곧바로 지워지고 `pendingStarts`가 그린다.
- 제스처 `blockDragGesture`는 길게 누르기를 인정한 뒤 `PointerEventPass.Initial`에서 소비하고 움직이지 않고 떼면 선택한다(`releasedWithoutMove`).- 들린 블록·점선 영역·놓은 자리 표시·조절 중인 블록은 `TimelineBlock.drawn`이 시작·길이·위치를 함께 갱신해 자정에서 자른다.
- 놓기로 언제든지 줄 높이가 바뀌면 줄이 놓기 직후(`BlockDragState.dropResizePending`) 처음 바뀐 높이만 변화량으로 `timelineShiftPx`에 적고, `DayTimeline`의 `Modifier.layout`이 같은 측정 패스에서 그만큼 `dispatchRawDelta`로 스크롤해 타임라인 내용의 화면 위치를 지킨다. 쓰기가 같은 프레임에 방출까지 마칠 수 있어 `pendingStarts`로는 놓기를 가리지 못한다. 첫 진입·접기·날짜 전환은 보정하지 않지만, 높이가 안 바뀐 놓기 뒤에는 표시가 다음 높이 변화나 `start()`까지 남아 그 변화도 보정한다. 되돌림의 높이 변화도 보정하려고 `PlanRoute`가 쓰기 실패(`DropFailed`)와 `Placed`·`ToAnytime` 실행 취소(`UndoDrop`을 보내기 전)에서 표시를 켠다.
- 실행 취소는 ViewModel이 마지막 놓기 하나(`lastDrop`)를 들고 쓰기가 성공한 뒤에만 `SideEffect.ShowUndo(dropId, UndoMessage)`를 낸다(실패·null은 `DropFailed`·`ResizeFailed`만, 놓기로 지난 알림이 빠진 것은 안내하지 않는다). 놓기 id(`dropSeq`)는 쓰기를 보내는 순간 매기고 그때 앞 기록을 비우므로, 쓰기가 진행 중인 동안 앞 스낵바의 실행 취소는 쓰지 않고, 완료 순서가 뒤집혀도 마지막에 보낸 놓기만 기록된다. `Intent.UndoDrop(dropId)`는 id가 같을 때만 `NonCancellable`로 놓기 전 넷을 `placeTask` 한 번(`EstimatedMinutesWrite.Set`·`ReminderMove.Set`·`DroppedAtWrite.Set`)으로 쓰고 대기 값(`pendingStarts`·`pendingResizes`)은 넣지 않으며, 실패하거나 행이 없으면 `SideEffect.UndoFailed`를 내고 `PlanRoute`가 `plan_snackbar_undo_failed`를 띄운다(기록은 이미 비워져 다시 누를 수 없다). 새 놓기와 수정 시트 저장(`commitEdit`)이 기록을 비울 때는 `SideEffect.DismissUndo`를 내 떠 있는 스낵바도 닫는다 — 시트 값을 실행 취소가 덮지 않고, 누를 곳 없는 버튼이 남지 않는다. `PlanRoute`는 `LaunchedEffect` 지역 `undoJob`을 취소해 앞 스낵바를 닫고(새 `ShowUndo`·`DismissUndo`), 그 `LaunchedEffect`가 끝날 때(탭을 떠날 때)도 취소한다. 문구: 넣기 제목 뒤 을/를은 끝 글자 받침(한글이 아니면 "를"), 옮기기 시각 뒤는 정각이면 "로"·분이 있으면 "으로", 길이는 늘림/줄임 × 아래쪽 점(`까지`, 새 끝)·위쪽 점(`부터`, 새 시작)이다.

## 계측
- 체크 성공 시 `task_status_changed`를 `source="plan"`으로 보낸다.
- 생성 성공 시 `task_created`를 `source="plan"`·`is_today`·`has_start_time`으로 보낸다. 두 키는 이 경로에만 실리고, `is_today`는 시트를 연 때가 아니라 저장 시점의 논리적 오늘과 비교한다.
- 수정 시트의 `task_detail_viewed`·`todo_edit_opened`·`task_edited`·`task_status_changed`(시트의 부모·하위 토글)도 `source="plan"`을 싣는다. 할 일 탭은 이 넷의 `source`가 비어 있다. `reminder_set`·`reminder_updated`·`reminder_cancelled`와 시트에서 더한 하위 할 일의 `task_created`(`source="manual"`)는 할 일 탭과 같은 값이라 출처를 가를 수 없다.
- 호출은 `PlanViewModel`이 쓰기를 부른 자리에서만 한다.

## Route·화면 상태
- 고른 날짜는 Activity 범위 ViewModel 메모리에만 두고 기기에 저장하지 않는다(제품 결정).
- 초기 스크롤은 레이아웃 전에 계산해 `ScrollState`의 초기값으로 준다 — 레이아웃 뒤에 `scrollTo`하면 첫 프레임이 0시에서 그려진 뒤 점프한다.
- 배치·날짜 줄·언제든지 줄(`anytime`)·스크롤 판정은 `PlanContract.State`의 파생 값이고 `PlanViewModelTest`가 잠근다. 컴포저블에 판정을 옮기지 않는다.

## 의존성
- `core:database`는 `TaskDao`·`TransactionRunner`, `core:datastore`는 접힘 값에 쓴다. 그 밖의 명시 선언은 `androidx.activity.compose`(`LocalActivity`)뿐이다.
- 금지: 다른 `feature:*`, `app`.
