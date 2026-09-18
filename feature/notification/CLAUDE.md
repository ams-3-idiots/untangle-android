# :feature:notification — 알림 예약·게시

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 저장된 알림 시각(`tasks.remind_at`)과 리마인더 토글을 **시스템 알람 예약표에 맞춘다.** 쓰기 경로는 알람을 모르고, 이 모듈이 저장된 상태에서 매번 다시 계산한다.
- 알람이 울리면 **게시 직전에 그 행을 다시 읽어** 판정을 통과하는 것만 알림으로 띄운다. 제목도 그때 읽은 값이다.
- **`feature:todo`를 모른다.** 알림에 필요한 것(제목·상태·삭제 여부·시각)이 전부 `tasks` 컬럼에 있어 그 피처의 도메인 모델을 거칠 이유가 없고, 거치면 알림이 todo 화면 코드의 변경에 끌려간다. 판정 입력은 `TaskEntity`의 컬럼 값**뿐**이다.
- `app → feature:notification → core:database · core:datastore · core:common · core:analytics` — **화면 없는 피처**다. 진입점은 Route가 아니라 `app`이 부르는 `TaskReminders.start()` 하나이고, 화면·Route·NavKey가 없어 `untangle.android.feature`가 아니라 `untangle.android.library` 플러그인을 쓴다.

## 여기 두는 것
- `TaskReminders`(**public** — 이 모듈의 유일한 공개 진입점) — `start()`로 `TaskDao.observeRemindable()` × `SettingsPreferencesDataSource.reminderEnabled`를 `combine`으로 함께 관찰하고 어느 쪽 방출에나 재동기화한다(토글을 끄고 켜는 것도 예약표를 바꾸는 사건이다). 두 `Flow` 모두 구독 시 현재 값을 한 번 방출하므로 "켜질 때 한 번"이 그것으로 성립한다. 스코프는 이 모듈이 소유하고(`core:auth`의 `TokenManager` 선례) `start()`는 멱등이다.
- `TaskAlarmScheduler`(internal interface) + `SystemTaskAlarmScheduler` — `AlarmManager` 호출과 `PendingIntent` 구성. seam이 사는 이유는 **유닛 테스트가 시스템 알람표를 대역으로 바꿔 끼우는 것** 하나다.
- `TaskAlarmReceiver`(internal) — 시각이 되어 시스템이 앱을 깨우는 자리. 판정·발화는 `ReminderPublisher`가 갖고 수신자는 `goAsync()` 배선만 한다(수신자는 유닛 테스트로 돌릴 수 없다).
- `ReminderPublisher`(internal) — 게시 직전 행 재검사 + 게시 + `reminder_shown` 발화. 재검사가 취소 누락 알람·계정 초기화 뒤 남은 알람의 최종 방어선이다.
- `ReminderNotifier`(internal interface) + `SystemReminderNotifier` — 채널 생성(`IMPORTANCE_HIGH`, 게시 직전 멱등 호출)·알림 구성·탭 `PendingIntent`. seam이 사는 이유는 **유닛 테스트가 플랫폼 알림을 대역으로 바꿔 끼우는 것** 하나다.
- `ReminderAnalytics` — 이 모듈 이벤트 택소노미의 단일 출처. `reminder_shown`(internal, 게시하는 자리) · `reminder_opened`(**public** — 알림 인텐트를 받는 `app`이 부른다).
- `ReminderSystemEventReceiver`(internal) — `BOOT_COMPLETED`·`MY_PACKAGE_REPLACED`·`SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`. 셋 다 하는 일이 재동기화 하나라 수신자도 하나다.
- `TASK_REMINDER_SCHEME` · `taskReminderUri()` · `taskIdFromReminderUri()`(**public**) — 알림 인텐트의 식별 축. `app`이 알림 인텐트를 알아보는 데 쓴다.
- `res/drawable/ic_notification_reminder.xml` — 알림 small icon. `core:designsystem`의 같은 글리프를 쓰지 않는다: 플랫폼이 알파 채널만 읽어 흰 실루엣으로 렌더하는 별개 규격이라 화면용 UI 글리프와 쓰임이 갈리고, 리소스 하나로 모듈 의존 엣지를 늘리지 않는다.
- `res/values/strings.xml` — 채널 이름·알림 본문(`notification_` 접두).
- 매니페스트: `RECEIVE_BOOT_COMPLETED` + 수신자 둘. 부팅 수신자와 그 권한은 같은 자리에 있어야 응집적이다.

## 예약 대상 판정 (R2)
- 리마인더 토글이 꺼져 있으면 **대상이 없다** — 모든 행을 취소한다. `remind_at`은 지우지 않아 다시 켜면 정해 둔 시각이 그대로 살아난다(토글은 OS 권한과 별개 상태라, 권한이 있어도 꺼져 있으면 예약하지 않는다).
- 켜져 있을 때: `status = 'active'` ∧ `deleted_at IS NULL` ∧ `parent_id IS NULL` ∧ `remind_at`이 미래 — **넷을 모두 만족하는 행마다 알람 하나**, 하나라도 어긋나면 취소.
- 재동기화는 `observeRemindable()`이 주는 **모든 행**에 이 판정을 돌린다. 상태나 삭제 여부로 먼저 걸러내면 완료된 행의 알람이 취소되지 않는다.
- 행 자체가 결과에서 사라지는 경우(시각 제거·계정 초기화)는 취소 대상이 없다 — 남은 알람은 게시 직전 재검사가 거른다.
- 미래 여부는 파싱 없이 문자열로 비교한다(그 컬럼 포맷은 사전순 = 시간순).
- **게시 직전 재검사는 `isRemindable()`** — 위 넷 중 "미래"를 **뺀** 셋이다. 알람이 울린 시점에는 `remind_at`이 이미 과거이므로 그 조건을 넣으면 모든 게시가 걸러진다. 예약 쪽(`alarmAtOrNull`)만 거기에 "미래인가"를 덧붙인다.

## 여기 두지 않는 것
- `POST_NOTIFICATIONS` 선언과 요청 UI → `app`이 갖는다(온보딩 완료 후 홈 도착 시 1회 요청, `app/CLAUDE.md` 참조) — 이 모듈에는 없다. 토글을 **켜고 끄는 화면**도 여기가 아니라 `feature:settings`다 — 이 모듈은 그 값을 읽기만 한다. `SCHEDULE_EXACT_ALARM`은 선언도 요청도 **하지 않기로 한 결정**이다(사용자 결정) — 그래서 Android 12 이상에서 `canScheduleExactAlarms()`는 늘 거짓이고 이 모듈은 **비정확 경로로 동작한다**(크래시하지 않는다). Android 11 이하는 버전 분기가 참으로 보므로 그대로 정확 알람이 걸린다.
- 할 일의 저장·수정 → `feature:todo`. 이 모듈은 `tasks`를 **읽기만** 한다.
- 도메인 모델·화면 → 없다. UI 없는 백그라운드 모듈이다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- plugins: `untangle.android.library`, `untangle.android.hilt`.
- 의존: `core:database`(판정 입력 `TaskDao`/`TaskEntity`) · `core:datastore`(나머지 판정 입력 — `SettingsPreferencesDataSource.reminderEnabled`) · `core:common`(`utcNowIsoMillis` — 시각을 저장한 쪽과 같은 포맷) · `core:analytics`(`AnalyticsHelper` — 게시·탭 이벤트 둘의 택소노미를 이 모듈이 소유한다) + `kotlinx.coroutines.android`.
- 금지: 모든 `feature:*`·`app`. 알람이 어느 피처의 코드 변경에도 끌려가지 않는 것이 이 모듈의 존재 이유다.

## 관례
- **공개 표면은 최소** — `TaskReminders`·URI 헬퍼·`logReminderOpened`만 `public`, 나머지는 전부 `internal`.
- **예약과 취소는 같은 `PendingIntent`를 만든다** — 그래서 둘이 `pendingIntent()` 한 자리를 지난다. 할 일 id는 `data` URI에 싣는다(동일성 판정이 extra를 보지 않아, extra에만 두면 요청 코드가 겹치는 두 할 일이 서로의 알람을 취소한다).
- **정확 알람은 권한이 있을 때만** — Android 12 이상에서 `canScheduleExactAlarms()`가 참이면 `setExactAndAllowWhileIdle`, 아니면 `setAndAllowWhileIdle`. 권한 없이 부르면 `SecurityException`이고, 그 메서드는 API 31부터라 minSdk 28에서는 버전 분기가 필수다.
- **수신자에서 코루틴을 돌리면 `goAsync()` + `finish()`** — 짝을 놓치면 브로드캐스트가 끝나기 전에 프로세스가 정리된다.
- **초기화 시점은 컴포지션 루트가 정한다** — 생성자 부수효과로 관찰을 걸지 않는다(계약 §3-B).
- **알림 제목은 게시 시점에 다시 읽는다** — 인텐트에 제목을 실어 두면 예약 뒤의 제목 수정이 알림에 반영되지 않는다.
- **여는 Activity는 FQCN 문자열**(`com.untangle.app.MainActivity`) — 이 모듈은 `app`을 의존할 수 없다. Activity 리네임 시 동반 수정 대상이다.

## 관련 모듈
- `:core:database` — `TaskDao.observeRemindable()`(soft delete 가드 없는 유일한 읽기)·`TaskEntity`의 정의처.
- `:core:datastore` — 리마인더 토글의 정의처(`settings/SettingsPreferencesDataSource`, 기기 수명 `untangle_settings`). 쓰기는 `feature:settings`의 알림 설정 화면, 읽기는 여기와 그 화면.
- `:app` — `UntangleApplication.onCreate`가 `start()`를 부른다. `MainActivity`는 알림 인텐트로 열린 실행을 `taskIdFromReminderUri()`로 알아보고 `logReminderOpened()`를 부르며, 콜드 스타트(`onCreate`)·웜 스타트(`onNewIntent`) 둘 다 같은 처리 함수를 지난다.
- `:feature:todo` — `remind_at`을 쓰는 쪽. 이 모듈을 **모르고**, 알 필요도 없다(변경은 Room `Flow`로 전파된다).

## 계획 실행 계측
- `ReminderAnalytics`는 시스템 예약·취소·게시·차단·열기를 기록한다. 사용자 설정·변경·해제는 값을 저장하는 todo ViewModel이 기록한다.
- `TaskReminders`는 프로세스 내 예약 시각을 추적해 행이 사라진 예약도 취소한다. 동시 재동기화는 mutex로 직렬화한다. 재시작 뒤 예약 이벤트는 다시 생길 수 있어 분석은 reservation_id별 이력으로 계산한다.
- `ReminderNotifier.notify`는 알림/채널 차단 시 false를 반환한다. 게시 성공에만 reminder_shown, 차단에는 reminder_blocked를 보낸다. 탭 PendingIntent URI에는 reservation_id를 실어 app이 열린 예약을 식별한다.
- 계산 계약과 한계: `docs/analytics/planning-metrics.md`.
- 시스템 알람의 PendingIntent extra에 예정 시각을 보존한다. 수신 시 현재 예약 시각과 다르거나 extra가 없으면 게시하지 않아 이전 예약을 새 예약의 게시로 집계하지 않는다.
