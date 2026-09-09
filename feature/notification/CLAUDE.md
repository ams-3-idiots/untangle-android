# :feature:notification — 알림 예약 (시스템 알람표 재동기화)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 저장된 알림 시각(`tasks.remind_at`)과 리마인더 토글을 **시스템 알람 예약표에 맞춘다.** 쓰기 경로는 알람을 모르고, 이 모듈이 저장된 상태에서 매번 다시 계산한다.
- **`feature:todo`를 모른다.** 알림에 필요한 것(제목·상태·삭제 여부·시각)이 전부 `tasks` 컬럼에 있어 그 피처의 도메인 모델을 거칠 이유가 없고, 거치면 알림이 todo 화면 코드의 변경에 끌려간다. 판정 입력은 `TaskEntity`의 컬럼 값**뿐**이다.
- `app → feature:notification → core:database · core:datastore · core:common` — **화면 없는 피처**다. 진입점은 Route가 아니라 `app`이 부르는 `TaskReminders.start()` 하나이고, 화면·Route·NavKey가 없어 `untangle.android.feature`가 아니라 `untangle.android.library` 플러그인을 쓴다.

## 여기 두는 것
- `TaskReminders`(**public** — 이 모듈의 유일한 공개 진입점) — `start()`로 `TaskDao.observeRemindable()` × `SettingsPreferencesDataSource.reminderEnabled`를 `combine`으로 함께 관찰하고 어느 쪽 방출에나 재동기화한다(토글을 끄고 켜는 것도 예약표를 바꾸는 사건이다). 두 `Flow` 모두 구독 시 현재 값을 한 번 방출하므로 "켜질 때 한 번"이 그것으로 성립한다. 스코프는 이 모듈이 소유하고(`core:auth`의 `TokenManager` 선례) `start()`는 멱등이다.
- `TaskAlarmScheduler`(internal interface) + `SystemTaskAlarmScheduler` — `AlarmManager` 호출과 `PendingIntent` 구성. seam이 사는 이유는 **유닛 테스트가 시스템 알람표를 대역으로 바꿔 끼우는 것** 하나다.
- `TaskAlarmReceiver`(internal) — 시각이 되어 시스템이 앱을 깨우는 자리. 게시는 아직 없다.
- `ReminderSystemEventReceiver`(internal) — `BOOT_COMPLETED`·`MY_PACKAGE_REPLACED`·`SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`. 셋 다 하는 일이 재동기화 하나라 수신자도 하나다.
- `TASK_REMINDER_SCHEME` · `taskReminderUri()` · `taskIdFromReminderUri()`(**public**) — 알림 인텐트의 식별 축. `app`이 알림 인텐트를 알아보는 데 쓴다.
- 매니페스트: `RECEIVE_BOOT_COMPLETED` + 수신자 둘. 부팅 수신자와 그 권한은 같은 자리에 있어야 응집적이다.

## 예약 대상 판정 (R2)
- 리마인더 토글이 꺼져 있으면 **대상이 없다** — 모든 행을 취소한다. `remind_at`은 지우지 않아 다시 켜면 정해 둔 시각이 그대로 살아난다(토글은 OS 권한과 별개 상태라, 권한이 있어도 꺼져 있으면 예약하지 않는다).
- 켜져 있을 때: `status = 'active'` ∧ `deleted_at IS NULL` ∧ `parent_id IS NULL` ∧ `remind_at`이 미래 — **넷을 모두 만족하는 행마다 알람 하나**, 하나라도 어긋나면 취소.
- 재동기화는 `observeRemindable()`이 주는 **모든 행**에 이 판정을 돌린다. 상태나 삭제 여부로 먼저 걸러내면 완료된 행의 알람이 취소되지 않는다.
- 행 자체가 결과에서 사라지는 경우(시각 제거·계정 초기화)는 취소 대상이 없다 — 남은 알람은 게시 직전 재검사가 거른다.
- 미래 여부는 파싱 없이 문자열로 비교한다(그 컬럼 포맷은 사전순 = 시간순).

## 여기 두지 않는 것
- 알림 채널·게시·탭 인텐트 처리·계측 → 아직 없다(게시 자리는 `TaskAlarmReceiver`의 TODO).
- `POST_NOTIFICATIONS` 선언과 요청 UI → `app`이 갖는다(온보딩 완료 후 홈 도착 시 요청, `app/CLAUDE.md` 참조) — 이 모듈에는 없다. 토글을 **켜고 끄는 화면**도 여기가 아니라 `feature:settings`다 — 이 모듈은 그 값을 읽기만 한다. `SCHEDULE_EXACT_ALARM`은 선언도 요청도 **하지 않기로 한 결정**이다(사용자 결정) — 그래서 Android 12 이상에서 `canScheduleExactAlarms()`는 늘 거짓이고 이 모듈은 **비정확 경로로 동작한다**(크래시하지 않는다). Android 11 이하는 버전 분기가 참으로 보므로 그대로 정확 알람이 걸린다.
- 할 일의 저장·수정 → `feature:todo`. 이 모듈은 `tasks`를 **읽기만** 한다.
- 도메인 모델·화면 → 없다. UI 없는 백그라운드 모듈이다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- plugins: `untangle.android.library`, `untangle.android.hilt`.
- 의존: `core:database`(판정 입력 `TaskDao`/`TaskEntity`) · `core:datastore`(나머지 판정 입력 — `SettingsPreferencesDataSource.reminderEnabled`) · `core:common`(`utcNowIsoMillis` — 시각을 저장한 쪽과 같은 포맷) + `kotlinx.coroutines.android`.
- **`core:analytics`는 의존하지 않는다** — 계측할 이벤트가 아직 없다.
- 금지: 모든 `feature:*`·`app`. 알람이 어느 피처의 코드 변경에도 끌려가지 않는 것이 이 모듈의 존재 이유다.

## 관례
- **공개 표면은 최소** — `TaskReminders`와 URI 헬퍼만 `public`, 나머지는 전부 `internal`.
- **예약과 취소는 같은 `PendingIntent`를 만든다** — 그래서 둘이 `pendingIntent()` 한 자리를 지난다. 할 일 id는 `data` URI에 싣는다(동일성 판정이 extra를 보지 않아, extra에만 두면 요청 코드가 겹치는 두 할 일이 서로의 알람을 취소한다).
- **정확 알람은 권한이 있을 때만** — Android 12 이상에서 `canScheduleExactAlarms()`가 참이면 `setExactAndAllowWhileIdle`, 아니면 `setAndAllowWhileIdle`. 권한 없이 부르면 `SecurityException`이고, 그 메서드는 API 31부터라 minSdk 28에서는 버전 분기가 필수다.
- **수신자에서 코루틴을 돌리면 `goAsync()` + `finish()`** — 짝을 놓치면 브로드캐스트가 끝나기 전에 프로세스가 정리된다.
- **초기화 시점은 컴포지션 루트가 정한다** — 생성자 부수효과로 관찰을 걸지 않는다(계약 §3-B).

## 관련 모듈
- `:core:database` — `TaskDao.observeRemindable()`(soft delete 가드 없는 유일한 읽기)·`TaskEntity`의 정의처.
- `:core:datastore` — 리마인더 토글의 정의처(`settings/SettingsPreferencesDataSource`, 기기 수명 `untangle_settings`). 쓰기는 `feature:settings`의 알림 설정 화면, 읽기는 여기와 그 화면.
- `:app` — `UntangleApplication.onCreate`가 `start()`를 부른다. 그 한 줄이 app이 아는 전부다.
- `:feature:todo` — `remind_at`을 쓰는 쪽. 이 모듈을 **모르고**, 알 필요도 없다(변경은 Room `Flow`로 전파된다).
