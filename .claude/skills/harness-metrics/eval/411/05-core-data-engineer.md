---
pr: 411
branch: "beom84/issue-404"
agent_type: "core-data-engineer"
model: "opus"
description: "세션 식별자와 계획 시간 추가"
dispatched_at: "2026-09-16T08:53:11.711Z"
ended_at: "2026-09-16T08:57:07.373Z"
calls: 22
base_commit: "4c228e3c8c6ef8f9c65a91bcd7b24b139c6351ab"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/38f71ee0-ccea-4310-ba75-b27e0ae2c390/subagents/agent-a25f5393079395e54.jsonl"
---

저장소 `/Users/beom/orca/workspaces/Untangle/timer`(git worktree, 브랜치 `beom84/issue-404`)에서 타이머 세션 모델에 값 둘을 더합니다. 다른 에이전트가 같은 모듈의 `presentation/` 패키지와 `res/values/strings.xml`을 동시에 고치고 있으니 **그 둘은 열지 마십시오.**

## 왜 넣는가

타이머로 잰 시간을 나중에 통계로 보여주기로 확정됐습니다. 그 기록은 후속 이슈(#402)가 만들 `focus_records` 테이블에 쌓이는데, 집중 **구간** 하나가 행 하나라 한 세션이 여러 행으로 쪼개집니다.

- 세션 식별자가 없으면 "오늘 몇 번 집중했나"와 "평균 세션 길이"를 낼 수 없습니다. 같은 할 일로 오전과 오후에 두 번 집중하면 `task_id`만으로는 두 세션이 구분되지 않기 때문입니다.
- 계획 시간이 없으면 "25분을 정해 20분 했다"와 "20분을 정해 다 채웠다"가 구분되지 않습니다.
- 두 값은 **행을 쓰는 순간에만 알 수 있어 나중에 소급해 채울 수 없습니다.** 그래서 세션이 처음부터 들고 있어야 합니다.

## 먼저 읽을 것

- `feature/timer/CLAUDE.md`와 `core/database/CLAUDE.md`
- `core/database/src/main/kotlin/.../model/TimerSessionEntity.kt` · `dao/TimerSessionDao.kt` · 마이그레이션이 사는 파일
- `feature/timer/src/main/kotlin/.../domain/model/TimerSession.kt` · `data/repository/TimerSessionStore.kt` · `service/TimerService.kt`
- 그 테스트들

## 넣을 것

### 1. `core:database` — `TimerSessionEntity`

- `sessionId: String`(`@ColumnInfo(name = "session_id")`, NOT NULL) — 세션마다 발급되는 UUID.
- `plannedSeconds: Int?`(`@ColumnInfo(name = "planned_seconds")`, nullable) — 그 세션에 정한 시간(초). 시간 제한이 없는 스톱워치(#401)가 `null`을 씁니다.

PK인 `id`는 여전히 항상 `1`입니다(진행 중인 세션은 한 번에 하나라 행이 하나뿐). `session_id`는 "어느 세션인가"를 답하는 별개의 값이며, 두 컬럼의 역할이 다르다는 것을 KDoc 한 줄로 남기십시오.

**DB version은 8 그대로 둡니다.** 이 브랜치의 `MIGRATION_7_8`은 아직 머지되지 않아 `timer_session` 테이블이 릴리스된 적이 없습니다. 새 마이그레이션을 더하지 말고 **기존 `MIGRATION_7_8`의 `CREATE TABLE` 문을 고치십시오.**

고친 뒤 반드시 대조하십시오. `./gradlew :core:database:compileDevDebugKotlin`으로 스키마 JSON(`schemas/.../8.json`)을 다시 내보내고, 그 안 `timer_session`의 `createSql`에서 `${TABLE_NAME}`을 `timer_session`으로 바꾼 문자열이 `MIGRATION_7_8`의 `execSQL` 인자와 **문자 단위로 같아야** 합니다. 어긋나면 Room이 런타임에 실패합니다. 갱신된 `8.json`도 결과물에 포함됩니다. 이 모듈은 Gradle을 돌려도 됩니다(다른 에이전트는 빌드를 돌리지 않습니다).

### 2. `feature:timer` — `TimerSession`

- `val id: String` — 세션 UUID.
- `val plannedMillis: Long?` — 정한 시간. **도메인은 밀리초를 씁니다**(`endsAtElapsed`·`remainingMillis`와 단위가 같아야 혼용 버그가 나지 않습니다). 초 변환은 저장할 때 `TimerSessionStore` 한 곳에서만 합니다.

### 3. `TimerSessionStore`

`save`와 `restore`가 두 값을 왕복시킵니다. **복원된 세션의 `id`는 저장된 값 그대로여야 합니다** — 새로 발급하면 프로세스 죽음을 사이에 둔 구간들이 다른 세션으로 갈립니다. 이것이 이 변경의 핵심 불변식이므로 테스트로 고정하십시오(저장 → 다른 단조 기준점에서 복원 → id가 같다).

### 4. `TimerService.start()`

세션을 만들 때 `id = UUID.randomUUID().toString()`, `plannedMillis = durationMillis`를 넣습니다. 복원 경로(`restoreSession`)는 저장된 세션을 그대로 쓰므로 새로 발급하지 않습니다.

### 5. 모듈 문서

- `core/database/CLAUDE.md`의 `TimerSessionEntity` 항목에 두 컬럼과 `id`/`session_id`의 역할 차이를 적습니다.
- `feature/timer/CLAUDE.md`의 "세션의 영속과 복원" 절에 세션 id가 복원을 넘어 유지되어야 하는 이유를 적습니다.

`docs/decisions/changelog.md`는 조율자가 고치므로 건드리지 마십시오.

## 지켜야 할 규약

- **주석 규율**: 코드 주석은 현재형 제약과 근거만 남깁니다. 변경 서사("옛 X 대신", "#N에서 바뀜")와 코드가 이미 말하는 내용의 중복을 쓰지 마십시오. `internal` 심볼의 서술형 KDoc은 삭제가 기본이며, "코드만으로 복원할 수 없고 다음 편집자가 실수할 사실"일 때만 한두 줄 남깁니다. 마치기 전 `scripts/added-comments.sh`로 자기 주석을 감사하십시오.
- 이 변경으로 기존 테스트의 `TimerSession(...)` 생성자 호출이 깨집니다. `src/test/` 아래에서 `presentation/` 패키지를 **뺀** 나머지는 당신이 고치십시오. `presentation/` 아래 테스트는 다른 에이전트가 지금 만들고 있으니 건드리지 마십시오.

## 하지 말 것

- **커밋하지 마십시오.** 조율자가 커밋합니다.
- `feature/timer`의 `presentation/` 패키지와 `res/values/strings.xml`을 고치지 마십시오.
- `:app` 전체 빌드는 돌리지 마십시오(조율자가 마지막에 한 번 돌립니다). `:core:database`와 `:feature:timer`의 컴파일·유닛 테스트까지만 돌리십시오.

## 보고

바뀐 파일과 시그니처, 스키마 JSON과 마이그레이션 SQL을 문자 단위로 대조한 결과(무엇과 무엇을 비교했는지), 돌린 Gradle 태스크와 그 결과를 적어 주십시오.
