# :core:database — Room 영속화 계층 (공유 SSOT)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- Room `Entity`/`DAO`/`Database`로 앱의 **공유 로컬 영속화**를 담당한다. offline-first의 **단일 진실 공급원(SSOT)**.
- 순수 저장/조회 메커니즘(HOW)만 안다. "무엇을·왜 저장하는지"(도메인 규칙)는 여기 없다.
- 현재 테이블: `tasks`(홈 화면 SSOT — **모바일 Android·iOS 공동 확정 DDL**, #95) · `timer_session`(진행 중 타이머 세션 단일 행, #403). 구 `notes` 샘플 레일은 제거됨(미소비 dead rail, #108). 이후 테이블은 같은 패턴으로 추가.
- **app 그래프 편입됨**: `feature:todo`·`feature:chat`·`feature:notification`이 `implementation(projects.core.database)`로 직접 의존(TaskDao 소비). `feature:chat`은 `TransactionRunner`도 소비한다(AI 스냅샷 반영을 한 트랜잭션으로 묶는다, #338). `feature:timer`는 `TimerSessionDao`(세션 영속)와 `TaskDao`(할 일 읽기)를 소비한다. settings 포함·독립 컴파일 유지.

## 여기 두는 것
- `model/TaskEntity` — `@Entity(tableName="tasks")`. 홈 화면 unit of work, **컬럼 계약은 모바일 확정 DDL 1:1**(이름·타입·NULL 여부 — `@ColumnInfo` snake_case 핀, #95). **public**. 핵심 계약:
  - `id: String` — **UUID 문자열 PK**(생성은 소비자 피처 Repository 책임, 이 모듈은 저장만).
  - `importance: Int?` — 정수 코드 1(높음)|2(중간)|3(낮음), NULL=미지정(구 name String 저장 폐기 — 도메인 enum 미의존, 코드↔enum 매핑은 피처 ACL).
  - `status: String` — canonical **소문자** `'active'|'done'|'archived'`(DEFAULT 'active', 구 대문자 enum name 폐기).
  - `parentId`(1단계 하위작업, **FK `parent_id`→`id` 실선언**[NO ACTION — soft delete 체계라 하드 삭제 없음] + 인덱스) · `sortOrder: Long`(형제 간 실행 순서, **1024 gap ordering**) · `status` 인덱스.
  - 시각 4종(`created_at`/`updated_at`/`edited_at`/`deleted_at`) = **UTC ISO-8601 밀리초 고정 포맷 `YYYY-MM-DDTHH:mm:ss.SSS'Z'`**(사전순=시간순). 값 세팅은 소비자 Repository 책임. `due_date`(`'YYYY-MM-DD'`)/`due_time`(`'HH:MM'`, due_date 있을 때만 의미)은 로컬 벽시계 텍스트.
  - `planned_for: String?`(`'YYYY-MM-DD'`, 로컬 벽시계 + **인덱스**) — 이 할 일이 **배정된 논리적 날짜**(하루 경계 04:00, `core:common` `logicalTodayKey`), NULL=미배정 [#141]. **`due_date`와 다른 축**: `planned_for`=오늘의 목록에 올라오는 배정일 / `due_date`=마감일(현재 휴면, `due_time`·`reminder_minutes_before`가 매달린 축). 둘을 섞지 말 것. 값 세팅은 다른 시각 컬럼과 동일하게 소비자 Repository 책임.
  - `remind_at: String?` — **사용자가 정한 알림 시각**(UTC ISO-8601 밀리초, `created_at`과 동일 포맷), NULL=알림 없음 [#312]. 마감 축(`due_date`/`due_time`/`reminder_minutes_before`)과 **별개 축**이다 — 그 셋은 추후 "할 일을 몇 시에 할지"의 자리로 비워 둔 채 읽지도 쓰지도 않는다. 값 세팅은 다른 시각 컬럼과 동일하게 소비자 Repository 책임.
  - `deleted_at` = **soft delete**(하드 DELETE 금지 — 유일한 문서화 예외는 `TaskDao.deleteAll()`: 계정 삭제 wipe 전용, 서버 계정이 사라지면 tombstone 대조 대상이 없고 지워달라던 제목을 기기에 남기지 않는다) · `source_excerpt`(AI 원문, 구 raw 승계)·`source_session_id`·`reminder_minutes_before`(10|30|60|180|1440).
  - CHECK 제약은 Room 미표현 → status/importance/reminder 유효값·"due_time은 due_date 있을 때만" 불변식 강제는 피처 ACL/UseCase 소관.
- `dao/TaskDao` — `@Dao` **public**. **모든 읽기 쿼리에 `deleted_at IS NULL` 가드**(soft delete 불변식, 유일한 예외 `observeRemindable()`). 홈 스트림(`observeHome(day)`[**홈 목록의 정본** — 오늘 배정된 부모(`status IN ('active','done')`, active 블록[importance 1→2→3·NULL 마지막, sort_order] 뒤에 done 블록[sort_order만]) 뒤에 그 부모들의 하위작업(`parent_id IN (같은 부모 조건)`, 미삭제, status 무관, sort_order 순)을 **한 번에** 방출한다 — 부모 조건과 서브쿼리 조건은 반드시 같아야 한다. 하위작업에는 날짜 필터가 없다: `restore`가 부모 행만 오늘로 재스탬프해 자식은 옛 날짜에 남기 때문이다. **홈은 이 한 스트림으로만 읽는다.**]·`observeArchived()`[sort_order], 모두 부모만·소문자 status 필터). — **오늘 축(#141)**: home은 `planned_for = :day` 정확 일치인 부모 기준이라 미배정(NULL) 부모는 안 뜨고, `observeArchived()`는 **날짜 무관**(보관함은 전체 기간). 하위작업도 날짜 무필터(날짜 축은 부모에 있고 자식은 `parent_id` 조인이라 부모가 걸러지면 자연 탈락) + 하위작업 실 행 관찰(`observeSubtasks(parentId: String)`) + 단건 조회(`getTask(id): TaskEntity?` suspend 1회성) + 쓰기(`upsert`[String PK라 Unit 반환]·`nextSortOrder(parentId?)` gap 슬롯 헬퍼[MAX+1024, deleted 포함 — 슬롯 재사용 금지]·`updateDetails` 부분 편집[title/memo/estimated_minutes만 — status/sourceExcerpt/parentId/sortOrder 보존 + **importance 미기입**(#138: 상세 시트가 우선순위를 편집하지 않으므로 AI/서버가 넣은 값을 덮어쓰지 않는다), **edited_at+updated_at 스탬프**]·`updateTitle` 좁은 부분 편집[#138 하위작업 인라인 제목 편집 — title만, 나머지 전 컬럼 보존, edited_at+updated_at 스탬프]·`updateSnapshot(id, title, memo, estimatedMinutes, remindAt, sortOrder, updatedAt)`[#338 AI 스냅샷 반영 — title/memo/estimated_minutes/remind_at/sort_order/updated_at만, **`edited_at` 미기입**(사용자 콘텐츠 편집이 아니므로 AI locked 판별 마커를 건드리지 않는다) + status/importance 보존]·`setStatus`[updated_at만 — 콘텐츠 편집 아님, 체크토글·보관 전용]·`restore(id, plannedFor, updatedAt)`[보관함 되돌리기 전용 — status를 `'active'`로 되돌리면서 **`planned_for`를 함께 재스탬프**; `setStatus`로 상태만 뒤집으면 지난 배정일에 묶인 채 활성이 되어 홈(날짜 불일치)에도 보관함(더 이상 archived 아님)에도 없는 미아가 된다. 상태 변경이라 `edited_at`은 불변 #141]·`softDelete(id, deletedAt, updatedAt)`[구 deleteById 폐기, DELETE 문 금지]·`setRemindAt(id, remindAt: String?, updatedAt)`[**`remind_at`+`updated_at`만** 바꾸는 부분 update — 알림 시각을 정하는 것은 사용자 콘텐츠 편집이 아니라 `edited_at`(AI locked 판별 마커)을 건드리지 않는다; `null`을 넘기면 알림 해제, #312]) + **알림 스트림[#312]**(`observeRemindable(): Flow<List<TaskEntity>>`[`remind_at IS NOT NULL`, **`deleted_at IS NULL` 가드 없음** — 이 DAO 읽기 전체에서 유일한 soft delete 불변식의 문서화 예외다. 삭제된 행의 알람을 취소하려면 그 행이 결과에 실려 와야 한다]) + **피드백 시트 조회[#feedback]**(`getCreatedAtStamps(): List<String>` suspend — 재방문 판정용, 삭제된 행·하위 할 일도 포함) + **Revisit 3종[#141]**(`lastRecordDay(today): String?`[오늘 이전 마지막 활동일 = `MAX(planned_for) < :today`, archived 제외 — "어제"는 달력상 하루 전이 아니라 마지막 활동일] · `getTasksPlannedFor(day): List<TaskEntity>` suspend 1회성[정적 스냅샷이라 Flow 아님 — `getTask` 선례, 홈과 동일 정렬; feature:todo Revisit(`lastDayTodos` 조립)·feature:chat `sessionTasks()`(active만 걸러 소비)가 부른다] · `archiveStaleActive(today, updatedAt)`[지난 날짜의 **active 부모만** 일괄 보관 — done은 불변, `edited_at` 미변경(`setStatus` 규율), `planned_for` 보존, NULL 배정 행은 SQL NULL 비교로 자연 제외]). 읽기=`Flow`(반응형)·`getTask`/`lastRecordDay`/`getTasksPlannedFor`만 예외적 suspend 1회성, 쓰기=`suspend`. **updated_at 규율**: 모든 write가 갱신, `edited_at`은 사용자 콘텐츠 편집(`updateDetails`·`updateTitle`)만(AI locked 판별용). 시각 값은 호출자(피처 Repository)가 공급. **하위작업 진행률/다음 집계는 DAO가 소유하지 않는다** — 구 `SubtaskProgress` projection POJO + `observeSubtaskProgress()` 집계 쿼리는 제거되고(#108), 진행률(done/total)·"다음" 계산은 피처 presentation이 홈 스트림의 자식 행에서 파생한다(집계 로직을 SQL에서 화면으로 이동).
- `model/TimerSessionEntity` — `@Entity(tableName="timer_session")`. **public**. 진행 중 타이머 세션 단일 행 — `id`는 항상 `SINGLETON_ID = 1`(다중 세션 없음, `@Upsert`가 그 한 행을 덮어쓴다). `taskId`(세션이 붙은 `tasks.id`, FK 미선언) · `mode`(`'pomodoro'|'break'`) · `endsAt`/`startedAt`(NOT NULL, UTC ISO-8601 밀리초) · `pausedAt`(NULL=진행 중). 단조 축(`SystemClock.elapsedRealtime()`) 값은 이 테이블에 없다 — 재부팅을 넘기지 못하므로 디스크에는 벽시계 축만 남긴다(단조↔벽시계 환산은 소비자 `feature:timer` `data/repository/`).
- `dao/TimerSessionDao` — `@Dao` **public**. `get(): TimerSessionEntity?` suspend 1회성(행이 최대 하나라 Flow가 아니다) · `upsert(session)` · `clear()`(정지 없이 종료할 때 행을 지운다).
- `TransactionRunner` — **public** `suspend fun <T> run(block: suspend () -> T): T`. `UntangleDatabase`가 `internal`이라 피처가 직접 트랜잭션을 열 수 없어 두는 seam. 구현은 `DatabaseModule`이 `androidx.room.withTransaction`으로 제공.
- `UntangleDatabase` — `@Database(version=8, exportSchema=true)` **internal abstract**. DI만 생성. **destructive fallback은 출시 전 버전(1~5)에서만** 허용(`fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3, 4, 5)`) — 아래 "마이그레이션 정책" 참조.
- `di/DatabaseModule` — Hilt `@Provides`(DB 싱글톤 + 각 DAO + `TransactionRunner`) + **`Migration` 등록처**(`buildUntangleDatabase`의 `addMigrations`). 현재: `MIGRATION_6_7`(`ALTER TABLE tasks ADD COLUMN remind_at TEXT`, #312) · `MIGRATION_7_8`(`CREATE TABLE timer_session`, #403).

## 여기 두지 않는 것
- 공유 도메인 타입 모듈은 없다(#23, `core:model` 제거) — Entity의 domain 매핑은 그것을 소비하는 피처 `data/repository/`(구현)가 **자기 `domain/model` 타입**으로 수행(ACL). UUID 생성·시각 스탬프·유효값 강제도 피처 Repository/UseCase 소관.
- Repository·동기화·비즈니스 규칙 → 현재 공유 계층 없음(각 피처 `data/repository/`가 소유). 겹치는 코드 커지면 `core:data` 재도입(YAGNI).
- 설정/토글 영속화 → `core:datastore`. 원격 접근(Retrofit service·DTO)은 각 피처 `data/remote/` 소유(`core:network`가 제공하는 `Retrofit`로 생성; core:network 자체는 전송 요소만 — network datasource·DTO 미보유, #25).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- plugins: `untangle.android.library`, `untangle.android.room`, `untangle.android.hilt`.
- 의존 가능: `core:common` + `kotlinx.coroutines.android`(Flow 반환 DAO) (#23로 `core:model` 제거).
- 금지: 다른 core(datastore/network)·app 의존. **피처는 실제 사용 시 build에 `projects.core.database`를 추가해 직접 의존**(피처 `data/repository/` 패키지의 Repository 구현이 이 DAO(local datasource, 주입)를 조합, Entity↔domain ACL 매핑은 그 Repository).

## 관례
- **읽기=Flow(반응형), 쓰기=suspend.** 새 테이블도 이 패턴 준수.
- **soft delete 테이블은 모든 읽기에 `deleted_at IS NULL` 가드** — 새 쿼리 추가 시 누락 금지. 유일한 예외는 `observeRemindable()`(#312): 삭제된 행의 알람을 취소하려면 그 행이 결과에 실려 와야 한다. 하드 삭제는 `deleteAll()`(계정 삭제 wipe) 하나만 허용.
- **정렬 축 = `sort_order`**(UUID PK라 `ORDER BY id` 무의미 — 삽입순은 sort_order가 승계). insert 시 `nextSortOrder`로 gap 슬롯 발급(간격 소진 renumber는 후속 스코프).
- **날짜 축 = `planned_for`**(#141). "오늘의 목록"성 쿼리는 `planned_for = :day`, 지난 날짜 조회는 `planned_for < :today`. **DAO는 시계를 묻지 않는다** — 날짜 키는 시각 스탬프와 동일하게 호출자(피처 Repository)가 `core:common` `logicalTodayKey()`로 공급. 마감일(`due_date`)과 혼용 금지.
- Entity/DAO는 Hilt 제공 위해 `public`, Database·Module은 `internal`. 외부는 DAO에만 의존(Database 직접 X).
- 새 테이블: `Entity` 추가 → `@Database.entities`에 등록 → DAO accessor + `DatabaseModule`에 `@Provides` DAO.
- **마이그레이션 정책 — version 6 이상 bump는 `Migration` 필수.** destructive fallback은 출시 전 스키마(1~5)에서만 열려 있다. 그 버전을 가진 설치는 내부 테스터뿐이라 데이터 보존 가치가 없지만, **6 이상은 실사용자 데이터**다 — `tasks`는 유일한 사본이고(`feature:todo` offline-only·Auto Backup 전면 차단 #205) 조용히 지워지면 되돌릴 서버도 백업도 없다. 그래서 마이그레이션 없이 version을 올리면 Room이 `IllegalStateException`으로 **크게 실패**한다(조용한 삭제보다 낫다). 스키마를 바꿀 때는 version↑ + `Migration` 객체 + `addMigrations` 등록을 함께 한다. `exportSchema=true`로 `schemas/`에 커밋된 json이 마이그레이션 작성·검증의 기준. 경계 자체는 `DatabaseMigrationPolicyTest`가 고정하고(허용 목록 밖 버전은 크게 실패 · version 6 DB는 행을 보존한 채 올라간다), 그 테스트의 `SHIPPED_VERSION_AHEAD_OF_CODE`는 **코드 version 보다 항상 앞서야** 한다 — 같아지면 판정이 vacuous 해진다. 실린 경로: **6→7**(`remind_at` 컬럼 추가, #312) · **7→8**(`timer_session` 테이블 신설, #403).

## 관련 모듈
- 공유 도메인 타입 모듈 없음(#23, `core:model` 제거) — Entity가 매핑될 도메인 타입은 소비자 피처가 자기 `domain/model`에 정의하고, Entity↔domain 매핑은 그 피처 `data/repository/`(+ DTO→Entity는 `data/remote/dto`)에서 수행.
- **각 피처 `data/repository/` 패키지의 Repository 구현** — 이 DAO(local datasource, 주입)의 소비자. Repository가 이 DAO를 조합하고 Entity↔domain ACL·UUID 생성·시각 스탬프를 여기서 수행. 공유 Repository 계층은 현재 없음(겹치면 `core:data` 재도입).
