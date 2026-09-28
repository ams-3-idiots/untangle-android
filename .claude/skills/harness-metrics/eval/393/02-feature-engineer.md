---
pr: 393
branch: "beom84/todo-analytics-vm"
agent_type: "feature-engineer"
model: "sonnet"
description: "리셋 보관 계측을 VM으로 이동"
dispatched_at: "2026-09-15T08:14:42.313Z"
ended_at: "2026-09-15T08:17:23.833Z"
calls: 18
base_commit: "4012ed8fe63aebdfbf0315b5bd73a7797fa36112"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-Documents-Android-Untangle--claude-worktrees-todo-analytics-vm/e835f254-a8ef-4aaa-8321-9faf42b54983/subagents/agent-a893b44907167e349.jsonl"
---

작업 위치는 `/Users/beom/Documents/Android/Untangle/.claude/worktrees/todo-analytics-vm`(브랜치 `beom84/todo-analytics-vm`)입니다. 모든 명령과 편집은 이 경로 안에서만 수행하세요. 스펙 정본은 GitHub issue #389(`gh issue view 389`)이며, 먼저 본문의 "결정"과 "매트릭스" 표를 읽으세요.

## 목표
하루 리셋에 따른 보관 계측(`task_status_changed`, `reset_date` 포함)을 `CloseRevisitUseCase`에서 `RevisitViewModel`로 옮깁니다. 원칙은 "analytics는 ViewModel만 호출하고, 사용자가 행동한 시점(intent를 처리하며 usecase를 호출하는 시점)에 찍는다"입니다. 여기서 사용자 행동은 `RevisitContract.Intent.StartToday`입니다.

## 당신이 소유하는 파일 (이 파일들만 수정합니다)
- `feature/todo/src/main/kotlin/com/untangle/feature/todo/domain/usecase/CloseRevisitUseCase.kt`
- `feature/todo/src/main/kotlin/com/untangle/feature/todo/presentation/revisit/RevisitViewModel.kt`
- `feature/todo/src/test/kotlin/com/untangle/feature/todo/domain/usecase/CloseRevisitUseCaseTest.kt`
- 새 파일 `feature/todo/src/test/kotlin/com/untangle/feature/todo/presentation/revisit/RevisitViewModelTest.kt`

다른 에이전트가 같은 worktree에서 `TodoViewModel`·`TodoRoute`·`TodoRepositoryImpl`·`TodoAnalytics.kt`와 그 테스트를 동시에 고치고 있습니다. 그 파일들과 `TodoTestFixtures.kt`는 읽기만 하세요(`RecordingAnalyticsHelper`가 이미 있습니다). `TodoAnalytics.logTaskStatusChanged`의 시그니처는 바뀌지 않습니다. 문서(`CLAUDE.md`·changelog)는 통합 단계에서 따로 갱신합니다.

## 할 일
1. **`CloseRevisitUseCase`**
   - `AnalyticsHelper` 의존과 계측 코드를 제거합니다.
   - 논리적 오늘(`today`)을 호출자에게서 인자로 받고, 보관 **전에** 조회한 리셋 대상 행 목록(`List<Todo>`)을 반환합니다. VM이 `reset_date`로 같은 날짜 값을 쓰게 하려는 것입니다(UseCase와 VM이 각자 `logicalTodayKey()`를 부르면 04:00 경계에서 값이 갈릴 수 있습니다).
   - **순서 계약은 그대로 지킵니다**: ① 리셋 대상 조회(실패하면 빈 목록, 취소는 격리하지 않음) → ② `archiveStaleActive` → ③ `setLastRevisitDay`. 기존 KDoc에서 순서 계약 설명은 남기고, 계측에 관한 문장만 지웁니다.
2. **`RevisitViewModel`**
   - `AnalyticsHelper`를 주입받습니다.
   - `StartToday`에서 `val today = logicalTodayKey()`를 구하고 `closeRevisit(today)`가 반환한 행마다 기존과 같은 파라미터로 `logTaskStatusChanged`를 찍습니다. 파라미터는 `CloseRevisitUseCase`의 현재 코드에서 그대로 옮기세요: `parentId`=null, from=`todo.status`, to=ARCHIVED, `sizeAtCreation`=`todo.estimatedMinutes`, `subtaskCount`=`todo.subtasks.size`, `completedSubtasks`=완료된 하위 수, `resetDate`=today.
   - 그다음 기존대로 `Closed`를 dispatch하고 챗으로 이동합니다. "정리가 끝난 뒤 닫는다"는 기존 순서는 유지합니다.
3. **테스트**
   - `CloseRevisitUseCaseTest`: analytics 관련 설정과 단언을 제거하고, 반환값(조회한 행 목록, 조회 실패 시 빈 목록)과 기존 순서 계약 단언을 유지·보강합니다.
   - `RevisitViewModelTest`를 새로 만듭니다. `feature/settings/src/test/.../SettingsViewModelTest.kt`에서 Main 디스패처를 설정하는 방식을 참고하세요. 의존성은 mockk로, analytics는 `RecordingAnalyticsHelper`로 채웁니다. 최소한 다음을 단언합니다.
     - `StartToday` → 반환된 행마다 `task_status_changed`가 1건씩 나가고, `from`·`to=archived`·`reset_date`·`subtask_count`·`completed_subtasks` 값이 맞다.
     - 반환 목록이 비면 이벤트가 0건이다.
   - wire 값은 `TodoAnalytics.kt`에 있습니다(`archived` 등).

## 규율
- **주석**: internal/private 심볼에 서술형 KDoc을 쓰지 않습니다. 변경 서사("옛 X 대신", "#N에서")와 코드가 이미 말하는 what도 쓰지 않습니다. 남기는 주석은 코드로 복원할 수 없는 현재형 제약 1~2줄뿐입니다. 작업을 마치면 `.claude/skills/gradle-build-check/scripts/added-comments.sh eb9ff311`을 실행하고, 추가된 주석 중 당신 파일의 것이 규율에 맞는지 스스로 점검하세요.
- **Gradle을 실행하지 마세요.** 다른 에이전트와 같은 프로젝트를 쓰기 때문에 락이 충돌합니다. 빌드와 테스트는 통합 단계에서 한 번에 돌립니다. 대신 import·시그니처·Hilt 주입이 컴파일되는지 코드를 읽어 꼼꼼히 확인하세요.
- **커밋하지 마세요.** git index를 공유하므로 통합 단계에서 파일 단위로 커밋합니다. `git checkout`·`git restore`·`git stash`도 쓰지 마세요.
- `closeRevisit`의 다른 호출자가 있는지 grep으로 확인하고, 있다면 보고만 하세요(소유 파일 밖이면 수정하지 않습니다).
- 요청 밖의 리팩터는 하지 않습니다.

## 보고
- 수정하고 만든 파일 목록
- `CloseRevisitUseCase`의 새 시그니처
- `added-comments.sh` 결과 요약 한 줄
- 코드를 읽다가 발견한, 스펙과 어긋나거나 판단이 필요한 점
