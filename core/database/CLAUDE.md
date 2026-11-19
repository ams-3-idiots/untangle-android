# :core:database — Room 영속화 계층 (공유 SSOT)

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기는 이 모듈의 역할과 함정만 적는다.

## 역할
- Room `Entity`/`DAO`/`Database`로 앱의 **공유 로컬 영속화**를 담당한다(offline-first SSOT). 순수 저장/조회 메커니즘(HOW)만 알고, "무엇을·왜 저장하는지"는 소비자 피처가 안다.
- 테이블: `tasks`(할 일 한 건의 unit of work) · `focus_records`(집중 타이머가 잰 구간) · `task_sync_state`(서버 동기화가 `tasks` 행마다 드는 값) · `focus_record_upload_state`(구간이 서버로 올라갔다는 표식) · `task_drop_state`(계획 탭에서 끌어 놓은 시각, 기기 전용) · `engagement_*`(서버 engagement batch 대기열·순번·진행 중 활동, 기기 전용) · `event`(연결한 캘린더의 회차 사본. `calendar_id`로 어느 캘린더의 회차인지 담고, 읽는 쪽은 연결한 캘린더의 행만 본다. 예외는 연동을 끌 때 남긴 지난 회차(`is_retained`)로, 연결과 관계없이 남고 세션 폐기만 지운다. `tasks`와 나뉘어 할 일 동기화로 서버에 올라가지 않는다) · `event_sync_state`(그 사본을 맞춘 기간과 시간대, 캘린더 색, 전체 해시, 한 행. 어느 캘린더인지는 담지 않는다) · `calendar_link`(이 기기가 연결한 캘린더와 그 캘린더에 쓸 수 있는지(`is_writable`), 한 행. 설정이 고를 때 쓰고 끌 때 `EventDao.unlinkCalendar`로 지우며, 이 표에만 쓴다. 맞추기는 현재 연결이 유지되는 동안에만 회차를 반영하고, 제공자가 번호를 바꾸면 연결 행과 사본을 함께 갱신한다. 세션 폐기가 함께 지운다). `event`의 기본 키는 사본 맞추기가 짝짓는 키 `(event_id, original_start_millis)`이고, 쓰기는 바뀐 행만 넘긴다.
- 소비자: `feature:todo`·`chat`·`notification`·`timer`·`login`·`widget`·`plan`·`notice`·`settings`와 `:sync`가 `implementation(projects.core.database)`로 직접 의존한다. `feature:notice`는 자기 DB를 소유하고 여기서는 `retryOnError`만 쓴다.

## 여기 두는 것

| 파일 | 가시성 | 메모 |
|---|---|---|
| `model/TaskEntity` | public | `tasks` 행. 컬럼 계약(이름·타입·nullability)은 **모바일 Android·iOS 공동 확정 DDL과 1:1** — 플랫폼별로 갈라지면 안 된다. 인덱스·FK는 플랫폼 로컬 추가. `is_sample`(설명용 샘플 행 표식)은 서버로 나가지 않는 로컬 전용 컬럼이다(공동 DDL에는 든다). `planned_time`(`planned_for` 위 시작 시각 `HH:mm`)도 iOS와 나누는 공동 DDL 칸이다. |
| `model/FocusRecordEntity` | public | `focus_records` 행. **`tasks`에 FK를 걸지 않는다** — soft delete 체계라 참조 대상이 사라지지 않고, 유일한 하드 삭제인 세션 폐기의 삭제(`TaskDataCleaner`)가 오히려 FK에 걸린다. soft delete 컬럼도 없다(구간은 정정 대상이 아니라 계측 기록). |
| `model/TaskSyncStateEntity` | public | `task_sync_state` 행. `tasks`와 1:1이고 `task_id`에 **`ON DELETE CASCADE` FK** — 상태 행의 수명을 할 일 행에 묶어 세션 폐기의 삭제가 revision까지 함께 지우게 한다. **`tasks` 컬럼으로 올리지 않는다**: `tasks`의 컬럼 계약은 iOS와 1:1인 공동 DDL인데 `measurement_status` 밖의 값은 모바일 내부 구현이라 두 플랫폼이 이름을 맞출 근거가 없다. |
| `dao/TaskDao`, `dao/FocusRecordDao` | public | Hilt 제공 대상이자 외부의 유일한 진입점(`UntangleDatabase` 직접 의존 금지). |
| `TaskDao` 상태 래퍼 | public | 피처가 `status`를 바꾸는 길은 `updateStatus`·`updateStatusAndCompleteParent`·`transitionStatusOfPlannedParent`·`completeUndatedParent`뿐이고, done 전이마다 `task_completion_changed`를 같은 트랜잭션에 남긴다(원본 쿼리는 `internal`). `:sync` 내려받기는 `upsert`라 이벤트가 없다. |
| `model/Engagement*Entity`, `dao/EngagementDao` | public | 이벤트 insert는 커서(`id = 0` 한 행)의 순번 올리기와 한 트랜잭션이다. `properties`는 서버 객체의 JSON 문자열이다. 순번·채택·세션 계약은 `EngagementDaoTest`가 잠근다. |
| `TaskDao.setPlannedDateTime` | public | `planned_for`·`planned_time`을 바꾸는 유일한 길. 시각은 이미 `HH:mm`인 문자열로 받고(변환은 `core:common`의 `toPlannedTimeKey`, DAO는 값을 만들지 않는다) 날짜 없는 시각은 `require`로 거절한다. 자체 트랜잭션이 아니라 다른 쓰기와 묶으려면 호출자가 연다. 날짜를 바꾸는 쓰기는 시각을 함께 비워야 한다 — 날짜가 바뀌면 서버가 시각을 지우므로 기기도 같은 결과여야 한다. |
| `dao/TaskSyncStateDao` | public | 동기화 상태 읽기·쓰기. 미전송 행을 고르는 쿼리는 `tasks`가 주어라 `TaskDao.getPendingSync`가 갖고, 샘플 행은 빠진다(그 KDoc). |
| `model/FocusRecordUploadStateEntity`, `dao/FocusRecordUploadStateDao` | public | 구간 업로드 확인 표식. `focus_records.id`에 `ON DELETE CASCADE` FK — 세션 폐기의 삭제가 구간을 지우면 표식도 함께 사라진다. 미업로드 구간을 고르는 쿼리는 `FocusRecordDao.getPendingUpload`가 갖고, root 할 일이 샘플인 구간은 빠진다(`tasks` 행이 없는 구간은 대상이다). |
| `model/TaskDropStateEntity`, `model/PlanDayRow` | public | `task_drop_state` 행은 끌어 놓은 시각(`dropped_at`, `created_at`과 같은 UTC ISO 밀리초)을 담는 **기기 전용** 값이라 서버로 보내지 않고, 공동 DDL인 `tasks`에는 칸을 더하지 않는다. `task_id`에 `ON DELETE CASCADE` FK라 `deleteAll`이 비우고, 행이 없으면 끌어 놓은 적이 없다. `setDroppedAt`·`clearDroppedAt` 쓰기는 `tasks.updated_at`을 올리지 않는다. **`tasks` 행을 지웠다 다시 넣으면 CASCADE로 이 값이 지워지므로** `tasks` 쓰기는 upsert·UPDATE여야 한다. |
| `TransactionRunner` | public | `suspend fun <T> run(block: suspend () -> T): T`. `UntangleDatabase`가 `internal`이라 피처가 직접 트랜잭션을 열 수 없어 두는 seam. |
| `TaskFlusher`·`TaskFlushResult` | public | 미전송 할 일을 지금 올리는 seam. 구현은 `:sync`가 바인딩한다(소비처: `feature:chat`). 헤더 값은 `wire`이고 enum 이름으로 대신하지 않는다(R8이 바꾼다). |
| `FlowRetry` | public | `Flow<T>.retryOnError(onError)` — 끝없이 수집하는 DAO Flow 전용이다. `first()` 같은 일회성 읽기에 붙이면 실패 때 무한 대기한다. 기록은 `onError` 콜백으로 받아 `core:analytics` 엣지가 없다(호출부가 `crashReporter::recordException`을 넘긴다). |
| `UntangleDatabase` | internal | `@Database(version = 16)`. DI만 생성. |
| `TaskDataCleaner` | internal | 세션이 사라지면 `tasks`·`focus_records`와 engagement 대기열(`resetQueue`)을 한 트랜잭션으로 비우는 `CacheCleaner` — 대기열을 남기면 다음 계정의 설치가 앞 계정의 미전송 이벤트를 채택한다. 같은 DB에 트랜잭션으로 쓰는 동기화와 끼어들지 않는다. |
| `di/DatabaseModule` | internal | DB 싱글톤 + DAO + `TransactionRunner` + `TaskDataCleaner`(`@IntoSet`) 제공, **`Migration` 등록처**(`buildUntangleDatabase`, `6→7`~`15→16`). |

컬럼별 의미는 Entity KDoc이, 쿼리별 계약은 DAO KDoc이 말하고 동작 불변식은 `*DaoTest`(`TaskDao`는 쿼리 가족별 파일, 픽스처 `TaskDaoTestBase`)·`DatabaseMigrationPolicyTest`가 잠근다 — 산문으로 옮겨 적지 말 것.

## 여기 두지 않는 것
- **도메인 타입·ACL 매핑** — 공유 도메인 모듈은 없다. Entity↔domain 매핑은 소비자 피처 `data/repository/`가 자기 `domain/model` 타입으로 한다.
- **값 생성 일체** — UUID PK, 시각 스탬프, 날짜 키는 전부 호출자가 공급한다. **DAO는 시계를 묻지 않는다.**
- **유효값 강제** — CHECK 제약을 Room이 표현하지 못한다. `status`/`importance`/`reminder_minutes_before` 유효값, "`due_time`은 `due_date`가 있을 때만" 같은 불변식은 피처 ACL/UseCase 소관. 예외는 `setPlannedDateTime`의 날짜 없는 시각 거절이다(위 표). `HH:mm`에 초가 붙으면 서버가 422로 거절해 그 행이 보류된다.
- **집계·파생** — 하위작업 진행률(done/total)·"다음" 계산은 Inbox 스트림의 자식 행에서 피처 presentation이 파생한다. 집계용 쿼리·projection 타입을 다시 들이지 말 것(`observePlanDay`의 `PlanDayRow`는 JOIN 행이라 예외다).
- Repository·동기화·비즈니스 규칙(각 피처 `data/repository/` 소유. 겹치는 코드가 커지면 `core:data` 재도입) · 설정 영속화(`core:datastore`) · 원격 접근(피처 `data/remote/`).

## 의존성
- plugins: `untangle.android.library`, `untangle.android.room`, `untangle.android.hilt`.
- 의존 가능: `core:common` · `core:cache`(`TaskDataCleaner` 등록) · `kotlinx.coroutines.android`(Flow 반환 DAO). 금지: 다른 core(datastore/network/auth) · app · feature.

## 관례 (새 쿼리·새 테이블을 추가할 때)
- **읽기=`Flow`, 쓰기=`suspend`.** 정적 스냅샷이라 반응형일 이유가 없는 읽기만 suspend 1회성이다. 끝없이 수집하는 소비자는 DB 쿼리를 하는 마지막 연산 바로 뒤에 `retryOnError`를 붙인다.
- **`tasks`는 soft delete 테이블 — 모든 읽기에 `deleted_at IS NULL` 가드.** 예외 목록과 각자의 이유는 `TaskDao` 클래스 KDoc과 그 쿼리 KDoc에 있다(새 예외는 거기에 더한다). `tasks`·`focus_records` 행의 하드 DELETE는 `TaskDao.deleteAll()`과 `FocusRecordDao.deleteAll()` 둘뿐이고 **둘 다 `TaskDataCleaner` 전용**이다(한쪽만 부르면 남은 쪽이 다음 계정의 데이터가 된다. `clearDroppedAt`이 지우는 `task_drop_state`는 기기 전용 행이다), 행 단위 삭제는 `softDeleteWithSubtasks()`가 부모와 자식을 한 문장으로 지운다(서버는 자식 행에서 삭제를 읽는다). `deleted_at`을 NULL로 쓰는 유일한 길은 `restoreSoftDeleted`다.
- **미전송 판정의 기준은 하나다** — `task_sync_state` 행이 없거나 `synced_updated_at`이 지금 `tasks.updated_at`과 다르면 미전송이다. 그래서 `tasks`의 한 행에 **한 밀리초 안에 두 번 쓰지 않는다**(같은 스탬프를 재사용하면 두 번째 변경이 서버에 가지 않는다. 한 트랜잭션에서 서로 다른 여러 행에 같은 스탬프를 쓰는 것은 문제가 없고, 한 트랜잭션 안의 연속 쓰기는 같은 행에도 같은 스탬프를 재사용해도 된다). `last_server_revision`과 `synced_updated_at`은 **서버 응답으로만** 바꾼다.
- **Inbox(할 일 탭)은 `observeInbox(doneSince)`, 계획 탭의 하루 목록은 `observePlanDay(day)`(`PlanDayRow`) 한 스트림으로만 읽는다** — 부모 active/done과 자식, 할 일과 끌어 놓은 시각을 따로 관찰해 합치면 중간 상태가 방출된다. Inbox의 부모는 `planned_for IS NULL`인 상위 할 일만이라 날짜가 있으면 오늘이어도 빠지고, `done`은 `completed_at >= doneSince`만 읽되 상한은 두지 않는다. 하위 할 일은 부모 경유로 status·날짜와 관계없이 읽는다. 계획 탭 날짜 줄의 점은 행을 싣지 않는 `observeDaysWithParents(from, to)`(상위 active/done이 있는 `planned_for` 문자열만, 오름차순)가 따로 읽고, `observeInbox`을 그 용도로 쓰지 않는다.
- **`status = 'archived'`는 앱이 쓰지 않아도 읽는 값이다** — 서버와 다른 기기가 계속 보내므로 `TaskEntity` 값과 조회 필터(`status IN ('active','done')`·`status != 'archived'`)는 남는다. 필터를 풀면 동기화로 내려온 행이 Inbox·계획·챗에 섞인다.
- **`edited_at`은 사용자 콘텐츠 편집만 스탬프한다**(`updateDetails`·`updateTitle`·`setEstimatedMinutes`). AI locked 판별 마커라 상태 전환·AI 스냅샷 반영·알림 설정(`setRemindAt`)·날짜·시작 시각 쓰기(`setPlannedDateTime`)·집중 시간 누적은 건드리지 않는다. 반면 `updated_at`은 모든 쓰기가 갱신한다.
- **부분 update는 "무엇을 안 건드리는가"가 계약이다** — 예: `updateDetails`가 `importance`를 쓰지 않아 AI/서버가 넣은 우선순위가 사용자 편집 뒤에도 살아남는다. 새 update 문을 쓸 때 보존 컬럼을 먼저 정할 것.
- **정렬 축 = `sort_order`**(UUID PK라 `ORDER BY id`는 무의미). 삽입은 `nextSortOrder`로 1024 gap 슬롯 발급 — soft-deleted 행까지 포함해 `MAX`를 잡아 빈 슬롯을 재발급하지 않는다. 간격 소진 시 renumber는 미구현. 사용자가 순서를 바꾸는 쓰기는 `reorder(ids)`뿐이고, 새 슬롯을 발급하지 않고 그 행들의 값을 순서대로 다시 나눠 바뀐 행만 쓴다.
- **날짜 축 = `planned_for`**(배정된 논리적 날짜, 하루 계산은 `core:common` `logicalToday`). **null은 날짜 없는 할 일이다.** 날짜별 쿼리는 `planned_for = :day`이고, 이 비교는 null 행을 말없이 뺀다 — 날짜 없는 할 일을 넣을 조회는 `planned_for IS NULL`을 따로 적는다(`observeInbox`이 그렇다). 예외는 계획 탭의 `observePlanDay(day)`다 — 자정을 넘는 전날 블록 때문에 `planned_for IN (:day, 전날)`로 읽고, 전날 행이 `day`에 걸치는지는 쿼리가 가르지 않고 소비자가 거른다. 그 날짜 위의 시작 시각은 `planned_time`이다(쓰기는 `setPlannedDateTime`). 마감 축(`due_date`/`due_time`/`reminder_minutes_before`)은 **현재 휴면**이고 별개 축이라 시작 시각으로 옮겨 쓰지 않는다 — AI 경로가 사용자의 의도 없이 채워 온 값이다. 알림 시각은 `remind_at`이고 셋을 섞지 않는다. 예외는 11→12 마이그레이션의 `moveRemindersToPlannedDateTime` 하나다(`DatabaseModule` 주석).
- **`tasks.focused_seconds`는 `focus_records` 구간 합의 사본**이다(조인 없이 한 행만 읽게 하는 비정규화). 기기 안에서 어긋나면 `focus_records`가 정본이다. **서버 대비로는 이 컬럼이 정본**이라 서버가 계산한 구간 합으로 이 값을 고치지 않는다(1분 미만 구간을 저장하지 않아 서버 합이 구조적으로 작다). 갱신은 `addFocusedSeconds`(덮어쓰기가 아니라 `+=`)이며 호출자가 구간 insert와 한 트랜잭션으로 묶는다.
- 새 테이블: `Entity` 추가 → `@Database.entities` 등록 → DAO accessor → `DatabaseModule`에 `@Provides` DAO. 그 테이블의 쓰기가 `tasks` 쓰기와 한 트랜잭션이어야 하면 새 DAO를 두지 않고 `TaskDao`가 쿼리를 갖는다 — Room의 `@Transaction` 메서드는 같은 DAO의 메서드만 부를 수 있다. DAO는 `abstract class`다(인터페이스 멤버는 `internal`이 될 수 없다). 본문 있는 `@Transaction`은 `open`이어야 한다.

## 스키마를 바꿀 때
destructive fallback은 **출시 전 스키마(1~5)에서만** 열려 있다. version 6부터 `tasks`는 사용자 데이터의 유일한 사본이라(todo는 offline-only + Auto Backup 차단) 조용히 지워지면 되돌릴 서버도 백업도 없다. 그래서 마이그레이션 없이 version을 올리면 Room이 `IllegalStateException`으로 **크게 실패**한다. 다섯 가지를 한 번에 한다:

1. `@Database(version)` ↑ (현재 **16**)
2. `Migration` 객체 작성 + `buildUntangleDatabase`의 `addMigrations`에 등록
3. 빌드로 나온 `schemas/com.untangle.core.database.UntangleDatabase/<version>.json`을 **커밋**. 마이그레이션이 만드는 DDL은 그 json의 `createSql`과 **글자 그대로** 같아야 한다 — Room이 마이그레이션 직후 스키마를 검증한다.
4. `DatabaseMigrationPolicyTest.SHIPPED_VERSION_AHEAD_OF_CODE`를 **코드 version보다 앞서게** 올린다. 같아지면 그 판정이 vacuous해진다.
5. `tasks` 컬럼 계약이 바뀌면 iOS(GRDB)도 같은 DDL이어야 한다 — iOS parity issue 대상.
