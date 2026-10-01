---
pr: 358
branch: "fix/chat-apply-estimate-remind"
agent_type: "feature-engineer"
model: "opus"
description: "AI 반영 경로에 소요 시간·알림 저장"
dispatched_at: "2026-09-11T05:02:47.372Z"
ended_at: "2026-09-11T05:21:11.986Z"
calls: 17
base_commit: "d3e6200157fc75f47775381eb5d0905ebbd3882f"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-chat/ededa26e-c96a-477c-8e8f-523fb1530b89/subagents/agent-aebb4fb4fa36db36d.jsonl"
---

저장소 `/Users/beom/orca/workspaces/Untangle/chat`, 브랜치 `fix/chat-apply-estimate-remind`(통합 브랜치 `feat/chat-conversation-300` 기준, 방금 만든 깨끗한 브랜치)에서, **AI가 준 소요 시간(`estimatedMinutes`)과 알림 시각(`remindAt`)이 기기에 저장되지 않는 결함**을 고쳐 주십시오. 결정과 설계는 사용자가 승인했습니다.

## 결함
- `feature/chat/.../data/repository/ChatRepositoryImpl.kt`의 `applyTurn` → 내부 `applyNode`가 두 축을 파라미터로 받지 않습니다. 새 행을 만들 때 `TaskEntity`에 두 값을 넘기지 않아 `null`이 앉고, 기존 행을 갱신할 때도 `core/database/.../dao/TaskDao.kt`의 `updateSnapshot`이 **제목·메모·정렬만** 씁니다.
- 그래서 쏟아내기 카드에 "30분"이 보이는 항목을 저장하면 홈에는 시간 없는 할 일이 생깁니다. 다음 턴 스냅샷(`sessionTasks()`)에도 빈 값이 실려 서버로 나갑니다.
- 쪼개기 부모만 `ChatViewModel.onSaveSplitCard`가 `repository.setEstimateAndReminder`를 **따로** 불러 저장하고 있습니다(baseline과 다를 때만 부르는 조건부 블록).

## 사용자 결정 (2026-09-11)
1. **AI 반영이 주는 `estimatedMinutes`·`remindAt`을 기본적으로 전부 받아 기기에 저장한다.** `remindAt`은 「할 일 수정」 시트에서 사용자가 고칠 수 있는 축이라 받아 두는 것이 맞다.
2. **병합 규칙은 제목·메모와 같다(D8): 보낸 값 == 지금 값일 때만 받은 값으로 갱신한다.** 사용자가 수정 시트나 할 일 화면에서 30분을 45분으로 고쳤는데 다음 턴 응답이 30분으로 되돌리면 안 된다. 비교 기준은 전송 순간에 뜬 스냅샷(`sent`)이다. 새로 만드는 행에는 서버 값을 그대로 싣는다.
3. **하위 단계에는 두 축이 없다**(서버 `SubtaskDto`·도메인 `Subtask`는 `id`·`title`뿐). 하위 단계를 반영할 때 두 값은 "모른다"로 두되, **기존 하위 행이 이미 가진 값을 `null`로 덮지 않는다** — 모르는 것과 비우는 것은 다르다. 새 하위 행은 `null`로 만든다.
4. **시간 저장을 위한 별도 호출 경로를 두지 않는다.** 반영 경로 하나가 네 축(제목·메모·소요 시간·알림)을 함께 쓴다. 쪼개기 저장은 두 단계가 된다: 반영 → 완료로 체크된 하위 단계만 `markDone`.

## 구현 지침
1. **`TaskDao.updateSnapshot`**(`core/database`)에 `estimatedMinutes: Int?`·`remindAt: String?` 파라미터를 더하고 `estimated_minutes`·`remind_at` 컬럼을 함께 씁니다. 컬럼은 이미 테이블에 있으니 **스키마·버전·마이그레이션은 바꾸지 않습니다.** `edited_at`을 건드리지 않는다는 기존 불변식(AI 반영은 사용자 편집이 아니다)은 그대로 둡니다. 이 쿼리의 호출처는 chat의 `applyNode` 하나뿐입니다.
2. **`applyNode`**가 두 축을 받게 합니다.
   - 부모 항목: 받은 값과 보낸 값(`sentTask`의 두 축)을 넘깁니다. D8 판정의 "보냈는가"는 **그 항목이 `sent`에 있었는가(`sentTask != null`)**로 가르십시오 — 두 축은 값 자체가 `null`일 수 있어서, 제목처럼 `sentValue != null`로 판정하면 "보낸 값이 없음"과 "보내지 않음"이 섞입니다. 보냈고 지금 값이 보낸 값과 다르면 지금 값을 지키고, 아니면 받은 값을 씁니다. 보내지 않은 기존 행이면 받은 값을 씁니다.
   - 하위 단계: 두 축을 "모른다"로 넘겨, 새 행은 `null`로 만들고 기존 행은 **지금 값을 그대로 유지**합니다. "모른다"를 표현하는 방식은 가장 작은 변경으로 고르십시오(예: 기존 행이면 그 행의 값을 그대로 넘기기).
   - 새 행 `TaskEntity`에 받은 두 값을 싣습니다.
3. **`setEstimateAndReminder`를 지웁니다**: `ChatRepository` 인터페이스 · `ChatRepositoryImpl` 구현 · `ChatViewModel.onSaveSplitCard`의 baseline 조건부 블록과 그 위 주석. 쪼개기 저장은 이미 `applyTurn(sessionId, sent = listOfNotNull(baseline?.toTask()), received = listOf(card.toTask()))`로 baseline을 기준선으로 넘기므로, D8이 같은 뜻을 반영 경로 안에서 해 줍니다(초안 뒤 할 일 화면에서 고친 값은 지키고, 시트나 AI가 바꾼 값은 쓴다). 지운 뒤 `setEstimatedMinutes`·`setRemindAt` DAO 메서드가 chat에서 쓰이지 않게 되더라도 **`feature:todo` 등 다른 호출처가 있으면 그대로 두십시오**(저장소 전체 grep으로 확인).
4. 쏟아내기 저장(`onSaveDumpCard`)은 호출을 바꿀 필요가 없습니다 — `CardTask.toTask()`가 이미 두 축을 싣고, 새 행이라 받은 값이 그대로 들어갑니다. 조용히 반영되는 EDITED 항목(`onSendTurn`의 `applyTurn(sessionId, sent, turn.appliedTasks())`)도 같은 D8을 탑니다.
5. 알림 예약은 따로 배선하지 않습니다. `feature:notification`의 `TaskReminders`가 `TaskDao.observeRemindable()`을 Room Flow로 구독해 `remind_at`이 바뀌면 스스로 재동기화합니다(하위 단계는 원래 알림 대상이 아닙니다).

## 테스트
- `core:database`: `updateSnapshot`이 두 컬럼을 쓰고 `edited_at`은 건드리지 않는다(기존 `updateSnapshot` 테스트가 있으면 그것을 확장).
- `ChatRepositoryImplTest`(실 DB 클래스 `ChatRepositoryImplConversationTest`와 같은 방식이 판정을 비공허하게 만듭니다 — 목 DAO로는 "호출했다"만 확인하는 빈 테스트가 됩니다): ① 새 부모 행에 두 값이 저장된다 ② 보낸 뒤 사용자가 소요 시간을 고친 기존 행은 받은 값에 덮이지 않는다 ③ 보낸 값 그대로인 기존 행은 받은 값으로 갱신된다 ④ 기존 하위 단계의 두 값이 `null`로 덮이지 않는다 ⑤ 새 하위 단계는 `null`로 만들어진다.
- `ChatViewModelTest`: 쪼개기 저장이 더 이상 `setEstimateAndReminder`를 부르지 않고 baseline을 `sent`로 넘긴다는 기존 테스트를 새 형태로 고치고, 쏟아내기 저장이 두 축을 실은 `Task`로 `applyTurn`을 부르는지 고정하십시오. 사라진 메서드를 쓰던 테스트는 같은 뜻의 반영 경로 테스트로 대체합니다.

## 문서 (같은 작업에서 갱신)
- `core/database/CLAUDE.md`: `updateSnapshot` 서술(쓰는 컬럼)을 지금 사실로.
- `feature/chat/CLAUDE.md`: 쪼개기 저장 서술("`applyTurn`(제목·메모) + `setEstimateAndReminder`(소요시간·알림…) + `markDone` 순서")과 카드 저장 규칙의 baseline 설명을 새 두 단계로. 모듈 문서에는 지금 상태의 제약과 근거만 적습니다.
- `docs/decisions/changelog.md`: 파일 끝에 기존 형식(`| 날짜 | 변경 내용 | 대상 | 사유 |`)으로 2026-09-11 행 하나. 끝의 몇 행만 읽어 형식을 익히십시오. 결함·결정(사용자, 2026-09-11)·D8을 두 축에 적용·하위 단계 규칙·별도 착지 경로 삭제를 담고, `→ iOS: untangle-ios#230·#233 코멘트(이미 결정 기록됨, 커밋 링크 추가 예정)`로 끝내십시오.

## 규율
- **주석**: 현재형 제약과 근거만 남깁니다. 변경 서사("옛 X 대신", "#N에서 바뀜")와 코드가 이미 말하는 내용의 중복은 금지하고, 이슈 번호는 TODO에만 씁니다. `internal` 심볼의 서술형 KDoc은 삭제가 기본입니다. 지우는 코드를 가리키던 주석도 함께 지웁니다.
- **의존성**: `feature:chat → core:database`는 이미 허용된 방향입니다. 새 모듈 의존을 더하지 마십시오.
- **빌드 검증(필수, 이번엔 당신이 유일한 작업자)**: 아래를 돌리고 **출력을 파이프로 거르지 말고 종료 코드를 직접 확인**하십시오(파이프 끝의 `grep`이 Gradle 실패를 가린 사고가 있었습니다).
  ```
  ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:assembleDevDebug :app:assembleProdRelease testDevDebugUnitTest > /tmp/fix-build.log 2>&1; echo "exit=$?"
  ```
  exit=0이어야 끝난 것입니다. 실패하면 `/tmp/fix-build.log`에서 첫 에러를 찾아 고치고 다시 도십시오.
- 같은 작업 트리를 쓰는 다른 세션에는 이 작업 동안 트리를 건드리지 말라고 알려 두었습니다. 그래도 작업 중 제가 만들지 않은 변경이 보이면 손대지 말고 보고하십시오.
- 커밋하지 마십시오.

## 보고
바꾼 파일과 심볼, "모른다"를 표현한 방식, `setEstimatedMinutes`·`setRemindAt`의 남은 호출처, 추가·수정한 테스트, 빌드 종료 코드와 테스트 결과를 적어 주십시오.
