---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "타이머 화면 컴포넌트 4종 구현"
dispatched_at: "2026-09-16T09:51:49.779Z"
ended_at: "2026-09-16T09:56:53.728Z"
calls: 21
base_commit: "2970fb90c9f3221ac780eee099fb5fa0e7abfa8c"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/4aea312f-cb7b-4a67-93d1-7ad51fd546c1/subagents/agent-a1ba86921794dc7fa.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer-ui`입니다(격리 워크트리, 브랜치 `beom84/issue-405`). 이 경로에서만 작업하고 다른 워크트리는 건드리지 마세요.

이슈 #405(집중 타이머 준비·진행·완료·휴식 화면)의 **재사용 컴포저블 4개와 designsystem 파라미터 1건**을 구현해 주세요. 화면 조립과 문자열 리소스는 다른 에이전트가 담당하므로 **아래에 지정한 파일만** 수정하고, 문자열 리소스는 만들지 마세요(사용자에게 보이는 문구는 전부 파라미터로 받습니다).

## 담당 파일 (이 목록 밖의 파일은 읽기만)
1. `core/designsystem/src/main/kotlin/com/untangle/core/designsystem/component/UntangleWheelPicker.kt` — 파라미터 1개 추가
2. `feature/timer/src/main/kotlin/com/untangle/feature/timer/presentation/component/TimerRing.kt` — 신규
3. `.../presentation/component/TimerControls.kt` — 신규
4. `.../presentation/component/TimerSubtaskList.kt` — 신규
5. `.../presentation/component/TimerMinuteWheel.kt` — 신규

## 1. UntangleWheelPicker — 항목 높이 파라미터
현재 항목 높이가 `private val WHEEL_ITEM_HEIGHT = 32.dp`로 고정돼 있어 24sp 글자가 들어가는 타이머 휠에 맞지 않습니다. `itemHeight: Dp = WHEEL_ITEM_HEIGHT` 파라미터를 추가하고 내부에서 그 값을 쓰도록 바꿔 주세요. 기존 소비자(`EstimateWheelPopup`·`ReminderWheelPopup`)는 기본값으로 지금과 똑같이 동작해야 하고, 공개된 `UntangleWheelItemHeight`는 그대로 둡니다.

## 2. TimerRing — 원형 진행 링
```kotlin
@Composable
internal fun TimerRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
)
```
- `progress`는 **경과 비율**(0f..1f)입니다. 12시 방향에서 시작해 시계방향으로 그립니다(`startAngle = -90f`, `sweepAngle = 360f * progress`).
- 지름 290dp, 선 두께 8dp, 트랙 색은 `UntangleTheme.colors.label.disable`, 진행 호 색은 `color` 파라미터입니다.
- `Canvas`에 `drawArc(useCenter = false, style = Stroke(...))`로 그리고 선 끝은 잘린 모양(`StrokeCap.Butt`)입니다. 링 안쪽 가운데에 `content`를 놓습니다.
- `progress`를 0f..1f로 가둬 주세요(경과가 1을 넘는 순간이 있습니다).

## 3. TimerControls — 진행·정지 상태의 두 버튼
```kotlin
@Composable
internal fun TimerControls(
    paused: Boolean,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    toggleLabel: String,
    resetLabel: String,
    modifier: Modifier = Modifier,
)
```
- `Row`, 두 버튼 사이 간격은 `dimens.space7`(28dp), 세로 가운데 정렬입니다.
- **주 버튼**: 76dp 원, 배경 `colors.primary.strong`. 안쪽 28dp 영역에 도형을 흰색(`colors.staticWhite`)으로 그립니다.
  - `paused == false`(진행 중)면 일시정지 도형: 28dp 영역 기준 7×22dp 세로 바 두 개, 모서리 반지름 2.5dp, 좌측 바의 x는 5dp, 우측 바의 x는 16dp, 둘 다 y는 3dp.
  - `paused == true`(정지 중)면 재생 삼각형: 28dp 영역 기준 세 점 (7, 3.5)·(25, 14)·(7, 24.5)를 이은 `Path`를 채우고, 같은 색으로 `Stroke(width = 3dp, join = StrokeJoin.Round, cap = StrokeCap.Round)`를 한 번 더 그려 모서리를 둥글립니다. 이 좌표와 두께는 Figma 벡터에서 그대로 가져온 값이니 임의로 바꾸지 마세요.
  - 접근성 라벨은 `toggleLabel`입니다.
- **초기화 버튼**: 60dp 원, 배경 없음, 테두리 1.5dp `colors.label.assistive`. 안에 20dp 정사각을 모서리 4dp로 둥글려 `colors.label.neutral`로 채웁니다. 접근성 라벨은 `resetLabel`입니다.
- 두 버튼 모두 눌림 효과는 designsystem의 `pressScaleClickable`을 재사용하세요.

## 4. TimerSubtaskList — 헤더와 하위 작업 카드 목록
```kotlin
@Composable
internal fun TimerSubtaskList(
    header: String,
    count: String,
    subtasks: List<TimerSubtask>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
)
```
- `TimerSubtask`는 같은 모듈의 `domain/model/TimerTask.kt`에 있습니다(`id`·`title`·`isDone`).
- 헤더 `Row`: 좌측에 `header`(`typography.subtitle2`, `colors.label.strong`), 우측에 `count`(`typography.caption1`, `colors.label.neutral`), `Arrangement.SpaceBetween`.
- 헤더와 목록 사이 간격은 `dimens.space2`. 목록은 **`LazyColumn`**입니다 — 부모가 `modifier`로 높이를 정해 목록만 스크롤하게 하므로, 목록 자체가 남은 공간을 채우도록 두세요.
- 카드 한 행: 높이 44dp, 모양 `shapes.lg`, 배경 `colors.background.basic`, 좌우 안쪽 여백 `dimens.space4`, 제목과 체크박스 사이 `dimens.space3`.
  - 제목은 `typography.body4`, `weight(1f)`. 미완료면 색 `colors.label.normal`, 완료면 `colors.label.alternative` + `TextDecoration.LineThrough`.
  - 체크박스는 designsystem의 `UntangleCheckbox(checked = ..., onToggle = ..., size = 24.dp)`이며 **행의 오른쪽 끝**에 둡니다(이 화면은 체크가 우측입니다 — `core:ui`의 `UntangleCheckRow`는 좌측이라 쓰지 않습니다).
  - 행 사이 간격 `dimens.space2`.

## 5. TimerMinuteWheel — 링 안에서 열리는 분 단위 휠
```kotlin
@Composable
internal fun TimerMinuteWheel(
    minutes: Int,
    onSelect: (Int) -> Unit,
    unitLabel: String,
    modifier: Modifier = Modifier,
)
```
- 5분부터 180분까지 1분 단위입니다. `UntangleWheelPicker<Int>`를 `itemHeight = 40.dp`, `showHighlight = false`로 쓰고 높이는 200dp(다섯 칸)로 둡니다.
- 선택 띠는 **부모가 하나로 그립니다**: 168×40dp `Box`를 가운데 정렬로 깔고 모양 `shapes.sm`, 색 `colors.label.disable`. (`feature/todo`의 `EstimateWheelPopup`이 같은 방식이니 참고하세요.)
- 항목 글자는 `typography.title1`이며 선택된 값은 `colors.label.strong`, 나머지는 `colors.label.assistive`입니다.
- `unitLabel`("분")은 스크롤되지 않고 선택 띠 위 가운데에서 오른쪽으로 20dp 옮긴 자리에 고정합니다(`typography.title2`, `colors.label.strong`).

## 반드시 지킬 규율
- **토큰만 쓴다.** 원시 hex 색과 `.sp` 리터럴을 쓰지 마세요. 위에 적지 않은 치수(링 지름·도형 좌표처럼 디자인이 정한 값)는 그 파일 안의 `private val`로 이름을 붙여 둡니다.
- **가시성은 `internal`**(designsystem 파라미터 추가는 기존 공개 API를 유지).
- **주석은 현재형 제약과 근거만** 남깁니다. 변경 서사("기존에는 ~"·"#405에서 추가")와 코드가 이미 말하는 내용의 중복을 쓰지 마세요. `internal` 심볼의 서술형 KDoc은 삭제가 기본이며, 코드만으로 복원할 수 없고 다음 편집자가 틀리기 쉬운 사실만 한두 줄로 남깁니다.
- **Preview는 만들지 않습니다**(이 저장소는 화면을 에뮬레이터로 검증합니다).
- **빌드와 커밋을 실행하지 마세요.** 컴파일 검증과 커밋은 통합 담당이 한 번에 합니다.
- 문자열 리소스 파일(`strings.xml`)을 건드리지 마세요.

작업이 끝나면 만든 파일 목록과 각 컴포저블의 최종 시그니처, 그리고 디자인 값을 토큰으로 바꿀 때 근사한 지점(예: Figma 16dp 모서리를 `shapes.lg` 15dp로 맞춘 것)을 한국어로 보고해 주세요.
