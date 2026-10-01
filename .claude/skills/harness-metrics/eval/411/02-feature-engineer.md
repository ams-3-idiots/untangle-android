---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "sonnet"
description: "타이머 할 일 쓰기 경로"
dispatched_at: "2026-09-16T08:43:50.251Z"
ended_at: "2026-09-16T08:45:07.318Z"
calls: 8
base_commit: "d5253efe1172c77c6629a51f6652862fc0ac53ae"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-timer/38f71ee0-ccea-4310-ba75-b27e0ae2c390/subagents/agent-aeed7d819d311dbf2.jsonl"
---

저장소 `/Users/beom/orca/workspaces/Untangle/timer`(git worktree, 브랜치 `beom84/issue-404`)에서 GitHub issue #404의 일부인 "하위 작업 체크와 할 일 완료를 `TaskDao`로 직접 쓴다"(결정 D6)를 구현합니다.

## 당신이 소유하는 파일 (이 둘만 고치십시오)

- `feature/timer/src/main/kotlin/com/untangle/feature/timer/data/repository/TimerTaskRepository.kt`
- `feature/timer/src/test/kotlin/com/untangle/feature/timer/data/repository/TimerTaskRepositoryTest.kt`

같은 모듈의 다른 파일은 다른 에이전트가 동시에 고치고 있습니다. 읽는 것은 자유이나 **쓰지 마십시오.**

## 먼저 읽을 것

- `feature/timer/CLAUDE.md`
- 당신이 소유하는 두 파일
- `core/database/src/main/kotlin/com/untangle/core/database/dao/TaskDao.kt`의 `setStatus`
- `feature/chat/src/main/kotlin/com/untangle/feature/chat/data/repository/ChatRepositoryImpl.kt:252` 부근 — 같은 쓰기를 하는 선례입니다.

## 구현할 것

`TimerTaskRepository`에 할 일 행의 상태를 쓰는 경로를 하나 엽니다. 하위 작업의 체크와 부모 할 일의 완료가 같은 쓰기이므로 메서드를 나누지 마십시오.

- `TaskDao.setStatus(id, status, updatedAt)`를 씁니다. `core:database`에는 필요한 쿼리가 이미 있으므로 **그 모듈은 고치지 마십시오.**
- `status`는 `"done"`과 `"active"` 두 값입니다. 이 모듈은 상태 enum을 복제하지 않고 이미 `TimerTaskRepository`가 `status == "done"` 리터럴로 읽고 있으니 그 관례를 잇습니다.
- `updated_at`은 지금으로 씁니다. `core:common`의 `utcNowIsoMillis()`를 쓰십시오(`data/` 계층이라 `core:common` 의존이 허용됩니다).
- **`edited_at`은 건드리지 않습니다.** 상태 전환은 사용자 콘텐츠 편집이 아니라는 저장소 규약이며, `setStatus` 쿼리가 이미 그렇게 되어 있습니다(규칙 R3).

시계를 테스트에서 고정할 필요가 있으면 같은 모듈의 `TimerSessionStore`가 쓰는 방식(주입 진입점은 시계 없는 `@Inject` 생성자, 테스트용 생성자가 `Clock`을 받는다)을 그대로 따르십시오. 다만 그 장치가 테스트에 실제로 필요하지 않다면 만들지 마십시오.

## 테스트

`TimerTaskRepositoryTest`에 다음을 더합니다. 기존 테스트 형태(MockK)를 그대로 따르십시오.

- 체크하면 `"done"`으로, 해제하면 `"active"`로 쓴다.
- `updated_at`에 실리는 값이 `tasks` 시각 컬럼의 포맷(`yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`)이다.

## 지켜야 할 규약

- **주석 규율**: 코드 주석은 현재형 제약과 근거만 남깁니다. 변경 서사("옛 X 대신", "#N에서 바뀜")나 코드가 이미 말하는 내용의 중복을 쓰지 마십시오. `internal` 심볼의 서술형 KDoc은 삭제가 기본이며, "코드만으로 복원할 수 없고 다음 편집자가 실수할 사실"일 때만 한두 줄 남깁니다.
- 이 모듈의 심볼은 전부 `internal`입니다.

## 하지 말 것

- **커밋하지 마십시오.** 파일만 남기면 조율자가 커밋합니다.
- **Gradle 빌드나 테스트를 실행하지 마십시오.** 다른 에이전트가 같은 워크트리에서 동시에 일하고 있어 Gradle 락이 부딪칩니다. 검증은 통합 후 조율자가 한 번에 합니다.

## 보고

메서드의 정확한 시그니처와 테스트에서 고정한 사실을 적어 주십시오. 다음 작업의 ViewModel이 이 메서드를 부릅니다.
