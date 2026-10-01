---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "화면 컴포넌트 분리와 Figma 개정 반영"
dispatched_at: "2026-09-16T11:38:14.965Z"
ended_at: "2026-09-16T11:54:06.464Z"
calls: 40
base_commit: "ede732c16faef88bbfe883c58f62a85341b5518f"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/4aea312f-cb7b-4a67-93d1-7ad51fd546c1/subagents/agent-a9767e34b24d0020d.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer-ui`입니다(브랜치 `beom84/issue-405`). 이 경로에서만 작업하세요.

이슈 #405 화면이 이미 구현돼 있습니다. **Figma가 개정되어 그 차이를 반영하고, 화면 파일에 남아 있는 컴포저블을 `presentation/component/`로 분리**해 주세요. 사용자 요청입니다.

## 담당 파일
- `feature/timer/src/main/kotlin/com/untangle/feature/timer/presentation/TimerScreen.kt`
- `.../presentation/component/` 아래 신규 파일들, 그리고 기존 `TimerRing.kt`·`TimerControls.kt`·`TimerMinuteWheel.kt`
- `.../presentation/TimerContract.kt`
- `.../presentation/TimerViewModel.kt`
- `feature/timer/src/main/res/values/strings.xml`
- `.../src/test/.../TimerViewModelTest.kt`

**`presentation/component/TimerSubtaskList.kt`는 건드리지 마세요** — 다른 작업이 같은 시간에 그 파일의 애니메이션을 고치고 있습니다. `notification/` 아래도 건드리지 마세요(알림 아이콘 작업 진행 중).

## 1. 컴포넌트 분리

`TimerScreen.kt`에 화면 조립 말고도 여러 컴포저블이 남아 있습니다. 재사용·독립 렌더 단위를 `presentation/component/`로 옮기세요 — 최소한 **완료 화면 본문**(`FinishedContent`)과 **버튼**(`TimerActionButton`)입니다. 나머지(`TimerTopBar`·`SessionContent`·`RingCenter`·`sessionSubtitle`·`ringColor`·`wallClockLabel` 등)는 각각 "이 화면 조립의 일부인가, 독립된 조각인가"를 스스로 판정해 옮기거나 남기세요. 판정 질문은 하나입니다: **"이걸 다른 자리에서 쓸 수 있는가, 아니면 이 화면의 배치 그 자체인가."**

옮긴 파일에는 기존 세 컴포넌트와 같은 관례를 지키세요 — `internal`, 파일 안 `private val`로 치수 이름 붙이기, 그리고 **`@Preview(showBackground = true)` + `private fun XxxPreview()` + `UntangleTheme { }` 래핑**(`TimerRing.kt`를 그대로 보고 따라하세요. 배경은 실제 화면과 같은 `colors.background.gray`를 깔아야 합니다).

## 2. Figma 개정 반영 (정본 값 그대로)

### (a) 컨트롤 버튼 크기 통일
- **초기화 버튼이 60dp → 72dp**입니다. 중지·재개 버튼과 같은 크기가 됩니다(둘 다 72dp).
- 묶음은 `72 + 28(간격) + 72 = 172dp`이며 그 중앙이 화면 중앙에 옵니다.
- 초기화 버튼의 안쪽 정지 사각은 20dp·모서리 4dp 그대로이고, 테두리도 1.5dp `label.assistive` 그대로입니다.
- **좌우 순서는 지금 코드가 맞습니다**(초기화 왼쪽, 중지·재개 오른쪽) — Figma 개정도 같은 순서입니다.

### (b) 휠을 여는 동안에는 버튼이 '완료'
- 준비 상태에서 휠이 열려 있으면 버튼 문구가 **'시작' 대신 '완료'**입니다(Figma `Btn/완료`, 같은 160×56 알약·같은 색).
- 누르면 **고른 시간이 반영된 준비 화면으로 돌아갑니다** — 즉 휠만 닫고 세션을 시작하지 않습니다. 버튼은 다시 '시작'이 됩니다.
- 휠 프레임이 **274dp → 262dp**로 줄었습니다(링 안 여백이 늘었습니다). 항목 높이 40dp·다섯 칸(200dp)은 그대로이고 `TimerMinuteWheel`의 전체 높이만 바뀝니다. 선택 띠 폭 168dp도 그대로입니다.

### (c) 진행 중에는 숫자 아래에 끝나는 시각
- **진행·정지 상태의 상단 부제를 없앱니다.** Figma 06·07에 부제 노드가 아예 없습니다(사용자 확정). 준비 상태의 "지금 시작하면 …에 끝나요"는 그대로 둡니다.
- **진행 상태에만** 숫자 아래에 종 아이콘과 끝나는 시각이 붙습니다. Figma `Alarm end time`: 높이 20dp, 아이콘 16dp + 간격 4dp + 텍스트, 가로 가운데 정렬, **숫자 아래 8dp**. 텍스트는 `typography.label1`(14sp Medium/20)에 색 `colors.label.neutral`입니다.
  - 종 아이콘은 `core:designsystem`의 `UntangleIcons`에 **이미 있는 알람 글리프**(`ic_untangle_alarm`)를 쓰세요. 틴트는 텍스트와 같은 `colors.label.neutral`입니다.
  - 끝나는 시각 계산은 지금 `sessionSubtitle`이 하고 있는 것과 같습니다 — **정한 시간을 시작 시각에 더하지 말고 남은 시간에서 역산**하고, `remember`의 키는 세션의 `endsAtElapsed`·`pausedAtElapsed`로 두세요(정지로 밀린 종료 시각이 반영되고 진행 중에는 값이 흔들리지 않습니다).
- **정지 상태에는 종을 붙이지 않습니다.** 멈춰 있는 동안에는 끝나는 시각이 계속 달라지기 때문이고, 그 자리에는 지금처럼 "일시 정지됨"만 둡니다(Figma `Caption`, 숫자 아래 4dp 그대로).

### (d) 초기화 확인 — 1분 기준으로 갈린다 (Figma D1·D2)
초기화 버튼을 눌렀을 때 **흐른 시간이 1분 미만이면 지금처럼 바로 버리고**, **1분 이상이면 확인 대화상자를 띄웁니다.**

대화상자 값(Figma `Dialog/Reset`):
- 제목 "초기화하시겠습니까?" — 20sp SemiBold/28 → `typography.title2`, 색 `label.strong`
- 본문 "지금까지 진행한 시간은 집중 시간에 기록됩니다." — 14sp Regular/22 → `typography.body4`에 가깝습니다, 색 `label.neutral`
- 버튼 둘: "계속 집중"(흰 배경 + 1dp `label.disable` 테두리, 글자 `label.neutral`)과 "초기화"(`primary.strong` 배경, 흰 글자). 둘 다 높이 48dp·모서리 20dp(`shapes.card`)
- 딤 배경, 카드 342dp 폭·모서리 20dp

**`core:designsystem`의 `UntangleDialog`를 먼저 읽고 이 값에 맞는지 판정하세요.** 맞으면 그대로 재사용하고(문구·`destructive` 여부만 넘김), 배치가 Figma와 어긋나면 어디가 다른지 보고에 적고 재사용 여부를 스스로 정하세요. **없애면 무엇이 깨지는지**를 기준으로 판단하십시오 — 이 화면만을 위한 대화상자를 새로 만드는 것은 마지막 선택입니다.

- "지금까지 진행한 시간은 집중 시간에 기록됩니다"는 **#402(집중 기록)가 아직 없어 지금은 사실이 아닙니다.** 문구는 Figma대로 넣되, 그 사실을 보고에 적어 주세요(제가 PR에 올립니다).
- 1분 경계의 판정은 흐른 시간(`정한 시간 - 남은 시간`)으로 합니다. 이 판정을 화면의 `if`에 흩지 말고 `State`에서 파생시켜 유닛 테스트로 고정하세요(기존 `elapsedFraction`·`showPausedLabel`이 같은 방식입니다).

## 반드시 지킬 규율
- **토큰만 쓴다.** 원시 hex 색을 쓰지 마세요. `.sp` 리터럴은 기존 48sp 숫자 한 곳만 예외입니다.
- 문구는 `feature/timer`의 `strings.xml`에 `timer_` 접두로 넣고, **키를 추가하기 전에 같은 값이 이미 있는지 확인하고 있으면 재사용하세요**(한 모듈 안의 값 중복은 `:app`의 `StringResourceHygieneTest`가 실패로 잡습니다). 값이 같아도 뜻이 다르면 합치지 마세요.
- **주석은 현재형 제약과 근거만** 남깁니다. 변경 서사("Figma 개정으로 바뀜"·"기존에는 60dp")를 쓰지 마세요. `internal` 심볼의 서술형 KDoc은 삭제가 기본이며, 코드만으로 복원할 수 없고 다음 편집자가 틀리기 쉬운 사실만 한두 줄 남깁니다.
- 새 Intent를 만들기 전에 기존 것(`Start`·`Pause`·`Resume`·`StartBreak`·`ToggleSubtask`·`CompleteTask`·`EndSession`·`BackToReady`·`PickDuration`·`Enter`)으로 덮이는지 먼저 보세요.
- **빌드와 커밋을 실행하지 마세요.** 통합 담당이 한 번에 합니다.

작업이 끝나면 옮긴 파일과 그 판정 근거, 새 문자열 키, `UntangleDialog` 재사용 여부와 이유, Figma 값을 토큰으로 근사한 지점을 한국어로 보고해 주세요.
