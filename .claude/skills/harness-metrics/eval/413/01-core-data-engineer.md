---
pr: 413
branch: "beom84/issue-406"
agent_type: "core-data-engineer"
model: "opus"
description: "core:database 스키마 확장"
dispatched_at: "2026-09-16T13:25:51.419Z"
ended_at: "2026-09-16T13:44:55.267Z"
calls: 38
base_commit: "aac0725e4d5b8fec04362eb1ea395f305aa4acb1"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-timer/d6fd16f4-c268-4040-81da-f0875be05cb0/subagents/agent-ae479be8b7118dc9d.jsonl"
---

저장소 `/Users/beom/orca/workspaces/Untangle/timer`, 브랜치 `beom84/issue-406`에서 작업합니다. issue #406(집중 기록의 저장 구조)의 `core:database` 몫을 구현해 주세요. **`core/database/` 아래 파일만 수정합니다** — `feature/` 아래는 다른 작업자가 같은 시각에 고치고 있으므로 절대 건드리지 마십시오. 커밋도 하지 마십시오(통합 담당이 모아서 쪼갭니다).

## 배경

집중 타이머가 잰 시간을 저장할 자리를 만듭니다. 누적 시간은 `tasks`의 컬럼 하나로 두고(읽는 화면이 조인 없이 한 행만 읽게 하려고), 언제 무엇을 했는지는 `focus_records`에 구간 단위로 쌓습니다(하위 작업별 시간을 남기려고). 두 자리가 어긋나면 `focus_records`가 정본이고 누적 컬럼이 사본입니다.

## 작업 1 — `TaskEntity`에 컬럼 둘 추가

- `focused_seconds`: INTEGER, NOT NULL, 기본값 0. Kotlin 프로퍼티는 `focusedSeconds: Int = 0`, `@ColumnInfo(name = "focused_seconds", defaultValue = "0")`. 그 행에 누적된 집중 초이며 하위 작업 행도 같은 컬럼을 씁니다.
- `completed_at`: TEXT, nullable. `completedAt: String? = null`. 완료로 바뀐 시각이며 기존 시각 컬럼과 같은 UTC ISO-8601 밀리초 형식입니다.

## 작업 2 — `focus_records` 테이블과 `FocusRecordEntity` 신설

컬럼은 아래 그대로입니다. 순서도 이대로 두십시오.

| 컬럼 | 타입 | Kotlin |
|---|---|---|
| `id` | TEXT, PK | `id: String` |
| `task_id` | TEXT NOT NULL | `taskId: String` |
| `root_task_id` | TEXT NOT NULL | `rootTaskId: String` |
| `started_at` | TEXT NOT NULL | `startedAt: String` |
| `ended_at` | TEXT NOT NULL | `endedAt: String` |
| `seconds` | INTEGER NOT NULL | `seconds: Int` |
| `mode` | TEXT NOT NULL | `mode: String` |
| `session_id` | TEXT NOT NULL | `sessionId: String` |
| `planned_seconds` | INTEGER nullable | `plannedSeconds: Int?` |
| `created_at` | TEXT NOT NULL | `createdAt: String` |

- 인덱스는 `task_id`·`root_task_id`·`started_at` 셋입니다.
- **외래키는 걸지 않습니다.** `tasks`는 soft delete 체계라 참조 대상 행이 사라지지 않고, 스펙도 인덱스만 요구합니다.
- `seconds`는 일시 정지를 뺀 실제 집중 초라서 `ended_at - started_at`과 같지 않을 수 있습니다. 그 사실만 짧은 주석으로 남기십시오.

## 작업 3 — DAO

`FocusRecordDao`를 신설합니다. `TaskDao`의 관례(읽기는 Flow, 쓰기는 suspend)를 따르되, 지금 호출자가 있는 것만 만듭니다.

```kotlin
@Insert suspend fun insert(record: FocusRecordEntity)
@Query("SELECT * FROM focus_records WHERE task_id = :taskId ORDER BY started_at")
suspend fun getByTask(taskId: String): List<FocusRecordEntity>
```

`TaskDao`는 세 곳을 고칩니다.

1. 누적 갱신 메서드 추가:
   ```kotlin
   @Query("UPDATE tasks SET focused_seconds = focused_seconds + :seconds, updated_at = :updatedAt WHERE id = :id")
   suspend fun addFocusedSeconds(id: String, seconds: Int, updatedAt: String)
   ```
2. `setStatus`가 완료 시각을 **함께** 쓰도록 시그니처를 넓힙니다. 상태와 완료 시각이 한 지점에서만 바뀌게 하는 것이 목적이므로, 호출자가 빠뜨릴 수 없도록 인자를 필수로 둡니다.
   ```kotlin
   @Query("UPDATE tasks SET status = :status, completed_at = :completedAt, updated_at = :updatedAt WHERE id = :id")
   suspend fun setStatus(id: String, status: String, completedAt: String?, updatedAt: String)
   ```
   호출자는 `feature/` 아래에 둘 있는데 그쪽은 다른 작업자가 같은 계약으로 고치고 있으니 손대지 마십시오.
3. `restore`(보관함 되돌리기)는 `status = 'active'`로 되돌리므로 `completed_at = NULL`을 함께 써야 합니다. 완료가 아닌 행에 완료 시각이 남으면 두 값이 어긋납니다.

## 작업 4 — DB version과 마이그레이션

- `UntangleDatabase`의 version을 8로 올리고 `entities`에 `FocusRecordEntity`를 더하며 `focusRecordDao()` accessor를 추가합니다.
- `DatabaseModule`에 `MIGRATION_7_8`을 만들어 `addMigrations`에 등록하고, `provideFocusRecordDao`를 추가합니다. 마이그레이션은 컬럼 둘 추가, 테이블 하나 생성, 인덱스 셋 생성입니다. **이미 완료 상태인 기존 행의 `completed_at`은 `null`로 남깁니다** — 언제 완료했는지 알 수 없는 값을 지어내지 않습니다.
- 마이그레이션이 만드는 DDL은 Room이 마이그레이션 직후 스키마를 검증하므로 내보낸 스키마 JSON과 정확히 같아야 합니다.
- 모듈을 빌드해 `core/database/schemas/com.untangle.core.database.UntangleDatabase/8.json`을 내보내고 그 파일이 생겼는지 확인하십시오.

## 작업 5 — 테스트

기존 테스트는 전부 Robolectric JVM 테스트입니다(`core/database/src/test/`). 계측 테스트를 새로 만들지 마십시오.

- `TaskDaoTest`에 더합니다: 누적 갱신이 값을 더한다(덮어쓰지 않는다) · 완료로 바꾸면 `completed_at`이 채워지고 완료를 풀면 `null`이 된다 · 보관함 되돌리기가 `completed_at`을 비운다.
- `FocusRecordDaoTest`를 새로 만들어 구간 삽입과 조회를 확인하고, **`TransactionRunner`로 묶은 삽입과 누적 갱신이 도중에 실패하면 어느 쪽도 바뀌지 않는다**는 케이스를 포함하십시오. 이것이 실제 저장 경로(`feature:timer`)가 쓰는 조합이므로 그 조합 그대로 재현해야 합니다.
- `DatabaseMigrationPolicyTest`: `SHIPPED_VERSION_AHEAD_OF_CODE`를 9로 밀고, v6 실사용자 DB를 심어 올리는 기존 테스트가 v8까지 올라간 뒤 기존 행의 `focused_seconds`가 0이고 `completed_at`이 `null`이며 `focus_records` 테이블이 존재한다는 것까지 단언하도록 넓히십시오.
- 테스트를 실제로 실행해 통과를 확인하십시오(`./gradlew :core:database:testDebugUnitTest`).

## 작업 6 — 모듈 문서

`core/database/CLAUDE.md`의 "여기 두는 것" 인벤토리에 `focus_records`와 `FocusRecordDao`를 더하고, 테이블이 `tasks` 하나뿐이라고 적힌 서술을 고치십시오. 소비처 서술(누가 이걸 쓰는가)에 `feature:timer`가 집중 기록을 쓴다는 사실을 반영하십시오.

## 주석 규율 (반드시 지킬 것)

- 코드 주석은 **현재형 제약과 근거만** 남깁니다. 변경 서사("이전에는", "#406에서 추가")·코드가 이미 말하는 내용의 중복·`internal`/`private` 심볼의 서술형 KDoc은 금지입니다. 이슈 번호는 TODO에만 씁니다.
- 남길 가치가 있는 것은 "코드만으로는 복원할 수 없고 다음 편집자가 실수할 사실"뿐입니다(예: `seconds`가 경과 시간과 다른 이유, 외래키를 걸지 않은 이유).
- 커밋 전에 `.claude/skills/gradle-build-check/` 아래의 `added-comments.sh`를 실행해 자신이 더한 주석을 감사하고, 그 결과를 보고에 한 줄로 적으십시오.

## 보고

무엇을 어떤 파일에 만들었는지, 테스트 실행 결과(통과 개수와 실패 여부), 스키마 JSON 생성 여부, 주석 감사 결과를 한국어로 간결하게 적어 주십시오. 스펙과 다르게 구현한 부분이 있으면 반드시 그 사실과 이유를 밝혀 주십시오.
