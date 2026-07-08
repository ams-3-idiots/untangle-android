# :core:database — Room 영속화 계층 (공유 SSOT)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- Room `Entity`/`DAO`/`Database`로 앱의 **공유 로컬 영속화**를 담당한다. offline-first의 **단일 진실 공급원(SSOT)**.
- 순수 저장/조회 메커니즘(HOW)만 안다. "무엇을·왜 저장하는지"(도메인 규칙)는 여기 없다.
- 현재 테이블: `notes`(샘플 레일) + `todos`(홈 화면 SSOT, TEA-295). 이후 테이블은 같은 패턴으로 추가.
- **app 그래프 편입됨**: `feature:todo`가 `implementation(projects.core.database)`로 직접 의존(TodoDao 소비). settings 포함·독립 컴파일 유지.

## 여기 두는 것
- `model/NoteEntity` — `@Entity(tableName="notes")`. Room 저장 shape. **public**(소비자 피처 `data/repository/`·`data/remote/dto` ACL이 참조).
- `model/TodoEntity` — `@Entity(tableName="todos")`. 홈 화면 unit of work. **public**. enum 값은 `name` String 저장(`importance`=HIGH/MEDIUM/LOW, `status`=ACTIVE/DONE/ARCHIVED) — 도메인 enum 미의존, String↔enum 매핑은 피처 ACL. `parentId`(1단계 하위작업, 인덱스)·`estimatedMinutes`/`raw`/`memo` 선택 컬럼. 아이콘/틴트·날짜/시간 컬럼 없음. 공개 계약: `_workspace/contracts/core-data-api.md`.
- `model/SubtaskProgress` — DAO 집계 쿼리 projection POJO(non-@Entity, **public**). 부모별 done/total + 첫 미완료 하위 제목.
- `dao/NoteDao` — `@Dao` **public**. 읽기=`Flow`(`observeNotes`/`observeNote`), 쓰기=`suspend`(`upsert`/`delete`/`deleteById`).
- `dao/TodoDao` — `@Dao` **public**. 홈 섹션 스트림 3종(`observeActive`/`observeDone`/`observeArchived`, 모두 부모만) + 집계(`observeSubtaskProgress`) + 하위작업 실 행 관찰(`observeSubtasks()` 전 자식·`observeSubtasks(parentId)` 단일 부모 오버로드 — 홈 인라인 펼침·수정 시트, #61) + 단건 조회(`getTodo(id)` — `suspend` 1회성 read, `TodoEntity?` 반환; 소비자=feature:chat 컨텍스트 카드가 대상 할 일 제목 확인, #84) + 쓰기(`upsert`/`updateDetails` 부분 편집[status/raw/parentId 보존]·`setStatus`/`deleteById`). 읽기=`Flow`(반응형)·`getTodo`만 예외적 suspend 단건, 쓰기=`suspend`.
- `UntangleDatabase` — `@Database(version=3, exportSchema=true)` **internal abstract**. DI만 생성. destructive fallback(데모 지위).
- `di/DatabaseModule`·`di/SeedDatabaseCallback` — Hilt `@Provides`(DB 싱글톤 + 각 DAO) + 최초 생성 시 데모 seed(**internal**).

## 여기 두지 않는 것
- 공유 도메인 타입 모듈은 없다(#23, `core:model` 제거) — `NoteEntity`의 domain 매핑은 그것을 소비하는 피처 `data/repository/`(구현)가 **자기 `domain/model` 타입**으로 수행(ACL). 공유 `Note` 도메인 타입은 더 이상 존재하지 않는다(현재 `NoteEntity` 소비자 없음).
- Repository·동기화·비즈니스 규칙 → 현재 공유 계층 없음(각 피처 `data/repository/`가 소유). 겹치는 코드 커지면 `core:data` 재도입(YAGNI).
- 설정/토글 영속화 → `core:datastore`. 원격 접근(Retrofit service·DTO)은 각 피처 `data/remote/` 소유(`core:network`가 제공하는 `Retrofit`로 생성; core:network 자체는 전송 요소만 — network datasource·DTO 미보유, #25).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- plugins: `untangle.android.library`, `untangle.android.room`, `untangle.android.hilt`.
- 의존 가능: `core:common` + `kotlinx.coroutines.android`(Flow 반환 DAO) (#23로 `core:model` 제거).
- 금지: 다른 core(datastore/network)·app 의존. **피처는 실제 사용 시 build에 `projects.core.database`를 추가해 직접 의존**(피처 `data/repository/` 패키지의 Repository 구현이 이 DAO(local datasource, 주입)를 remote(RemoteDataSource)/prefs와 함께 조합, Entity↔domain ACL 매핑은 그 Repository).

## 관례
- **읽기=Flow(반응형), 쓰기=suspend.** 새 테이블도 이 패턴 준수.
- Entity/DAO는 Hilt 제공 위해 `public`, Database·Module은 `internal`. 외부는 DAO에만 의존(Database 직접 X).
- 새 테이블: `Entity` 추가 → `@Database.entities`에 등록 → DAO accessor + `DatabaseModule`에 `@Provides` DAO. 스키마 변경 시 version↑·마이그레이션 고려(`exportSchema=true`).

## 관련 모듈
- 공유 도메인 타입 모듈 없음(#23, `core:model` 제거) — Entity가 매핑될 도메인 타입은 소비자 피처가 자기 `domain/model`에 정의하고, Entity↔domain 매핑은 그 피처 `data/repository/`(+ DTO→Entity는 `data/remote/dto`)에서 수행.
- **각 피처 `data/repository/` 패키지의 Repository 구현** — 이 DAO(local datasource, 주입)의 소비자. Repository가 이 DAO를 (remote `RemoteDataSource`/prefs와 함께) 조합하고 Entity↔domain ACL을 여기서 수행. 공유 Repository 계층은 현재 없음(겹치면 `core:data` 재도입).
