---
pr: 327
branch: "feat/notification-display-315"
agent_type: "general-purpose"
model: "opus"
description: "변경 이력과 iOS 가이드 반영"
dispatched_at: "2026-09-09T08:15:08.333Z"
ended_at: "2026-09-09T08:20:58.642Z"
calls: 18
base_commit: "2e502e44b0f390803864e5083e588eb3db0dbd87"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle---/7b79cbe9-d7cc-41aa-b965-04abf49abb89/subagents/agent-a65610c465863fb40.jsonl"
---

작업 저장소는 git worktree이며 경로는 `/Users/beom/orca/workspaces/Untangle/알림`입니다. 브랜치는 `feat/notification-display-315`이고 바꾸지 마십시오. **커밋하지 마십시오** — 커밋은 오케스트레이터가 합니다. 경로에 한글이 있어 Gradle 해석이 깨지므로 빌드도 돌리지 마십시오(별도로 진행 중입니다).

# 맡은 범위 — 문서 두 개

GitHub issue #315 「알림 표출 — 수신자·채널·게시와 계측」의 구현이 방금 끝났습니다. 아래 **두 파일**에만 반영하십시오. `CLAUDE.md`(루트) · `feature/notification/CLAUDE.md` · `.claude/skills/module-dependency-contract/SKILL.md`는 **다른 에이전트가 동시에** 작업하므로 절대 열어 고치지 마십시오(읽기는 무방합니다).

1. `docs/decisions/changelog.md` — 새 행 한 개를 맨 끝에 추가
2. `docs/ios/iOS-Porting-Guide.md` — Notification 타깃 매핑·계약·변경 이력 갱신

## 먼저 읽을 것

- `docs/decisions/changelog.md`의 **마지막 세 행**(2026-09-09 세 건). 특히 `feature:notification` 모듈 신설(#313) 행이 이번 행의 직전 맥락이고, 형식·밀도·어조의 기준입니다. 이 파일은 2열 표(`| 날짜 | 내용 |`)이며 한 행이 상당히 깁니다.
- `docs/ios/iOS-Porting-Guide.md`에서 `Notification`을 그렙하면 세 군데가 나옵니다(§1.2 모듈 매핑 표의 `feature:notification` → **Notification** 행 · §11.1의 `Notification` 모듈 계약 불릿 · 파일 끝 변경 이력 표의 2026-09-09 #313 행). 세 군데 모두 이미 "계측 추가 시 `Analytics`"라고 예고해 두었고, 이번이 그 실현입니다.
- 구현 실물: `feature/notification/src/main/kotlin/com/untangle/feature/notification/` 아래 `ReminderNotifier.kt` · `ReminderPublisher.kt` · `ReminderAnalytics.kt` · `TaskAlarmReceiver.kt` · `TaskReminders.kt`, 그리고 `feature/notification/CLAUDE.md`(구현 에이전트가 갱신해 둔 최신 상태) · `app/src/main/java/com/untangle/app/MainActivity.kt`의 `handleReminderIntent`.

## 이번 작업이 실제로 한 것 (사실관계)

- **`feature:notification`이 `core:analytics`를 실제로 의존하게 되었습니다.** 의존성 매트릭스의 셀은 이미 허용(✓)이었고 선언만 미뤄져 있던 것이라, 매트릭스가 바뀐 것은 아닙니다.
- **게시 경로**: 알람이 울리면 `TaskAlarmReceiver`가 인텐트 `data` URI에서 할 일 id를 읽고, `goAsync()`로 수명을 연장한 뒤 `ReminderPublisher`가 `TaskDao.getTask(id)`로 행을 **다시 읽습니다**. 판정(`isRemindable()` — `status = 'active'` ∧ `deleted_at IS NULL` ∧ `parent_id IS NULL` ∧ `remind_at != null`)을 통과하지 못하면 게시하지 않고 `reminder_shown`도 발화하지 않습니다. 취소가 누락된 알람과 계정 초기화 뒤 남은 알람의 최종 방어선입니다.
- **판정이 예약 쪽과 게시 쪽에서 갈리는 지점**: 예약 판정에 있던 "`remind_at`이 미래인가"를 게시 쪽 재검사에서는 **뺍니다**. 알람이 울린 시점에는 그 값이 이미 과거이므로, 넣으면 모든 게시가 걸러집니다. 그래서 공통 판정을 `isRemindable()`로 뽑고 예약 쪽(`alarmAtOrNull`)만 거기에 미래 조건을 덧붙입니다.
- **제목은 게시 시점에 조회한 값**입니다. 인텐트에 제목을 싣지 않으므로 예약 뒤 제목을 고치면 고친 제목이 뜹니다.
- **채널**: 이 모듈이 하나만 갖고 중요도는 `IMPORTANCE_HIGH`입니다(헤드업으로 떠야 화면을 보고 있는 사용자에게도 닿습니다). 생성은 멱등이라 게시 직전에 부르고 별도 초기화 지점을 두지 않습니다.
- **알림 id와 탭 `PendingIntent` 요청 코드**는 둘 다 할 일 id의 해시에서 유도하고, 할 일 id는 인텐트 `data` URI에 싣습니다(알람 `PendingIntent`와 같은 규칙).
- **탭 인텐트**: 이 모듈은 `app`을 의존할 수 없어 여는 Activity를 FQCN 문자열(`com.untangle.app.MainActivity`)로 가리킵니다. 플래그는 `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_SINGLE_TOP`이며, `SINGLE_TOP`이 없으면 앱이 떠 있을 때 탭이 새 인스턴스를 쌓아 `onNewIntent`로 들어오지 않고 웜 스타트의 탭이 계측되지 않습니다.
- **이벤트 둘** — 이름·파라미터 키는 `ReminderAnalytics`가 소유하는 코드 상수입니다(BigQuery 컬럼 계약).
  - `reminder_shown` — `task_id` · `delay_seconds`(예약 시각 대비 실제 게시가 늦은 초, 비정확 알람의 지연을 보는 값. 0으로 바닥을 잡습니다). `internal`이고 게시하는 자리에서만 발화합니다.
  - `reminder_opened` — `task_id`. **이 모듈에서 유일하게 `public`인 발화 함수**이고 `app`이 부릅니다. 알림에서 앱으로 들어오는 비율은 `reminder_opened ÷ reminder_shown`입니다.
- **`app` 쪽**: `MainActivity`가 콜드 스타트(`onCreate`, `savedInstanceState == null`일 때만 — 회전·프로세스 복원은 새 탭이 아닙니다)와 웜 스타트(`onNewIntent` + `setIntent`)에서 **같은 함수**를 지나 `taskIdFromReminderUri(intent?.data)`가 id를 주면 발화합니다. 경로가 갈리면 한쪽만 세어집니다.
- **이 모듈에 Robolectric이 처음 들어왔습니다**(`testOptions { unitTests.isIncludeAndroidResources = true }` + `@Config(sdk = [34])`). 이유는 `android.net.Uri` 파싱이 유닛 테스트 스텁에서 던지기 때문이고, `core:database`에 이미 있는 같은 레시피를 따랐습니다(Robolectric 4.14.1이 SDK ≤ 35만 지원하는데 compileSdk가 36이라 `sdk = 34` 고정).
- 문자열 리소스는 이 모듈의 `res/values/strings.xml`에 `notification_` 접두로 둡니다(채널 이름 "할 일 알림" · 본문 "지금 시작해볼까요?"). 알림 small icon은 이 모듈이 자기 드로어블로 갖습니다 — `core:designsystem`의 같은 글리프를 쓰지 않는 이유는 플랫폼이 small icon의 알파 채널만 읽어 흰 실루엣으로 렌더하는 별개 규격이고, 리소스 하나로 모듈 의존 엣지를 늘리지 않겠다는 것입니다.
- **`POST_NOTIFICATIONS` 권한 선언은 여전히 없습니다** — issue #314의 범위입니다. 따라서 Android 13 이상 기기에서 실제로 알림이 뜨는 것은 #314가 머지된 뒤에 확인됩니다. 이 사실을 빠뜨리지 마십시오.
- 유닛 테스트: 재검사가 완료·보관·삭제 행을 걸러내고 그때 `reminder_shown`도 발화되지 않는다 · 게시되는 제목이 지금 저장된 제목이다 · 알림 URI 왕복과 다른 스킴·null 판별.

## 1. `docs/decisions/changelog.md` 행 작성 지침

- 날짜는 `2026-09-09`입니다(직전 세 행과 같은 날).
- 마지막 행 바로 뒤에 한 행을 더합니다. 제목은 굵게 시작하고, 그 뒤에 결정과 근거·맞바꿈을 담는 기존 형식을 그대로 따르십시오.
- **무엇을 왜 그렇게 했는지**가 담겨야 합니다. 특히 아래 네 가지는 나중에 코드만 보고 복원할 수 없는 판단이라 반드시 남기십시오.
  1. 게시 직전 재검사를 두는 이유와, 그 판정이 예약 판정에서 "미래" 조건만 빼는 이유
  2. 제목을 인텐트에 싣지 않고 게시 시점에 다시 읽는 이유
  3. 탭 인텐트가 `app`의 Activity를 FQCN 문자열로 가리키는 이유(모듈이 `app`을 의존할 수 없음)와 `SINGLE_TOP`이 필요한 이유
  4. 알림 small icon을 `core:designsystem`에서 가져오지 않고 이 모듈이 자기 자산으로 갖는 이유
- 이벤트 둘의 이름·파라미터와 비율 정의(`reminder_opened ÷ reminder_shown`)를 적으십시오.
- `POST_NOTIFICATIONS` 미선언(#314 범위)과 그로 인한 검증 한계를 적으십시오.
- 검증 결과를 적을 때는 **단정하지 마십시오** — 빌드·테스트는 오케스트레이터가 지금 돌리고 있으며 당신은 그 결과를 모릅니다. 검증 문장은 "무엇을 검증 대상으로 두었는가"까지만 쓰고 green/pass 같은 결과 주장을 쓰지 마십시오.
- iOS parity 판정도 한 줄 담으십시오: **구현 issue**(화면/UX 동작 + 양 플랫폼 공유 계약 값인 이벤트명 2개)이고, 구조 변경이 아니라 이미 허용된 의존 셀의 선언이라는 판정입니다.

## 2. `docs/ios/iOS-Porting-Guide.md` 갱신 지침

세 자리를 고칩니다. **§1.2 매핑 표 행 · §11.1 계약 불릿 · 변경 이력 표 새 행**입니다.

1:1로 이식되는 것과 플랫폼 제약으로 갈리는 것을 분명히 가르십시오. 이 가이드는 "**미러는 값·계약뿐 아니라 타입·파일 구조·전달 메커니즘까지 최대한 1:1**로 이식하고, 플랫폼 제약이 1:1을 불가능하게 만드는 지점만 편차로 허용하되 반드시 근거를 기록한다"를 규칙으로 삼습니다.

**1:1로 가는 것**(당신이 근거와 함께 적을 것):
- 게시 직전 행 재조회 후 판정 재검사라는 **방어 계층의 존재 이유**와 그 판정 내용
- 판정을 한 자리(`isRemindable()` 대응물)에 모으고 예약 쪽만 "미래" 조건을 덧붙이는 형상
- 제목을 예약 페이로드가 아니라 게시 시점 저장값에서 읽는 계약
- 이벤트 이름·파라미터 키(`reminder_shown`/`task_id`·`delay_seconds`, `reminder_opened`/`task_id`)와 비율 정의 — **공유 계약 값이라 플랫폼이 갈리면 데이터가 합쳐지지 않습니다**
- 이벤트 택소노미를 그 타깃이 소유하고 탭 발화만 App 계층에 공개하는 경계면
- 알림 식별자를 할 일 id에서 유도하는 규칙

**플랫폼 제약 편차**(반드시 근거를 적을 것. 이 가이드의 §1.2 기존 행이 이미 예약 메커니즘에 대해 같은 형식으로 적어 두었으니 그 어조를 따르십시오):
- iOS는 `UNUserNotificationCenter`에 `UNCalendarNotificationTrigger`로 **미리 등록**하는 모델이라 발화 시점에 앱이 깨어나지 않습니다. 따라서 **Android의 "게시 직전 재검사"와 `reminder_shown` 발화에 직접 대응하는 자리가 없습니다.** 이것이 이번 장에서 가장 큰 편차이므로, 대응 후보를 적되 **어느 것을 고를지는 iOS 쪽 결정으로 남기십시오**(예: 등록 시점 발화로 대체 · 다음 앱 실행에서 `getDeliveredNotifications()`로 지연 집계 · 분모를 등록 수로 대체). 당신이 임의로 하나를 정해 "이렇게 한다"로 쓰지 마십시오.
- 제목 최신성은 iOS에서 **재동기화가 `UNNotificationRequest`를 덮어쓰는 것**으로 성립합니다(identifier가 할 일 id라 같은 id면 등록이 대체됩니다). Android처럼 게시 시점에 다시 읽는 것이 아니라 **등록을 갱신하는 방식**이라는 차이를 적으십시오.
- 알림 채널과 중요도(`IMPORTANCE_HIGH`)에 대응하는 축이 iOS에 없습니다(가장 가까운 것은 `UNNotificationInterruptionLevel`). small icon도 대응물이 없습니다 — iOS 알림 아이콘은 앱 아이콘 고정이라 **그 드로어블과 그 모듈 소유 판단 자체가 이식 대상이 아닙니다**.
- 탭 처리는 `UNUserNotificationCenterDelegate`의 응답 수신 자리 하나를 지나므로, Android의 "콜드·웜 두 경로를 한 함수로 모은다"는 주의가 iOS에는 필요하지 않습니다. 다만 **그 경로가 하나라는 사실**을 적어 두십시오.
- Robolectric 도입은 **순수 Android 테스트 하네스 디테일**이라 이식 대상이 아닙니다. 가이드에 적지 마십시오.

변경 이력 표 새 행은 기존 마지막 행(2026-09-09 #313)의 열 구성과 형식을 그대로 따르고, parity 판정이 **구현 issue**임과 실행은 별도 작업임을 담으십시오. iOS 저장소에 issue를 만드는 것은 오케스트레이터가 할 일이니 **당신은 issue를 만들지 마십시오**.

## 지켜야 하는 규율

- 두 파일 모두 한국어로 씁니다(코드 식별자만 영어).
- 기존 행·불릿의 어조·밀도·형식을 모방하십시오. 새 § 를 만들지 마십시오.
- 추측을 사실로 적지 마십시오. 구현 사실이 불확실하면 소스를 읽어 확인하고, 확인할 수 없는 것은 적지 마십시오.
- 엠대시(—)를 남용하지 말고 문맥에 맞게 콜론이나 접속사로 풀어 쓰십시오.

## 보고할 것

1. changelog 새 행의 요지(전문을 다시 붙이지 말고 무엇을 담았는지)
2. iOS 가이드에서 고친 세 자리와 각각의 요지
3. iOS 편차로 기록했지만 **iOS 쪽 결정으로 남긴 열린 질문** 목록 — 오케스트레이터가 iOS 구현 issue에 그대로 옮겨 담을 것이므로 분명하게 정리해 주십시오
4. 사실관계가 불확실해 적지 않은 것이 있다면 그것
