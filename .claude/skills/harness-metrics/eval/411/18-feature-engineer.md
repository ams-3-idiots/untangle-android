---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "하위 작업 체크 애니메이션을 todo와 맞춤"
dispatched_at: "2026-09-16T11:38:44.714Z"
ended_at: "2026-09-16T11:44:37.807Z"
calls: 15
base_commit: "ede732c16faef88bbfe883c58f62a85341b5518f"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/4aea312f-cb7b-4a67-93d1-7ad51fd546c1/subagents/agent-ab4241d98feefbad0.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer-ui`입니다(브랜치 `beom84/issue-405`). 이 경로에서만 작업하세요.

**타이머 화면에서 하위 작업을 체크하면 그 행이 목록 아래로 내려가는데, 그 반응이 `feature:todo`의 것과 달라 어색합니다. todo와 같게 맞춰 주세요.** 사용자 요청입니다.

## 담당 파일 (이 목록 밖은 읽기만)
1. `feature/timer/src/main/kotlin/com/untangle/feature/timer/presentation/component/TimerSubtaskList.kt`
2. 필요하면 `.../presentation/TimerContract.kt`의 정렬·상태 파생과 `.../presentation/TimerViewModel.kt`의 체크 처리, `.../src/test/.../TimerViewModelTest.kt`

⚠️ **`TimerScreen.kt`와 `presentation/component/` 아래 다른 파일(`TimerRing`·`TimerControls`·`TimerMinuteWheel`), `notification/` 아래는 건드리지 마세요** — 다른 작업이 같은 시간에 그 파일들을 고치고 있습니다. `TimerContract`·`TimerViewModel`은 그쪽도 만질 수 있으니 **꼭 필요한 최소 변경만** 하고, 무엇을 고쳤는지 보고에 정확히 적어 주세요.

## 먼저 할 일 — todo의 동작을 읽어서 정본으로 삼기

`feature:todo`가 하위 작업 체크에 어떻게 반응하는지 **코드로 확인**하세요. 최소한 이 셋을 보십시오.

- `feature/todo/src/main/kotlin/com/untangle/feature/todo/presentation/component/TodoCard.kt` — `SubtaskRow`와 그 `completing` 파라미터. 주석이 "커밋 전에도 완료 룩 — 홈은 미완료 행만 나열해, 유예 없이는 행이 손가락 아래에서 사라진다"고 적어 두었습니다.
- `TodoViewModel`의 체크 처리와 `TodoContract`의 `CompletionStarted`·`CompletionCancelled` 이벤트, 그리고 `HomeLoaded`의 "교집합 프룬"으로 커밋을 관찰한다는 주석. 왜 별도 settle 이벤트를 두지 않는지도 적혀 있습니다.
- 목록을 그리는 쪽에서 **항목 이동에 애니메이션이 걸려 있는지**(`LazyColumn`/`Column`의 `animateItem`·`animateContentSize`·`AnimatedVisibility` 등)와 그 스펙(지속 시간·이징).

그 다음 **지금 타이머 목록이 무엇을 다르게 하고 있는지** 정확히 진단하세요. 지금 구현은 `LazyColumn` + `items(key = { it.id })`이고 정렬은 `TimerContract.State.orderedSubtasks`(세션 동안 기억한 체크 순서: 완료는 미완료 아래, 완료끼리는 나중에 체크한 것이 위, 세션 전부터 완료였던 항목은 맨 아래)입니다. 체크는 낙관적으로 `checkedOrder`만 바꾸고 `isDone`은 Room `Flow`의 재방출이 정본입니다.

**진단을 보고에 먼저 적으세요** — "todo는 X를 하는데 타이머는 Y를 해서 Z처럼 보인다". 원인을 짚기 전에 고치지 마세요.

## 맞출 것과 맞추지 말 것

- **맞출 것**: 체크한 행이 자리를 옮기는 **움직임 자체**(애니메이션 유무·스펙)와, 체크 직후 행이 손가락 아래에서 갑자기 사라지거나 튀지 않게 하는 **유예**의 유무.
- **그대로 둘 것**: 타이머 목록의 **정렬 규칙**입니다. 타이머는 완료 항목을 감추지 않고 아래로 내려 계속 보여주며(todo 홈은 미완료만 나열합니다) 그 순서는 이 세션 동안 기억한 체크 순서입니다 — 이것은 #404가 정한 규칙이라 바꾸지 마세요. 두 화면의 전제가 다르므로 **todo의 코드를 그대로 베끼지 말고 "같은 감각"이 되도록** 옮기십시오. todo의 유예가 "행이 사라지기 전에 완료 룩을 보여주는" 목적이라면, 타이머에서 그 목적이 그대로 성립하는지 판정해 성립하지 않으면 도입하지 말고 근거를 보고에 적으세요.

## 반드시 지킬 규율
- **토큰만 쓴다.** 원시 hex 색과 `.sp` 리터럴을 쓰지 마세요. 애니메이션 지속 시간·이징은 todo가 쓰는 값과 같게 하고, 상수로 이름을 붙이세요.
- **주석은 현재형 제약과 근거만** 남깁니다. 변경 서사("todo와 맞춤")를 쓰지 마세요.
- Preview가 이미 그 파일에 있습니다 — 유지하고, 애니메이션을 눈으로 볼 수 있게 표본을 바꿀 필요는 없습니다.
- **빌드와 커밋을 실행하지 마세요.** 통합 담당이 한 번에 합니다.

작업이 끝나면 ① 진단(todo와 무엇이 달랐는지) ② 고친 것과 그 근거 ③ 일부러 맞추지 않은 것과 그 이유 ④ `TimerContract`·`TimerViewModel`에서 고친 줄을 한국어로 보고해 주세요.
