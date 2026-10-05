# :feature:plan — 계획 탭 vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 하단 바의 **계획 탭 화면**. `PlanRoute`(`core:navigation`)는 `TodoRoute` 위에 push되는 백스택 목적지이고, 하단 바와 탭 전환 배선은 app 소관이다(`app/CLAUDE.md`).
- `app → feature:plan` — **다른 feature 모듈을 모른다.** 다른 피처 화면으로는 NavKey로만 나가고, 할 일 데이터는 `core:database`를 직접 읽는다. 도메인 모델은 이 모듈이 소유하며 `feature:todo`의 타입에 기대지 않는다.
- 화면 계측(`screen_view plan`)은 app이 목적지 단위로 하고 이 모듈은 보내지 않는다.

## 여기 두는 것
- **public은 `planEntry(onShowSnackbar, editSheet)` 하나**, 나머지는 전부 `internal`. 스낵바 호스트는 app이 소유하므로 피처에 두지 않고 콜백으로 받는다.
- **`editSheet`는 app이 채우는 수정 시트 슬롯**이다 — plan은 누른 블록의 id만 넘기고 `feature:todo`를 모른다. 열린 id는 `PlanRoute`가 `rememberSaveable`로 들고, 슬롯은 열린 id가 없을 때(`todoId == null`)도 늘 호출한다. 시트가 닫힌 뒤 도착하는 스낵바를 슬롯 쪽 호스트가 받아야 해서다.
- **`PlanViewModel`은 `LocalActivity`를 owner로 받아 Activity 범위로 만든다** — 탭 전환이 `PlanRoute` 엔트리를 pop하므로 엔트리 범위 owner면 탭을 오갈 때마다 ViewModel이 새로 만들어져 화면 상태가 사라진다. 엔트리 범위로 되돌리지 않는다.
- 문자열 키 접두는 `plan_`.

## 데이터
- ViewModel은 `domain/repository/PlanRepository` 인터페이스만 본다. 구현 `PlanRepositoryImpl`(`data/repository`)이 `TaskDao.observePlanDay` 한 스트림을 `toPlanTasks()`로 `PlanTask`에 옮기고, `data/di/PlanRepositoryModule`이 바인딩한다. 부모와 자식을 따로 관찰해 합치지 않는다. 스트림이 전날 배정 행도 싣고, 날짜로 거르는 일은 `placeBlocks`가 한다.
- 화면을 그리려고 정하는 값은 domain에 두지 않는다. `PlanTask`는 블록 길이를 모르고 `estimatedMinutes`와 `subtaskMinutesSum`만 싣는다. 이 계산은 `presentation/util`에 모으고 파일을 역할로 나눈다: 블록 길이 `BlockMinutes.kt`(`blockMinutes`), 겹침 칸 배치 `BlockPlacement.kt`(`placeBlocks`), 분↔dp 좌표 `TimelineGeometry.kt`. 컴포저블은 `presentation/component`에 둔다.
- 체크는 `transitionStatusOfPlannedParent`로 쓴다. `status`·`completed_at`·`updated_at`만 바꾸고 `edited_at`은 그대로다. 날짜 인자는 화면의 `day`가 아니라 그 할 일의 `plannedFor`다 — 전날 행에 `day`를 넘기면 WHERE에 걸리지 않아 체크가 무시된다.
- `PlanTask.startTime`은 `TaskEntity.plannedTime`(`HH:mm`, `planned_for` 날짜 위의 벽시계 시각)을 `LocalTime`으로 파싱한 값이다. 없거나 깨지면 null이고, 그 행은 남지만 블록은 그리지 않는다.

## 계측
- 체크 성공 시 `task_status_changed`를 `source="plan"`으로 보낸다(`PlanAnalytics.kt`).

## Route·스크롤
- `PlanRoute`는 resume마다 `Resumed`를 보내 논리적 오늘을 다시 계산하고, `ShowMessage`를 `onShowSnackbar`로 넘긴다.
- 스크롤 위치는 ViewModel이 `savedScrollPx`로 쥔다. `DayTimeline`(`presentation/component/`)은 `savedScrollPx == null`이면 `BoxWithConstraints`의 뷰포트 높이로 지금 시각 선이 위쪽 1/3에 오는 위치를 계산해 `ScrollState`의 초기값으로 쓴다 — 레이아웃 뒤에 `scrollTo`하면 첫 프레임이 0시에서 그려진 뒤 점프한다. 떠날 때 `onDispose`에서 늘 `SaveScroll`을 보낸다.
- 지금 시각 선은 RESUMED 동안만 분마다 갱신하고, RESUMED에 들어올 때 시각을 다시 읽는다. 갱신된 날짜가 `state.day`와 달라지면 `DayTimeline`이 `Intent.Resumed`를 보내 새 하루를 읽는다 — 화면을 켠 채 자정을 넘기면 RESUMED가 다시 오지 않는다.
- 배치·좌표 판정은 `PlanContract.State.blocks` 파생 값이고 `PlanViewModelTest`가 잠근다. 컴포저블에 판정을 옮기지 않는다.

## 의존성
- `core:database`는 `TaskDao`를 읽고 쓰려고 선언한다. 그 밖의 명시 선언은 `androidx.activity.compose`(`LocalActivity`)뿐이다.
- 금지: 다른 `feature:*`, `app`.
