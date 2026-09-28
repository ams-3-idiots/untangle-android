---
pr: 363
branch: "fix/chat-wipe-on-session-loss-345"
agent_type: "feature-engineer"
model: "sonnet"
description: "chat 세션 소실 시 기록 비우기 구현"
dispatched_at: "2026-09-14T03:56:19.101Z"
ended_at: "2026-09-14T04:01:33.664Z"
calls: 30
base_commit: "91a09faef709aa043a1300af65dfc901deecc359"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle-chat/b9ec2287-5803-49b3-b25c-78f96587c22e/subagents/agent-a43b0593cc1e4765c.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/chat`이고, 브랜치 `fix/chat-wipe-on-session-loss-345`가 이미 체크아웃되어 있습니다. 브랜치를 바꾸거나 커밋하지 마세요(커밋은 메인 세션이 합니다). `git stash`와 `git checkout <file>`도 쓰지 마세요.

## 배경 (issue #345)
설정의 "앱 초기화하기"(`feature/settings/.../data/repository/AccountRepositoryImpl.kt`의 `wipeLocalData`)는 `TaskDao.deleteAll()`과 `TokenManager.forgetSession()`(= `UserPreferencesDataSource.clear()`)만 호출합니다. `feature:chat`이 소유한 Room DB(`ChatDatabase`, `untangle_chat.db`)는 `feature ↛ feature` 규칙 때문에 settings가 지울 수 없어서 남습니다. 그래서 다시 "시작하기"로 새 게스트 계정을 받아도 `chat_pointer.server_session_id`에 사라진 계정의 서버 세션 id가 남아 있고, 첫 턴이 404를 받아 "대화 세션이 만료됐어요"가 뜹니다. 강제 로그아웃(refresh 거절 → `forgetSession`)도 같은 경로를 탑니다.

## 확정된 설계 (바꾸지 말 것)
`feature:notification`의 `TaskReminders`(`feature/notification/src/main/kotlin/com/untangle/feature/notification/TaskReminders.kt`)와 같은 형상으로 만듭니다. 먼저 그 파일을 읽고 형상을 그대로 따르세요.

1. 새 파일 `feature/chat/src/main/kotlin/com/untangle/feature/chat/ChatHistoryWipe.kt`
   - `@Singleton class ChatHistoryWipe internal constructor(prefs: UserPreferencesDataSource, db: ChatDatabase, scope: CoroutineScope)` + `@Inject internal constructor(prefs, db)`가 `CoroutineScope(SupervisorJob() + Dispatchers.IO)`를 넘깁니다.
   - `fun start()`: `AtomicBoolean` 멱등 가드 후 `scope.launch { prefs.session.filter { it == null }.collect { ... db.clearAllTables() ... } }`.
   - 판정은 **전이가 아니라 상태**입니다("세션이 없으면 대화 기록도 없다"). 그래서 prefs clear 직후 비우기 전에 프로세스가 죽어도 다음 콜드 스타트가 마저 비웁니다. `session`에는 이미 `distinctUntilChanged`가 걸려 있습니다.
   - `clearAllTables()` 실패는 `com.untangle.core.common.result.runCatchingCancellable`로 감싸고 `Log.w`로만 남깁니다. 던지게 두면 로그아웃 상태의 콜드 스타트마다 앱이 죽어서 로그인 자체를 못 하게 됩니다.
   - 공개 표면은 클래스와 `start()`뿐입니다. 나머지는 `internal`/`private`입니다.
2. `app/src/main/java/com/untangle/app/UntangleApplication.kt`: `@Inject lateinit var chatHistoryWipe: ChatHistoryWipe`를 추가하고 `onCreate`에서 `taskReminders.start()` 옆에서 `chatHistoryWipe.start()`를 호출합니다. app은 이미 `feature:chat`에 의존하므로 gradle은 건드리지 않습니다.
3. 테스트 `feature/chat/src/test/kotlin/com/untangle/feature/chat/ChatHistoryWipeTest.kt`: 기존 `feature/chat/src/test/.../data/local/ChatConversationDaoTest.kt`(Robolectric `@Config(sdk = [34])` + in-memory Room + `allowMainThreadQueries`)를 참고해 **실제 DB로** 불변식을 검증합니다. `UserPreferencesDataSource`는 mockk로 `every { session } returns MutableStateFlow(...)`처럼 스텁하고, scope는 `UnconfinedTestDispatcher(testScheduler)` 기반으로 주입하고 테스트 끝에서 cancel합니다. 케이스는 두 개면 충분합니다: ① 세션이 있으면 포인터·메시지 행이 남는다 ② 세션이 null로 바뀌면 두 테이블이 비워진다. `R.string` 비교 같은 vacuous 단언은 쓰지 마세요.

## 주석 규율 (반드시 준수)
- 주석은 **현재형 제약·근거만** 남깁니다. 변경 서사("옛 X 대신", "#345에서 추가")와 코드가 이미 말하는 what 중복은 금지이고, 이슈 번호는 TODO에만 씁니다.
- internal 심볼의 서술형 KDoc은 쓰지 않습니다. public `start()`에는 "상태 판정인 이유(프로세스가 죽어도 다음 시작이 마저 비운다)"와 "남기면 다음 계정의 첫 턴이 404를 받는다"는 근거 정도만 1~3줄로 둡니다. `runCatchingCancellable` 자리에는 크래시 루프 근거 한 줄만 둡니다.
- 기존 주석 톤은 `TaskReminders.kt`를 참고하세요(한국어).

## 소유 경계
위 3개 `.kt` 파일만 수정합니다. `.md` 문서는 다른 에이전트가 동시에 고치고 있으니 건드리지 마세요.

## 검증
`./gradlew :feature:chat:testDevDebugUnitTest --tests '*ChatHistoryWipeTest*'`처럼 새 테스트만 실행해 통과를 확인하세요(변형 이름이 다르면 `./gradlew :feature:chat:tasks --all | grep -i unittest`로 찾으세요). 테스트가 먼저 실패하는지도 확인하면 좋습니다(`start()` 호출을 잠시 빼 보고 되돌리기 — 되돌릴 때는 Edit로). 앱 조립 빌드는 메인 세션이 통합 시 한 번 돌리므로 하지 않아도 됩니다.

## 보고
수정한 파일 목록, 테스트 실행 명령과 결과 출력의 마지막 몇 줄(BUILD SUCCESSFUL 여부 포함), 설계에서 벗어난 점이 있으면 그 이유를 짧게 보고하세요.
