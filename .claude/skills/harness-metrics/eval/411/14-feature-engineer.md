---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "opus"
description: "feature:timer 복원 경로 제거"
dispatched_at: "2026-09-16T10:45:06.809Z"
ended_at: "2026-09-16T10:49:15.274Z"
calls: 18
base_commit: "2096ad0ac71e2ee4d274409372fd98705e2d32cb"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/8ae0a288-1816-4cb6-bd02-6be8bf7d5106/subagents/agent-a4399ef0fe45c6d1b.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer`이며 브랜치는 `beom84/issue-404`입니다. 이 워크트리에서만 작업하고 원본 저장소로 이동하지 마세요.

## 배경 — 왜 되돌리는가

타이머 세션을 Room에 영속하기로 했던 결정(#403 U9)을 **사용자가 철회했습니다.** foreground service는 잘 죽지 않고, 실제로 죽는 가장 흔한 경우는 사용자가 앱을 밀어 없앤 것이라 복원이 오히려 해롭기 때문입니다. 세션은 이제 **프로세스 수명 동안 메모리(`TimerSessionHolder`)에만** 삽니다.

## 당신이 할 일 — `feature/timer/**`와 `app/**`

**세션의 디스크 영속과 복원 경로를 전부 없앱니다.**

1. **`feature/timer/.../TimerSessionRestore.kt` 삭제** — 앱 시작 시 복원하던 public 진입점입니다.
2. **`feature/timer/.../data/repository/TimerSessionStore.kt` 삭제**와 그 테스트 `TimerSessionStoreTest.kt` **삭제**.
3. **`service/TimerService.kt`** — `store` 주입 제거, `applySession()`의 `store.save(...)` 제거, `stopSession()`의 `store.clear()` 제거, **`ACTION_RESTORE` 분기와 `restoreSession()` 함수 제거**. `stopSession()`의 KDoc("저장된 행을 먼저 지우고 나서 내려간다 — 순서가 바뀌면 `onDestroy`가 지우기를 취소한다")은 이제 사실이 아니므로 지우거나 남은 제약만 남기세요.
4. **`service/TimerServiceCommands.kt`** — `ACTION_RESTORE` 상수 제거.
5. **`service/TimerCommands.kt`** — `restore()` 함수 제거.
6. **`app/src/main/java/com/untangle/app/MainActivity.kt`** — `TimerSessionRestore` import·필드 주입·`onCreate`의 `lifecycleScope.launch { timerSessionRestore.restore() }` 호출 제거. `lifecycleScope`·`kotlinx.coroutines.launch` import가 그 호출 때문에만 들어갔다면 함께 정리하세요(다른 곳에서 쓰고 있으면 남깁니다 — 반드시 확인).
7. **`feature/timer/CLAUDE.md`** — "세션의 영속과 복원" 절을 통째로 제거하고, 다른 절에 남은 영속·복원·두 시각 축 서술을 정리합니다. 특히 다음을 고쳐야 합니다:
   - 역할 절의 진입점 서술("진입점은 `timerEntry()`와 `TimerSessionRestore` 둘이다") → `timerEntry()` 하나로
   - 인벤토리의 `TimerSessionStore` 항목 제거
   - 관례 절의 "세션을 끝낼 때는 `store.clear()`가 끝난 뒤 `stopSelf()`" 항목 제거
   - `core:database` 관련 서술에서 `TimerSessionDao` 언급 제거(이제 `TaskDao`만 씁니다)
   - **관례에 한 줄 추가**: 세션은 프로세스 수명 동안 메모리에만 살고 디스크에 남기지 않는다는 것과 그 근거(foreground service는 잘 죽지 않고, 실제로 죽는 가장 흔한 경우는 사용자가 앱을 밀어 없앤 것이라 되살리면 껐는데 다시 켜지는 동작이 된다)

## 반드시 남겨야 할 것 — 지우지 마세요

`TimerSession`의 **`id`(세션 UUID)·`plannedMillis`(정한 시간)·`startedAt`은 그대로 둡니다.** 후속 #406의 `focus_records`가 그 세 값을 받아야 하기 때문입니다. 디스크에 쓰지 않을 뿐 세션이 여전히 들고 있어야 합니다. `TimerService.start()`가 UUID를 발급하는 것도 그대로입니다.

`TimerSessionHolder`도 그대로입니다 — 세션의 소유자는 여전히 홀더입니다.

## 검증

`./gradlew :app:assembleDevDebug :app:assembleProdRelease :feature:timer:testDevDebugUnitTest`

같은 시각에 다른 에이전트가 `core/database/**`에서 `TimerSessionDao`·`TimerSessionEntity`를 삭제하고 DB를 version 7로 되돌리고 있습니다. **`core/database/**`는 절대 건드리지 마세요.** 그쪽 작업이 끝나기 전에는 빌드가 실패할 수 있는데, 그 경우 **당신의 파일에서 비롯된 오류만** 고치고 나머지는 보고에 적으세요.

## 반드시 지킬 것

- **주석 규율**: 현재형 제약·근거만. 변경 서사("옛 복원 경로 대신", "#403에서 제거") 금지. 삭제가 주된 작업이라 새 주석은 모듈 `CLAUDE.md`의 한 줄 정도면 충분합니다.
- **`git show`로 이 브랜치가 무엇을 더했는지 확인한 뒤 정확히 그만큼만** 되돌리세요.
- 작업을 마치면 `.claude/skills/gradle-build-check/scripts/added-comments.sh`로 추가된 주석을 훑고 결과를 보고하세요.

## 보고할 것

- 삭제·수정한 파일 목록
- `MainActivity`에서 `lifecycleScope`·`launch` import를 지웠는지 남겼는지와 그 근거
- `TimerSession`의 `id`·`plannedMillis`·`startedAt`이 그대로인지 확인한 결과
- 빌드·테스트 결과
- 주석 감사 결과

커밋하지 마세요. 통합은 제가 합니다. 보고는 한국어로, 코드 식별자는 원문 그대로.
