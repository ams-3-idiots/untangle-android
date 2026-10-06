# :feature:plan — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. `PlanRoute`(`core:navigation`)는 `TodoRoute` 위에 push되는 백스택 목적지이고, 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- `app → feature:plan` — **다른 feature 모듈을 모른다.** 다른 피처 화면으로는 NavKey로만 나가고(쪼개기는 `ChatRoute`, 작업 시작은 `TimerRoute`), 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유하며 `feature:todo`의 타입에 기대지 않는다.
- 화면 계측(`screen_view plan`)은 app이 목적지 단위로 하고 이 모듈은 보내지 않는다.

## 여기 두는 것
- **public은 `planEntry(onNavigate, onShowSnackbar)` 하나**, 나머지는 전부 `internal`. 스낵바 호스트와 화면 이동(`onNavigate(NavKey)`)은 app이 소유하므로 피처에 두지 않고 콜백으로 받는다.
- **헤더(`PlanHeader`)의 + 는 입력 시트를 날짜 줄에서 고른 날짜(`selectedDay`)로 연다** — 오늘로 열면 다른 날을 보는 사용자에게 보이지 않는 곳에 할 일이 생긴다. ⋯ 메뉴는 "설정" 하나(`OpenSettings` → `Navigate(SettingsRoute)`)이고, 드롭다운은 `feature:todo` `HomeHeader`와 같은 치수의 private 사본이라(`feature ↛ feature`) 한쪽 모양을 바꾸면 다른 쪽도 맞춘다.
- **`PlanViewModel`은 `LocalActivity`를 owner로 받아 Activity 범위로 만든다** — 탭 전환이 `PlanRoute` 엔트리를 pop하므로 엔트리 범위 owner면 탭을 오갈 때마다 ViewModel이 새로 만들어져 화면 상태가 사라진다. 엔트리 범위로 되돌리지 않는다.
- 문자열 키 접두는 `plan_`.

## 데이터
- ViewModel은 `domain/repository/PlanRepository` 인터페이스만 본다. 구현 `PlanRepositoryImpl`(`data/repository`)이 하루 목록은 `TaskDao.observePlanDay`(`PlanDayRow`) 한 스트림을 `toPlanTasks()`로 `PlanTask`에 옮기며(상위 행의 `droppedAt`을 `PlanTask.droppedAt`에 싣는다), `data/di/PlanRepositoryModule`이 바인딩한다. 부모와 자식을 따로 관찰해 합치지 않는다. 스트림이 전날 배정 행도 싣고, 날짜로 거르는 일은 `placeBlocks`와 `anytimeUiState`가 한다. 스트림은 `created_at` 순이라 `toPlanTasks()`가 상위 할 일을 할 일 탭 순서로 정렬한다 — 정본은 `TaskDao.observeHome`·`TodoHomeUiState.toUiState`이고 feature 간 의존 금지라 복제했으니 한쪽을 바꾸면 같이 바꾼다.
- 날짜 줄의 점은 하루 목록과 다른 스트림이다. `observeDaysWithTasks`(`TaskDao.observeDaysWithParents`)가 이번 주 7일 가운데 상위 할 일(active·done, 완료만 있어도)이 있는 날짜만 낸다. 일주일치 행을 하루 목록 조회로 읽지 않는다.
- 화면을 그리려고 정하는 값은 domain에 두지 않는다. `PlanTask`는 블록 길이를 모르고 `estimatedMinutes`와 `subtaskMinutesSum`만 싣는다. 이 계산은 `presentation/util`에 모으고 파일을 역할로 나눈다: 블록 길이 `BlockMinutes.kt`(`blockMinutes`), 겹침 칸 배치 `BlockPlacement.kt`(`placeBlocks`), 분↔dp 좌표 `TimelineGeometry.kt`, 놓을 시작 분 `BlockDrop.kt`(`dropStartMinute`). 컴포저블(`PlanHeader`·`WeekStrip`·`DayTimeline`)은 `presentation/component`에 둔다.
- `placeBlocks`의 기본 칸 순서는 `droppedAt ?: createdAt`, `id`다. 끌어 놓은 적 없는 행(`droppedAt`이 null)은 만든 시각으로 선다. 언제든지 줄은 `droppedAt`을 쓰지 않는다.
- 체크는 `transitionStatusOfPlannedParent`로 쓴다. `status`·`completed_at`·`updated_at`만 바꾸고 `edited_at`은 그대로다. 날짜 인자는 화면의 `day`가 아니라 그 할 일의 `plannedFor`다 — 전날 행에 `day`를 넘기면 WHERE에 걸리지 않아 체크가 무시된다.
- 생성은 `PlanRepository.addTask` 한 번이다. `TransactionRunner` 안에서 `nextSortOrder`·`upsert`(`plannedFor`·`plannedTime`은 null로 넣는다) 뒤 `TaskDao.setPlannedDateTime`으로 날짜·시각을 쓴다 — 날짜·시각을 쓰는 길이 둘이 되면 한쪽이 날짜만 바꿔 옛 시각이 새 날짜와 함께 서버로 간다. 지난 `remindAt`은 null로 쓰고 `AddedPlanTask.isReminderRejected`로 거절을 돌려주며 할 일은 만든다(할 일 탭의 `setRemindAt` 검사와 별개다).
- `PlanTask.startTime`은 매퍼가 `planned_time`을 읽어 채운다.
- 놓기는 `PlanRepository.placeTask` 한 번이다. `TransactionRunner` 안에서 `getTask`로 행을 다시 읽고(없으면 아무것도 쓰지 않고 null) 날짜·시작 시각(`setPlannedDateTime`)·`remind_at`·소요시간·끌어 놓은 시각을 같은 `now`로 쓴다 — 나눠 쓰면 두 쓰기 사이에 동기화가 돌아 중간 값이 서버로 올라가고, 끌어 놓은 시각을 따로 쓰면 하루 목록이 두 번 방출한다.
- 알림은 `ReminderMove` 두 갈래다. `Shift`는 시작 시각이 실제로 바뀔 때만 `remind_at`을 시작 시각이 움직인 만큼 옮기고(시작 시각이나 `remind_at`이 없으면 쓰지 않는다) 옮긴 시각이 지났으면 지우며 `PlacedPlanTask.isReminderDropped`로 알린다. `Set`은 계산도 지난 시각 검사도 없이 받은 값을 그대로 쓴다(실행 취소용).
- 끌어 놓은 시각은 `DroppedAtWrite` 세 갈래다: `Stamp`는 `now`를 적고, `Keep`은 건드리지 않고, `Set`은 받은 값을 적거나 null이면 지운다.
- 소요시간은 `EstimatedMinutesWrite` 두 갈래다. `Keep`은 `setEstimatedMinutes`를 부르지 않는다 — 끌고 있는 사이 동기화가 바꾼 값을 호출자가 들고 있던 옛 값이 덮지 않게 한다. `Set`은 트랜잭션 안에서 다시 읽은 행의 값과 다를 때만 쓰고 `edited_at`을 찍는다. 옮기기만 하는 놓기는 `Keep`이라 `edited_at`을 건드리지 않는다.

## 입력 시트
- 입력 시트의 열림 상태와 날짜·시작 시각·알림 간격·소요시간 값은 `PlanContract.State.add`(`PlanAddUiState`)가 쥐고, 제목·메모 초안은 `PlanAddSheet` 안 `rememberSaveable`이 쥔다. 시트가 닫히면 제목·메모 초안이 사라지는 것이 의도라 State로 올리지 않는다.
- 저장 결과 문구(`ShowMessage`)는 시트를 닫은 뒤에 낸다 — 시트는 별도 window라 먼저 내면 app의 스낵바가 그 뒤에 깔린다.
- 날짜 칩은 입력 시트를 닫지 않고 그 위에 별도 `ModalBottomSheet` 창인 `DateSheet`를 띄운다. 열림은 `PlanAddSheet`의 `dateSheetOpen`(`rememberSaveable`)이 쥐고, 초안(`DateSheetDraft`, `presentation/util/`, `DateSheetDraft.Saver`)과 표시 월은 날짜 시트 안 `rememberSaveable`이 쥔다. 확정(✓·빠른 선택)만 `onScheduleConfirm` → `Intent.ConfirmAddSchedule(day, startTime, remindBeforeMinutes)`로 `State.add`에 반영되고, ✕·시트 밖은 아무것도 바꾸지 않는다.
- `DateSheet`는 `LocalDate`·`LocalTime`·`Int?`만 주고받는다 — 할 일 탭이 둘째 소비자가 되면 `core:ui`로 올릴 수 있어야 해서 이 모듈의 State 타입을 시그니처에 올리지 않는다. 알림 줄이 고른 간격은 확정과 함께 `onConfirm`으로 나가 `State.add.remindBeforeMinutes`에 담기고, `submitAdd`가 시작 시각과 간격이 모두 있을 때만 `remindAt`(그 날 시작 시각 − 간격, 자정을 넘으면 전날)으로 바꿔 `addTask`에 넘긴다. 저장소가 거절하지 않았을 때만 `reminder_set`을 남긴다. 초안 규칙은 ViewModel 밖에 있어 `DateSheetDraftTest`가 잠근다.
- 두 시트는 각자 창이라 키보드·포커스를 각자 안에서 다룬다. 날짜 시트가 닫히면 `pendingTitleFocus`가 입력 시트 창의 `isWindowFocused`를 기다린 뒤 제목 포커스와 키보드를 되돌린다.
- 날짜 원·숫자(`DayNumber`)·요일 라벨(`labelRes`)은 이번 주 줄과 달력이 `DayCircle.kt` 하나를 함께 쓰고, 시각 라벨은 `clockLabel` 하나다. 같은 것을 이 모듈에 다시 만들지 않는다.
- 헤더 ⋯·+ 버튼은 `core:designsystem`의 `UntangleHeaderActionButton`, 칩은 `core:ui`의 `AttributeChip`·`MemoToggleChip`·`EstimatePickerChip`이다. 같은 버튼·칩을 이 모듈에 다시 만들지 않는다.

## 언제든지 줄
- 고른 날(`day`)에 배정된 시각 없는 상위 할 일을 담는다(`anytimeUiState`).
- 접힘 값은 `selectedDay`와 달리 기기에 저장한다. 날짜와 무관한 boolean 하나이고 `PlanRepository.observeAnytimeCollapsed`가 `core:datastore`의 `UserPreferencesDataSource`(`untangle_user`)를 감싼다.

## 수정 시트
- 블록이나 언제든지 카드를 누르면 `Intent.OpenTask(id)`이고, `PlanViewModel`이 `state.edit: PlanEditUiState?`로 시트를 쥐고 `PlanScreen`이 `EditTaskSheet`를 그린다. 열린 id를 화면이 따로 들지 않는다.
- `EditTaskSheet.kt`는 속성 카드를 뺀 나머지(헤더·제목·하위 할 일·메모·삭제·작업 시작)가 `feature:todo`의 `EditTodoSheet`의 의도된 사본이다(`feature ↛ feature`라 공유하지 않는다). 할 일 탭 시트(Figma `733:12338`)의 그 부분이 바뀌면 이 사본도 함께 고친다. 속성 카드는 Figma M-2~M-5(`1745:43652`)다: 날짜·시간·알림 줄, 구분선, 예상 소요시간(`core:ui`의 `DurationWheelPopup`), 실제 집중 시간 순이다. 일정 세 줄은 날짜 시트의 줄과 같은 컴포저블이다(`ScheduleRows.kt`의 `ScheduleRow`·`StartTimeRow`·`ReminderRow`). 높이와 알림 메뉴 위치는 표면마다 달라 `ScheduleRowSpec`(`DateSheetRowSpec`·`EditSheetRowSpec`)이 정한다. 날짜 줄을 누르면 수정 시트 위에 `DateSheet`가 뜨고 열림은 `dateSheetOpen`(`rememberSaveable(draft.id)`)이 쥔다. 날짜 글자는 입력 시트의 칩과 같은 `dayLabel`이다. 문자열 접두는 `plan_edit_*`이고, ViewModel이 쓰는 `plan_snackbar_reminder_past`가 따로 있다.
- `SavePlanEditUseCase`도 `SaveTodoEditUseCase`의 사본이다. 다른 점은 넷이다: 저장 직전 `getTaskDetail`로 다시 읽어 null이면 아무것도 쓰지 않고, 부모 완료는 방금 읽은 `plannedFor`로 `setDone`(상태 가드 전이)을 부르며, 새 하위 할 일의 `planned_for`는 부모의 날짜다(할 일 탭은 논리적 오늘). 날짜·시작 시각·알림은 origin에서 바뀐 칸만 초안 값으로, 나머지는 다시 읽은 행 값으로 `setSchedule` 한 번에 쓴다.
- `PlanRepository.getTaskDetail(id)`는 타임라인에 그려지는 부모만 돌려준다 — 지워짐·보관·하위 행·깨진 `planned_for`면 null이고 그러면 시트를 열지 않는다. `setSchedule`은 날짜·시작 시각·알림을 트랜잭션 하나로 쓰고 `edited_at`은 찍지 않는다. 새 알림이 지난 시각이면 알림만 null로 쓰고 false를 돌려준다(저장된 값과 같은 지난 알림은 그대로 둔다). 삭제는 soft delete다.
- 일정 초안 규칙은 `presentation/util/EditSchedule.kt`이고 `PlanViewModelTest`가 잠근다. 알림은 그 할 일의 `plannedFor` 날짜 위의 시작 시각 − 간격이다 — 오늘 위에 놓으면 다른 날 할 일의 알림이 오늘로 옮겨지거나 지난 시각이라 거부된다. 날짜나 시작 시각을 바꾸면 알림이 같은 간격으로 따라가고(`withSchedule`) 시작 시각을 지우면 알림도 지워진다. 시작 시각 없이 걸린 알림은 끄기만 되고 새로 걸 수 없으며(`withReminderBefore`), 시작 시각을 새로 정해도 남는다. 날짜 시트는 이 알림을 보여 주지 않아서, 거기서 "없음"을 골라도 지워지지 않는다(수정 시트의 알림 줄 ✕로 끈다). `withSchedule`은 날짜 시트가 넘긴 간격을 **옮기기 전** 간격과 비교한다 — 옮긴 뒤 간격과 비교하면 그 알림이 시작 시각을 얻는 순간 지워진다.
- 저장·삭제는 `NonCancellable`로 끝까지 마친다. 저장·쪼개기·작업 시작은 `commitEditAndClose`로 시트를 바로 닫고, 쪼개기·작업 시작의 이동은 쓰기가 끝난 뒤에 낸다 — 열린 `ModalBottomSheet`는 자체 window라 챗 오버레이 위를 덮고, 챗은 진입 때 제목을 한 번만 읽는다. 저장 직전 재확인에서 할 일이 사라졌으면(null) 이동하지 않는다.
- ViewModel은 Activity 범위라 엔트리가 pop돼도 `state.edit`이 남는다. `PlanRoute`가 컴포지션을 떠날 때 `Intent.CloseAdd`와 `Intent.CloseEdit`(확인 없이 초안 폐기)을 보내고 회전(`isChangingConfigurations`)에서는 보내지 않는다 — 안 닫으면 알림·위젯 탭이 엔트리를 pop한 뒤 이 탭을 다시 열 때 낡은 시트가 뜬다.
- 쪼개기는 `ChatRoute`(`is_sample`이면 `splitIntro = true`, `source`는 `detail_split`·`detail_split_more`), 작업 시작은 `TimerRoute`를 `SideEffect.Navigate`로 낸다.

## 블록 끌기
- 끄는 상태 `BlockDragState`(`presentation/component`)는 ViewModel이 아니라 `PlanRoute`가 `remember`로 쥐는 화면 상태다. ViewModel에는 놓을 때만 `Intent.DropTask(taskId, startTime)`가 가고 `dropTask`가 `placeTask`를 `Keep`·`Shift`·`Stamp`로 부른다. 끈 거리가 touchSlop 이내이거나 손가락이 타임라인 밖에서 떼면 놓기가 아니라 취소다(쓰지 않음). 놓기로 인정된 뒤에는 같은 분이어도 쓰기를 건너뛰지 않는다 — `droppedAt`이 찍혀야 칸 순서가 바뀐다. 알림이 지난 시각이라 지워져도(`isReminderDropped`) 여기서는 안내하지 않는다(#565).
- 놓은 자리 표시(`placedStartMinute`)는 반영될 때까지 남는다 — 먼저 지우면 블록이 원래 자리로 튄다. `DayTimeline`이 `observeDay` 재방출로 그 할 일의 시작 분이 놓은 분과 같아지거나 할 일이 사라지면 지우고, 날짜가 바뀌거나 `DayTimeline`이 사라질 때 `DisposableEffect`가 지운다. 쓰기 실패와 행 없음은 `SideEffect.DropFailed`로 오고 `PlanRoute`가 안내 없이 지운다.
- 제스처 `blockDragGesture`는 길게 누르기를 인정한 뒤 `PointerEventPass.Initial`에서 이벤트를 소비한다. 이유는 `BlockDragGesture.kt` 상단 주석에 있다.
- 들린 블록과 시각 라벨은 타임라인 안이 아니라 `PlanScreen` 최상위의 `BlockDragOverlay`에 그린다.
- 들 수 있는 블록은 `TimelineBlock.isDraggable`로 정한다 — 그 날짜에 계획된(`plannedFor == day`) 미완료 할 일이고, 전날에서 이어진 조각은 제외다. `PlanViewModelTest`가 잠근다.
- `dropStartMinute`는 시작을 15분 단위로 맞춰 00:00~23:45 안에 두고 끝은 막지 않는다. 자정을 넘는 끝은 다음 날 조각으로 그려지고, 들린 블록·점선 영역·놓은 자리 표시는 `TimelineBlock.drawnAt`이 그 날 타임라인처럼 자정에서 자른다. `BlockDropTest`가 잠근다(테스트 범위 예외는 `.claude/rules/code.md`).

## 계측
- 체크 성공 시 `task_status_changed`를 `source="plan"`으로 보낸다(`PlanAnalytics.kt`).
- 생성 성공 시 `task_created`를 `source="plan"`·`is_today`·`has_start_time`으로 보낸다. 두 키는 이 경로에만 실리고, `is_today`는 시트를 연 때가 아니라 저장 시점의 논리적 오늘과 비교한다.
- 수정 시트의 `task_detail_viewed`·`todo_edit_opened`·`task_edited`·`task_status_changed`(시트의 부모·하위 토글)도 `source="plan"`을 싣는다. 할 일 탭은 이 넷의 `source`가 비어 있다. `reminder_set`·`reminder_updated`·`reminder_cancelled`와 시트에서 더한 하위 할 일의 `task_created`(`source="manual"`, `logPlanSubtaskCreated`)는 할 일 탭과 같은 값이라 출처를 가를 수 없다. `is_sample`·`is_split` 같은 값은 id로 읽은 그 할 일에서 얻는다.
- 호출은 `PlanViewModel`이 쓰기를 부른 자리에서만 한다.

## Route·화면 상태
- 고른 날짜는 Activity 범위 ViewModel 메모리에만 두고 기기에 저장하지 않는다(제품 결정). 앱을 새로 시작하면 다시 오늘이다.
- 초기 스크롤은 레이아웃 전에 계산해 `ScrollState`의 초기값으로 준다 — 레이아웃 뒤에 `scrollTo`하면 첫 프레임이 0시에서 그려진 뒤 점프한다.
- 배치·날짜 줄·언제든지 줄(`anytime`)·스크롤 판정은 `PlanContract.State`의 파생 값이고 `PlanViewModelTest`가 잠근다. 컴포저블에 판정을 옮기지 않는다.

## 의존성
- `core:database`는 `TaskDao`를 읽고 쓰고 `TransactionRunner`로 쓰기를 묶으려고 선언한다. `core:datastore`는 언제든지 줄의 접힘 값 하나를 읽고 쓰려고 선언한다. 그 밖의 명시 선언은 `androidx.activity.compose`(`LocalActivity`)뿐이다.
- 금지: 다른 `feature:*`, `app`.
