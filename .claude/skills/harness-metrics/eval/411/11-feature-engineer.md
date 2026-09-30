---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "sonnet"
description: "수정 시트 작업 시작 버튼"
dispatched_at: "2026-09-16T09:53:24.110Z"
ended_at: "2026-09-16T09:56:17.908Z"
calls: 22
base_commit: "2970fb90c9f3221ac780eee099fb5fa0e7abfa8c"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/4aea312f-cb7b-4a67-93d1-7ad51fd546c1/subagents/agent-a35bf5b9d471758b4.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer-ui`입니다(격리 워크트리, 브랜치 `beom84/issue-405`). 이 경로에서만 작업하고 다른 워크트리는 건드리지 마세요.

이슈 #405의 한 갈래인 **할 일 수정 시트의 '작업 시작' 버튼**을 구현해 주세요. 타이머 화면 자체는 다른 에이전트가 같은 시간에 만들고 있으니 `feature/timer`는 건드리지 마세요.

## 담당 파일
1. `feature/todo/src/main/kotlin/com/untangle/feature/todo/presentation/component/EditTodoSheet.kt`
2. `feature/todo/src/main/kotlin/com/untangle/feature/todo/presentation/contract/TodoContract.kt`
3. `feature/todo/src/main/kotlin/com/untangle/feature/todo/presentation/TodoViewModel.kt`
4. `feature/todo/src/main/res/values/strings.xml`

## 무엇을 만드는가
수정 시트 **우측 하단**에 '작업 시작' 알약 버튼을 더하고, 누르면 그 할 일 id로 집중 타이머 화면을 엽니다. **홈의 할 일 카드에는 시작 버튼을 두지 않습니다**(#405 D7).

### 배선
- `TodoContract.Intent`에 타이머를 여는 Intent 하나를 더합니다.
- `TodoViewModel`에서 **초안을 먼저 커밋하고 시트를 닫은 뒤** 그 id로 이동합니다. 같은 파일의 `Intent.SplitTodo` 분기가 정확히 같은 모양(`commitEditAndClose()` → `setSideEffect(Navigate(...))`)이니 그 패턴을 따르세요. 라우트 키는 `core:navigation`의 `TimerRoute(taskId = ...)`이며 이미 정의돼 있습니다. `app`의 `entryProvider`에는 `timerEntry()`가 이미 등록돼 있어 추가 배선이 필요 없습니다.
- `feature:todo`가 `feature:timer`를 의존하면 안 됩니다 — 여는 경로는 `core:navigation`의 키뿐입니다.

### 버튼 모양 (Figma 정본, 노드 1114:19822)
Figma의 컴포넌트 설명은 이렇습니다: "할 일을 바로 집중 타이머로 시작하는 알약 버튼. 수정 시트 우측 하단, 삭제 버튼과 같은 높이에 둔다."
- 높이 44dp, 좌우 안쪽 여백 22dp, 알약 모양(`shapes.pill`)
- 배경 `colors.background.basic`, 테두리 1dp `colors.label.disable`, 그림자 `dimens.cardElevation`
- 글자 "작업 시작", `typography.button2`, `colors.label.strong`
- 자리: 같은 `Box`에서 `DeleteButton`과 형제로 `Modifier.align(Alignment.BottomEnd)`, 우측 여백은 삭제 버튼의 좌측 여백(30dp)과 대칭으로 둡니다. 키보드가 올라올 때 숨기는 조건(`!WindowInsets.isImeVisible`)은 삭제 버튼과 같이 적용하세요 — 편집 중에 필요한 버튼이 아닙니다.
- 눌림 효과는 삭제 버튼과 같게 `pressScaleClickable`을 씁니다.
- 버튼이 하나 늘어나 메모 카드의 마지막 줄과 겹치지 않는지 확인하세요. 같은 파일의 `MemoBottomSpace` 주석이 그 여백이 좌하단 버튼을 위한 것이라고 적어 두었습니다.

## 반드시 지킬 규율
- 문구는 `feature/todo`의 `strings.xml`에 `todo_` 접두로 넣습니다. **키를 추가하기 전에 그 파일에 같은 값이 이미 있는지 확인하고 있으면 재사용하세요** — 한 모듈 안의 값 중복은 `:app`의 `StringResourceHygieneTest`가 실패로 잡습니다.
- **토큰만 쓴다.** 원시 hex 색과 `.sp` 리터럴을 쓰지 마세요.
- **주석은 현재형 제약과 근거만** 남깁니다. 변경 서사("#405에서 추가")와 코드가 이미 말하는 내용의 중복을 쓰지 마세요. `internal` 심볼의 서술형 KDoc은 삭제가 기본입니다.
- **빌드와 커밋을 실행하지 마세요.** 컴파일 검증과 커밋은 통합 담당이 한 번에 합니다.

작업이 끝나면 고친 파일과 줄 위치, 새로 넣은 문자열 키와 값, 그리고 버튼이 기존 하단 여백과 겹치지 않는지 어떻게 판단했는지 한국어로 보고해 주세요.
