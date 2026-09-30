---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "타이머 5상태 화면 조립"
dispatched_at: "2026-09-16T09:53:03.028Z"
ended_at: "2026-09-16T10:06:56.519Z"
calls: 34
base_commit: "2970fb90c9f3221ac780eee099fb5fa0e7abfa8c"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/4aea312f-cb7b-4a67-93d1-7ad51fd546c1/subagents/agent-ad0b3c06b5030caa7.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer-ui`입니다(격리 워크트리, 브랜치 `beom84/issue-405`). 이 경로에서만 작업하고 다른 워크트리는 건드리지 마세요.

이슈 #405(집중 타이머 준비·진행·완료·휴식 화면)의 **화면 조립·Contract·문자열**을 구현해 주세요. 재사용 컴포저블 4개는 다른 에이전트가 같은 시간에 만들고 있으니, **아래 시그니처를 그대로 호출**하고 그 파일들은 만들지 마세요.

## 담당 파일 (이 목록 밖의 파일은 읽기만, 특히 `presentation/component/`는 건드리지 않습니다)
1. `feature/timer/src/main/kotlin/com/untangle/feature/timer/presentation/TimerScreen.kt` — 통째로 다시 씁니다(현재는 상태 전이 확인용 최소 배선이고 파일 안 TODO가 그렇게 지시합니다)
2. `.../presentation/TimerContract.kt` — 필요한 만큼만 수정
3. `.../presentation/TimerViewModel.kt` — 필요한 만큼만 수정
4. `feature/timer/src/main/res/values/strings.xml`
5. `feature/timer/src/test/kotlin/com/untangle/feature/timer/presentation/TimerViewModelTest.kt` — 검증 항목이 ViewModel 층에서 가능하면 보강

## 다른 에이전트가 만드는 컴포저블 (그대로 호출)
```kotlin
// presentation/component/TimerRing.kt — progress는 경과 비율 0f..1f, 12시에서 시계방향
@Composable internal fun TimerRing(progress: Float, color: Color, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit)

// presentation/component/TimerControls.kt — paused=false면 일시정지 도형, true면 재생 도형
@Composable internal fun TimerControls(paused: Boolean, onToggle: () -> Unit, onReset: () -> Unit, toggleLabel: String, resetLabel: String, modifier: Modifier = Modifier)

// presentation/component/TimerSubtaskList.kt — 헤더 + LazyColumn, 체크박스는 행 우측
@Composable internal fun TimerSubtaskList(header: String, count: String, subtasks: List<TimerSubtask>, onToggle: (String) -> Unit, modifier: Modifier = Modifier)

// presentation/component/TimerMinuteWheel.kt — 5..180분, 높이 200dp
@Composable internal fun TimerMinuteWheel(minutes: Int, onSelect: (Int) -> Unit, unitLabel: String, modifier: Modifier = Modifier)
```

## 다섯 상태의 화면 (Figma 정본 값)
화면 배경은 `colors.background.gray`, 좌우 여백은 24dp, 상단은 `statusBarsPadding()`입니다. 아래 세로 간격은 Figma 402×874 기준이며, `Column`과 `Spacer`로 옮기되 작은 화면에서 깨지지 않게 하세요 — **링과 버튼은 고정하고 하위 작업 목록만 남은 공간에서 스크롤**합니다(`TimerSubtaskList`에 `weight(1f)`를 주세요).

### 공통 (준비·진행·정지·휴식)
- 좌상단 **닫기 버튼**: 44dp 원, 배경 `colors.background.basic`, 안에 `UntangleIcons.X` 20dp. 상단 여백 16dp, 좌측 20dp. 눌렀을 때의 동작은 **모든 상태에서 세션을 버리고 화면을 닫는다**(#400 U4 확정) — 이미 있는 `Intent.EndSession`이 정확히 그 동작이므로 재사용하고, 세션이 없는 준비 상태에서도 그대로 보냅니다.
- **할 일 제목**: `typography.title2`, `colors.label.strong`, 가운데 정렬. 닫기 버튼 아래 17dp.
- **부제**: `typography.caption2`, `colors.label.neutral`, 가운데 정렬, 제목 아래 2dp.
  - 준비 상태: "지금 시작하면 오후 3:03에 끝나요" 꼴 — 지금 시각에 고른 분을 더한 시각입니다.
  - 진행·정지 상태: "오후 2:38 → 오후 3:03" 꼴 — 세션 시작 시각과 끝날 시각입니다.
  - 휴식 상태에는 부제가 없습니다.
- **링**: 부제 아래 16dp. `TimerRing(progress = 경과 비율, color = ...)`.
  - 진행 중 `colors.primary.strong` · 정지 중 `colors.primary.light` · 휴식 `colors.priorityLow.strong` · 준비 상태는 경과가 0이라 호가 보이지 않습니다.
- **남은 시간**: 링 가운데. 48sp Medium이라 토큰에 맞는 슬롯이 없으니 `typography.display1.copy(fontWeight = FontWeight.Medium, fontSize = 48.sp, lineHeight = 58.sp)`를 그 파일의 `private val`로 두고 쓰세요(폰트 패밀리·자간은 토큰에서 물려받습니다). 색 `colors.label.strong`.
- **숫자 아래 문구는 정지 상태에서만** 보입니다("일시 정지됨", `typography.caption1`, `colors.label.neutral`, 숫자 아래 4dp). 진행 중에 같은 자리에 문구를 두지 마세요(#405 R5).
- **버튼 구획**: 링 아래 30dp.
- **하위 작업**: 버튼 아래 34dp에 `TimerSubtaskList(header, count = "2 / 6" 꼴, ...)`. 준비·진행·정지 세 상태에만 보이고 **완료와 휴식 상태에서는 감춥니다**(휴식은 Figma 08 화면을 따릅니다 — 사용자 확정).

### 준비 상태에만 있는 것
- 우상단 **완료 버튼**: 64×40dp 알약, 배경 `colors.background.lightViolet`, 글자 `typography.subtitle2` + `colors.primary.strong`, 문구는 "완료". 누르면 `Intent.CompleteTask`(할 일을 완료로 쓰고 화면을 닫습니다). 기존 `UntangleButton`이나 `UntangleChip`의 스타일 중 이 색·크기와 맞는 조합이 있으면 재사용하고, 없으면 이 파일 안 `private` 컴포저블로 그리세요.
- **모드 선택(포모/스톱워치) 세그먼트는 그리지 않습니다** — 스톱워치는 이 배포 단위의 목표가 아니어서(#400 "목표가 아닌 것") 고를 것이 하나뿐입니다.
- **시작 버튼**: 160×56dp 알약, `colors.primary.strong`. `UntangleButton(text, onClick, size = UntangleButtonSize.Large)` + `Modifier.width(160.dp)`로 재사용하세요.
- **링 가운데 숫자를 누르면 그 자리가 휠로 바뀝니다**(#405 D8). 열림 여부는 화면 로컬 상태(`remember`)로 충분합니다 — 프로세스 죽음을 넘겨 지킬 값이 아닙니다. 준비 상태를 벗어나면 닫습니다. 휠에서 고른 값은 `Intent.PickDuration`으로 보냅니다.
- **휠의 처음 값은 언제나 25분**입니다(#400 U10 확정) — 지금 `State.durationMinutes` 기본값이 이미 25이니 그대로 둡니다.

### 진행·정지 상태
- `TimerControls(paused = 정지 여부, onToggle = Pause 또는 Resume, onReset = BackToReady, ...)`.
- 우상단 완료 버튼은 감춥니다(#405 R5).

### 완료 상태 (Figma 07)
하위 작업 목록과 링이 없는 다른 구성입니다.
- 좌상단 닫기 버튼은 그대로, 그 줄 가운데에 "포모 완료"(`typography.caption1`, `colors.label.neutral`).
- 160dp 원 후광: 배경 `colors.background.lightViolet`, 안에 `UntangleIcons.Check` 72dp를 `colors.primary.strong`으로. 상단에서 174dp 자리입니다.
- 제목 "25분 집중을 마쳤어요" 꼴: `typography.title1`, `colors.label.strong`. 분은 세션이 들고 있는 `plannedMillis`에서 옵니다.
- 질문 "발표 자료 만들기도 완료했나요?" 꼴: `typography.body2`, `colors.label.neutral`. 제목 아래 8dp.
- 버튼 네 개(`UntangleButton`은 알약 모양으로 고정돼 있어 이 구획에는 맞지 않습니다 — 모서리 20dp가 필요하므로 이 파일 안 `private` 컴포저블 하나로 세 가지 모양을 그리세요):
  1. "할 일 완료" — 좌우 가득, 높이 54dp, 모양 `shapes.card`, 배경 `colors.primary.strong`, 글자 `typography.button1` + `colors.staticWhite` → `Intent.CompleteTask`
  2. "추가 집중"과 "5분 휴식" — 한 줄에 반씩(사이 12dp), 높이 52dp, 모양 `shapes.card`, 배경 `colors.background.basic`, 테두리 1dp `colors.label.disable`, 글자 `typography.button1` + `colors.label.neutral` → 각각 `Intent.BackToReady`, `Intent.StartBreak`
  3. "완료하지 않고 끝내기" — 글자만, 높이 48dp, `typography.label1` + `colors.label.neutral` → `Intent.EndSession`

### 휴식 상태 (Figma 08)
- 제목 자리에 "잠깐 쉬어가요"(`typography.title2`, `colors.label.strong`), 부제 없음.
- 링 색만 초록으로 바꾸고 지름·숫자 크기·배치는 그대로 둡니다(#405 D9).
- 버튼은 "휴식 끝내기" 하나입니다: 160×56dp 알약, 배경 `colors.background.basic`, 테두리 1.5dp `colors.label.assistive`, 글자 `typography.button1` + `colors.label.normal` → `Intent.BackToReady`. `UntangleButton`의 `Outlined` 스타일이 이 색과 맞으면 재사용하고, 다르면 준비 상태의 시작 버튼과 같은 자리·크기로 직접 그리세요.

## 함께 해야 하는 일
- **남은 시간 표시**: 이미 `service/formatRemaining`이 `MM:SS`로 그리고 있습니다. 100분을 넘어도 분만 쓰는 것이 확정(#400 U7)이라 그대로 씁니다.
- **부제의 시각 포맷**("오후 3:03"): `core:common`에 시각을 벽시계 문구로 만드는 유틸이 이미 있는지 먼저 확인해 재사용하고, 없으면 presentation에서 만드세요. 도메인 계층은 `core:common`을 의존하지 않고, 화면 표시용 시각 변환은 presentation이 맡는다는 규칙(계약 §1.7)을 지킵니다. 준비 상태의 "지금"은 고른 분이 바뀔 때 다시 읽으면 충분합니다.
- **알림 권한**(#405 R6): 타이머를 여는 시점이 아니라 **'시작'을 누르는 시점**에 묻습니다. 이미 받아 뒀으면 다시 묻지 않고, 사용자가 거부해도 시작은 그대로 진행합니다(거부를 이유로 막지 않습니다). 이 앱에 알림 권한을 요청하는 경로가 이미 있는지 먼저 찾아 재사용하고, 없으면 화면에서 `rememberLauncherForActivityResult`로 요청하세요. `POST_NOTIFICATIONS` 선언은 `app`이 갖고 있습니다(`feature/timer/CLAUDE.md`).
- **문자열**: 사용자에게 보이는 문구는 모두 `feature/timer`의 `strings.xml`에 `timer_` 접두(접근성 라벨은 `timer_cd_`)로 넣습니다. **키를 추가하기 전에 그 파일에 같은 값이 이미 있는지 확인하고 있으면 재사용하세요** — 한 모듈 안의 값 중복은 `:app`의 `StringResourceHygieneTest`가 실패로 잡습니다. 기존 키 중 `timer_finish_button`의 값 "종료"는 이 화면의 "완료하지 않고 끝내기" 자리에 쓰이므로 값을 고치는 편이 맞습니다. 값이 같아도 뜻이 다르면 합치지 마세요.
- **검증**(#405 작업 항목): "진행 상태에서 우상단 완료 버튼이 보이지 않는다 · 정지 상태에서만 숫자 아래 문구가 보인다 · 휴식 상태에서 버튼이 하나만 남는다"를 확인할 수단을 남깁니다. 이 저장소에 Compose UI 테스트 인프라가 있는지 먼저 확인하세요. 없으면 상태별 표시 규칙을 `State`에서 파생하는 순수한 값(예: 어떤 버튼 묶음을 그리는지)으로 뽑아 유닛 테스트로 단언하는 편이 낫습니다 — 단, 그 파생이 화면 코드를 더 복잡하게 만든다면 무리하게 만들지 말고 무엇을 왜 못 했는지 보고해 주세요. **유닛 테스트에서 `R.string.*`은 전부 0**이므로 리소스 id로 문구를 구분하는 단언은 의미가 없습니다(타입과 인자로 단언하세요).

## 반드시 지킬 규율
- **토큰만 쓴다.** 원시 hex 색을 쓰지 마세요. `.sp` 리터럴은 위에서 지정한 48sp 숫자 한 곳만 예외이며 토큰에서 `copy`로 파생합니다. 지정한 치수는 그 파일 안 `private val`로 이름을 붙입니다.
- `feature:timer`는 `feature:todo`를 모릅니다 — 다른 피처를 import하지 마세요.
- **Route만 `public`**, 나머지는 `internal`입니다. 화면은 stateless에 가깝게 두고 ViewModel 구독·SideEffect 수집은 지금 파일의 구조를 따르세요.
- **주석은 현재형 제약과 근거만** 남깁니다. 변경 서사("기존에는 ~"·"#405에서 추가")와 코드가 이미 말하는 내용의 중복을 쓰지 마세요. `internal` 심볼의 서술형 KDoc은 삭제가 기본이며, 코드만으로 복원할 수 없고 다음 편집자가 틀리기 쉬운 사실만 한두 줄로 남깁니다. 처리한 TODO 주석은 통째로 지웁니다.
- **Preview는 만들지 않습니다.**
- **빌드와 커밋을 실행하지 마세요.** 컴파일 검증과 커밋은 통합 담당이 한 번에 합니다.
- Contract와 ViewModel은 **꼭 필요한 만큼만** 고칩니다. 지금 있는 Intent(`Start`·`Pause`·`Resume`·`StartBreak`·`ToggleSubtask`·`CompleteTask`·`EndSession`·`BackToReady`·`PickDuration`·`Enter`)로 대부분 덮이니, 새 Intent를 만들기 전에 그것을 없애면 무엇이 깨지는지 스스로 물어보세요.

작업이 끝나면 고친 파일 목록, 새로 넣은 문자열 키와 값, 재사용한 기존 문자열 키, Contract·ViewModel에서 바꾼 것과 그 이유, 디자인 값을 토큰으로 근사한 지점, 그리고 검증 수단으로 무엇을 남겼는지 한국어로 보고해 주세요.
