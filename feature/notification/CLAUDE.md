# :feature:notification — 알림 예약·게시·푸시 토큰 등록·푸시 수신

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈만의 제약을 적는다.

## 역할
- 저장된 알림 시각(`tasks.remind_at`)과 리마인더 토글을 **시스템 알람 예약표에 맞춘다.** 쓰기 경로는 알람을 모르고, 이 모듈이 저장된 상태에서 매번 다시 계산한다.
- 알람이 울리면 **게시 직전에 그 행을 다시 읽어** 판정을 통과하는 것만 띄운다 — 취소 누락 알람·계정 초기화 뒤 남은 알람의 최종 방어선이다.
- **`feature:todo`를 모른다** — 판정 입력은 `TaskEntity`의 컬럼 값**뿐**이다.
- 서버 푸시의 data 메시지를 **서버가 실은 `title`·`body` 그대로 리마인더와 다른 채널 `server_push`에 게시한다**(`PushNotifier`, 싱글턴). 계약(`schemaVersion` `1` · `campaignType` 넷 · `destination` 둘 · `title` 1~80자 · `body` 1~300자 · `expiresAt` ISO 8601)을 어긴 메시지는 띄우지 않고 `CrashReporter.recordException`에만 남기며, 만료됐거나 로그아웃 상태거나 `installationId`가 저장된 설치 id(`NotificationDataStore.currentId()` — 만들지 않는 읽기)와 다르거나 저장된 id가 없는 메시지는 기록 없이 버린다. 계정은 `TokenManager.authState`가 `Loading`을 벗어난 뒤의 `userId`다. 버린 메시지는 `push_shown`도 없다. 토큰 소유 계정이 바뀌거나 사라지면 `PushRegistration`이 토큰을 지우기 전에 `PushNotifier.cancelAll()`로 `server_push` 알림을 모두 지운다. 게시와 취소는 `PushNotifier`의 Mutex 하나로 직렬화하고, 게시는 그 경계 안에서 캡처한 계정이 지금 계정과 같고 아직 만료되지 않았을 때만 한다. 탭은 data의 `destination`으로 바로 연다.
- 이 설치를 **지금의 사용자 이름으로 서버에 등록하고(설치 id·FCM 토큰·알림 권한·채널 상태), 사용자가 사라지면 FCM 토큰을 지운다**(`PushRegistration`). 푸시 SDK(`firebase-messaging`)는 이 모듈만 링크하고(Firebase 캡슐화의 유일한 예외) 그 타입을 공개 표면에 드러내지 않는다.
- `app → feature:notification → core:database · core:datastore · core:common · core:analytics · core:deeplink · core:network · core:auth` — **화면 없는 피처**다. 진입점은 Route가 아니라 `app`이 부르는 `TaskReminders.start()`·`PushRegistration.start()`·`EngagementReporter.start()` 셋이고, 화면·NavKey가 없어 `untangle.android.feature`가 아니라 `untangle.android.library` 플러그인을 쓴다. `core:auth`에서는 `TokenManager.userId`와 `authState`(하이드레이션이 끝났는지)만 읽고, `core:network`는 설치 등록·시간대·언어·engagement batch 요청의 전송 요소(`Retrofit`·`checkResponse`)와 `BuildConfig.BASE_URL`(서버 `environment` 판정)로만 쓴다. `core:datastore`는 리마인더 토글·푸시 동의·동기화 성공 시각 읽기와 설치 id 파일 생성(`PreferencesStoreFactory`)에 쓴다.

## 여기 두는 것
- `TaskReminders`(예약 재동기화) · `TaskAlarmScheduler`·`ReminderNotifier`(플랫폼 seam — 사는 이유는 유닛 테스트의 대역 교체 하나다) · `TaskAlarmReceiver`·`ReminderSystemEventReceiver`(부팅·업데이트·정확 알람 권한 변경) · `ReminderPublisher`(게시 직전 재검사·게시·본문이 말할 시작 시각 계산) · `ReminderAnalytics`(이 모듈 이벤트 택소노미의 단일 출처) · `TaskReminderIntents.kt`(알림 인텐트의 식별 축) · 알림 아이콘·문구·매니페스트 수신자 선언.
- 설치 등록: 보내는 때·토큰 지우기·409 재시도·실패 삼키기는 `PushRegistration` 한 곳이 판정하고 본문도 조립하며, 설치 id와 토큰 소유 계정은 `data/local/NotificationDataStore`, HTTP는 `data/remote/`의 datasource만 한다. `FirebaseMessagingService`는 새 토큰을 등록기에 넘기기만 하고 서버에 직접 보내지 않는다. 받은 data 메시지는 `PushNotifier`(계약 검사·만료·계정·설치 id 판정·채널 생성·권한 판정·게시·`push_shown`, 계정이 바뀌면 `server_push` 알림 취소)에 넘긴다.
- **공개 표면은 `TaskReminders`·`PushRegistration`·`EngagementReporter` 셋** — 나머지는 전부 `internal`.
- **알람 식별 키 `taskReminderUri()`(`untangle-reminder://task/{taskId}`)는 링크가 아니다** — 알람 예약·취소·수신만 쓰고 화면 이동에는 쓰지 않는다(탭 링크는 `PlanLinks.task`). 형식을 바꾸지 않는다: 앱 업데이트는 지난 빌드가 예약한 알람을 남기므로, 바꾸면 그 알람을 교체·취소하지 못해 한 예약 시각에 알람이 둘 남는다.
- **리마인더 채널(`task_reminder`)과 푸시 채널(`server_push`)은 사용자가 시스템 설정에서 따로 끄는 단위다** — 서로의 채널에 게시하지 않고, 차단 판정(`areNotificationsEnabled()` 거짓 또는 그 채널의 importance `NONE`)은 각자 자기 채널로 한다. 차단되면 게시도 게시 계측도 없다.
- 푸시 알림의 탭 `PendingIntent` data는 `destination`으로 `PlanLinks`·`NoticeLinks`를 고르며 `Source.Push`를 싣는다.
- 리마인더 이벤트는 모두 `is_sample`을 싣는다. 탭 `PendingIntent`의 data는 `PlanLinks.task`에 `Source.Reminder(reservationId)`를 넘겨 만든다 — 게시 시점의 `is_sample`과 `reservation_id`를 싣는다. 탭 이벤트 `reminder_opened`는 `feature:plan`이 그 값과 `reservation_id`로 기록한다. `taskReminderUri()`는 알람 식별 전용이라 이 값들을 싣지 않는다. `TaskReminders`의 예약 표는 예약 시점의 표식을 함께 들어, 행이 사라진 뒤의 취소 이벤트도 값을 싣는다.

## 토큰 등록
- **보내는 때는 셋**: 사용자 id가 생기거나 바뀔 때(`TokenManager.userId` — 콜드스타트 하이드레이션·게스트 발급·로그인), FCM이 새 토큰을 줄 때(`onNewToken`), 앱이 전면에 올 때(`ProcessLifecycleOwner`의 `onStart` — OS 권한·채널·빌드 변경을 따로 감지하지 않는다). `core:datastore`의 `pushEnabled`가 바뀔 때도 다시 보낸다. 관찰은 `authState`가 `Loading`을 벗어난 뒤 시작한다 — 하이드레이션 전의 null은 "아직 모른다"라 그 값으로 지우거나 건너뛰지 않는다. 모두 `combine`한 한 스트림이 판정하므로 "사용자 id가 없으면 보내지 않는다"가 빠질 자리가 없다.
- **서버 계약은 `PUT /api/v1/notification-installations/{id}`**(응답 200 `installationId`·`serverUpdatedAt`)이고 `{id}`는 **앱이 만드는 설치 UUID**다. `NotificationDataStore`가 설치 id와 토큰 소유 계정을 자기 파일 `untangle_notification_installation`에 들고(계정 id는 따로 저장하지 않는다), 토큰을 지울 때 둘을 함께 비워(`clear`) 다음 계정은 새 UUID로 등록한다. 헤더 `X-Expected-Account`는 사용자 id(JWT `sub`와 같아야 한다). 서버가 가진 관측보다 과거면 409 `stale_installation_observation`을 주고, 그때만 지금 상태를 새로 관측해 **한 번** 다시 보낸다 — 다른 409(헤더 계정 불일치 `account_changed`·수신 주소 중복)·4xx·5xx는 재시도하지 않는다.
- **본문은 등록기가 만드는 순간의 상태다**(`installationRequest`): `platform("android")`·`environment`(`BuildConfig.BASE_URL` 호스트가 `dev-`로 시작하면 `dev`, 아니면 `prod` — flavor가 아니라 실제 호출 주소에서 읽는다)·`buildNumber`(`PackageManager`의 `longVersionCode`, 피처는 app `BuildConfig`를 못 본다)·`fcmToken`(토큰을 못 받으면 `null`)·`notificationsEnabled`(앱 안의 푸시 동의 `pushEnabled == true` — 답이 없는 `null`도 `false`)·`permission`(`authorized`|`denied`)·`channelEnabled`(알림이 켜져 있고 `server_push` 채널 importance가 `NONE`이 아님)·`observedAt`(UTC now). 시간대·언어는 본문에 없다.
- **시간대·언어는 계정마다 한 번**: 사용자 id가 있으면 설치 등록 전에 `PUT me/time-zone`(IANA)·`PUT me/locale`(화면 표시 언어 `Context.appLocale`의 `toLanguageTag` — 기기 언어가 아니다)을 보내고, 성공하면 그 계정을 `NotificationDataStore`의 프로필 소유 계정으로 적는다. 같은 계정이면 건너뛰고, 실패하면 기록만 하고 설치 등록은 계속하며 다음 보내는 때에 다시 보낸다.
- **토큰은 앱이 저장하지 않는다** — 정본은 FCM SDK라 보낼 때마다 `FirebaseMessaging.token`을 다시 묻고, 수신 서비스가 받은 값은 쓰지 않는다. 토큰 조회가 실패하면 기록만 하고 그 방출의 등록을 중단한다 — 서버에 있는 정상 토큰을 `null`로 덮지 않는다. 재시도는 두지 않는다: SDK가 토큰을 얻으면 `onNewToken`이 다음 방출을 만든다. SDK가 `null`을 돌려준 경우만 `fcmToken` `null`로 올린다(`PushRegistrationTest`).
- **토큰이 지금 사용자가 아닌 계정 이름으로 살아 있으면 이 설치의 토큰을 FCM에서 먼저 지운다**(`deleteToken`) — 같은 토큰이 두 설치에 묶이면 서버가 409(수신 주소 중복)로 거절한다. 판정은 `NotificationDataStore`의 파일에 적힌 **토큰 소유 계정**과의 비교다 — 등록기는 PUT 전에 지금 계정을 소유자로 적고, 지운 뒤 설치 id와 함께 비운다. 중간 null이 접히거나 프로세스가 죽어도 다음 실행이 저장된 소유자를 보고 지운다. 지우기가 실패하면 등록하지 않고 다음 보내는 때에 다시 지운다. 서버의 설치 행은 건드리지 않는다 — `DELETE notification-installations/{id}`를 부를 지점이 없다: 앱 초기화는 서버 `DELETE me`가 설치·대기 발송을 연쇄 삭제하고, 강제 로그아웃은 토큰이 먼저 비워져 401이다(로그아웃은 없다). `CacheCleaner`로 두지 않는다 — 그 계약은 네트워크 호출을 금지한다.
- **실패는 `CrashReporter.recordException`에만 남기고 밖으로 내지 않는다**(취소만 다시 던진다) — 한 방출의 처리 전체를 하나로 잡는다. `NotificationDataStore`의 단발 읽기는 `dataOrEmpty`가 아니라 `data`라 읽기 실패가 빈 값으로 둔갑하지 않고 그 방출의 실패로 끝난다. 전송은 순차 `collect`라 늦게 끝난 옛 값이 새 값을 덮지 않는다.
- 잠긴 것: 등록기 판정(토큰 실패·취소 순서·`notificationsEnabled`·시간대·언어 한 번)은 Robolectric `PushRegistrationTest`, 경로·헤더·본문·409 `code`는 `NotificationInstallationRemoteDataSourceTest`, 계정별 id·토큰 소유 계정·읽기 실패 전파는 `NotificationDataStoreTest`.

## engagement 전송 (`EngagementReporter`)
- **`POST engagement-events/batch`**(헤더 `X-Expected-Account`, 1~100건, 순번순). 응답의 `acceptedEventIds`만 대기열에서 지우고, `rejected`는 `markRejected`로 다시 보내지 않으며 `CrashReporter`에 남긴다. 설치 id(`NotificationDataStore.currentId()`)나 사용자 id가 없거나 토큰 소유 계정이 지금 사용자가 아니면(등록 전의 앞 계정 설치) 보내지 않고, 보내기 전 `adoptInstallation`으로 설치를 채택한다 — 다른 id면 대기열을 버린다. 앞 계정의 미전송 이벤트는 버린다(사용자 결정): 세션 폐기는 `core:database`의 `TaskDataCleaner`가, 프로세스 안에서 사용자 id가 다른 계정으로 바뀌면 이 모듈이 `resetQueue()`로 비우고(사용 구간도 닫고, 전면이면 새 계정의 구간을 연다), 새 이벤트는 다음 설치 id가 채택한다.
- 전송 루프는 하나다(설치당 batch가 겹치지 않는다). 계기는 커서 변화(이벤트 기록)·설치 등록 PUT 성공(`PushRegistration.registrations`)·사용자 id 변화이고, `today_tasks_viewed`만 쌓였으면 5초 묶는다. 실패는 30초부터 두 배씩 최대 15분(+지터), 429는 `Retry-After`(초)이고, 오프라인·429는 재시도마다 쌓이므로 `CrashReporter`에 남기지 않는다. 보내기 시도마다 대기열을 순번이 큰 1000건으로 줄인다(`trimTo`, 오래된 미전송·거절 행부터 버린다). 404 `installation_not_found`는 재시도하지 않고 등록 성공 신호를 기다린다.
- 진입·이탈은 `ProcessLifecycleOwner`(Activity 기준이라 위젯 조작은 세션을 만들지 않는다). 시작 때 `resetForProcessStart()`.
- 상태 관측 둘은 설치 id가 있을 때만 남기고(`NotificationDataStore.observeHasId()`, 보낼 수 없는 동안 5분마다 쌓이지 않게), 설치 id가 생기면 그때의 상태를 바로 남긴다. `engagement_state_observed`는 전면·편집(전면 ∧ `editing` activity)·집중(`focusing` activity)·`TaskDao.observeHasPendingSync()`·`lastSyncSuccessAt`이 바뀔 때와 전면인 동안 5분마다 남긴다. `reminder_state_observed`는 `TaskReminders.reminderState`(토글과 마지막 재동기화가 실제로 건 예약의 기기 시간대 날짜)가 바뀔 때 남긴다 — 재동기화가 실패하면 null이라 남기지 않는다(실패를 빈 배열로 보내지 않는다).
- 잠긴 것: 경로·헤더·본문·429·404 `code`는 `EngagementEventRemoteDataSourceTest`, 수락·거절 처리와 앞 계정 설치 가드는 `EngagementReporterTest`.

## 예약 대상 판정
- 토글이 켜져 있고 `status = 'active'` ∧ `deleted_at IS NULL` ∧ `parent_id IS NULL` ∧ `remind_at`이 미래 — **넷을 모두 만족하는 행마다 알람 하나**, 하나라도 어긋나면 취소. 토글이 꺼져 있으면 대상이 없다(`remind_at`은 지우지 않아 다시 켜면 정해 둔 시각이 살아난다. 토글은 OS 권한과 별개 상태다).
- **게시 직전 재검사(`isRemindable()`)는 위 넷에서 "미래"를 뺀 셋이다** — 알람이 울린 시점에는 `remind_at`이 이미 과거라, 그 조건을 넣으면 모든 게시가 걸러진다.
- 불변식은 `TaskRemindersTest`·`ReminderPublisherTest`가 잠근다.

## 본문의 시각
- 본문이 말하는 시각은 `remind_at`이 아니라 **시작 시각**이다. `ReminderPublisher`가 게시 시점에 다시 읽은 행의 `planned_for`·`planned_time`에서 간격(`atWallClock(time, clock.zone)`으로 구한 시작 − 분 단위로 자른 `remind_at`)과 "내일" 여부(시작 날짜 == `logicalToday(clock)` + 1일)를 구해, 저장된 벽시계 시각과 함께 `ReminderStart`로 `ReminderNotifier.notify`에 넘긴다.
- 값이 없거나 읽지 못하거나 간격이 0..1440분 밖이면 `ReminderStart`는 null이고 본문은 `remind_at` 시각의 "지금 시작 | …"다. 게시는 막지 않는다. 간격 0은 같은 문구에 시작 시각을, 그 밖은 "{간격} 뒤 시작 · {시각}"이고 시작 날짜가 다음 날이면 시각 앞에 "내일"이 붙는다.
- 시작 시각은 **표시용**이다. 탭 링크의 `reservation_id`와 `reminder_shown`의 `delay_seconds`·`scheduled_at_ms`는 계속 `remind_at` 축이라 둘을 섞지 않는다.

## 여기 두지 않는 것
- `POST_NOTIFICATIONS` 선언 → `app`, 요청 UI(동의 바텀시트) → `feature:todo`. 토글을 **켜고 끄는 화면** → `feature:settings`(여기서는 값을 읽기만 한다).
- **`SCHEDULE_EXACT_ALARM`의 선언은 `feature:widget` 매니페스트가 하고(캘린더 하루 위젯), 요청 화면은 어디에도 없다**(사용자 결정). 합쳐진 매니페스트에 선언이 있어 Android 12·13은 기본 허용으로 정확 알람이 걸리고, Android 14 이상 새 설치는 기본 거부라 `canScheduleExactAlarms()`가 거짓이다 — 이 모듈은 **비정확 경로에서도 동작해야 한다**(지연을 전제로 만든다).
- 할 일의 저장·수정 → `feature:todo`. 이 모듈은 `tasks`를 **읽기만** 한다.
- 도메인 모델·화면 → 없다.

## 함정
- **수신자에서 코루틴을 돌리면 `goAsync()` + `finish()`** — 짝을 놓치면 브로드캐스트가 끝나기 전에 프로세스가 정리된다.
- **여는 Activity는 FQCN 문자열**(`com.untangle.app.MainActivity`) — 이 모듈은 `app`을 의존할 수 없다. Activity 리네임 시 동반 수정 대상이다.
- **간격 문구는 `core:ui`의 `reminderLabel`(`ScheduleRows.kt`, private 컴포저블)과 같은 분기(하루·소요시간)를 의존 없이 중복한다**(화면 없는 피처라 `core:ui`를 의존하지 않는다) — 소요시간은 양쪽 모두 `core:common`의 `formatDuration`이고, 한쪽의 분기나 문자열이 바뀌면 다른 쪽도 함께 고친다.
- 계측 소유 경계: 시스템 예약·취소·게시·차단과 푸시 게시는 이 모듈이, 탭은 화면을 여는 `feature:plan`이, 사용자의 알림 설정·변경·해제는 값을 저장하는 todo ViewModel이 찍는다. 같은 예약이 프로세스마다 다시 기록되므로 집계는 `reservation_id` 이력으로 센다(`docs/analytics/planning-metrics.md`).

## 관련 모듈
- `:core:database` — `TaskDao.observeRemindable()`(삭제된 행도 싣는 읽기 — 지워진 행의 알람을 취소하려면 필요하다)·`TaskEntity`·`EngagementDao`의 정의처.
- `:core:datastore` — 리마인더 토글의 정의처(`settings/SettingsPreferencesDataSource`). 쓰기는 `feature:settings`의 알림 설정 화면, 읽기는 여기(알람 예약 판정)와 그 화면. 같은 파일의 푸시 동의 `pushEnabled`는 설치 등록의 `notificationsEnabled`로 읽는다(리마인더 토글은 읽지 않는다) — `permission`·`channelEnabled`는 OS `NotificationManager`에서, 설치 id·토큰 소유 계정은 피처 파일 `NotificationDataStore`(팩토리만 `core:datastore`)에서 온다.
- `:core:auth` — `TokenManager.userId`·`authState`의 정의처. 토큰 등록이 사용자 id의 유무·변경을 관찰하고, 푸시 게시기가 받은 메시지를 지금 계정으로 판정하는 데만 쓴다.
- `:core:network` — 토큰 등록 요청의 `Retrofit`·`checkResponse`·`HttpResponseException`.
- `:app` — `UntangleApplication.onCreate`가 세 `start()`를 부른다.
- `:core:deeplink` — `PlanLinks`·`NoticeLinks`·`Source`의 정의처. 탭 링크 문자열은 구현(`feature:plan`·`feature:notice`)이 만든다.
- `:feature:todo` — `remind_at`을 쓰는 쪽. 이 모듈을 **모르고**, 알 필요도 없다(변경은 Room `Flow`로 전파된다).
