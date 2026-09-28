---
pr: 327
branch: "feat/notification-display-315"
agent_type: "feature-engineer"
model: "sonnet"
description: "MainActivity 알림 탭 계측 배선"
dispatched_at: "2026-09-09T08:01:52.580Z"
ended_at: "2026-09-09T08:02:35.202Z"
calls: 5
base_commit: "c6573a52e5c18ab23e5cf3cbbe68bb809a438bef"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle---/7b79cbe9-d7cc-41aa-b965-04abf49abb89/subagents/agent-a81de04afe1d09c89.jsonl"
---

작업 저장소는 git worktree이며 경로는 `/Users/beom/orca/workspaces/Untangle/알림`입니다. 이미 `feat/notification-display-315` 브랜치가 체크아웃되어 있으므로 브랜치를 바꾸지 마십시오. 경로에 한글이 들어 있어 Gradle 프로젝트 간 의존성 해석이 깨지므로 **이 워크트리에서는 빌드를 실행하지 마십시오**. **커밋하지 마십시오.**

# 맡은 범위 — `app/src/main/java/com/untangle/app/MainActivity.kt` 단 하나

GitHub issue #315 「알림 표출」 중 `app` 몫입니다. `feature/notification/` 모듈 안쪽은 다른 에이전트가 **동시에** 작업하고 있으므로, 그 아래 파일은 읽기만 하고 **절대 수정하지 마십시오**.

## 해야 하는 일

알림을 탭해 `MainActivity`가 열릴 때 `reminder_opened` 이벤트를 정확히 한 번 발화합니다. 판정은 받은 인텐트의 `data` URI가 알림 스킴인지 여부이고, 그 판정 함수는 `feature:notification`이 이미 공개하고 있습니다.

- `com.untangle.feature.notification.taskIdFromReminderUri(uri: Uri?): String?` — 스킴이 `untangle-reminder`면 할 일 id를 주고, 아니면 null을 줍니다. 이미 존재하는 public 함수입니다(`feature/notification/src/main/kotlin/com/untangle/feature/notification/TaskReminderIntents.kt`를 읽어 확인하십시오).
- `com.untangle.core.analytics.event.api.AnalyticsHelper.logReminderOpened(taskId: String)` — **다른 에이전트가 지금 만들고 있는** public 확장 함수입니다. `feature:notification`의 `ReminderAnalytics.kt`에 생깁니다. 아직 파일이 없어도 이 시그니처를 전제로 호출부를 작성하십시오(통합 시점에 맞춰집니다).

`MainActivity`에는 이미 `@Inject lateinit var analyticsHelper: AnalyticsHelper`가 있으니 그것을 쓰십시오.

## 설계 — 이대로 구현하십시오

1. **콜드 스타트와 웜 스타트가 같은 코드를 지나게** 하십시오. 한쪽만 타면 한쪽만 세어집니다. `onCreate`에서 `intent`를, 새로 오버라이드하는 `onNewIntent(intent: Intent)`에서 그 인텐트를 같은 private 함수 하나에 넘기십시오.
2. `onNewIntent`에서는 `super.onNewIntent(intent)`와 함께 `setIntent(intent)`를 부르십시오 — 그러지 않으면 Activity의 `intent` 프로퍼티가 예전 값으로 남습니다.
3. **Activity 재생성으로 같은 인텐트가 다시 세어지지 않게** 하십시오. `onCreate`에서의 호출은 `savedInstanceState == null`일 때만 합니다(회전·프로세스 복원은 새 탭이 아닙니다). 이 조건의 근거를 한 줄 주석으로 남기십시오.
4. 발화 자체는 `taskIdFromReminderUri(intent?.data)?.let { analyticsHelper.logReminderOpened(it) }` 한 줄 수준이어야 합니다. 네비게이션은 건드리지 마십시오 — 이번 범위는 "홈이 열린다"까지이고, 알림 탭으로 상세 시트를 여는 것은 후속 issue(#302)의 몫입니다. 딥링크 매칭 인프라(RoutePattern·synthetic backstack)도 도입하지 마십시오.

## 지켜야 하는 규율

- **주석**은 현재형 제약·근거만 남깁니다. 변경 서사와 코드가 이미 말하는 what의 중복을 금지합니다. `MainActivity.kt`의 기존 주석 밀도와 어조가 기준입니다.
- 새 클래스·인터페이스·헬퍼 파일을 만들지 마십시오. 이 작업은 `MainActivity.kt` 안에서 끝나야 합니다.
- 기존 `onCreate`의 구조(`enableEdgeToEdge` · `sessionRecorder.start()` · `setContent`)를 흔들지 마십시오.

## 보고할 것

1. 고친 지점(함수 단위)
2. 설계에서 벗어난 판단이 있었다면 그것과 근거
3. 빌드를 돌리지 않았으므로 "빌드 green" 류의 주장은 하지 마십시오
