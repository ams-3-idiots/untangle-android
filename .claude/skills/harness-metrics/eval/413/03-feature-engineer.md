---
pr: 413
branch: "beom84/issue-406"
agent_type: "feature-engineer"
model: "opus"
description: "407 구간 확정·귀속 구현"
dispatched_at: "2026-09-16T13:45:54.486Z"
ended_at: "2026-09-16T14:09:25.308Z"
calls: 27
base_commit: "aac0725e4d5b8fec04362eb1ea395f305aa4acb1"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-timer/b7a573bd-6a99-40d9-823d-f056c5b747a2/subagents/agent-acacd482f2e7c237a.jsonl"
---

Untangle Android 저장소의 issue #407(「[#402 3-2] 체크 사이 시간을 나누는 규칙 — 구간 확정과 귀속」)을 구현합니다.

**작업 디렉터리: `/Users/beom/orca/workspaces/Untangle/timer-split`** (브랜치 `beom84/issue-407`, base는 `beom84/issue-405`). 다른 워크트리(`timer`·`timer-ui`)는 다른 세션이 쓰고 있으니 절대 건드리지 마십시오.

먼저 `gh issue view 407`로 issue 본문 전체를 읽으십시오. 결정 D4·D5와 규칙 R3이 정본입니다. 아래는 그 정본을 이 저장소의 현재 코드에 맞춰 이미 확정해 둔 설계이므로, 설계를 다시 고민하지 말고 그대로 구현하십시오.

## 지금 코드의 구조

- 세션 상태의 소유자는 프로세스 범위의 `data/local`(`SessionLocalDataSource`)이고, 세션을 바꾸는 통로는 `TimerService` 하나입니다. 화면은 `TimerCommands`로 인텐트를 서비스에 보내고 `SessionRepository`로 상태를 구독합니다. 이 통로 규약을 깨지 마십시오.
- `TimerService.runTicker()`에서 남은 시간이 0이 되면, 휴식은 스스로 종료하고 포모는 `FINISHED` 알림만 띄운 채 세션이 살아남습니다.
- 현재 `EndSession`·`CompleteTask`·`BackToReady` 세 인텐트가 모두 `timerCommands.finish()` 하나로 들어갑니다. 이 구현에서 갈라야 합니다.

## 확정한 설계

### 1. `TimerSession`에 구간 상태를 더한다

`domain/model/TimerSession.kt`에 필드를 더합니다. 직전 확정 지점을 단조 축과 벽시계 축 양쪽으로 들고, 그 구간 안에서 정지로 멈춰 있던 누적을 함께 듭니다.

- `segmentStartedAtElapsed: Long` — 직전 확정 지점의 단조 시각. 첫 구간은 세션 시작 시각입니다.
- `segmentStartedAt: Instant` — 같은 지점의 벽시계 시각. 첫 구간은 기존 `startedAt`과 같은 값입니다.
- `pausedInSegmentMillis: Long = 0L` — 이 구간 안에서 정지로 멈춰 있던 누적 밀리초.

기존 `resumedAt()`은 정지한 만큼 `endsAtElapsed`를 뒤로 밀고 있습니다. 여기에 `pausedInSegmentMillis`를 함께 누적시키십시오.

### 2. 구간을 자르고 옮기는 순수 함수를 도메인에 둔다

같은 파일에 확장 함수로 둡니다. 판정을 전부 여기 모아야 유닛 테스트로 잡힙니다.

- `TimerSession.segmentSeconds(atElapsed: Long): Int` — `atElapsed - segmentStartedAtElapsed`에서 `pausedInSegmentMillis`를 빼고, 확정 시점에 정지 중이면 그 정지분(`atElapsed - pausedAtElapsed`)도 마저 뺀 값의 초입니다.
- `TimerSession.segmentRecord(taskId: String, atElapsed: Long, at: Instant): FocusRecord?` — 저장할 구간을 만듭니다. **다음 두 경우에 `null`을 돌려주십시오.** ① 휴식 세션(`mode == TimerMode.BREAK`) — 휴식은 집중한 시간이 아닙니다. ② 구간이 60초 미만 — 2026-09-16 기획 확정(#402의 U1)으로 1분이 되지 않는 구간은 저장하지 않습니다. `rootTaskId`는 언제나 세션의 `taskId`이고, 인자로 받은 `taskId`가 그 구간의 귀속 대상입니다. `plannedSeconds`는 세션의 `plannedMillis`를 초로 바꾼 값이며 값이 없으면 `null`입니다.
- `TimerSession.segmentConfirmedAt(atElapsed: Long, at: Instant): TimerSession` — 확정 지점을 그 시각으로 옮기고 `pausedInSegmentMillis`를 0으로 되돌립니다. 확정 시점에 정지 중이었다면 `pausedAtElapsed`는 그 시각으로 다시 맞춰 두어, 정지 중에 체크한 뒤의 정지분이 다음 구간에서 이중으로 빠지지 않게 하십시오.

`FocusRecord` 모델과 `FocusRecordRepository`는 **선행 issue #406의 산출물이라 이 브랜치에서 만들지 마십시오.** 아래 「#406 의존 처리」를 따르십시오.

### 3. 명령을 셋으로 가른다

`service/TimerCommands.kt`와 `service/TimerServiceCommands.kt`(액션 상수·인텐트 헬퍼), `service/TimerService.kt`를 함께 고칩니다.

- `check(subtaskId: String)` — 새 액션. 하위 작업 체크가 들어오면 서비스가 지금 시각으로 구간을 확정해 **그 하위 작업에 귀속시켜** 저장하고 확정 지점을 지금으로 옮깁니다.
- `finish()` — 세션이 정상으로 끝나는 길. 마지막 구간을 **할 일 자신에게 귀속시켜** 저장한 뒤 세션을 내립니다.
- `discard()` — 새 액션. 저장하지 않고 세션을 버립니다.

포모 시간이 다 되는 지점(`runTicker`에서 남은 시간이 0이 되는 분기)에서도 마지막 구간을 할 일 자신에게 귀속시켜 저장하고 확정 지점을 옮기십시오. 이때 구간의 끝은 틱이 깨어난 시각이 아니라 **`endsAtElapsed`에서 역산한 종료 시각**입니다. 벽시계 값도 같은 차이만큼 당겨 만드십시오(`Instant.now().minusMillis(nowElapsed - endsAtElapsed)`). 틱이 늦게 깨어나도 기록이 정한 시간을 넘지 않아야 합니다.

포모 종료에서 이미 확정 지점이 옮겨지므로, 그 뒤 완료 화면에서 무엇을 누르든 남은 구간은 60초 미만이라 저장되지 않습니다. 중복 저장을 막는 별도 표시를 두지 마십시오.

### 4. 화면을 새 명령에 배선한다

`presentation/TimerViewModel.kt`:
- `ToggleSubtask` — **체크로 바뀔 때만** `timerCommands.check(id)`를 부릅니다. 체크를 푸는 경우에는 부르지 마십시오. 이미 확정된 구간은 되돌리지 않는다는 것이 규칙 R3입니다.
- `EndSession`·`CompleteTask` — `finish()`.
- `BackToReady` — `discard()`. 초기화·추가 집중·휴식 끝내기가 모두 이 갈래이고, 셋 다 저장할 구간이 없습니다.

### 5. 단위 테스트

`feature/timer/src/test/kotlin/.../domain/model/TimerSessionTest.kt`에 더합니다. issue가 요구하는 판정을 전부 덮으십시오.

- Figma 기록 예시가 600초·720초·180초 세 구간을 만들고, 세 구간의 합이 정한 25분과 같다.
- 구간 중간의 5분 정지가 그 구간에서 빠진다.
- 하위 작업이 없는 할 일의 세션은 구간 하나를 만들고 그 `taskId`가 할 일 자신이며 `rootTaskId`와 같다.
- 하위 작업에 귀속된 구간은 `taskId`가 그 하위 작업이고 `rootTaskId`가 부모 할 일이다.
- 60초 미만 구간은 기록이 만들어지지 않는다.
- 휴식 세션은 기록이 만들어지지 않는다.
- 정지 중에 확정한 뒤 재개하면 그 정지분이 다음 구간에서 두 번 빠지지 않는다.

「초기화로 끝난 세션의 마지막 구간이 저장되지 않는다」는 서비스의 액션 분기라 유닛 테스트로 잡히지 않습니다. `discard()` 경로가 저장 함수를 아예 부르지 않는 것으로 만족시키고, 테스트는 쓰지 마십시오.

## #406 의존 처리

선행 issue #406이 다른 세션에서 아직 커밋되지 않은 채 구현 중입니다. 그 산출물의 형태는 확정돼 있습니다.

```kotlin
// feature/timer/.../domain/model/FocusRecord.kt  (#406 소유)
internal data class FocusRecord(
    val taskId: String, val rootTaskId: String,
    val startedAt: Instant, val endedAt: Instant,
    val seconds: Int, val mode: TimerMode,
    val sessionId: String, val plannedSeconds: Int?,
)
// feature/timer/.../data/repository/FocusRecordRepository.kt  (#406 소유)
internal class FocusRecordRepository { suspend fun save(record: FocusRecord) }
```

이 두 파일을 **위 형태 그대로 로컬에 만들어 두고 작업하십시오**(그래야 컴파일과 테스트가 돕니다). 다만 **커밋에는 절대 포함하지 마십시오.** `git add`로 파일을 하나씩 골라 담고, 커밋 전 `git status`로 이 두 파일이 미커밋으로 남아 있는지 확인하십시오. #406이 머지되면 제가 이 브랜치를 리베이스해 진짜 파일을 받습니다.

## 지켜야 할 규율

- **주석 규율**: 코드 주석은 현재형 제약과 근거만 남깁니다. 변경 서사("옛 방식 대신", "#N에서 바뀜")와 코드가 이미 말하는 내용의 중복을 쓰지 마십시오. 이슈 번호는 TODO에만 답니다. `internal` 심볼의 서술형 KDoc은 삭제가 기본이고, 남긴다면 "코드만으로 복원할 수 없고 다음 편집자가 실수할 사실"일 때만 한두 줄입니다. 기존 파일의 주석 밀도와 어조를 그대로 따르십시오.
- **커밋 규율**: 작업 단위로 쪼개 커밋하십시오(도메인 구간 상태 · 서비스 명령 분화 · 화면 배선 · 테스트가 각각 독립 단위입니다). 한 번에 몰아 커밋하지 마십시오. 커밋 메시지는 한국어 현재형으로 쓰고 제목 끝에 ` [#407]`을 붙이며, 마지막 줄에 `Co-Authored-By: Claude Opus 5 (1M context) <noreply@anthropic.com>`을 넣으십시오.
- 푸시하지 마십시오. PR도 만들지 마십시오.
- 빌드 검증은 하지 마십시오(#406이 들어온 뒤 제가 한 번에 돌립니다). 다만 `./gradlew :feature:timer:testDevDebugUnitTest`로 유닛 테스트는 돌려 통과를 확인하십시오. 테스트가 돌지 않으면 그 사실을 보고에 그대로 적으십시오.

## 보고

무엇을 어느 파일에 넣었는지, 커밋 목록, 테스트 실행 결과(통과/실패와 실제 출력)를 적으십시오. 설계에서 벗어난 판단을 했다면 그 지점과 근거를 밝히십시오. 하지 못한 것이 있으면 숨기지 말고 그대로 적으십시오.
