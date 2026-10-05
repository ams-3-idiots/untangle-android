# :feature:plan — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. `PlanRoute`(`core:navigation`)는 `TodoRoute` 위에 push되는 백스택 목적지이고, 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- `app → feature:plan` — **다른 feature 모듈을 모른다.** 다른 피처 화면으로는 NavKey로만 나가고(쪼개기는 `ChatRoute`, 작업 시작은 `TimerRoute`), 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유하며 `feature:todo`의 타입에 기대지 않는다.
- 화면 계측(`screen_view plan`)은 app이 목적지 단위로 하고 이 모듈은 보내지 않는다.

## 여기 두는 것
- **public은 `planEntry(onNavigate, onShowSnackbar)` 하나**, 나머지는 전부 `internal`. 이동 함수와 스낵바 호스트는 app이 소유하므로 피처에 두지 않고 콜백으로 받는다.
- **`PlanViewModel`은 `LocalActivity`를 owner로 받아 Activity 범위로 만든다** — 탭 전환이 `PlanRoute` 엔트리를 pop하므로 엔트리 범위 owner면 탭을 오갈 때마다 ViewModel이 새로 만들어져 화면 상태가 사라진다. 엔트리 범위로 되돌리지 않는다.
- 문자열 키 접두는 `plan_`.

## 데이터
- ViewModel은 `domain/repository/PlanRepository` 인터페이스만 본다. 구현 `PlanRepositoryImpl`(`data/repository`)이 `TaskDao.observePlanDay` 한 스트림을 `toPlanTasks()`로 `PlanTask`에 옮기고, `data/di/PlanRepositoryModule`이 바인딩한다. 부모와 자식을 따로 관찰해 합치지 않는다. 스트림이 전날 배정 행도 싣고, 날짜로 거르는 일은 `placeBlocks`가 한다.
- 화면을 그리려고 정하는 값은 domain에 두지 않는다. `PlanTask`는 블록 길이를 모르고 `estimatedMinutes`와 `subtaskMinutesSum`만 싣는다. 이 계산은 `presentation/util`에 모으고 파일을 역할로 나눈다: 블록 길이 `BlockMinutes.kt`(`blockMinutes`), 겹침 칸 배치 `BlockPlacement.kt`(`placeBlocks`), 분↔dp 좌표 `TimelineGeometry.kt`. 컴포저블은 `presentation/component`에, Contract는 `presentation/contract/`에, UiState는 `presentation/contract/state/`에 둔다.
- 체크는 `transitionStatusOfPlannedParent`로 쓴다. `status`·`completed_at`·`updated_at`만 바꾸고 `edited_at`은 그대로다. 날짜 인자는 화면의 `day`가 아니라 그 할 일의 `plannedFor`다 — 전날 행에 `day`를 넘기면 WHERE에 걸리지 않아 체크가 무시된다.
- `PlanTask.startTime`은 `TaskEntity.plannedTime`(`HH:mm`, `planned_for` 날짜 위의 벽시계 시각)을 `LocalTime`으로 파싱한 값이다. 없거나 깨지면 null이고, 그 행은 남지만 블록은 그리지 않는다.

## 수정 시트
- 블록을 누르면 `Intent.OpenTask(id)`이고, `PlanViewModel`이 `state.edit: PlanEditUiState?`로 시트를 쥐고 `PlanScreen`이 `EditTaskSheet`를 그린다. 열린 id를 화면이 따로 들지 않는다.
- **`EditTaskSheet.kt`·`EditTaskWheelPopups.kt`는 `feature:todo`의 `EditTodoSheet`와 휠 팝업(`EstimateWheelPopup`·`ReminderWheelPopup`)의 의도된 사본이다**(`feature ↛ feature`라 공유하지 않는다). 할 일 탭 시트(Figma `733:12338`)가 바뀌면 이 사본도 함께 고친다. 문자열 접두는 `plan_edit_*`·`plan_wheel_*`이고, ViewModel이 쓰는 `plan_snackbar_reminder_past`가 따로 있다.
- `SavePlanEditUseCase`도 `SaveTodoEditUseCase`의 사본이다. 다른 점은 셋이다: 저장 직전 `getTaskDetail`로 다시 읽어 null이면 아무것도 쓰지 않고, 부모 완료는 방금 읽은 `plannedFor`로 `setDone`(상태 가드 전이)을 부르며, 새 하위 할 일의 `planned_for`는 부모의 날짜다(할 일 탭은 논리적 오늘).
- `PlanRepository.getTaskDetail(id)`는 타임라인에 그려지는 부모만 돌려준다 — 지워짐·보관·하위 행·깨진 `planned_for`면 null이고 그러면 시트를 열지 않는다. `setRemindAt`은 지난 시각이면 아무것도 쓰지 않고 false를 돌려준다. 삭제는 soft delete다.
- 알림 시각은 `draft.plannedFor.atWallClock(t)`다. 오늘 위에 놓으면 다른 날 할 일의 알림이 오늘로 옮겨지거나 지난 시각이라 거부된다.
- 저장·삭제는 `NonCancellable`로 끝까지 마친다. 저장·쪼개기·작업 시작은 `commitEditAndClose`로 시트를 바로 닫고, 쪼개기·작업 시작의 이동은 쓰기가 끝난 뒤에 낸다 — 열린 `ModalBottomSheet`는 자체 window라 챗 오버레이 위를 덮고, 챗은 진입 때 제목을 한 번만 읽는다. 저장 직전 재확인에서 할 일이 사라졌으면(null) 이동하지 않는다.
- ViewModel은 Activity 범위라 엔트리가 pop돼도 `state.edit`이 남는다. `PlanRoute`가 컴포지션을 떠날 때 `Intent.CloseEdit`(확인 없이 초안 폐기)를 보내고 회전(`isChangingConfigurations`)에서는 보내지 않는다 — 안 닫으면 알림·위젯 탭이 엔트리를 pop한 뒤 이 탭을 다시 열 때 낡은 시트가 뜬다.
- 쪼개기는 `ChatRoute`(`is_sample`이면 `splitIntro = true`, `source`는 `detail_split`·`detail_split_more`), 작업 시작은 `TimerRoute`를 `SideEffect.Navigate`로 낸다.

## 계측
- 호출은 `PlanViewModel`이 쓰기를 부른 자리에서만 하고 함수는 `PlanAnalytics.kt`의 `logPlan*`이다.
- `task_detail_viewed`·`todo_edit_opened`·`task_edited`·`task_status_changed`(블록 체크와 시트의 부모·하위 토글)는 `source="plan"`을 싣는다. 할 일 탭은 이 넷의 `source`가 비어 있다. `reminder_set`·`reminder_updated`·`reminder_cancelled`와 `task_created`(`source="manual"`)는 할 일 탭과 같은 값이라 출처를 가를 수 없다. `is_sample`·`is_split` 같은 값은 id로 읽은 그 할 일에서 얻는다.

## Route·스크롤
- `PlanRoute`는 resume마다 `Resumed`를 보내 논리적 오늘을 다시 계산하고, `ShowMessage`를 `onShowSnackbar`로, `Navigate`를 `onNavigate`로 넘긴다.
- 스크롤 위치는 ViewModel이 `savedScrollPx`로 쥔다. `DayTimeline`(`presentation/component/`)은 `savedScrollPx == null`이면 `BoxWithConstraints`의 뷰포트 높이로 지금 시각 선이 위쪽 1/3에 오는 위치를 계산해 `ScrollState`의 초기값으로 쓴다 — 레이아웃 뒤에 `scrollTo`하면 첫 프레임이 0시에서 그려진 뒤 점프한다. 떠날 때 `onDispose`에서 늘 `SaveScroll`을 보낸다.
- 지금 시각 선은 RESUMED 동안만 분마다 갱신하고, RESUMED에 들어올 때 시각을 다시 읽는다. 갱신된 날짜가 `state.day`와 달라지면 `DayTimeline`이 `Intent.Resumed`를 보내 새 하루를 읽는다 — 화면을 켠 채 자정을 넘기면 RESUMED가 다시 오지 않는다.
- 배치·좌표 판정은 `PlanContract.State.blocks` 파생 값이고 `PlanViewModelTest`가 잠근다. 컴포저블에 판정을 옮기지 않는다.

## 의존성
- `core:database`는 `TaskDao`를 읽고 쓰려고 선언한다. 그 밖의 명시 선언은 `androidx.activity.compose`(`LocalActivity`)뿐이다.
- 금지: 다른 `feature:*`, `app`.
