# :core:database — Room 영속화 계층 (공유 SSOT)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- Room `Entity`/`DAO`/`Database`로 앱의 **공유 로컬 영속화**를 담당한다. offline-first의 **단일 진실 공급원(SSOT)**.
- 순수 저장/조회 메커니즘(HOW)만 안다. "무엇을·왜 저장하는지"(도메인 규칙)는 여기 없다.
- 현재 테이블: `notes`(샘플 레일) + `tasks`(홈 화면 SSOT — **모바일 Android·iOS 공동 확정 DDL**, #95). 이후 테이블은 같은 패턴으로 추가.
- **app 그래프 편입됨**: `feature:todo`·`feature:chat`이 `implementation(projects.core.database)`로 직접 의존(TaskDao 소비). settings 포함·독립 컴파일 유지.

## 여기 두는 것
- `model/NoteEntity` — `@Entity(tableName="notes")`. Room 저장 shape. **public**(소비자 피처 `data/repository/`·`data/remote/dto` ACL이 참조).
- `model/TaskEntity` — `@Entity(tableName="tasks")`. 홈 화면 unit of work, **컬럼 계약은 모바일 확정 DDL 1:1**(이름·타입·NULL 여부 — `@ColumnInfo` snake_case 핀, #95). **public**. 핵심 계약:
  - `id: String` — **UUID 문자열 PK**(생성은 소비자 피처 Repository 책임, 이 모듈은 저장만).
  - `importance: Int?` — 정수 코드 1(높음)|2(중간)|3(낮음), NULL=미지정(구 name String 저장 폐기 — 도메인 enum 미의존, 코드↔enum 매핑은 피처 ACL).
  - `status: String` — canonical **소문자** `'active'|'done'|'archived'`(DEFAULT 'active', 구 대문자 enum name 폐기).
  - `parentId`(1단계 하위작업, **FK `parent_id`→`id` 실선언**[NO ACTION — soft delete 체계라 하드 삭제 없음] + 인덱스) · `sortOrder: Long`(형제 간 실행 순서, **1024 gap ordering**) · `status` 인덱스.
  - 시각 4종(`created_at`/`updated_at`/`edited_at`/`deleted_at`) = **UTC ISO-8601 밀리초 고정 포맷 `YYYY-MM-DDTHH:mm:ss.SSS'Z'`**(사전순=시간순). 값 세팅은 소비자 Repository 책임. `due_date`(`'YYYY-MM-DD'`)/`due_time`(`'HH:MM'`, due_date 있을 때만 의미)은 로컬 벽시계 텍스트.
  - `deleted_at` = **soft delete**(하드 DELETE 금지) · `source_excerpt`(AI 원문, 구 raw 승계)·`source_session_id`·`reminder_minutes_before`(10|30|60|180|1440).
  - CHECK 제약은 Room 미표현 → status/importance/reminder 유효값·"due_time은 due_date 있을 때만" 불변식 강제는 피처 ACL/UseCase 소관.
- `model/SubtaskProgress` — DAO 집계 쿼리 projection POJO(non-@Entity, **public**). `parentId: String`, 부모별 done/total + 첫 미완료 하위 제목(soft-deleted 제외).
- `dao/TaskDao` — `@Dao` **public**. **모든 읽기 쿼리에 `deleted_at IS NULL` 가드**(soft delete 불변식). 홈 섹션 스트림 3종(`observeActive`[importance 1→2→3·NULL 마지막, sort_order]·`observeDone`/`observeArchived`[sort_order], 모두 부모만·소문자 status 필터) + 집계(`observeSubtaskProgress` — COUNT/SUM에도 deleted 제외, "다음"=active 중 sort_order 첫 행) + 하위작업 실 행 관찰(`observeSubtasks()` 전 자식·`observeSubtasks(parentId: String)` 오버로드) + 단건 조회(`getTask(id): TaskEntity?` suspend 1회성) + 쓰기(`upsert`[String PK라 Unit 반환]·`nextSortOrder(parentId?)` gap 슬롯 헬퍼[MAX+1024, deleted 포함 — 슬롯 재사용 금지]·`updateDetails` 부분 편집[status/sourceExcerpt/parentId/sortOrder 보존, **edited_at+updated_at 스탬프**]·`setStatus`[updated_at만 — 콘텐츠 편집 아님]·`softDelete(id, deletedAt, updatedAt)`[구 deleteById 폐기, DELETE 문 금지]). 읽기=`Flow`(반응형)·`getTask`만 예외적 suspend 단건, 쓰기=`suspend`. **updated_at 규율**: 모든 write가 갱신, `edited_at`은 사용자 콘텐츠 편집(updateDetails)만(AI locked 판별용). 시각 값은 호출자(피처 Repository)가 공급.
- `UntangleDatabase` — `@Database(version=4, exportSchema=true)` **internal abstract**. DI만 생성. destructive fallback(데모 지위 — v4 재편도 손마이그레이션 없음).
- `di/DatabaseModule`·`di/SeedDatabaseCallback` — Hilt `@Provides`(DB 싱글톤 + 각 DAO) + 최초 생성 시 데모 seed(**internal**). seed는 **고정 UUID 리터럴**(id 파생 데모 아이콘 결정성)·정수 importance·소문자 status·형제별 1024 gap sort_order·seed 시점 타임스탬프, 부모 먼저 insert(FK 정합).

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
- **soft delete 테이블은 모든 읽기에 `deleted_at IS NULL` 가드** — 새 쿼리 추가 시 누락 금지.
- **정렬 축 = `sort_order`**(UUID PK라 `ORDER BY id` 무의미 — 삽입순은 sort_order가 승계). insert 시 `nextSortOrder`로 gap 슬롯 발급(간격 소진 renumber는 후속 스코프).
- Entity/DAO는 Hilt 제공 위해 `public`, Database·Module은 `internal`. 외부는 DAO에만 의존(Database 직접 X).
- 새 테이블: `Entity` 추가 → `@Database.entities`에 등록 → DAO accessor + `DatabaseModule`에 `@Provides` DAO. 스키마 변경 시 version↑·마이그레이션 고려(`exportSchema=true`).

## 관련 모듈
- 공유 도메인 타입 모듈 없음(#23, `core:model` 제거) — Entity가 매핑될 도메인 타입은 소비자 피처가 자기 `domain/model`에 정의하고, Entity↔domain 매핑은 그 피처 `data/repository/`(+ DTO→Entity는 `data/remote/dto`)에서 수행.
- **각 피처 `data/repository/` 패키지의 Repository 구현** — 이 DAO(local datasource, 주입)의 소비자. Repository가 이 DAO를 조합하고 Entity↔domain ACL·UUID 생성·시각 스탬프를 여기서 수행. 공유 Repository 계층은 현재 없음(겹치면 `core:data` 재도입).
