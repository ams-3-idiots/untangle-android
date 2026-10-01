# :feature:notification — 알림 예약·게시

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈만의 제약을 적는다.

## 역할
- 저장된 알림 시각(`tasks.remind_at`)과 리마인더 토글을 **시스템 알람 예약표에 맞춘다.** 쓰기 경로는 알람을 모르고, 이 모듈이 저장된 상태에서 매번 다시 계산한다.
- 알람이 울리면 **게시 직전에 그 행을 다시 읽어** 판정을 통과하는 것만 띄운다 — 취소 누락 알람·계정 초기화 뒤 남은 알람의 최종 방어선이다.
- **`feature:todo`를 모른다** — 판정 입력은 `TaskEntity`의 컬럼 값**뿐**이다. 그 피처의 도메인 모델을 거치면 알림이 todo 화면 코드의 변경에 끌려간다.
- `app → feature:notification → core:database · core:datastore · core:common · core:analytics` — **화면 없는 피처**다. 진입점은 Route가 아니라 `app`이 부르는 `TaskReminders.start()` 하나이고, 화면·NavKey가 없어 `untangle.android.feature`가 아니라 `untangle.android.library` 플러그인을 쓴다.

## 여기 두는 것
- `TaskReminders`(예약 재동기화) · `TaskAlarmScheduler`·`ReminderNotifier`(플랫폼 seam — 사는 이유는 유닛 테스트의 대역 교체 하나다) · `TaskAlarmReceiver`·`ReminderSystemEventReceiver`(부팅·업데이트·정확 알람 권한 변경) · `ReminderPublisher`(게시 직전 재검사·게시) · `ReminderAnalytics`(이 모듈 이벤트 택소노미의 단일 출처) · `TaskReminderIntents`(알림 인텐트의 식별 축) · 알림 아이콘·문구·매니페스트 수신자 선언.
- **공개 표면은 `TaskReminders` · `TASK_REMINDER_SCHEME`/`taskReminderUri()`/`taskIdFromReminderUri()` · `isSampleFromReminderUri()` · `logReminderOpened()`뿐** — 나머지는 전부 `internal`. `app`이 알림 인텐트를 알아보고 탭을 계측하는 데 필요한 최소다.
- 이 모듈의 모든 이벤트는 `is_sample`을 싣는다. 탭 PendingIntent의 URI에 `is_sample` 쿼리로 게시 시점의 값을 실어 `app`이 DB를 읽지 않고 탭 이벤트에 넘긴다(쿼리가 없으면 false). `taskReminderUri()` 자체는 알람 식별용이라 이 쿼리를 싣지 않는다. `TaskReminders`의 예약 표는 예약 시점의 표식을 함께 들어, 행이 사라진 뒤의 취소 이벤트도 값을 싣는다.

## 예약 대상 판정
- 토글이 켜져 있고 `status = 'active'` ∧ `deleted_at IS NULL` ∧ `parent_id IS NULL` ∧ `remind_at`이 미래 — **넷을 모두 만족하는 행마다 알람 하나**, 하나라도 어긋나면 취소. 토글이 꺼져 있으면 대상이 없다(`remind_at`은 지우지 않아 다시 켜면 정해 둔 시각이 살아난다. 토글은 OS 권한과 별개 상태다).
- **게시 직전 재검사(`isRemindable()`)는 위 넷에서 "미래"를 뺀 셋이다** — 알람이 울린 시점에는 `remind_at`이 이미 과거라, 그 조건을 넣으면 모든 게시가 걸러진다.
- 불변식은 `TaskRemindersTest`·`ReminderPublisherTest`가 잠근다.

## 여기 두지 않는 것
- `POST_NOTIFICATIONS` 선언과 요청 UI → `app`. 토글을 **켜고 끄는 화면** → `feature:settings`(여기서는 값을 읽기만 한다).
- **`SCHEDULE_EXACT_ALARM`은 선언도 요청도 하지 않는다**(사용자 결정) — 그래서 Android 12 이상에서 `canScheduleExactAlarms()`는 늘 거짓이고 이 모듈은 **비정확 경로로 동작한다**(지연을 전제로 만든다). Android 11 이하만 정확 알람이 걸린다.
- 할 일의 저장·수정 → `feature:todo`. 이 모듈은 `tasks`를 **읽기만** 한다.
- 도메인 모델·화면 → 없다.

## 함정
- **수신자에서 코루틴을 돌리면 `goAsync()` + `finish()`** — 짝을 놓치면 브로드캐스트가 끝나기 전에 프로세스가 정리된다.
- **여는 Activity는 FQCN 문자열**(`com.untangle.app.MainActivity`) — 이 모듈은 `app`을 의존할 수 없다. Activity 리네임 시 동반 수정 대상이다.
- 계측 소유 경계: 시스템 예약·취소·게시·차단·탭은 이 모듈이, 사용자의 알림 설정·변경·해제는 값을 저장하는 todo ViewModel이 찍는다. 프로세스가 재시작하면 같은 예약이 다시 기록되므로 집계는 `reservation_id` 이력으로 센다(계산 계약과 한계: `docs/analytics/planning-metrics.md`).

## 관련 모듈
- `:core:database` — `TaskDao.observeRemindable()`(soft delete 가드 없는 유일한 읽기)·`TaskEntity`의 정의처.
- `:core:datastore` — 리마인더 토글의 정의처(`settings/SettingsPreferencesDataSource`). 쓰기는 `feature:settings`의 알림 설정 화면, 읽기는 여기와 그 화면.
- `:app` — `UntangleApplication.onCreate`가 `start()`를 부른다. `MainActivity`는 콜드 스타트(`onCreate`)·웜 스타트(`onNewIntent`) 둘 다 같은 처리 함수에서 알림 인텐트를 알아본다.
- `:feature:todo` — `remind_at`을 쓰는 쪽. 이 모듈을 **모르고**, 알 필요도 없다(변경은 Room `Flow`로 전파된다).
