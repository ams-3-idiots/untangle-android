# :feature:plan — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. `PlanRoute`(`core:navigation`)는 `TodoRoute` 위에 push되는 백스택 목적지이고, 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- `app → feature:plan` — **다른 feature 모듈을 모른다.** 다른 피처 화면으로는 NavKey로만 나가고, 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유하며 `feature:todo`의 타입에 기대지 않는다.
- 화면 계측(`screen_view plan`)은 app이 목적지 단위로 하고 이 모듈은 보내지 않는다.

## 여기 두는 것
- **public은 `planEntry(onNavigate, onShowSnackbar)` 하나**, 나머지는 전부 `internal`. 스낵바 호스트와 화면 이동(`onNavigate(NavKey)`)은 app이 소유하므로 피처에 두지 않고 콜백으로 받는다.
- **헤더(`PlanHeader`)에는 + 버튼이 없다** — + 가 오늘의 시각 없는 할 일을 만들면 다른 날을 보는 사용자에게 보이지 않는 곳에 생긴다. ⋯ 메뉴는 "설정" 하나(`OpenSettings` → `Navigate(SettingsRoute)`)다. ⋯ 버튼·메뉴는 `feature:todo` `HomeHeader`와 같은 치수의 private 사본이라(`feature ↛ feature`) 한쪽 모양을 바꾸면 다른 쪽도 맞춘다.
- **`PlanViewModel`은 `LocalActivity`를 owner로 받아 Activity 범위로 만든다** — 탭 전환이 `PlanRoute` 엔트리를 pop하므로 엔트리 범위 owner면 탭을 오갈 때마다 ViewModel이 새로 만들어져 화면 상태가 사라진다. 엔트리 범위로 되돌리지 않는다.
- 문자열 키 접두는 `plan_`.

## 데이터
- ViewModel은 `domain/repository/PlanRepository` 인터페이스만 본다. 구현 `PlanRepositoryImpl`(`data/repository`)이 하루 목록은 `TaskDao.observePlanDay` 한 스트림을 `toPlanTasks()`로 `PlanTask`에 옮기고, `data/di/PlanRepositoryModule`이 바인딩한다. 부모와 자식을 따로 관찰해 합치지 않는다. 스트림이 전날 배정 행도 싣고, 날짜로 거르는 일은 `placeBlocks`가 한다.
- 날짜 줄의 점은 하루 목록과 다른 스트림이다. `observeDaysWithTasks`(`TaskDao.observeDaysWithParents`)가 이번 주 7일 가운데 상위 할 일(active·done, 완료만 있어도)이 있는 날짜만 낸다. 일주일치 행을 하루 목록 조회로 읽지 않는다.
- 화면을 그리려고 정하는 값은 domain에 두지 않는다. `PlanTask`는 블록 길이를 모르고 `estimatedMinutes`와 `subtaskMinutesSum`만 싣는다. 이 계산은 `presentation/util`에 모으고 파일을 역할로 나눈다: 블록 길이 `BlockMinutes.kt`(`blockMinutes`), 겹침 칸 배치 `BlockPlacement.kt`(`placeBlocks`), 분↔dp 좌표 `TimelineGeometry.kt`. 컴포저블(`PlanHeader`·`WeekStrip`·`DayTimeline`)은 `presentation/component`에 둔다.
- 체크는 `transitionStatusOfPlannedParent`로 쓴다. `status`·`completed_at`·`updated_at`만 바꾸고 `edited_at`은 그대로다. 날짜 인자는 화면의 `day`가 아니라 그 할 일의 `plannedFor`다 — 전날 행에 `day`를 넘기면 WHERE에 걸리지 않아 체크가 무시된다.
- `PlanTask.startTime`은 `tasks`에 시작 시각 칸이 생기기 전까지 매퍼가 늘 null을 넣는다. 그동안 실제 화면에는 블록이 보이지 않는다.

## 계측
- 체크 성공 시 `task_status_changed`를 `source="plan"`으로 보낸다(`PlanAnalytics.kt`).

## Route·화면 상태
- `PlanRoute`는 resume마다 `Resumed`를 보내 논리적 오늘(`today`)을 다시 계산하고, `ShowMessage`를 `onShowSnackbar`로, `Navigate`를 `onNavigate`로 넘긴다.
- `State`의 날짜는 셋이다. `today`는 논리적 오늘이고 날짜 줄(`weekDays`, `today`가 속한 주의 월~일)을 정하며 `Resumed`가 바꾸는 것은 이것뿐이다. `selectedDay`는 날짜를 누르는 즉시 바뀌고, `day`는 `tasks`가 속한 날이라 DB 방출이 올 때 `tasks`와 함께 바뀐다. 고른 날짜는 Activity 범위 ViewModel 메모리에만 있고 저장하지 않으므로 앱을 새로 시작하면 다시 오늘이다.
- 스크롤은 ViewModel이 `savedScroll`(`SavedScroll(day, px)`)로 쥔다. `ScrollSaved`는 날짜를 따지지 않고 저장하고, `restoredScrollPx`가 `savedScroll.day == day`일 때만 값을 내며, `DaySelected`가 `savedScroll`을 지운다.
- `DayTimeline`은 `key(state.day)`로 날짜마다 `ScrollState`를 새로 만든다. 초기값은 `restoredScrollPx ?: scrollTarget`을 `BoxWithConstraints`의 뷰포트 높이로 px에 옮긴 값이다 — 레이아웃 뒤에 `scrollTo`하면 첫 프레임이 0시에서 그려진 뒤 점프한다. `scrollTarget`은 `day`가 오늘이면 지금 선이 뷰포트 위쪽 1/3이고, 다른 날이면 첫 블록 시작 분, 블록이 없으면 오전 9시가 위 패딩 아래에 온다. 떠날 때 `onDispose`에서 늘 `SaveScroll(day, px)`를 보낸다.
- 지금 시각 선(`nowMinute`)은 `day`가 오늘일 때만 그리고, RESUMED 동안만 분마다 갱신하며 RESUMED에 들어올 때 시각을 다시 읽는다. 갱신된 날짜가 `state.today`와 달라지면 `DayTimeline`이 `Intent.Resumed`를 보낸다 — 화면을 켠 채 자정을 넘기면 RESUMED가 다시 오지 않고, 고른 날 `state.day`는 오늘이 아닐 수 있어 비교 대상이 아니다.
- 배치·좌표·날짜 줄·스크롤 판정은 `PlanContract.State`의 파생 값(`blocks`·`weekDays`·`restoredScrollPx`·`scrollTarget`·`nowMinute`)이고 `PlanViewModelTest`가 잠근다. 컴포저블에 판정을 옮기지 않는다.

## 의존성
- `core:database`는 `TaskDao`를 읽고 쓰려고 선언한다. 그 밖의 명시 선언은 `androidx.activity.compose`(`LocalActivity`)뿐이다.
- 금지: 다른 `feature:*`, `app`.
