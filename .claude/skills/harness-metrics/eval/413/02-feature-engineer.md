---
pr: 413
branch: "beom84/issue-406"
agent_type: "feature-engineer"
model: "opus"
description: "feature 저장 경로와 완료 시각"
dispatched_at: "2026-09-16T13:26:33.727Z"
ended_at: "2026-09-16T13:44:44.669Z"
calls: 40
base_commit: "aac0725e4d5b8fec04362eb1ea395f305aa4acb1"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-timer/d6fd16f4-c268-4040-81da-f0875be05cb0/subagents/agent-a2c9f237b67af5831.jsonl"
---

저장소 `/Users/beom/orca/workspaces/Untangle/timer`, 브랜치 `beom84/issue-406`에서 작업합니다. issue #406(집중 기록의 저장 구조)의 피처 몫을 구현해 주세요. **`feature/timer/`와 `feature/todo/` 아래 파일만 수정합니다** — `core/database/` 아래는 다른 작업자가 같은 시각에 고치고 있으므로 절대 건드리지 마십시오. 커밋도 하지 마십시오(통합 담당이 모아서 쪼갭니다).

## 지금은 컴파일되지 않는 상태로 작업합니다

의존하는 `core:database` 변경이 아직 들어오지 않았으므로 빌드가 실패합니다. **빌드를 시도하지 말고** 아래 계약이 이미 존재한다고 가정하고 코드를 쓰십시오. 빌드 검증은 통합 담당이 두 갈래를 합친 뒤 한 번에 합니다.

### `core:database`가 곧 제공할 계약 (이대로 확정됨)

```kotlin
// com.untangle.core.database.model.FocusRecordEntity — 테이블 focus_records
data class FocusRecordEntity(
    val id: String,                // TEXT PK
    val taskId: String,            // task_id
    val rootTaskId: String,        // root_task_id
    val startedAt: String,         // started_at, UTC ISO-8601 밀리초
    val endedAt: String,           // ended_at, 같은 형식
    val seconds: Int,
    val mode: String,              // 'pomodoro' 또는 'stopwatch'
    val sessionId: String,         // session_id
    val plannedSeconds: Int?,      // planned_seconds, 스톱워치는 null
    val createdAt: String,         // created_at, 같은 형식
)

// com.untangle.core.database.dao.FocusRecordDao
suspend fun insert(record: FocusRecordEntity)
suspend fun getByTask(taskId: String): List<FocusRecordEntity>

// com.untangle.core.database.dao.TaskDao — 추가
suspend fun addFocusedSeconds(id: String, seconds: Int, updatedAt: String)
// com.untangle.core.database.dao.TaskDao — 시그니처 변경(완료 시각이 필수 인자가 됨)
suspend fun setStatus(id: String, status: String, completedAt: String?, updatedAt: String)
```

`TaskEntity`에는 `focusedSeconds: Int`와 `completedAt: String?`가 더해집니다. 트랜잭션은 이미 있는 `com.untangle.core.database.TransactionRunner` seam으로 묶습니다(새로 만들지 마십시오).

## 작업 1 — `feature:timer`가 구간 저장 경로를 갖는다

집중 구간 하나를 저장하면 `focus_records`에 행이 하나 늘고, 귀속 대상 `tasks` 행의 누적이 그만큼 커집니다. 둘은 **반드시 한 트랜잭션**입니다 — 한쪽만 쓰이면 배지 값과 이력이 갈립니다.

- `domain/model/FocusRecord.kt`를 새로 만듭니다. 저장 시점에만 알 수 있는 값만 담고, 행 식별자와 생성 시각은 저장하는 쪽이 만듭니다.
  ```kotlin
  internal data class FocusRecord(
      val taskId: String,
      val rootTaskId: String,
      val startedAt: Instant,
      val endedAt: Instant,
      val seconds: Int,
      val mode: TimerMode,
      val sessionId: String,
      val plannedSeconds: Int?,
  )
  ```
- `data/repository/FocusRecordRepository.kt`를 새로 만듭니다. 이 모듈의 기존 관례대로 인터페이스 없는 concrete class에 생성자 주입만 씁니다(`TaskRepository`가 본보기입니다). `FocusRecordDao`·`TaskDao`·`TransactionRunner`를 받아 저장 함수 하나를 엽니다.
  - 한 트랜잭션 안에서: 구간 행 삽입 → 귀속 대상(`taskId`) 행의 누적 갱신 → **`rootTaskId`가 `taskId`와 다르면 부모 행의 누적도 같은 값만큼 갱신**.
  - 부모도 함께 올리는 이유는 할 일의 누적이 "그 할 일과 하위 작업 전체에 쓴 시간"이라는 뜻이기 때문입니다. 그래서 하위 작업들의 합과 할 일의 누적은 일치하지 않습니다. 이 사실은 짧은 주석으로 남길 가치가 있습니다.
  - `id`는 이 저장소가 `tasks` 행 id를 만들 때 쓰는 방식과 같게 만드십시오(`feature/todo`의 생성 지점을 확인해 맞추십시오).
  - `Instant` → 문자열 변환은 `core:common`의 기존 확장을 쓰십시오(`utcNowIsoMillis`와 같은 자리에 있습니다). 새 변환 유틸을 만들지 마십시오.
  - `TimerMode` → `mode` 문자열 매핑에서 `BREAK`는 저장 대상이 아닙니다(휴식은 집중한 시간이 아니라 구간을 만들지 않습니다). 표현할 수 없는 경우이므로 그 사실이 드러나게 처리하십시오.
- **구간을 언제 확정하고 무엇에 귀속시킬지는 이번 범위가 아닙니다**(issue #407). ViewModel·화면·서비스는 건드리지 마십시오. `TimerViewModel.kt`와 `TimerContract.kt`는 다른 브랜치가 크게 고치고 있으므로 특히 손대면 안 됩니다.

## 작업 2 — 완료 상태를 쓰는 경로가 완료 시각을 함께 쓴다

`tasks`의 상태가 `done`으로 바뀌는 쓰기와 완료 시각을 채우는 쓰기는 같은 지점에서 함께 해야 합니다. 완료를 풀면 `null`로 되돌리되 누적 집중 시간은 건드리지 않습니다(완료를 푼다고 이미 집중한 시간이 사라지지는 않습니다).

- `feature/timer/data/repository/TaskRepository.kt`의 `setStatus`: 완료면 지금 시각, 아니면 `null`을 넘깁니다.
- `feature/todo/data/repository/TodoRepositoryImpl.kt`의 `setStatus`: 같은 방식입니다. 도메인 인터페이스(`TodoRepository.setStatus(id, status)`)는 그대로 두십시오 — 저장 시각을 만드는 것은 데이터 층 책임입니다.
- 이 두 곳이 완료를 쓰는 모든 경로(홈 카드 체크·하위 작업 체크·수정 시트 저장·타이머 화면 체크·타이머 완료 버튼)가 지나는 자리입니다. 다른 곳에 시각 생성 코드를 흩지 마십시오.

## 작업 3 — 테스트

- `feature/timer`에 `FocusRecordRepositoryTest`를 만듭니다. 이 모듈의 기존 테스트 스타일(JUnit + Truth + MockK + coroutines-test)을 따르십시오. 확인할 것: 구간을 저장하면 삽입과 누적 갱신이 **함께** 일어난다 · 귀속 대상이 하위 작업이면 부모 행의 누적도 같은 값만큼 오른다 · 귀속 대상이 할 일 자신이면 누적 갱신이 한 번만 일어난다 · 쓰기가 트랜잭션 안에서 실행된다.
- `TaskRepositoryTest`에 완료 시각 케이스를 더합니다(완료면 값이 실리고 완료 해제면 `null`).
- `feature/todo`의 `TodoRepositoryImplTest`에도 같은 케이스를 더합니다.
- 실제 DB를 띄우는 테스트는 `core:database` 쪽이 맡으니(그쪽 작업자가 트랜잭션 롤백까지 검증합니다) 여기서는 Robolectric을 새로 들이지 마십시오.

## 작업 4 — 모듈 문서

`feature/timer/CLAUDE.md`의 "여기 두는 것" 인벤토리와 소비처 서술에 집중 기록 저장 경로를 반영하십시오. `feature/todo` 문서는 완료 시각을 함께 쓴다는 사실이 기존 서술과 어긋나는 경우에만 고치십시오.

## 주석 규율 (반드시 지킬 것)

- 코드 주석은 **현재형 제약과 근거만** 남깁니다. 변경 서사("이전에는", "#406에서 추가")·코드가 이미 말하는 내용의 중복·`internal`/`private` 심볼의 서술형 KDoc은 금지입니다. 이슈 번호는 TODO에만 씁니다.
- 남길 가치가 있는 것은 "코드만으로는 복원할 수 없고 다음 편집자가 실수할 사실"뿐입니다(예: 부모 누적을 함께 올리는 이유).
- 마친 뒤 `.claude/skills/gradle-build-check/` 아래의 `added-comments.sh`를 실행해 자신이 더한 주석을 감사하고, 그 결과를 보고에 한 줄로 적으십시오.

## 보고

무엇을 어떤 파일에 만들었는지, 테스트로 무엇을 확인하게 했는지, 주석 감사 결과를 한국어로 간결하게 적어 주십시오. 계약과 다르게 구현한 부분이 있으면 반드시 그 사실과 이유를 밝혀 주십시오. 빌드는 하지 않았다는 점도 함께 적어 주십시오.
