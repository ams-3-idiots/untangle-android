# :core:database — Room 영속화 계층 (공유 SSOT)

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기는 이 모듈의 역할과 함정만 적는다.

## 역할
- Room `Entity`/`DAO`/`Database`로 앱의 **공유 로컬 영속화**를 담당한다(offline-first SSOT). 순수 저장/조회 메커니즘(HOW)만 알고, "무엇을·왜 저장하는지"는 소비자 피처가 안다.
- 테이블: `tasks`(홈 화면 unit of work) · `focus_records`(집중 타이머가 잰 구간) · `task_sync_state`(서버 동기화가 `tasks` 행마다 드는 값) · `focus_record_upload_state`(구간이 서버로 올라갔다는 표식) · `task_drop_state`(계획 탭에서 끌어 놓은 시각, 기기 전용).
- 소비자: `feature:todo`·`chat`·`notification`·`timer`·`settings`·`login`·`widget`·`plan`과 `:sync`가 `implementation(projects.core.database)`로 직접 의존한다. 밖으로 나가는 심볼은 `TaskDao`·`FocusRecordDao`·`TaskSyncStateDao`·`FocusRecordUploadStateDao`·`TaskEntity`·`FocusRecordEntity`·`TaskSyncStateEntity`·`FocusRecordUploadStateEntity`·`TaskDropStateEntity`·`PlanDayRow`·`MeasurementStatus`·`TransactionRunner`뿐이다.

## 여기 두는 것

| 파일 | 가시성 | 메모 |
|---|---|---|
| `model/TaskEntity` | public | `tasks` 행. 컬럼 계약(이름·타입·nullability)은 **모바일 Android·iOS 공동 확정 DDL과 1:1** — 플랫폼별로 갈라지면 안 된다. 인덱스·FK는 플랫폼 로컬 추가. `is_sample`(설명용 샘플 행 표식)은 서버로 나가지 않는 로컬 전용 컬럼이다(공동 DDL에는 든다). `planned_time`(`planned_for` 위 시작 시각 `HH:mm`)도 iOS와 나누는 공동 DDL 칸이다. |
| `model/FocusRecordEntity` | public | `focus_records` 행. **`tasks`에 FK를 걸지 않는다** — soft delete 체계라 참조 대상이 사라지지 않고, 유일한 하드 삭제인 계정 wipe(`TaskDao.deleteAll`)가 오히려 FK에 걸린다. soft delete 컬럼도 없다(구간은 정정 대상이 아니라 계측 기록). |
| `model/TaskSyncStateEntity` | public | `task_sync_state` 행. `tasks`와 1:1이고 `task_id`에 **`ON DELETE CASCADE` FK** — 상태 행의 수명을 할 일 행에 묶어 계정 wipe가 revision까지 함께 지우게 한다. **`tasks` 컬럼으로 올리지 않는다**: `tasks`의 컬럼 계약은 iOS와 1:1인 공동 DDL인데 `measurement_status` 밖의 값은 모바일 내부 구현이라 두 플랫폼이 이름을 맞출 근거가 없다. 유효값 상수는 같은 파일의 `MeasurementStatus`. |
| `dao/TaskDao`, `dao/FocusRecordDao` | public | Hilt 제공 대상이자 외부의 유일한 진입점(`UntangleDatabase` 직접 의존 금지). |
| `TaskDao.setPlannedDateTime` | public | `planned_for`·`planned_time`을 바꾸는 유일한 길(`writePlannedDateTime` 한 문장). 시각은 이미 `HH:mm`인 문자열로 받고(변환은 `core:common`의 `toPlannedTimeKey`, DAO는 값을 만들지 않는다) 날짜 없는 시각은 `require`로 거절한다. 자체 트랜잭션이 아니라서 다른 쓰기와 묶으려면 호출자가 연다. 날짜를 바꾸는 쓰기는 시각을 함께 비워야 한다 — 날짜가 바뀌면 서버가 시각을 지우므로 기기도 같은 결과여야 한다. 호출자는 `feature:plan`의 `addTask`·`placeTask`·`setSchedule`과 `feature:todo`의 `setSchedules`(각자 트랜잭션 안에서 쓴다)다. `writePlannedDateTime`은 interface 제약상 public이지만 위 메서드만 부른다 — `planned_for` SET이 한 곳이라는 불변식이다. |
| `dao/TaskSyncStateDao` | public | 동기화 상태 읽기·쓰기. 미전송 행을 고르는 쿼리는 `tasks`가 주어라 `TaskDao.getPendingSync`가 갖고, 샘플 행(`is_sample = 1`, 하위 작업 포함, 생성·수정·삭제 모두)은 여기서 빠진다. |
| `model/FocusRecordUploadStateEntity`, `dao/FocusRecordUploadStateDao` | public | 구간 업로드 확인 표식. `focus_records.id`에 `ON DELETE CASCADE` FK — 초기화가 구간을 지우면 표식도 함께 사라진다. 미업로드 구간을 고르는 쿼리는 `FocusRecordDao.getPendingUpload`가 갖고, root 할 일이 샘플인 구간은 빠진다(`tasks` 행이 없는 구간은 대상이다). |
| `model/TaskDropStateEntity`, `model/PlanDayRow` | public | `task_drop_state` 행은 끌어 놓은 시각(`dropped_at`, `created_at`과 같은 UTC ISO 밀리초)을 담는 **기기 전용** 값이라 서버로 보내지 않고, 공동 DDL인 `tasks`에는 칸을 더하지 않는다. `task_id`에 `ON DELETE CASCADE` FK라 `deleteAll`이 비우고, 행이 없으면 끌어 놓은 적이 없다. `TaskDao`가 단건 읽기 `getDroppedAt`과 쓰기 `setDroppedAt`·`clearDroppedAt`을 갖고, 쓰기는 `tasks.updated_at`을 올리지 않는다. `setDroppedAt`은 `INSERT OR REPLACE`다 — `ON CONFLICT DO UPDATE`는 minSdk 28 SQLite가 지원하지 않는다. **`tasks` 행을 지웠다 다시 넣으면 CASCADE로 이 값이 지워지므로** `tasks` 쓰기는 upsert·UPDATE여야 한다. `PlanDayRow`는 `observePlanDay`의 행이다. |
| `TransactionRunner` | public | `suspend fun <T> run(block: suspend () -> T): T`. `UntangleDatabase`가 `internal`이라 피처가 직접 트랜잭션을 열 수 없어 두는 seam — chat·timer·login·plan·todo가 여러 쓰기를 한 트랜잭션으로 묶는 데 쓴다. |
| `UntangleDatabase` | internal | `@Database(version = 13, exportSchema = true)`. DI만 생성. |
| `di/DatabaseModule` | internal | DB 싱글톤 + DAO + `TransactionRunner` 제공, **`Migration` 등록처**(`buildUntangleDatabase`, `6→7`~`12→13`). |

컬럼별 의미·포맷은 Entity KDoc이, 쿼리별 계약은 DAO KDoc이 그 자리에서 말한다. 동작 불변식은 `TaskDao*Test`(쿼리 가족별 파일, 공통 픽스처 `TaskDaoTestBase`)·`FocusRecordDaoTest`·`DatabaseMigrationPolicyTest`가 잠근다 — 여기 산문으로 옮겨 적지 말 것.

## 여기 두지 않는 것
- **도메인 타입·ACL 매핑** — 공유 도메인 모듈은 없다. Entity↔domain 매핑은 소비자 피처 `data/repository/`가 자기 `domain/model` 타입으로 한다.
- **값 생성 일체** — UUID PK, 시각 스탬프, 날짜 키는 전부 호출자가 공급한다. **DAO는 시계를 묻지 않는다.**
- **유효값 강제** — CHECK 제약을 Room이 표현하지 못한다. `status`/`importance`/`reminder_minutes_before` 유효값, "`due_time`은 `due_date`가 있을 때만" 같은 불변식은 피처 ACL/UseCase 소관. 예외는 `planned_time`의 날짜 선행이다 — `setPlannedDateTime`이 날짜 없는 시각을 거절한다. `HH:mm` 형식은 호출자가 `core:common`의 `toPlannedTimeKey`로 만든다(초가 붙으면 서버가 422로 거절해 그 행이 보류된다).
- **집계·파생** — 하위작업 진행률(done/total)·"다음" 계산은 홈 스트림의 자식 행에서 피처 presentation이 파생한다. 집계용 쿼리·projection 타입을 다시 들이지 말 것(`observePlanDay`의 `PlanDayRow`는 JOIN 행이라 예외다).
- Repository·동기화·비즈니스 규칙(각 피처 `data/repository/` 소유. 겹치는 코드가 커지면 `core:data` 재도입) · 설정 영속화(`core:datastore`) · 원격 접근(피처 `data/remote/`).

## 의존성
- plugins: `untangle.android.library`, `untangle.android.room`, `untangle.android.hilt`.
- 의존 가능: `core:common` · `kotlinx.coroutines.android`(Flow 반환 DAO). 금지: 다른 core(datastore/network) · app · feature.

## 관례 (새 쿼리·새 테이블을 추가할 때)
- **읽기=`Flow`, 쓰기=`suspend`.** 정적 스냅샷이라 반응형일 이유가 없는 읽기만 suspend 1회성이다(`getTask`·`getTasksPlannedFor`·`getCreatedAtStamps`·`FocusRecordDao.getByTask`).
- **`tasks`는 soft delete 테이블 — 모든 읽기에 `deleted_at IS NULL` 가드.** 예외는 일곱 개다: `nextSortOrder()`(비워진 슬롯을 재발급하지 않으려고 지워진 행까지 `MAX`에 넣는다) · `parentIdOf()`(`completeParentIfSubtasksDone()`의 서브쿼리와 같은 행을 골라야 한다) · `observeRemindable()`(삭제된 행의 알람을 취소하려면 그 행이 결과에 실려 와야 한다) · `getCreatedAtStamps()`("그날 앱을 썼다"는 사실은 나중에 지워도 남는다) · `getPendingSync()`(지워진 행이야말로 서버에 삭제를 알려야 한다) · `getAllIds()`(빠지면 동기화가 그 id를 내려받아 지운 행을 되살린다) · `getTaskIncludingDeleted()`(지워진 행에도 서버 값을 반영해야 한다). `tasks`·`focus_records` 행의 하드 DELETE는 `TaskDao.deleteAll()`과 `FocusRecordDao.deleteAll()` 둘뿐이고 **둘 다 앱 초기화 전용**이다(한쪽만 부르는 경로를 만들지 않는다 — 남은 쪽이 다음 계정의 데이터가 된다. `clearDroppedAt`은 기기 전용 `task_drop_state` 행을 지운다), 행 단위 삭제는 `softDeleteWithSubtasks()`가 부모와 자식을 한 문장으로 지운다(서버는 자식 행에서 삭제를 읽는다). 채팅 쪼개기 교체는 `softDeleteActiveSubtasks`가 active 부모의 active 하위 작업만 지운다. 되살리기는 `restoreSoftDeleted`가 `deleted_at`이 같은 부모·자식만 하고(먼저 따로 지운 자식은 지운 채 남는다) `deleted_at`을 NULL로 쓰는 유일한 길이다. `updated_at`은 새로 찍어 다음 동기화에 올리고 `edited_at`은 찍지 않는다.
- **미전송 판정의 기준은 하나다** — `task_sync_state` 행이 없거나 `synced_updated_at`이 지금 `tasks.updated_at`과 다르면 미전송이다. 그래서 `tasks`의 한 행에 **한 밀리초 안에 두 번 쓰지 않는다**(같은 스탬프를 재사용하면 두 번째 변경이 서버에 가지 않는다. 한 트랜잭션에서 서로 다른 여러 행에 같은 스탬프를 쓰는 것은 문제가 없고, 한 트랜잭션 안의 연속 쓰기는 같은 행에도 같은 스탬프를 재사용해도 된다). `last_server_revision`과 `synced_updated_at`은 **서버 응답으로만** 바꾼다.
- **홈(할 일 탭)은 `observeHome(doneSince)`, 계획 탭의 하루 목록은 `observePlanDay(day)`(`PlanDayRow`) 한 스트림으로만 읽는다** — 부모 active/done과 자식, 할 일과 끌어 놓은 시각을 따로 관찰해 합치면 중간 상태가 방출된다. 홈의 부모는 `planned_for IS NULL`인 상위 할 일만이라 날짜가 있으면 오늘이어도 빠지고, `done`은 `completed_at >= doneSince`만 읽되 상한은 두지 않는다. 하위 할 일은 부모 경유로 status·날짜와 관계없이 읽는다. 근거는 DAO KDoc에 있다. 계획 탭 날짜 줄의 점은 행을 싣지 않는 `observeDaysWithParents(from, to)`(상위 active/done이 있는 `planned_for` 문자열만, 오름차순)가 따로 읽고, `observeHome`을 그 용도로 쓰지 않는다.
- **`status = 'archived'`는 앱이 쓰지 않아도 읽는 값이다** — 서버와 다른 기기가 계속 보내므로 `TaskEntity` 값과 조회 필터(`status IN ('active','done')`·`status != 'archived'`)는 남는다. 필터를 풀면 동기화로 내려온 행이 홈·계획·챗에 섞인다.
- **`edited_at`은 사용자 콘텐츠 편집만 스탬프한다**(`updateDetails`·`updateTitle`·`setEstimatedMinutes`). AI locked 판별 마커라 상태 전환·AI 스냅샷 반영·알림 설정(`setRemindAt`)·날짜·시작 시각 쓰기(`setPlannedDateTime`)·집중 시간 누적은 건드리지 않는다. 반면 `updated_at`은 모든 쓰기가 갱신한다.
- **부분 update는 "무엇을 안 건드리는가"가 계약이다** — 예: `updateDetails`가 `importance`를 쓰지 않아 AI/서버가 넣은 우선순위가 사용자 편집 뒤에도 살아남는다. 새 update 문을 쓸 때 보존 컬럼을 먼저 정할 것.
- **정렬 축 = `sort_order`**(UUID PK라 `ORDER BY id`는 무의미). 삽입은 `nextSortOrder`로 1024 gap 슬롯 발급 — soft-deleted 행까지 포함해 `MAX`를 잡아 빈 슬롯을 재발급하지 않는다. 간격 소진 시 renumber는 미구현.
- **날짜 축 = `planned_for`**(배정된 논리적 날짜, 하루 계산은 `core:common` `logicalToday`). **null은 날짜 없는 할 일이다.** 날짜별 쿼리는 `planned_for = :day`이고, 이 비교는 null 행을 말없이 뺀다 — 날짜 없는 할 일을 넣을 조회는 `planned_for IS NULL`을 따로 적는다(`observeHome`이 그렇다). 예외는 계획 탭의 `observePlanDay(day)`다 — 자정을 넘는 전날 블록 때문에 `planned_for IN (:day, 전날)`로 읽고, 전날 행이 `day`에 걸치는지는 쿼리가 가르지 않고 소비자가 거른다. 날짜 줄의 `observeDaysWithParents`는 `planned_for BETWEEN :from AND :to`(양끝 포함)다. 그 날짜 위의 시작 시각은 `planned_time`이다(쓰기는 `setPlannedDateTime`). 마감 축(`due_date`/`due_time`/`reminder_minutes_before`)은 **현재 휴면**이고 별개 축이라 시작 시각으로 옮겨 쓰지 않는다 — AI 경로가 사용자의 의도 없이 채워 온 값이다. 사용자가 정한 알림 시각은 또 다른 축인 `remind_at`. 셋을 섞지 말 것. 예외는 11→12 마이그레이션 하나다 — 업데이트 전에 건 `remind_at`을 `planned_for`·`planned_time`으로 한 번 옮기고 `remind_at`은 그대로 둔다(그 마이그레이션의 나머지 이관은 `DatabaseModule`의 주석이 말한다).
- **`tasks.focused_seconds`는 `focus_records` 구간 합의 사본**이다(읽는 화면이 조인 없이 한 행만 읽게 하려는 비정규화). 기기 안에서 어긋나면 `focus_records`가 정본이다. **서버 대비로는 이 컬럼이 정본**이라 서버가 계산한 구간 합으로 이 값을 고치지 않는다(1분 미만 구간을 저장하지 않아 서버 합이 구조적으로 작다). 갱신은 `addFocusedSeconds`(덮어쓰기가 아니라 `+=`)이며 호출자가 구간 insert와 한 트랜잭션으로 묶는다.
- 새 테이블: `Entity` 추가 → `@Database.entities` 등록 → DAO accessor → `DatabaseModule`에 `@Provides` DAO. 그 테이블의 쓰기가 `tasks` 쓰기와 한 트랜잭션이어야 하면 새 DAO를 두지 않고 `TaskDao`가 쿼리를 갖는다 — Room의 default `@Transaction` 메서드는 같은 DAO의 메서드만 부를 수 있다.

## 스키마를 바꿀 때
destructive fallback은 **출시 전 스키마(1~5)에서만** 열려 있다. version 6부터 `tasks`는 사용자 데이터의 유일한 사본이라(todo는 offline-only + Auto Backup 차단) 조용히 지워지면 되돌릴 서버도 백업도 없다. 그래서 마이그레이션 없이 version을 올리면 Room이 `IllegalStateException`으로 **크게 실패**한다. 다섯 가지를 한 번에 한다:

1. `@Database(version)` ↑ (현재 **13**)
2. `Migration` 객체 작성 + `buildUntangleDatabase`의 `addMigrations`에 등록
3. 빌드로 나온 `schemas/com.untangle.core.database.UntangleDatabase/<version>.json`을 **커밋**. 마이그레이션이 만드는 DDL은 그 json의 `createSql`과 **글자 그대로** 같아야 한다 — Room이 마이그레이션 직후 스키마를 검증한다.
4. `DatabaseMigrationPolicyTest.SHIPPED_VERSION_AHEAD_OF_CODE`를 **코드 version보다 앞서게** 올린다. 같아지면 그 판정이 vacuous해진다.
5. `tasks` 컬럼 계약이 바뀌면 iOS(GRDB)도 같은 DDL이어야 한다 — iOS parity issue 대상.
