---
pr: 327
branch: "feat/notification-display-315"
agent_type: "feature-engineer"
model: "opus"
description: "notification 게시·계측 구현"
dispatched_at: "2026-09-09T08:01:29.880Z"
ended_at: "2026-09-09T08:10:22.951Z"
calls: 26
base_commit: "c6573a52e5c18ab23e5cf3cbbe68bb809a438bef"
base_rule: "PR 첫 커밋의 부모"
source: "-Users-beom-orca-workspaces-Untangle---/7b79cbe9-d7cc-41aa-b965-04abf49abb89/subagents/agent-ac54ce8b1e6352ee8.jsonl"
---

작업 저장소는 git worktree이며 경로는 `/Users/beom/orca/workspaces/Untangle/알림`입니다. 이미 `feat/notification-display-315` 브랜치가 체크아웃되어 있으므로 브랜치를 바꾸지 마십시오. 경로에 한글이 들어 있어 Gradle 프로젝트 간 의존성 해석이 깨지므로 **이 워크트리에서는 빌드를 실행하지 마십시오**(빌드 검증은 오케스트레이터가 별도 ASCII 경로 워크트리에서 수행합니다). **커밋하지 마십시오** — 커밋 분할도 오케스트레이터가 담당합니다.

# 맡은 범위

GitHub issue #315 「알림 표출 — 수신자·채널·게시와 계측」 중 `feature:notification` 모듈 안쪽 전부입니다. `app` 모듈은 다른 에이전트가 동시에 담당하므로 `app/` 아래 파일은 **절대 건드리지 마십시오**.

## 이미 있는 것 (읽고 그 관례를 따르십시오)

`feature/notification/` 모듈은 직전 작업(#313)이 만들어 놓았고, 알람 예약과 재동기화까지 동작합니다. 아래 파일들을 먼저 전부 읽으십시오.

- `feature/notification/build.gradle.kts` — 현재 의존은 `core:common` · `core:database` · `kotlinx.coroutines.android`입니다.
- `feature/notification/src/main/AndroidManifest.xml` — 수신자 둘이 FQCN으로 선언되어 있습니다.
- `feature/notification/src/main/kotlin/com/untangle/feature/notification/` 아래 `TaskReminders.kt` · `TaskAlarmScheduler.kt` · `TaskAlarmReceiver.kt` · `TaskReminderIntents.kt` · `ReminderSystemEventReceiver.kt` · `di/NotificationModule.kt`
- `feature/notification/src/test/kotlin/com/untangle/feature/notification/TaskRemindersTest.kt` — 테스트 관례(한글 백틱 테스트명 · Truth · mockk · 대역 클래스)의 기준입니다.
- `feature/notification/CLAUDE.md` — 모듈 문서입니다. 마지막에 갱신해야 합니다.
- `core/database/src/main/kotlin/com/untangle/core/database/dao/TaskDao.kt`의 `getTask(id)`와 `observeRemindable()`
- `feature/todo/src/main/kotlin/com/untangle/feature/todo/TodoAnalytics.kt` — 이벤트 택소노미를 소유하는 방식의 기준입니다.
- `core/analytics/src/main/kotlin/com/untangle/core/analytics/event/api/AnalyticsHelper.kt`

## 확정된 설계 — 그대로 구현하십시오

### 1. `build.gradle.kts`에 `core:analytics` 의존 추가

`implementation(projects.core.analytics)`를 더하고, 왜 이 모듈이 그것을 의존하게 되었는지(게시·탭 계측 이벤트 두 개를 이 모듈이 소유) 한 줄 주석을 남기십시오. 기존 의존 주석의 어조를 따르십시오.

### 2. 알림 아이콘 — 이 모듈이 자기 자산으로 소유합니다

`feature/notification/src/main/res/drawable/ic_notification_reminder.xml`을 새로 만듭니다. `core/designsystem/src/main/res/drawable/ic_untangle_alarm.xml`의 패스 기하를 24dp / viewport 24 기준으로 옮겨 담은 단색 벡터입니다(원본은 20dp viewport 20이므로 `group`의 `scaleX`/`scaleY`와 `translateX`/`translateY`로 환산하거나 viewport를 20으로 두고 width·height만 24dp로 두는 방식 중 간단한 쪽을 택하십시오). `core:designsystem`을 의존하지 않는 이유를 주석으로 남기십시오: 알림 small icon은 플랫폼이 알파 채널만 써서 흰 실루엣으로 렌더하는 별도 규격이라, 화면용 UI 글리프와 같은 그림이어도 쓰임이 다르고, 리소스 하나 때문에 모듈 의존 엣지를 늘리지 않습니다.

### 3. 문자열 리소스 — `feature/notification/src/main/res/values/strings.xml` 신설

키 규약은 `<모듈접두>_<표면>_<역할>`이고 이 모듈의 접두는 `notification_`입니다. 한 모듈 안에 같은 **값**이 둘 이상이면 `:app`의 `StringResourceHygieneTest`가 실패하므로 값 중복을 만들지 마십시오. 필요한 것은 둘입니다.

- 알림 채널 이름: `할 일 알림`
- 알림 본문 문구: `지금 시작해볼까요?`

제품 원칙이 "실패감 금지"(경고·지연 표시·넛지 금지)이므로 문구는 긍정형을 유지하십시오. 채널 설명은 두지 않습니다.

### 4. `ReminderAnalytics.kt` 신설 — 이벤트 택소노미의 단일 출처

`feature/todo`의 `TodoAnalytics.kt`와 같은 모양으로, 이벤트 이름과 파라미터 키를 이 파일의 `private const` 문자열로 두고 `AnalyticsHelper`의 확장 함수를 노출합니다. 리터럴을 호출부마다 적으면 한쪽만 바뀌어도 데이터에서만 갈리기 때문입니다.

- `reminder_shown` — 파라미터 `task_id`(String) · `delay_seconds`(Long). 발화 함수는 이 모듈 안에서만 부르므로 `internal`입니다.
- `reminder_opened` — 파라미터 `task_id`(String). **`app`이 부르므로 이 함수만 `public`입니다.**

`delay_seconds`는 예약된 시각(`remind_at`)과 실제 게시 시각의 차이를 초로 담습니다. 비정확 알람이 얼마나 늦게 깨우는지를 보는 값입니다. 음수가 되지 않도록 0으로 바닥을 잡으십시오.

### 5. `ReminderNotifier.kt` 신설 — 채널 생성과 게시

`TaskAlarmScheduler`와 같은 근거(유닛 테스트가 플랫폼을 대역으로 바꿔 끼움)로 `internal interface ReminderNotifier { fun notify(taskId: String, title: String) }`와 그 유일한 구현 `SystemReminderNotifier`를 둡니다.

- 채널은 하나이고 중요도는 `IMPORTANCE_HIGH`입니다(헤드업으로 떠야 화면을 보고 있는 사용자에게도 닿습니다). 채널 id는 이 파일이 소유하는 `private const`입니다. `NotificationManagerCompat.createNotificationChannel` 호출은 멱등이므로 게시 직전에 부르고, 별도 초기화 지점을 만들지 마십시오.
- `NotificationCompat.Builder`의 `contentTitle`은 **게시 시점에 조회한 할 일 제목**이고, `contentText`는 3번의 본문 문구 리소스입니다. `setSmallIcon`은 2번 아이콘, `setAutoCancel(true)`를 주십시오.
- 알림 id는 `taskId.hashCode()`입니다(알람 요청 코드와 같은 유도 — `SystemTaskAlarmScheduler`를 보십시오).
- 탭 `PendingIntent`는 `MainActivity`를 여는 **activity** PendingIntent입니다. 이 모듈은 `app`을 의존할 수 없으므로 클래스 참조 대신 `Intent().setClassName(context, "com.untangle.app.MainActivity")`로 FQCN 문자열을 씁니다. 같은 문자열을 `:baselineprofile`이 이미 복제하고 있는 선례가 있으니, 리네임 시 동반 수정이 필요하다는 사실을 주석으로 남기십시오.
- 그 Intent의 `data`에 `taskReminderUri(taskId)`를 싣습니다(`app`이 이것으로 알림 인텐트를 알아봅니다). 플래그는 `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_SINGLE_TOP`입니다 — 앱이 이미 떠 있을 때 새 인스턴스를 쌓지 않고 기존 Activity의 `onNewIntent`로 들어가게 하는 것이 목적이고, 그 경로가 없으면 웜 스타트에서 탭이 계측되지 않습니다. `PendingIntent.getActivity`의 flag는 `FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE`, 요청 코드는 알림 id와 같게 하십시오.
- `di/NotificationModule.kt`에 `@Binds`를 더하십시오.

### 6. `ReminderPublisher.kt` 신설 — 게시 직전 재검사와 발화

`BroadcastReceiver`는 유닛 테스트로 돌릴 수 없으므로, 판정과 발화는 이 클래스가 갖고 수신자는 배선만 합니다. `TaskReminders`와 **같은 모양**으로 만드십시오(`@Inject` 생성자 + 테스트가 스코프를 주입하는 `internal` 생성자, `suspend fun publish(taskId)`와 수신자가 쓰는 `publishAsync(taskId, onDone)`).

`publish(taskId)`의 순서는 이렇습니다.
1. `taskDao.getTask(taskId)`로 행을 다시 읽습니다. null이면(삭제된 행은 그 쿼리의 `deleted_at IS NULL` 가드로 null입니다) 아무것도 하지 않고 끝냅니다.
2. 예약 대상 판정을 다시 통과하지 못하면 게시하지 않고 `reminder_shown`도 발화하지 않습니다. 취소가 누락된 알람과 계정 초기화 뒤 남은 알람의 최종 방어선입니다.
3. 통과하면 `notifier.notify(row.id, row.title)` 뒤에 `reminder_shown`을 한 번 발화합니다.

### 7. `TaskReminders.kt` 수정 — 판정을 한 자리에 모읍니다

현재 `private fun TaskEntity.alarmAtOrNull(now: String)` 안에 판정 네 가지가 들어 있습니다. 그중 **게시 시점에도 유효한 세 가지**(`status == "active"` · `deletedAt == null` · `parentId == null`)와 `remindAt != null`을 `internal fun TaskEntity.isRemindable(): Boolean`으로 빼고, `alarmAtOrNull`은 그것을 부른 뒤 "미래인가"만 추가로 검사하게 고치십시오.

**미래 조건을 게시 쪽 재검사에 넣지 마십시오** — 알람이 울린 시점에는 `remind_at`이 이미 과거이므로, 넣으면 모든 게시가 걸러집니다. 이 갈림이 왜 필요한지 `isRemindable`에 한두 줄 주석으로 남기십시오.

### 8. `TaskAlarmReceiver.kt` 수정

현재 `TODO(#315)` 한 줄만 있는 자리입니다. `ReminderSystemEventReceiver`의 방식을 그대로 따르십시오: `@EntryPoint` 중첩 인터페이스로 `ReminderPublisher`를 얻고, `goAsync()`로 수신자 수명을 연장한 뒤 `publishAsync(onDone = pending::finish)`를 부릅니다. 할 일 id는 `taskIdFromReminderUri(intent.data)`로 읽고, null이면 아무것도 하지 않고 `finish()`하십시오.

### 9. 유닛 테스트

`feature/notification/src/test/kotlin/com/untangle/feature/notification/` 아래에 둡니다. 기존 `TaskRemindersTest.kt`의 관례(한글 백틱 테스트명 · `RecordingAlarms` 같은 기록형 대역 · Truth)를 따르십시오.

`ReminderPublisherTest.kt` — issue가 요구하는 것이 아래 셋입니다.
- 재검사에서 완료·삭제·보관 행을 걸러낸다(각각 별도 테스트. 삭제 행은 `getTask`가 null을 주는 것으로 흉내 냅니다).
- 예약 뒤 제목을 고치면 **고친 제목이 실린다**(인텐트에 제목을 싣지 않고 게시 시점에 다시 읽는다는 규칙의 검증입니다. 예약 시점 제목과 다른 제목을 `getTask`가 주게 하고, 대역 notifier에 도착한 제목을 단언하십시오).
- 걸러진 행에는 `reminder_shown`이 발화되지 않는다.
- 덧붙여 통과하는 행에서는 게시와 `reminder_shown`이 각각 한 번이라는 테스트도 두십시오.

`AnalyticsHelper` 대역은 `logEvent(type, params)` 호출을 리스트에 기록하는 작은 클래스로 직접 만드십시오(mockk로도 되지만 기록형 대역이 이 저장소의 관례에 더 가깝습니다).

`TaskReminderIntentsTest.kt` — issue의 "알림 인텐트가 아닌 실행에는 `reminder_opened`가 발화되지 않는다"를 덮는 테스트입니다. `app`은 `taskIdFromReminderUri()`가 null이 아닐 때만 발화하므로, 그 순수 함수가 **다른 스킴 URI와 null에 대해 null을 주고, 알림 URI에 대해서는 id를 준다**를 단언하면 그 조건이 덮입니다. `android.net.Uri`는 유닛 테스트에서 스텁이라 동작하지 않으므로, Robolectric 없이 돌리려면 `Uri.parse`를 쓸 수 없습니다 — 이 경우 테스트를 `src/test`에 두되 `org.robolectric`이 이 저장소에 이미 있는지 먼저 확인하고(`gradle/libs.versions.toml`과 다른 모듈의 test 의존을 보십시오), 없으면 **이 테스트 파일은 만들지 말고** 그 사실과 이유를 최종 보고에 적으십시오. 없는 의존을 새로 들이지는 마십시오.

### 10. 모듈 문서 `feature/notification/CLAUDE.md` 갱신

구조가 바뀌었으므로 같은 작업에서 갱신합니다. "여기 두는 것" 인벤토리에 새 파일들을 더하고, "여기 두지 않는 것"에서 "알림 채널·게시·탭 인텐트 처리·계측 → 아직 없다"를 걷어내고, 의존성 절의 "**`core:analytics`는 의존하지 않는다**"를 실제 상태로 고치십시오. `POST_NOTIFICATIONS` 권한 선언이 아직 없다는 서술은 **그대로 두십시오** — 그것은 #314의 범위이고 이 작업에서 바뀌지 않습니다. 예약 대상 판정(R2) 절에는 게시 직전 재검사가 "미래" 조건을 뺀 판정을 쓴다는 사실을 더하십시오.

# 지켜야 하는 규율

- **주석**: 현재형 제약·근거만 남깁니다. 변경 서사("옛 X 대신", "#N에서 바뀜")와 코드가 이미 말하는 what의 중복을 금지하고, 이슈 번호는 TODO에만 답니다. `internal` 심볼의 서술형 KDoc은 삭제가 기본이며, "코드만으로 복원 불가 + 다음 편집자가 실수할 사실"일 때만 한두 줄 남깁니다. 기존 파일들의 주석 밀도와 어조가 정확히 그 기준이니 그것을 모방하십시오.
- **문자열**: 사용자에게 보이는 카피는 전부 `res/values/strings.xml`에 두고 코드에 리터럴로 적지 않습니다. 반대로 이벤트 이름·파라미터 키는 리소스가 **아니라** 코드 상수입니다.
- **공개 표면 최소**: 새로 만드는 것 중 `public`은 `logReminderOpened` 하나뿐입니다. 나머지는 전부 `internal`입니다.
- **새 간접층을 추가하기 전에** "이걸 없애면 무엇이 깨지나?"를 물으십시오. 위 설계에 있는 seam 둘(`ReminderNotifier` · `ReminderPublisher`)은 유닛 테스트 가능성이라는 답이 있어 둔 것이고, 그 밖의 인터페이스·어댑터·설정값을 추가하지 마십시오.

# 보고할 것

작업을 마치면 아래를 보고하십시오. 빌드를 돌리지 않았으므로 "빌드 green" 류의 주장은 하지 마십시오.

1. 만든 파일과 고친 파일의 목록
2. 설계에서 벗어난 판단이 있었다면 그것과 근거
3. `TaskReminderIntentsTest`를 만들었는지, 못 만들었다면 확인한 사실(Robolectric 유무)
4. 컴파일에 걸릴 만한 불확실한 지점(예: 쓰려 한 API의 artifact가 이 모듈 의존에 없는 경우)
