# :core:database — Room 영속화 계층 (공유 SSOT)

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기는 이 모듈의 역할과 함정만 적는다.

## 역할
- Room `Entity`/`DAO`/`Database`로 앱의 **공유 로컬 영속화**를 담당한다(offline-first SSOT). 순수 저장/조회 메커니즘(HOW)만 알고, "무엇을·왜 저장하는지"는 소비자 피처가 안다.
- 테이블: `tasks`(홈 화면 unit of work) · `focus_records`(집중 타이머가 잰 구간) · `task_sync_state`(서버 동기화가 `tasks` 행마다 드는 값) · `focus_record_upload_state`(구간이 서버로 올라갔다는 표식) · `task_planned_time_refetch`(서버의 시작 시각을 아직 받지 못한 `tasks` 행의 표식).
- 소비자: `feature:todo`·`chat`·`notification`·`timer`·`settings`·`login`·`widget`·`sync`가 `implementation(projects.core.database)`로 직접 의존한다. 밖으로 나가는 심볼은 `TaskDao`·`FocusRecordDao`·`TaskSyncStateDao`·`FocusRecordUploadStateDao`·`TaskEntity`·`FocusRecordEntity`·`TaskSyncStateEntity`·`FocusRecordUploadStateEntity`·`MeasurementStatus`·`PlannedTimeRefetchRelease`·`TransactionRunner`뿐이다.

## 여기 두는 것

| 파일 | 가시성 | 메모 |
|---|---|---|
| `model/TaskEntity` | public | `tasks` 행. 컬럼 계약(이름·타입·nullability)은 **모바일 Android·iOS 공동 확정 DDL과 1:1** — 플랫폼별로 갈라지면 안 된다. 인덱스·FK는 플랫폼 로컬 추가. `is_sample`(설명용 샘플 행 표식)은 서버로 나가지 않는 로컬 전용 컬럼이다(공동 DDL에는 든다). `planned_time`(`planned_for` 위 시작 시각 `HH:mm`)도 iOS와 나누는 공동 DDL 칸이다. |
| `model/FocusRecordEntity` | public | `focus_records` 행. **`tasks`에 FK를 걸지 않는다** — soft delete 체계라 참조 대상이 사라지지 않고, 유일한 하드 삭제인 계정 wipe(`TaskDao.deleteAll`)가 오히려 FK에 걸린다. soft delete 컬럼도 없다(구간은 정정 대상이 아니라 계측 기록). |
| `model/TaskSyncStateEntity` | public | `task_sync_state` 행. `tasks`와 1:1이고 `task_id`에 **`ON DELETE CASCADE` FK** — 상태 행의 수명을 할 일 행에 묶어 계정 wipe가 revision까지 함께 지우게 한다. **`tasks` 컬럼으로 올리지 않는다**: `tasks`의 컬럼 계약은 iOS와 1:1인 공동 DDL인데 `measurement_status` 밖의 값은 모바일 내부 구현이라 두 플랫폼이 이름을 맞출 근거가 없다. 유효값 상수는 같은 파일의 `MeasurementStatus`. |
| `model/PlannedTimeRefetchEntity` | internal | `task_planned_time_refetch` 행 = 그 할 일의 `tasks.planned_time`을 서버에서 아직 받지 못했다는 재조회 표식. `tasks.id`에 **`ON DELETE CASCADE` FK**이고 기기 전용이라 공동 스키마가 아니다. **`tasks` 컬럼이나 `task_sync_state`에 두지 않는다** — 행을 새로 만들어 쓰는 경로가 넘겨받지 못하면 표식이 조용히 풀리고, 계정 전환은 `task_sync_state`를 비운다. 마이그레이션이 샘플(`is_sample = 1`)을 뺀 모든 기존 `tasks` 행에 세우고, 그 뒤 기기에서 만든 행과 서버에서 처음 받은 행에는 세우지 않는다. 같은 파일의 `PlannedTimeRefetchRelease`(public)는 표식이 풀린 경로다. |
| `dao/TaskDao`, `dao/FocusRecordDao` | public | Hilt 제공 대상이자 외부의 유일한 진입점(`UntangleDatabase` 직접 의존 금지). |
| `TaskDao`의 표식·시작 시각 쓰기 | public | `refetchMarkIds`(표식 읽기) · `releaseRefetchMark`(표식을 지우는 유일한 진입점, 풀린 경로를 함께 받는다) · `setPlannedDateTime`(`planned_for`를 바꾸는 유일한 UPDATE. `HH:mm` 변환·초 절삭·날짜 없는 시각 거절, 같은 트랜잭션에서 표식 해제) · `applyPatchedPlannedTime`(PATCH 응답의 시각을 표식이 있을 때만 쓰고 `updated_at`은 올리지 않는다). `restore`는 같은 트랜잭션에서 `setPlannedDateTime`을 거쳐 시각을 비운다. `deleteRefetchMark`·`writePlannedDateTime`·`writePlannedTimeIfMarked`·`reopenArchived`는 interface 제약상 public이지만 각각 위 메서드 하나만 부른다 — 표식 `DELETE`와 `planned_for` SET이 한 곳이라는 불변식이다. |
| `dao/TaskSyncStateDao` | public | 동기화 상태 읽기·쓰기. 미전송 행을 고르는 쿼리는 `tasks`가 주어라 `TaskDao.getPendingSync`가 갖고, 샘플 행(`is_sample = 1`, 하위 작업 포함, 생성·수정·삭제 모두)은 여기서 빠진다. |
| `model/FocusRecordUploadStateEntity`, `dao/FocusRecordUploadStateDao` | public | 구간 업로드 확인 표식. `focus_records.id`에 `ON DELETE CASCADE` FK — 초기화가 구간을 지우면 표식도 함께 사라진다. 미업로드 구간을 고르는 쿼리는 `FocusRecordDao.getPendingUpload`가 갖고, root 할 일이 샘플인 구간은 빠진다(`tasks` 행이 없는 구간은 대상이다). |
| `TransactionRunner` | public | `suspend fun <T> run(block: suspend () -> T): T`. `UntangleDatabase`가 `internal`이라 피처가 직접 트랜잭션을 열 수 없어 두는 seam — chat·timer·login이 여러 쓰기를 한 트랜잭션으로 묶는 데 쓴다. |
| `UntangleDatabase` | internal | `@Database(version = 12, exportSchema = true)`. DI만 생성. |
| `di/DatabaseModule` | internal | DB 싱글톤 + DAO + `TransactionRunner` 제공, **`Migration` 등록처**(`buildUntangleDatabase`). |

컬럼별 의미·포맷은 Entity KDoc이, 쿼리별 계약은 DAO KDoc이 그 자리에서 말한다. 동작 불변식은 `TaskDao*Test`(쿼리 가족별 파일, 공통 픽스처 `TaskDaoTestBase`)·`FocusRecordDaoTest`·`DatabaseMigrationPolicyTest`가 잠근다 — 여기 산문으로 옮겨 적지 말 것.

## 여기 두지 않는 것
- **도메인 타입·ACL 매핑** — 공유 도메인 모듈은 없다. Entity↔domain 매핑은 소비자 피처 `data/repository/`가 자기 `domain/model` 타입으로 한다.
- **값 생성 일체** — UUID PK, 시각 스탬프, 날짜 키는 전부 호출자가 공급한다. **DAO는 시계를 묻지 않는다.**
- **유효값 강제** — CHECK 제약을 Room이 표현하지 못한다. `status`/`importance`/`reminder_minutes_before` 유효값, "`due_time`은 `due_date`가 있을 때만" 같은 불변식은 피처 ACL/UseCase 소관. 예외는 `planned_time`이다 — `setPlannedDateTime`이 `HH:mm` 형식과 날짜 선행을 강제한다(어긋난 값은 서버가 422로 거절해 그 행이 보류된다).
- **집계·파생** — 하위작업 진행률(done/total)·"다음" 계산은 홈 스트림의 자식 행에서 피처 presentation이 파생한다. 집계 쿼리·projection POJO를 다시 들이지 말 것.
- Repository·동기화·비즈니스 규칙(각 피처 `data/repository/` 소유. 겹치는 코드가 커지면 `core:data` 재도입) · 설정 영속화(`core:datastore`) · 원격 접근(피처 `data/remote/`).

## 의존성
- plugins: `untangle.android.library`, `untangle.android.room`, `untangle.android.hilt`.
- 의존 가능: `core:common` · `kotlinx.coroutines.android`(Flow 반환 DAO). 금지: 다른 core(datastore/network) · app · feature.

## 관례 (새 쿼리·새 테이블을 추가할 때)
- **읽기=`Flow`, 쓰기=`suspend`.** 정적 스냅샷이라 반응형일 이유가 없는 읽기만 suspend 1회성이다(`getTask`·`lastRecordDay`·`getTasksPlannedFor`·`getStaleActive`·`getCreatedAtStamps`·`FocusRecordDao.getByTask`).
- **`tasks`는 soft delete 테이블 — 모든 읽기에 `deleted_at IS NULL` 가드.** 예외는 둘뿐이다: `observeRemindable()`(삭제된 행의 알람을 취소하려면 그 행이 결과에 실려 와야 한다)과 `getPendingSync()`(지워진 행이야말로 서버에 삭제를 알려야 한다). 하드 DELETE는 `TaskDao.deleteAll()`과 `FocusRecordDao.deleteAll()` 둘뿐이고 **둘 다 앱 초기화 전용**이다(한쪽만 부르는 경로를 만들지 않는다 — 남은 쪽이 다음 계정의 데이터가 된다),, 행 단위 삭제는 `softDeleteWithSubtasks()`가 부모와 자식을 한 문장으로 지운다 — 화면에서 보이지 않는 것과 기기에서 지워진 것이 갈리면 서버가 자식 행에서 삭제를 읽지 못한다.
- **미전송 판정의 기준은 하나다** — `task_sync_state` 행이 없거나 `synced_updated_at`이 지금 `tasks.updated_at`과 다르면 미전송이다. 그래서 `tasks`의 한 행에 **한 밀리초 안에 두 번 쓰지 않는다**(같은 스탬프를 재사용하면 두 번째 변경이 서버에 가지 않는다. 한 트랜잭션에서 서로 다른 여러 행에 같은 스탬프를 쓰는 것은 문제가 없고, 한 트랜잭션 안의 연속 쓰기는 같은 행에도 같은 스탬프를 재사용해도 된다 — `restore`가 그렇다). `last_server_revision`과 `synced_updated_at`은 **서버 응답으로만** 바꾼다.
- **홈은 `observeHome(day)` 한 스트림으로만 읽는다** — 부모 active/done과 자식을 따로 관찰해 합치면 중간 상태가 방출된다.
- **`edited_at`은 사용자 콘텐츠 편집만 스탬프한다**(`updateDetails`·`updateTitle`). AI locked 판별 마커라 상태 전환·AI 스냅샷 반영·알림 설정·집중 시간 누적은 건드리지 않는다. 반면 `updated_at`은 모든 쓰기가 갱신한다.
- **부분 update는 "무엇을 안 건드리는가"가 계약이다** — 예: `updateDetails`가 `importance`를 쓰지 않아 AI/서버가 넣은 우선순위가 사용자 편집 뒤에도 살아남는다. 새 update 문을 쓸 때 보존 컬럼을 먼저 정할 것.
- **정렬 축 = `sort_order`**(UUID PK라 `ORDER BY id`는 무의미). 삽입은 `nextSortOrder`로 1024 gap 슬롯 발급 — soft-deleted 행까지 포함해 `MAX`를 잡아 빈 슬롯을 재발급하지 않는다. 간격 소진 시 renumber는 미구현.
- **날짜 축 = `planned_for`**(배정된 논리적 날짜, 하루 계산은 `core:common` `logicalToday`). "오늘의 목록"성 쿼리는 `planned_for = :day`, 지난 날짜 조회는 `planned_for < :today`. 그 날짜 위의 시작 시각은 `planned_time`이다(쓰기는 `setPlannedDateTime`). 마감 축(`due_date`/`due_time`/`reminder_minutes_before`)은 **현재 휴면**이고 별개 축이라 시작 시각으로 옮겨 쓰지 않는다 — AI 경로가 사용자의 의도 없이 채워 온 값이다. 사용자가 정한 알림 시각은 또 다른 축인 `remind_at`. 셋을 섞지 말 것.
- **`tasks.focused_seconds`는 `focus_records` 구간 합의 사본**이다(읽는 화면이 조인 없이 한 행만 읽게 하려는 비정규화). 기기 안에서 어긋나면 `focus_records`가 정본이다. **서버 대비로는 이 컬럼이 정본**이라 서버가 계산한 구간 합으로 이 값을 고치지 않는다(1분 미만 구간을 저장하지 않아 서버 합이 구조적으로 작다). 갱신은 `addFocusedSeconds`(덮어쓰기가 아니라 `+=`)이며 호출자가 구간 insert와 한 트랜잭션으로 묶는다.
- 새 테이블: `Entity` 추가 → `@Database.entities` 등록 → DAO accessor → `DatabaseModule`에 `@Provides` DAO. 그 테이블의 쓰기가 `tasks` 쓰기와 한 트랜잭션이어야 하면 새 DAO를 두지 않고 `TaskDao`가 쿼리를 갖는다 — Room의 default `@Transaction` 메서드는 같은 DAO의 메서드만 부를 수 있다. 재조회 표식 테이블이 그 경우라 accessor와 `@Provides`가 없다.

## 스키마를 바꿀 때
destructive fallback은 **출시 전 스키마(1~5)에서만** 열려 있다. version 6부터 `tasks`는 사용자 데이터의 유일한 사본이라(todo는 offline-only + Auto Backup 차단) 조용히 지워지면 되돌릴 서버도 백업도 없다. 그래서 마이그레이션 없이 version을 올리면 Room이 `IllegalStateException`으로 **크게 실패**한다. 다섯 가지를 한 번에 한다:

1. `@Database(version)` ↑ (현재 **12**)
2. `Migration` 객체 작성 + `buildUntangleDatabase`의 `addMigrations`에 등록
3. 빌드로 나온 `schemas/com.untangle.core.database.UntangleDatabase/<version>.json`을 **커밋**. 마이그레이션이 만드는 DDL은 그 json의 `createSql`과 **글자 그대로** 같아야 한다 — Room이 마이그레이션 직후 스키마를 검증한다.
4. `DatabaseMigrationPolicyTest.SHIPPED_VERSION_AHEAD_OF_CODE`를 **코드 version보다 앞서게** 올린다. 같아지면 그 판정이 vacuous해진다.
5. `tasks` 컬럼 계약이 바뀌면 iOS(GRDB)도 같은 DDL이어야 한다 — iOS parity issue 대상.
