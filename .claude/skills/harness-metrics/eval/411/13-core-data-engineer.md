---
pr: 411
branch: "beom84/issue-404"
agent_type: "core-data-engineer"
model: "opus"
description: "core:database 세션 테이블 제거"
dispatched_at: "2026-09-16T10:44:39.513Z"
ended_at: "2026-09-16T10:46:11.940Z"
calls: 11
base_commit: "2096ad0ac71e2ee4d274409372fd98705e2d32cb"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/8ae0a288-1816-4cb6-bd02-6be8bf7d5106/subagents/agent-ab192976de983effb.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer`이며 브랜치는 `beom84/issue-404`입니다. 이 워크트리에서만 작업하고 원본 저장소로 이동하지 마세요.

## 배경 — 왜 되돌리는가

타이머 세션을 Room에 영속하기로 했던 결정(#403 U9)을 **사용자가 철회했습니다.** 근거는 이렇습니다.

- foreground service는 OOM 우선순위가 낮아 시스템이 회수하는 일이 드뭅니다.
- 프로세스가 실제로 죽는 가장 흔한 경우는 **사용자가 최근 앱 목록에서 밀어 없앤 것**인데, 그것은 사용자 의도라 복원하면 오히려 "껐는데 다시 켜지는" 동작이 됩니다.
- 남는 경우(재부팅·크래시·시스템 회수)는 전부 드물어, 두 시각 축(단조↔벽시계) 환산이라는 이 피처에서 가장 틀리기 쉬운 구조를 유지할 값을 하지 못합니다.

두 PR(#410·#411) 모두 머지 전이라 지금 되돌리면 마이그레이션이 얽히지 않습니다.

## 당신이 할 일 — `core/database/**`만

**`timer_session` 테이블을 통째로 없애고 DB를 version 7로 되돌립니다.**

1. `core/database/src/main/kotlin/com/untangle/core/database/model/TimerSessionEntity.kt` **삭제**
2. `core/database/src/main/kotlin/com/untangle/core/database/dao/TimerSessionDao.kt` **삭제**
3. `UntangleDatabase.kt` — `entities`에서 `TimerSessionEntity::class` 제거, `timerSessionDao()` 제거, **`version = 7`로 되돌림**
4. `di/DatabaseModule.kt` — `provideTimerSessionDao` 제거, **`MIGRATION_7_8` 정의와 `addMigrations` 등록 제거**(`addMigrations(MIGRATION_6_7)`만 남김)
5. `core/database/schemas/com.untangle.core.database.UntangleDatabase/8.json` **삭제**
6. `core/database/src/test/kotlin/com/untangle/core/database/DatabaseMigrationPolicyTest.kt` — `SHIPPED_VERSION_AHEAD_OF_CODE`를 **9에서 8로 되돌립니다.** 그 상수는 "코드 version보다 항상 앞서야" 판정이 vacuous해지지 않는다는 규칙이 있습니다. `git log`나 `git show` 로 이 브랜치가 그 값을 8에서 9로 올린 커밋을 찾아 그 이전 값으로 정확히 되돌리세요.
7. `core/database/CLAUDE.md` — `timer_session`·`TimerSessionEntity`·`TimerSessionDao` 관련 서술을 전부 제거하고, "현재 테이블" 문장과 "app 그래프 편입됨"의 `feature:timer` 소비처 서술도 이 변경에 맞게 고칩니다(`feature:timer`는 이제 `TaskDao`만 씁니다). 마이그레이션 정책 절의 "실린 경로" 서술도 6→7 하나로 되돌리세요.

**절대 건드리지 마세요:** `feature/timer/**`, `app/**`. 같은 시각에 다른 에이전트가 그쪽을 작업합니다.

## 검증

`./gradlew :core:database:compileDevDebugKotlin :core:database:testDevDebugUnitTest`

`feature:timer`가 `TimerSessionDao`를 아직 참조하고 있어 **전체 빌드는 실패합니다** — 그것은 다른 에이전트가 고치는 중이므로 정상입니다. `:core:database` 단독으로만 green이면 됩니다.

스키마 JSON이 다시 만들어지지 않는지 확인하세요 — version 7이면 `7.json`이 이미 있고 `8.json`은 없어야 합니다.

## 반드시 지킬 것

- **주석 규율**: 삭제만 하는 작업이라 새 주석을 쓸 일이 거의 없습니다. 혹시 남긴다면 현재형 제약·근거만, 변경 서사("옛 timer_session 대신", "#403에서 제거") 금지.
- 되돌리는 것이므로 **`git show` 로 이 브랜치가 그 파일들에 무엇을 더했는지 확인한 뒤 정확히 그만큼만** 되돌리세요. 그 전부터 있던 것을 지우지 마세요.

## 보고할 것

- 삭제·수정한 파일 목록
- `DatabaseMigrationPolicyTest`의 상수를 어떤 값으로 되돌렸고 그 근거(어느 커밋의 이전 값인지)
- `:core:database` 컴파일·테스트 결과
- `schemas/` 디렉터리의 현재 상태

커밋하지 마세요. 통합은 제가 합니다. 보고는 한국어로, 코드 식별자는 원문 그대로.
