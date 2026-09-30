---
pr: 393
branch: "beom84/todo-analytics-vm"
agent_type: "feature-engineer"
model: "opus"
description: "todo 홈 계측을 VM으로 이동"
dispatched_at: "2026-09-15T08:14:14.643Z"
ended_at: "2026-09-15T08:20:03.352Z"
calls: 19
base_commit: "4012ed8fe63aebdfbf0315b5bd73a7797fa36112"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-Documents-Android-Untangle--claude-worktrees-todo-analytics-vm/e835f254-a8ef-4aaa-8321-9faf42b54983/subagents/agent-a53af3480bcee48da.jsonl"
---

작업 위치는 `/Users/beom/Documents/Android/Untangle/.claude/worktrees/todo-analytics-vm`(브랜치 `beom84/todo-analytics-vm`)입니다. 모든 명령과 편집은 이 경로 안에서만 수행하세요. 스펙 정본은 GitHub issue #389(`gh issue view 389`)이며, 먼저 본문의 "결정"과 "매트릭스" 표를 읽으세요.

## 목표
`feature:todo` 홈 쪽 계측을 ViewModel로 모읍니다. 원칙은 "analytics는 ViewModel만 호출하고, 사용자가 행동한 시점(intent를 처리하며 usecase를 호출하는 시점)에 찍는다"입니다. 쓰기가 성공했는지를 기준으로 하위 층에서 찍지 않습니다.

## 당신이 소유하는 파일 (이 파일들만 수정합니다)
- `feature/todo/src/main/kotlin/com/untangle/feature/todo/data/repository/TodoRepositoryImpl.kt`
- `feature/todo/src/main/kotlin/com/untangle/feature/todo/TodoAnalytics.kt`
- `feature/todo/src/main/kotlin/com/untangle/feature/todo/TodoRoute.kt`
- `feature/todo/src/main/kotlin/com/untangle/feature/todo/presentation/TodoViewModel.kt`
- `feature/todo/src/main/kotlin/com/untangle/feature/todo/presentation/contract/TodoContract.kt` (intent 추가가 필요할 때만)
- `feature/todo/src/test/kotlin/com/untangle/feature/todo/data/repository/TodoRepositoryImplTest.kt`
- 새 파일 `feature/todo/src/test/kotlin/com/untangle/feature/todo/presentation/TodoViewModelTest.kt`

다른 에이전트가 같은 worktree에서 `CloseRevisitUseCase`·`RevisitViewModel`과 그 테스트를 동시에 고치고 있습니다. 그 파일들과 `TodoTestFixtures.kt`는 읽기만 하세요(`RecordingAnalyticsHelper`가 이미 있습니다). `CLAUDE.md`·changelog 같은 문서는 통합 단계에서 따로 갱신하므로 건드리지 마세요.

## 할 일
1. **`task_created` (홈에서 추가)**: `TodoRepositoryImpl.add`에서 `analytics.logTaskCreated` 호출과 `AnalyticsHelper` 생성자 의존을 제거합니다. id 생성(UUID)은 Repository에 그대로 둡니다. `TodoViewModel`의 `SubmitNewTodo` 처리에서 `addTodo()`가 반환한 id를 받은 직후에 찍습니다. `size_at_creation`은 `intent.estimatedMinutes`이고, `title_length`는 저장되는 값과 같게 trim한 제목의 길이입니다.
2. **편집 시트에서 추가한 하위작업**: 이제 `task_created`를 찍지 않습니다. 그래서 `TodoAnalytics.logTaskCreated`에서 `parentId` 인자와 `SOURCE_SUBTASK`를 지우고, `source`는 항상 `manual`로 둡니다. `PARAM_PARENT_ID`는 `logTaskStatusChanged`가 계속 쓰므로 남깁니다.
3. **편집 시트 상태 전이 (지금은 누락됨)**: `TodoViewModel`이 `saveTodoEdit(edit.origin, edit.draft)`을 호출하는 자리에서, 호출하기 직전에 `task_status_changed`를 찍습니다. 조건은 `SaveTodoEditUseCase`의 분기와 **정확히** 같아야 합니다(그 파일을 읽고 맞추세요).
   - 부모: `draft.isDone != (origin.status == DONE)`일 때만 찍습니다. from=`origin.status`, to=DONE 또는 ACTIVE, `parentId`=null, `sizeAtCreation`=`origin.estimatedMinutes`, `subtaskCount`=`origin.subtasks.size`, `completedSubtasks`=완료된 하위 수(전이 전 값)입니다.
   - 기존 하위작업: draft 행의 `remoteId`로 찾은 저장된 행이 있고 `row.isDone != stored.isDone`일 때만 찍습니다. `parentId`=`origin.id`, `sizeAtCreation`=`stored.estimatedMinutes`, `subtaskCount`=0, `completedSubtasks`=0입니다. 홈의 `logStatusChanged`가 하위 행에 쓰는 규칙과 같습니다.
   - `remoteId`가 없는 새 하위작업은 완료로 체크돼 있어도 찍지 않습니다.
4. **`task_list_viewed`**: `TodoRoute`의 `LaunchedEffect` 안에서 직접 찍는 코드와 `LocalAnalyticsHelper` 사용을 제거합니다. Route는 진입할 때 intent 하나만 보내고, `TodoViewModel`이 로딩이 끝난 첫 상태(`home !is TodoHomeUiState.Loading`)를 기다렸다가 기존과 같은 값으로 찍습니다. 진입할 때마다 한 번 찍는다는 의미는 그대로 유지합니다. `OpenFromReminder` 처리에 이미 `uiState.first { ... }` 패턴이 있으니 참고하세요. intent 이름은 `TodoContract`의 기존 명명 관례를 따르세요.
5. **테스트**:
   - `TodoRepositoryImplTest`에서 analytics 관련 테스트와 설정을 제거합니다(`task_created` 단언과 insert 실패 시 이벤트가 없다는 테스트).
   - `TodoViewModelTest`를 새로 만듭니다. `feature/settings/src/test/.../SettingsViewModelTest.kt`에서 Main 디스패처를 설정하는 방식을 참고하세요. 의존성은 mockk로, analytics는 `RecordingAnalyticsHelper`로 채웁니다. 최소한 다음을 단언합니다.
     - `SubmitNewTodo` → 반환된 id로 `task_created` 1건이 나가고, `source=manual`이며 `parent_id`가 없다.
     - 편집 시트 저장 → 부모 완료 변경과 기존 하위 완료 변경이 각각 `task_status_changed`로 나가고 값이 위 규칙과 같다. 새 하위작업은 `task_created`도 `task_status_changed`도 남기지 않는다. 바뀐 게 없으면 이벤트가 0건이다.
     - 진입 intent → 로딩 중에는 찍지 않고, 첫 로딩 상태가 오면 `task_list_viewed` 1건이 나간다.
   - 유닛 테스트에서 `R.string.*`은 전부 0입니다. 문구를 리소스 id로 구분하는 단언은 쓰지 마세요.

## 규율
- **주석**: internal/private 심볼에 서술형 KDoc을 쓰지 않습니다. 변경 서사("옛 X 대신", "#N에서")와 코드가 이미 말하는 what도 쓰지 않습니다. 남기는 주석은 코드로 복원할 수 없는 현재형 제약 1~2줄뿐입니다. 옮기면서 근거가 사라진 기존 주석은 지웁니다(예: `TodoRoute`의 "ViewModel이 아니라 여기 있는 이유", `TodoRepositoryImpl`의 "upsert 뒤에" 주석). 작업을 마치면 `.claude/skills/gradle-build-check/scripts/added-comments.sh eb9ff311`을 실행하고, 추가된 주석이 규율에 맞는지 스스로 점검하세요.
- **Gradle을 실행하지 마세요.** 다른 에이전트와 같은 프로젝트를 쓰기 때문에 락이 충돌합니다. 빌드와 테스트는 통합 단계에서 한 번에 돌립니다. 대신 import·시그니처·Hilt 주입이 컴파일되는지 코드를 읽어 꼼꼼히 확인하세요.
- **커밋하지 마세요.** git index를 공유하므로 통합 단계에서 파일 단위로 커밋합니다. `git checkout`·`git restore`·`git stash`도 쓰지 마세요.
- 요청 밖의 리팩터는 하지 않습니다.

## 보고
- 수정하고 만든 파일 목록
- 새 intent 이름과 그 이름을 고른 근거 한 줄
- `added-comments.sh` 결과 요약 한 줄
- 코드를 읽다가 발견한, 스펙과 어긋나거나 판단이 필요한 점
