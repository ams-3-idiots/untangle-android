---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "타이머 ViewModel과 화면 상태"
dispatched_at: "2026-09-16T08:51:54.234Z"
ended_at: "2026-09-16T09:02:30.271Z"
calls: 41
base_commit: "4c228e3c8c6ef8f9c65a91bcd7b24b139c6351ab"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/38f71ee0-ccea-4310-ba75-b27e0ae2c390/subagents/agent-aff84ed585dc7c749.jsonl"
---

저장소 `/Users/beom/orca/workspaces/Untangle/timer`(git worktree, 브랜치 `beom84/issue-404`)에서 GitHub issue #404의 마지막 조각인 ViewModel 층을 구현합니다. 같은 이슈의 앞 조각(세션 상태 파생·서비스·할 일 쓰기 경로)은 방금 커밋되어 있으니 `git log --oneline -3`과 그 diff를 먼저 읽으십시오.

## 먼저 읽을 것

- `feature/timer/CLAUDE.md` — 이 모듈의 역할·관례·제약.
- `feature/timer/src/main/kotlin/com/untangle/feature/timer/` 아래 전체 소스. 특히 `domain/model/TimerSession.kt`의 `phase()`, `data/TimerSessionHolder.kt`, `service/TimerCommands.kt`, `data/repository/TimerTaskRepository.kt`.
- `gh issue view 404` — 결정 D4·D6과 규칙 R3·R4가 정본입니다.
- 이 저장소의 MVI 관례: `core/common/.../base/BaseViewModel.kt`와 `feature/settings/.../presentation/SettingsContract.kt`·`SettingsViewModel.kt`(평면 구조 선례), `feature/onboarding/.../presentation/contract/OnboardingContract.kt`(State의 파생 프로퍼티 선례).

## 이미 있는 시그니처

```kotlin
internal enum class TimerPhase { READY, RUNNING, PAUSED, FINISHED, BREAK }
internal fun TimerSession?.phase(nowElapsed: Long): TimerPhase
internal fun TimerSession.remainingMillis(nowElapsed: Long): Long

// TimerSessionHolder (@Singleton, 주입 가능)
val session: StateFlow<TimerSession?>
val nowElapsed: StateFlow<Long>

// TimerCommands (주입 가능)
fun start(taskId: String, durationMillis: Long, mode: TimerMode)
fun pause(); fun resume(); fun finish(); fun restore()

// TimerTaskRepository (주입 가능)
fun observeTask(taskId: String): Flow<TimerTask?>
suspend fun setStatus(taskId: String, isDone: Boolean)
```

## 당신이 소유하는 파일

- 새로 만들 `presentation/TimerContract.kt` · `presentation/TimerViewModel.kt`
- 고칠 `presentation/TimerScreen.kt`
- 새로 만들 `src/test/kotlin/com/untangle/feature/timer/presentation/TimerViewModelTest.kt`
- 문자열이 필요하면 `src/main/res/values/strings.xml`

그 밖의 파일은 고치지 마십시오. 서비스·홀더·저장소·도메인은 이미 완성돼 있고, 만약 그쪽에 고쳐야 할 것이 보이면 직접 고치지 말고 보고에 적어 주십시오.

## 구현할 것

### 1. `TimerContract`

`BaseContract`의 State·Intent·ReducerEvent·SideEffect 네 갈래를 따릅니다.

**State** — 화면이 보는 값은 전부 여기서 파생합니다. 계산해 둔 값을 필드로 중복해 들지 마십시오.

```kotlin
data class State(
    val loading: Boolean = true,          // 할 일을 아직 못 읽은 구간
    val title: String = "",
    val subtasks: List<TimerSubtask> = emptyList(),
    val checkedOrder: List<String> = emptyList(),   // 이 세션 동안 체크한 순서
    val durationMinutes: Int = 25,        // 준비 상태에서 고른 길이
    val session: TimerSession? = null,
    val nowElapsed: Long = 0L,
) : BaseContract.State
```

파생 프로퍼티로 최소한 다음을 두십시오.
- `phase: TimerPhase` — `session.phase(nowElapsed)`.
- `remainingMillis: Long` — 세션이 있으면 역산한 값, 없으면(준비) 고른 길이.
- 정렬된 하위 작업 목록 — 규칙 R4: **완료한 항목은 미완료 항목들 아래로 내리고, 완료한 것들 사이에서는 나중에 체크한 것이 위에 온다.** 이 배포에서는 `checkedOrder`로 정렬합니다. 세션이 시작되기 전부터 이미 완료였던 항목은 `checkedOrder`에 없으므로 완료 구간의 맨 아래에 둡니다.

**Intent** — 화면의 행동과 1:1로 둡니다.
`PickDuration(minutes)` · `Start` · `Pause` · `Resume` · `StartBreak` · `ToggleSubtask(id)` · `CompleteTask` · `EndSession`(완료하지 않고 끝내기) · `BackToReady`(초기화 · 추가 집중 · 휴식 끝내기)

`BackToReady` 하나로 셋을 받는 이유는 서비스 입장에서 전부 "세션을 버리고 내려간다"로 같고 규칙 R3의 전이도가 셋 다 `준비`로 보내기 때문입니다. 고른 길이(`durationMinutes`)는 그대로 남깁니다 — 초기화가 시간까지 되돌리면 사용자가 방금 고른 값을 다시 골라야 합니다(R3). 이 근거를 주석 한 줄로 남기십시오.

**SideEffect** — 화면을 닫는 것 하나(`CompleteTask`와 `EndSession`이 냅니다. 전이도에서 이 둘만 종료 상태로 갑니다).

### 2. `TimerViewModel`

`BaseViewModel`을 상속합니다. 결정 D4에 따라 **ViewModel은 세션을 자기 필드로 들지 않고 시계도 읽지 않습니다.** 홀더의 두 스트림을 `combine`해 구독만 하고, 사용자 입력은 `TimerCommands`로 내보냅니다.

- 할 일 id는 Nav3 경로 키가 화면에 넘기는 값입니다. 다른 피처가 Nav 인자를 ViewModel에 넘기는 방식을 먼저 확인하고 같은 방식을 쓰십시오. 마땅한 선례가 없으면 화면이 `Intent`로 한 번 넘기고 ViewModel이 그 시점에 구독을 시작하게 하십시오(같은 id로 두 번 들어와도 구독이 겹치지 않아야 합니다).
- 할 일 스트림(`observeTask`)이 null을 주면 그 할 일이 지워진 것입니다. 이 경우의 처리는 이슈 #400의 U5가 아직 정해지지 않았으므로 **화면 상태를 바꾸는 판단을 새로 만들지 말고** 마지막으로 읽은 제목을 그대로 두십시오.
- `Start`: 고른 길이로 `commands.start(taskId, minutes * 60_000L, TimerMode.POMODORO)`. 새 세션이 시작되므로 `checkedOrder`를 비웁니다.
- `StartBreak`: `commands.start(taskId, 5 * 60_000L, TimerMode.BREAK)`. 휴식은 5분 고정입니다(R3).
- `ToggleSubtask`: `repository.setStatus(id, 체크될 값)`을 부르고 체크 순서를 기억합니다. 체크를 해제하면 그 id를 순서에서 뺍니다. 목록 자체는 Room `Flow`가 다시 방출하므로 State의 `subtasks`를 손으로 고치지 마십시오.
- `CompleteTask`: 할 일 행을 완료로 쓰고(`setStatus(taskId, true)`) 세션을 닫고 화면을 닫습니다.
- `EndSession`: **할 일 상태를 건드리지 않고** 세션만 닫고 화면을 닫습니다. 시간을 다 썼다는 것과 그 할 일이 끝났다는 것은 다른 사실입니다(R3).
- `PickDuration`: 5분에서 180분 사이입니다(#400의 목표 1). 범위를 벗어난 값이 들어오지 않도록 하는 자리를 ViewModel에 둘지는 당신의 판단이되, 휠의 범위 자체는 #405가 만듭니다.

### 3. `TimerScreen`

지금 화면은 완료 판정을 눈으로 확인하려고 둔 최소 화면이며 **#405가 통째로 다시 씁니다.** ViewModel의 `uiState`·`sideEffect`·`handleIntent`로 배선만 옮기고 시간을 들이지 마십시오. 화면 안에서 `TimerCommands`나 홀더를 직접 부르지 않게 하는 것이 이 단계의 요점입니다.

### 4. 테스트

이슈가 요구하는 네 가지 중 앞의 둘(정지 구간·틱 건너뜀)은 `TimerSessionTest`에 이미 있습니다. 남은 둘을 `TimerViewModelTest`로 씁니다. MockK와 `kotlinx-coroutines-test`, Turbine이 이미 의존성에 있습니다.

- 체크한 하위 작업이 미완료 항목들 아래로 내려가고, 나중에 체크한 것이 그중 위에 온다.
- '완료하지 않고 끝내기'는 할 일 상태를 바꾸지 않는다(`setStatus`가 불리지 않는다).

`State`의 정렬은 파생 프로퍼티이므로 `State`를 직접 만들어 단언해도 됩니다. 어느 쪽이든 **정렬 규칙이 깨지면 실패하는** 테스트여야 합니다.

## 지켜야 할 규약

- **주석 규율**: 코드 주석은 현재형 제약과 근거만 남깁니다. 변경 서사("옛 X 대신", "#N에서 바뀜")와 코드가 이미 말하는 내용의 중복을 쓰지 마십시오. `internal` 심볼의 서술형 KDoc은 삭제가 기본이며, "코드만으로 복원할 수 없고 다음 편집자가 실수할 사실"일 때만 한두 줄 남깁니다. 마치기 전 `scripts/added-comments.sh`로 자기 주석을 감사하십시오.
- **문자열 리소스 규율**: 사용자에게 보이는 문구는 `feature/timer/src/main/res/values/strings.xml`에 `timer_` 접두로 둡니다. 키를 더하기 전에 같은 값이 그 파일에 이미 있는지 확인하고 있으면 재사용하십시오.
- **계측(analytics)은 이번 범위가 아닙니다.** `logEvent` 호출을 넣지 마십시오.
- 진입점 둘(`timerEntry`·`TimerSessionRestore`) 외의 모든 심볼은 `internal`입니다.

## 하지 말 것

- **커밋하지 마십시오.**
- **Gradle 빌드·테스트를 실행하지 마십시오.** 조율자가 통합 후 한 번에 돌립니다.

## 보고

만든 타입과 그 파생 프로퍼티 이름, 정렬 규칙을 어디에 두었는지, 그리고 #405가 화면을 만들 때 알아야 할 계약(어떤 Intent가 무엇을 하는지)을 적어 주십시오. 구현하며 이슈의 규칙과 어긋난다고 판단한 지점이 있으면 고치지 말고 그대로 보고하십시오.
