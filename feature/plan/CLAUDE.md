# :feature:plan — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. `PlanRoute`(`core:navigation`)는 `TodoRoute` 위에 push되는 백스택 목적지이고, 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- `app → feature:plan` — **다른 feature 모듈을 모른다.** 다른 피처 화면으로는 NavKey로만 나가고, 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유하며 `feature:todo`의 타입에 기대지 않는다.
- 화면 계측(`screen_view plan`)은 app이 목적지 단위로 하고 이 모듈은 보내지 않는다.

## 여기 두는 것
- **public은 `planEntry(onNavigate, onShowSnackbar)` 하나**, 나머지는 전부 `internal`. 스낵바 호스트와 화면 이동(`onNavigate(NavKey)`)은 app이 소유하므로 피처에 두지 않고 콜백으로 받는다.
- **헤더(`PlanHeader`)의 + 는 입력 시트를 날짜 줄에서 고른 날짜(`selectedDay`)로 연다** — 오늘로 열면 다른 날을 보는 사용자에게 보이지 않는 곳에 할 일이 생긴다. ⋯ 메뉴는 "설정" 하나(`OpenSettings` → `Navigate(SettingsRoute)`)이고, 드롭다운은 `feature:todo` `HomeHeader`와 같은 치수의 private 사본이라(`feature ↛ feature`) 한쪽 모양을 바꾸면 다른 쪽도 맞춘다.
- **`PlanViewModel`은 `LocalActivity`를 owner로 받아 Activity 범위로 만든다** — 탭 전환이 `PlanRoute` 엔트리를 pop하므로 엔트리 범위 owner면 탭을 오갈 때마다 ViewModel이 새로 만들어져 화면 상태가 사라진다. 엔트리 범위로 되돌리지 않는다.
- 문자열 키 접두는 `plan_`.

## 데이터
- ViewModel은 `domain/repository/PlanRepository` 인터페이스만 본다. 구현 `PlanRepositoryImpl`(`data/repository`)이 하루 목록은 `TaskDao.observePlanDay` 한 스트림을 `toPlanTasks()`로 `PlanTask`에 옮기고, `data/di/PlanRepositoryModule`이 바인딩한다. 부모와 자식을 따로 관찰해 합치지 않는다. 스트림이 전날 배정 행도 싣고, 날짜로 거르는 일은 `placeBlocks`와 `anytimeUiState`가 한다. 스트림은 `created_at` 순이라 `toPlanTasks()`가 상위 할 일을 할 일 탭 순서로 정렬한다 — 정본은 `TaskDao.observeHome`·`TodoHomeUiState.toUiState`이고 feature 간 의존 금지라 복제했으니 한쪽을 바꾸면 같이 바꾼다.
- 날짜 줄의 점은 하루 목록과 다른 스트림이다. `observeDaysWithTasks`(`TaskDao.observeDaysWithParents`)가 이번 주 7일 가운데 상위 할 일(active·done, 완료만 있어도)이 있는 날짜만 낸다. 일주일치 행을 하루 목록 조회로 읽지 않는다.
- 화면을 그리려고 정하는 값은 domain에 두지 않는다. `PlanTask`는 블록 길이를 모르고 `estimatedMinutes`와 `subtaskMinutesSum`만 싣는다. 이 계산은 `presentation/util`에 모으고 파일을 역할로 나눈다: 블록 길이 `BlockMinutes.kt`(`blockMinutes`), 겹침 칸 배치 `BlockPlacement.kt`(`placeBlocks`), 분↔dp 좌표 `TimelineGeometry.kt`. 컴포저블(`PlanHeader`·`WeekStrip`·`DayTimeline`)은 `presentation/component`에 둔다.
- 체크는 `transitionStatusOfPlannedParent`로 쓴다. `status`·`completed_at`·`updated_at`만 바꾸고 `edited_at`은 그대로다. 날짜 인자는 화면의 `day`가 아니라 그 할 일의 `plannedFor`다 — 전날 행에 `day`를 넘기면 WHERE에 걸리지 않아 체크가 무시된다.
- 생성은 `PlanRepository.addTask` 한 번이다. `TransactionRunner` 안에서 `nextSortOrder`·`upsert`(`plannedFor`·`plannedTime`은 null로 넣는다) 뒤 `TaskDao.setPlannedDateTime`으로 날짜·시각을 쓴다 — 날짜·시각을 쓰는 길이 둘이 되면 한쪽이 날짜만 바꿔 옛 시각이 새 날짜와 함께 서버로 간다. 지난 `remindAt`은 null로 쓰고 `AddedPlanTask.isReminderRejected`로 거절을 돌려주며 할 일은 만든다(할 일 탭의 `setRemindAt` 검사와 별개다).
- `PlanTask.startTime`은 매퍼가 `planned_time`을 읽어 채운다.

## 입력 시트
- 입력 시트의 열림 상태와 날짜·시작 시각·소요시간 값은 `PlanContract.State.add`(`PlanAddUiState`)가 쥐고, 제목·메모 초안은 `PlanAddSheet` 안 `rememberSaveable`이 쥔다. 시트가 닫히면 제목·메모 초안이 사라지는 것이 의도라 State로 올리지 않는다.
- 저장 결과 문구(`ShowMessage`)는 시트를 닫은 뒤에 낸다 — 시트는 별도 window라 먼저 내면 app의 스낵바가 그 뒤에 깔린다.
- 날짜 칩은 입력 시트를 닫지 않고 그 위에 별도 `ModalBottomSheet` 창인 `DateSheet`를 띄운다. 열림은 `PlanAddSheet`의 `dateSheetOpen`(`rememberSaveable`)이 쥐고, 초안(`DateSheetDraft`, `presentation/util/`, `DateSheetDraft.Saver`)과 표시 월은 날짜 시트 안 `rememberSaveable`이 쥔다. 확정(✓·빠른 선택)만 `onScheduleConfirm` → `Intent.ConfirmAddSchedule(day, startTime)`으로 `State.add`에 반영되고, ✕·시트 밖은 아무것도 바꾸지 않는다.
- `DateSheet`는 `LocalDate`·`LocalTime`·`Int?`만 주고받는다 — 할 일 탭이 둘째 소비자가 되면 `core:ui`로 올릴 수 있어야 해서 이 모듈의 State 타입을 시그니처에 올리지 않는다. 알림 줄은 표시 전용이라 입력 시트는 알림 간격으로 `null`을 넘긴다. 초안 규칙은 ViewModel 밖에 있어 `DateSheetDraftTest`가 잠근다.
- 두 시트는 각자 창이라 키보드·포커스를 각자 안에서 다룬다. 날짜 시트가 닫히면 `pendingTitleFocus`가 입력 시트 창의 `isWindowFocused`를 기다린 뒤 제목 포커스와 키보드를 되돌린다.
- 날짜 원·숫자(`DayNumber`)·요일 라벨(`labelRes`)은 이번 주 줄과 달력이 `DayCircle.kt` 하나를 함께 쓰고, 시각 라벨은 `clockLabel` 하나다. 같은 것을 이 모듈에 다시 만들지 않는다.
- 헤더 ⋯·+ 버튼은 `core:designsystem`의 `UntangleHeaderActionButton`, 칩은 `core:ui`의 `AttributeChip`·`MemoToggleChip`·`EstimatePickerChip`이다. 같은 버튼·칩을 이 모듈에 다시 만들지 않는다.

## 언제든지 줄
- 고른 날(`day`)에 배정된 시각 없는 상위 할 일을 담는다(`anytimeUiState`).
- 접힘 값은 `selectedDay`와 달리 기기에 저장한다. 날짜와 무관한 boolean 하나이고 `PlanRepository.observeAnytimeCollapsed`가 `core:datastore`의 `UserPreferencesDataSource`(`untangle_user`)를 감싼다.

## 계측
- 체크 성공 시 `task_status_changed`를 `source="plan"`으로 보낸다(`PlanAnalytics.kt`).
- 생성 성공 시 `task_created`를 `source="plan"`·`is_today`·`has_start_time`으로 보낸다. 두 키는 이 경로에만 실리고, `is_today`는 시트를 연 때가 아니라 저장 시점의 논리적 오늘과 비교한다.

## Route·화면 상태
- 고른 날짜는 Activity 범위 ViewModel 메모리에만 두고 기기에 저장하지 않는다(제품 결정). 앱을 새로 시작하면 다시 오늘이다.
- 초기 스크롤은 레이아웃 전에 계산해 `ScrollState`의 초기값으로 준다 — 레이아웃 뒤에 `scrollTo`하면 첫 프레임이 0시에서 그려진 뒤 점프한다.
- 배치·날짜 줄·언제든지 줄(`anytime`)·스크롤 판정은 `PlanContract.State`의 파생 값이고 `PlanViewModelTest`가 잠근다. 컴포저블에 판정을 옮기지 않는다.

## 의존성
- `core:database`는 `TaskDao`를 읽고 쓰고 `TransactionRunner`로 쓰기를 묶으려고 선언한다. `core:datastore`는 언제든지 줄의 접힘 값 하나를 읽고 쓰려고 선언한다. 그 밖의 명시 선언은 `androidx.activity.compose`(`LocalActivity`)뿐이다.
- 금지: 다른 `feature:*`, `app`.
