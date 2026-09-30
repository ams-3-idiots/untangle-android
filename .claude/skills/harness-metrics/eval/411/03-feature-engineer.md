---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "세션 식별자와 계획 시간 추가"
dispatched_at: "2026-09-16T08:46:58.178Z"
ended_at: "2026-09-16T08:47:26.736Z"
calls: 3
base_commit: "d5253efe1172c77c6629a51f6652862fc0ac53ae"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-timer/8ae0a288-1816-4cb6-bd02-6be8bf7d5106/subagents/agent-af51364264a9b5881.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer`이며 브랜치는 `beom84/issue-403`입니다. 이 워크트리에서만 작업하고 원본 저장소로 이동하지 마세요. 이 브랜치에는 이미 커밋 9건이 올라가 있고 PR #410이 머지 대기 중입니다.

## 배경

타이머로 잰 시간을 나중에 통계로 보여주기로 정해졌습니다. 그 기록은 후속 이슈 #406이 만들 `focus_records` 테이블에 쌓이는데, 그 테이블이 **세션 식별자(`session_id`)와 계획 시간(`planned_seconds`)** 두 컬럼을 갖기로 확정됐습니다. 이유는 이렇습니다.

- `focus_records`는 집중 **구간**이 행 하나라 한 세션이 여러 행으로 쪼개집니다. 세션 식별자가 없으면 "오늘 몇 번 집중했나"·"평균 세션 길이" 같은 세션 단위 집계를 낼 수 없습니다. 같은 할 일로 오전과 오후에 두 번 집중하면 `root_task_id`로는 두 세션이 구분되지 않습니다.
- 계획 시간이 없으면 "25분을 정해 20분 했다"와 "20분을 정해 다 채웠다"가 구분되지 않습니다.

이 두 값은 **행을 쓰는 순간에만 알 수 있어 나중에 소급해서 채울 수 없습니다.** 그래서 세션이 그 값들을 처음부터 들고 있어야 하고, 그것이 이 작업입니다.

## 수행할 작업

세션에 고유 식별자와 계획 시간을 더합니다. 두 값 모두 **프로세스가 죽었다 복원되어도 그대로 유지**되어야 합니다 — 복원된 세션이 끝날 때 그 구간들이 같은 세션으로 묶여야 하기 때문입니다.

### 1. `core:database` — `TimerSessionEntity`에 컬럼 둘 추가

- `sessionId: String` (`@ColumnInfo(name = "session_id")`, NOT NULL) — 세션마다 발급되는 UUID. PK인 `id`는 여전히 항상 `1`이고(행이 하나뿐), 이 컬럼이 "어느 세션인가"를 답합니다. 둘의 역할이 다르다는 것을 KDoc 한 줄로 남기세요.
- `plannedSeconds: Int?` (`@ColumnInfo(name = "planned_seconds")`, nullable) — 그 세션에 정한 시간(초). 지금은 포모뿐이라 항상 값이 있지만, 시간 제한이 없는 스톱워치 모드(후속 #401)가 `null`을 쓰므로 nullable입니다.

**DB version은 8 그대로 둡니다.** 이 브랜치의 `MIGRATION_7_8`이 아직 머지되지 않아 `timer_session` 테이블 자체가 릴리스된 적이 없습니다. 새 마이그레이션을 추가하지 말고 **기존 `MIGRATION_7_8`의 `CREATE TABLE` 문을 고치세요.**

고친 뒤 반드시 다음으로 대조하세요.
- `./gradlew :core:database:compileDevDebugKotlin`으로 스키마 JSON을 다시 내보냅니다.
- `core/database/schemas/com.untangle.core.database.UntangleDatabase/8.json`의 `timer_session` `createSql`에서 `${TABLE_NAME}`을 `timer_session`으로 바꾼 문자열이 `MIGRATION_7_8`의 `execSQL` 인자와 **문자 단위로 같아야** 합니다. 어긋나면 Room이 런타임에 스키마 불일치로 실패합니다.
- 갱신된 8.json이 커밋에 포함되어야 합니다.

### 2. `feature:timer` — 도메인 모델

`domain/model/TimerSession.kt`의 `TimerSession`에 두 필드를 더합니다.
- `val id: String` — 세션 UUID
- `val plannedMillis: Long?` — 정한 시간. **도메인은 밀리초를 씁니다**(`endsAtElapsed`·`remainingMillis`와 같은 단위여야 혼용 버그가 안 납니다). 초 단위 변환은 저장할 때 `TimerSessionStore`가 한 곳에서만 합니다.

필드 위치는 기존 필드들과 어울리게 두되, 기존 함수(`remainingMillis`·`isPaused`·`resumedAt`·`pausedAt`)의 동작은 바뀌지 않습니다.

### 3. `feature:timer` — 저장과 복원

`data/repository/TimerSessionStore.kt`의 `save`와 `restore`가 두 값을 왕복시킵니다.
- `save`: `session.id` → `sessionId`, `session.plannedMillis` → `plannedSeconds`(밀리초 → 초)
- `restore`: 그 반대. **복원된 세션의 `id`는 저장된 값 그대로여야 합니다** — 새로 발급하면 프로세스 죽음을 사이에 둔 구간들이 다른 세션으로 갈립니다.

### 4. `feature:timer` — 세션 발급

`service/TimerService.kt`의 `start()`가 세션을 만들 때 `id = UUID.randomUUID().toString()`, `plannedMillis = durationMillis`를 채웁니다. 복원 경로(`restoreSession`)는 저장된 세션을 그대로 쓰므로 새로 발급하지 않습니다.

### 5. 테스트

기존 테스트가 `TimerSession`을 만드는 자리들이 새 필드 때문에 고쳐져야 합니다. 그리고 다음을 **새로 추가**하세요.
- `TimerSessionStoreTest`: 저장한 뒤 복원하면 **세션 id가 그대로 유지된다**(단조 기준점이 다른 상황에서도). 이것이 이 작업의 핵심 불변식입니다.
- `TimerSessionStoreTest`: 계획 시간이 밀리초 ↔ 초로 왕복해도 값이 보존된다.

`./gradlew :feature:timer:testDevDebugUnitTest`로 전부 green인지 확인하세요.

### 6. 문서

- `core/database/CLAUDE.md`의 `TimerSessionEntity` 항목에 두 컬럼을 더하고, `id`(항상 1)와 `session_id`(세션마다 다름)의 역할 차이를 적으세요.
- `feature/timer/CLAUDE.md`의 "세션의 영속과 복원" 절에 **세션 id가 복원을 넘어 유지되어야 하는 이유**(구간들이 같은 세션으로 묶여야 한다)를 한 줄 더하세요. 기존 서술의 밀도를 그대로 따르세요.

## 반드시 지킬 제약

- **가시성**: 새 심볼을 만들 일은 없지만, 만든다면 `internal`입니다.
- **의존**: `feature:todo`의 어떤 심볼도 쓰지 않습니다.
- **단위 혼용 금지**: 도메인은 밀리초, DB는 초입니다. 변환은 `TimerSessionStore` 한 곳에서만 합니다.
- **주석 규율**: 코드 주석은 현재형 제약과 근거만 남깁니다. 변경 서사("#403에서 추가", "기존 X 대신", "통계를 위해 나중에 쓸 것이다")를 쓰지 마세요. `id`와 `session_id`의 역할 차이, 복원 시 id를 새로 발급하면 안 되는 이유처럼 다음 편집자가 틀릴 사실만 한두 줄로 남기세요. 작업을 마치면 `.claude/skills/gradle-build-check/scripts/added-comments.sh`로 추가된 주석을 훑고 판정 결과를 보고하세요.

## 검증

`./gradlew :app:assembleDevDebug :app:assembleProdRelease :feature:timer:testDevDebugUnitTest :core:database:testDevDebugUnitTest` 로 마무리하세요.

## 완료 뒤 보고할 것

- 수정한 파일 목록
- `MIGRATION_7_8`의 `execSQL` 문자열과 8.json `createSql`이 일치함을 확인한 근거(두 문자열 인용)
- 새로 추가한 테스트가 무엇을 검증하는지
- 빌드·테스트 결과
- 주석 감사 결과

커밋은 하지 마세요. 통합은 제가 합니다. 보고는 한국어로 작성하되 코드 식별자는 원문 그대로 두세요.
