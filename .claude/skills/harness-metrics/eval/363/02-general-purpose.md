---
pr: 363
branch: "fix/chat-wipe-on-session-loss-345"
agent_type: "general-purpose"
model: "sonnet"
description: "#345 문서 동조 갱신"
dispatched_at: "2026-09-14T03:56:57.220Z"
ended_at: "2026-09-14T04:00:00.308Z"
calls: 18
base_commit: "91a09faef709aa043a1300af65dfc901deecc359"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-chat/b9ec2287-5803-49b3-b25c-78f96587c22e/subagents/agent-a727b6defd994de0c.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/chat`이고, 브랜치 `fix/chat-wipe-on-session-loss-345`가 이미 체크아웃되어 있습니다. 브랜치를 바꾸거나 커밋하지 마세요(커밋은 메인 세션이 합니다). `git stash`와 `git checkout <file>`도 쓰지 마세요. `.kt` 파일은 다른 에이전트가 동시에 고치고 있으니 **`.md` 문서만** 수정합니다.

## 무엇이 바뀌는가 (issue #345, 코드는 다른 에이전트가 작성 중)
- 문제: 설정의 "앱 초기화하기"(`AccountRepositoryImpl.wipeLocalData` → `TaskDao.deleteAll()` + `TokenManager.forgetSession()`)가 `feature:chat` 소유 `ChatDatabase`(`untangle_chat.db`)를 `feature ↛ feature` 때문에 지우지 못했습니다. 다시 시작하면 사라진 계정의 `server_session_id`가 남아 첫 턴이 404("대화 세션이 만료됐어요")를 받았고, 초기화 다이얼로그가 약속한 "대화 기록 삭제"도 지켜지지 않았습니다.
- 해결: `feature:chat`에 **public** `ChatHistoryWipe`(`feature/chat/src/main/kotlin/com/untangle/feature/chat/ChatHistoryWipe.kt`)를 추가합니다. `start()`가 `UserPreferencesDataSource.session`을 관찰하다가 **세션이 null이면** `ChatDatabase.clearAllTables()`를 호출합니다. 판정은 전이가 아니라 상태라서, 비우기 전에 프로세스가 죽어도 다음 콜드 스타트가 마저 비웁니다. 비우기 실패는 `Log.w`로만 남깁니다(던지면 로그아웃 상태 콜드 스타트마다 크래시 루프). 멱등 가드가 있습니다.
- 시작점: `app`의 `UntangleApplication.onCreate`가 `taskReminders.start()` 옆에서 `chatHistoryWipe.start()`를 부릅니다(`TaskReminders.start()`와 같은 형상, "언제는 루트가, 어떻게는 소유 모듈이").
- 결과적으로 **강제 로그아웃(refresh 401/403 거절 → `forgetSession`)에서도** 대화 기록이 비워집니다. 할 일(`tasks`)은 강제 로그아웃에서 남으므로 이 차이를 문서에 사실로 적습니다.
- 기각한 대안: core에 `Clearable` 멀티바인딩을 두는 안(issue #345 후보 B)은 구현이 chat 하나뿐이라 기각했습니다(justify-or-remove: "나중에 필요할 수도"). 피처 전용 DB가 둘 이상 생기면 다시 판정합니다.

## 갱신할 문서 (먼저 각 파일의 해당 절을 읽고 주변 문체·밀도를 맞추세요)
1. `feature/chat/CLAUDE.md`
   - 49행 "계정 삭제 wipe는 `feature ↛ feature`라 이 DB를 지우지 못한다 — 후속 issue(#345)."를 현재형 규칙으로 교체합니다(세션 소실 = 계정 삭제·강제 로그아웃 → DB 전체 비움, 상태 판정 근거, 시작점은 app).
   - "여기 두는 것" 절: `ChatSheet.kt`가 "유일한 public"이라고 적혀 있으면 `ChatHistoryWipe.kt`가 두 번째 public 진입점이 되었음을 반영합니다. 의존 서술(누가 이걸 쓰는가)에 app이 부른다는 사실을 넣습니다.
2. `app/CLAUDE.md` 24행 부근 `UntangleApplication` 서술: 시작점에 `ChatHistoryWipe.start()`를 추가합니다.
3. `.claude/skills/module-dependency-contract/SKILL.md` 132행 "피처 전용 Room DB 셀" 끝의 "그 경로가 필요하면 세션 store 관찰(§3-A 로그아웃 seam)로 각 피처가 스스로 비우는 형상을 검토한다(#342 후속)"를 실체화된 사실로 바꿉니다(첫 사례 `feature:chat` `ChatHistoryWipe`, 시작점 app, `Clearable` 멀티바인딩은 피처 DB가 둘 이상일 때 재판정). 134행 로그아웃 seam 서술도 읽고 모순이 있으면 맞춥니다.
4. `feature/settings/CLAUDE.md`: 계정 삭제 wipe 계약을 서술하는 곳이 있으면 "대화 기록은 settings가 아니라 chat이 세션 소실을 보고 스스로 비운다"는 사실을 한 줄로 반영합니다. 해당 서술이 없으면 건드리지 않습니다.
5. `docs/ios/iOS-Porting-Guide.md` 140행 부근 `data/local/` 피처 전용 Room DB 행: 세션 소실 시 피처가 스스로 비운다는 계약을 짧게 덧붙이고, 그 파일 하단 변경 이력 표(1010행 부근 형식)에 오늘(2026-09-14) 행을 하나 추가합니다. iOS 미러 issue는 이미 있습니다: untangle-ios#249.
6. `docs/decisions/changelog.md`: 표의 **맨 위 행(헤더 바로 아래, 현재 2026-09-10 행들 위)**에 2026-09-14 행을 추가합니다. 형식은 `| 날짜 | 변경 내용 | 대상 | 사유 |`이고, 변경 내용에 문제·해결·강제 로그아웃에도 적용됨·기각한 B안을 담고, 사유에 #345를 적습니다. 기존 행 길이 수준보다 짧게 쓰세요.
7. 그 밖에 `grep -rn "#345" --include='*.md' .`로 남은 참조가 있으면 확인해 현재 사실과 어긋나는 것만 고칩니다(`core/database/CLAUDE.md`의 `TaskDao.deleteAll()` 서술은 tasks 얘기라 그대로 둡니다).

## 문서 규율
- 모듈 CLAUDE.md는 **현재형 규칙**만 씁니다. 변경 서사("#345에서 바뀜", "이전엔 못 지웠다")는 changelog에만 씁니다.
- 기록물은 한국어로 쓰고 코드 식별자만 영어로 둡니다. 표 우선·짧게 씁니다.
- 새 섹션을 만들지 말고 기존 절 안에서 고칩니다.

## 보고
수정한 파일과 각 파일에서 바꾼 줄의 요지를 한 줄씩, 그리고 `git diff --stat` 출력을 보고하세요.
