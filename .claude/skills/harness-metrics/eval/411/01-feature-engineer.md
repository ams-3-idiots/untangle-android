---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "타이머 세션 상태·서비스 확장"
dispatched_at: "2026-09-16T08:43:30.719Z"
ended_at: "2026-09-16T08:48:59.116Z"
calls: 18
base_commit: "d5253efe1172c77c6629a51f6652862fc0ac53ae"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-timer/38f71ee0-ccea-4310-ba75-b27e0ae2c390/subagents/agent-a525d88061a2c842f.jsonl"
---

저장소 `/Users/beom/orca/workspaces/Untangle/timer`(git worktree, 브랜치 `beom84/issue-404`)에서 GitHub issue #404의 일부를 구현합니다. `feature:timer` 모듈은 바로 앞 이슈 #403에서 방금 만들어진 것이므로 기존 코드를 먼저 전부 읽고 그 관례를 따르십시오.

## 먼저 읽을 것

- `feature/timer/CLAUDE.md` — 이 모듈의 역할·관례·제약이 전부 적혀 있습니다.
- `feature/timer/src/main/kotlin/com/untangle/feature/timer/` 아래 전체 소스.
- `gh issue view 404`로 이슈 본문의 결정 D4·D5와 규칙 R3·R4를 확인하십시오.

## 당신이 소유하는 파일 (이 목록 밖의 파일은 고치지 마십시오)

- `domain/model/TimerSession.kt`
- `data/TimerSessionHolder.kt`
- `service/TimerService.kt` · `service/TimerServiceCommands.kt` · `service/TimerNotifier.kt`
- `TimerSessionRestore.kt`
- `presentation/TimerScreen.kt` (컴파일을 유지하는 최소 배선만)
- `src/main/res/values/strings.xml`
- `src/test/.../domain/model/TimerSessionTest.kt` · `src/test/.../data/TimerSessionHolderTest.kt`

`data/repository/` 아래 두 파일은 다른 에이전트가 동시에 고치고 있으니 **절대 열어 쓰지 마십시오**(읽는 것은 가능합니다).

## 구현할 것

### 1. 세션의 다섯 상태를 파생으로 읽는다

`domain/model/`에 `TimerPhase` enum(`READY`·`RUNNING`·`PAUSED`·`FINISHED`·`BREAK`)을 두고, 세션에서 상태를 파생하는 확장 함수를 만듭니다. 상태를 나타내는 필드를 `TimerSession`에 새로 더하지 마십시오. 다섯 상태는 이미 있는 값에서 전부 나옵니다.

```
세션이 null              -> READY
mode == BREAK            -> BREAK
pausedAtElapsed != null  -> PAUSED
remainingMillis == 0     -> FINISHED
그 밖                    -> RUNNING
```

시그니처는 `internal fun TimerSession?.phase(nowElapsed: Long): TimerPhase`로 두어 null 세션까지 한 함수가 답하게 하십시오. 화면과 알림이 같은 상태 집합을 보고 그려야 한다는 것이 규칙 R3이므로, 알림도 이 함수를 씁니다.

### 2. 홀더가 세션과 함께 단조 시각을 방출한다

`TimerSessionHolder`에 `nowElapsed: StateFlow<Long>`를 더합니다. ViewModel이 시계를 스스로 읽지 않고 구독만 하게 하려는 것입니다(결정 D4·D5).

- `set(session: TimerSession?, nowElapsed: Long)`으로 두 값을 함께 쓰게 하여 "세션이 있으면 시각도 유효하다"를 불변식으로 만드십시오.
- 매 틱에 시각만 갱신하는 `tick(nowElapsed: Long)`을 따로 둡니다.
- 지금 있는 `update(transform:)`은 호출자가 없습니다. 지우십시오(테스트도 함께 정리).
- `nowElapsed`의 초기값은 `0L`로 두십시오. 유닛 테스트에서 `SystemClock`을 부를 수 없습니다.

`TimerSessionRestore`와 `TimerService`가 홀더에 세션을 넣는 자리마다 그 시점의 `SystemClock.elapsedRealtime()`을 함께 넣도록 고칩니다.

### 3. 서비스가 완료 상태를 남기고 휴식 세션을 시작한다

지금 ticker는 남은 시간이 0이 되면 곧장 `stopSession()`으로 세션을 없앱니다. 규칙 R3의 전이도는 `진행 -> 완료`이고 완료 화면에서 사용자가 네 갈래(할 일 완료·추가 집중·5분 휴식·완료하지 않고 끝내기)를 고르므로, **포모 세션은 0에 닿아도 살아 있어야 합니다.**

- ticker는 매 회 `holder.tick(now)`를 먼저 쓰고 남은 시간을 계산합니다. 화면의 초 단위 갱신이 이 틱을 타고 갑니다.
- 남은 시간이 0이면: 모드가 `POMODORO`면 세션을 홀더에 그대로 둔 채 알림만 완료 문구로 바꾸고 서비스는 떠 있습니다. 모드가 `BREAK`면 지금처럼 세션을 정리하고 내려갑니다(휴식은 5분이 지나면 스스로 준비로 돌아간다는 R3).
- `ACTION_START`에 모드를 실어 보낼 수 있게 엑스트라를 하나 더합니다. 휴식 시작이 이 경로로 들어옵니다. 엑스트라가 없으면 포모입니다.
- 알림 문구: 완료 상태에서는 중지·재개 액션 버튼을 붙이지 않고 문구만 "시간이 다 됐어요" 계열로 바꿉니다. `TimerNotifier`가 `isPaused: Boolean` 대신 `TimerPhase`를 받게 고치십시오. 소리와 진동은 이슈 #400의 U1이 아직 정해지지 않았으므로 채널 중요도(`IMPORTANCE_LOW`)를 그대로 둡니다.

### 4. 서비스로 들어가는 통로를 클래스로 묶는다

ViewModel이 `Context`를 직접 들고 인텐트를 만들면 유닛 테스트에서 그 경로를 부를 수 없습니다. `service/TimerCommands.kt`에 주입 가능한 `internal class TimerCommands @Inject constructor(@ApplicationContext context)`를 두고 `start(taskId, durationMillis, mode)` · `pause()` · `resume()` · `finish()` · `restore()`를 제공하십시오. 지금 있는 `Context.sendTimerCommand`·`Context.startTimerSession` 확장 함수는 이 클래스 안으로 흡수해 지우고, `timerCommandIntent`는 `TimerNotifier`도 쓰므로 남깁니다. `TimerSessionRestore`도 이 클래스를 쓰게 고칩니다.

### 5. 임시 화면은 컴파일만 유지한다

`presentation/TimerScreen.kt`는 다음 작업이 `TimerViewModel`로 다시 씁니다. 위 변경으로 깨지는 자리만 최소로 고치십시오. 이 파일에 시간을 들이지 마십시오.

### 6. 테스트

`TimerSessionTest`에 `phase()`의 다섯 갈래를 고정하는 테스트를 더하고, `TimerSessionHolderTest`를 새 API에 맞춥니다. 이미 있는 테스트(정지·재개·경과)는 그대로 둡니다.

## 지켜야 할 규약

- **주석 규율**: 코드 주석은 현재형 제약과 근거만 남깁니다. 변경 서사("옛 X 대신", "#N에서 바뀜")와 코드가 이미 말하는 내용의 중복을 쓰지 마십시오. `internal` 심볼의 서술형 KDoc은 삭제가 기본이며, "코드만으로 복원할 수 없고 다음 편집자가 실수할 사실"일 때만 한두 줄 남깁니다.
- **문자열 리소스 규율**: 사용자에게 보이는 문구는 전부 `feature/timer/src/main/res/values/strings.xml`에 `timer_` 접두로 둡니다. 키를 더하기 전에 같은 값이 그 파일에 이미 있는지 확인하고, 있으면 재사용하십시오(한 모듈 안의 값 중복은 `:app`의 테스트가 실패로 잡습니다).
- **`domain/`은 `core:common`을 의존하지 않습니다.**
- 진입점 둘(`timerEntry`·`TimerSessionRestore`) 외의 모든 심볼은 `internal`입니다.

## 하지 말 것

- **커밋하지 마십시오.** 파일만 남기면 조율자가 커밋 단위로 나누어 커밋합니다.
- **Gradle 빌드나 테스트를 실행하지 마십시오.** 다른 에이전트가 같은 워크트리에서 동시에 일하고 있어 Gradle 락이 부딪칩니다. 빌드 검증은 통합 후 조율자가 한 번에 합니다.

## 보고

무엇을 어느 파일에 어떻게 두었는지, 그리고 다음 작업(ViewModel)이 쓸 공개 심볼의 정확한 시그니처(`TimerPhase` 값·`phase()`·`TimerCommands`의 메서드·홀더의 프로퍼티)를 목록으로 적어 주십시오.
