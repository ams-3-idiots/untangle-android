# :feature:inbox — "적어두기(캡처)" 화면 vertical slice (동작 미확정, 구조만)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- ADHD 사용자의 순간 생각을 빠르게 **캡처**하는 화면을 담는 세로 슬라이스.
- 진입점 `InboxRoute(onNavigate)` — 백스택 목적지(`core:navigation.InboxRoute` NavKey에 매핑). `inboxEntry`로 app entryProvider에 등록.
- 지금은 컴파일되는 placeholder(빈 MVI 골격). 제품 스펙 확정 시 캡처 동작을 채운다.

## 여기 두는 것
- `InboxRoute.kt` / `inboxEntry` — **유일한 public** 진입점 + Nav3 entry helper.
- `presentation/` — `InboxScreen`·`InboxViewModel`·`InboxState/Intent/SideEffect`(MVI).
- `domain/` — 캡처 화면 전용 규칙/조합 UseCase(`InboxUseCase` placeholder).
- `data/` — **Repository**가 하위 datasource들(core:database DAO=local, core:network NetworkDataSource=remote, core:datastore DataStore=prefs)을 조합 + Entity/DTO↔domain 매핑(`InboxRepository` placeholder).

## 여기 두지 않는 것
- 다른 피처(chat/todo) import — **금지**(계약 §1.1). 이동은 NavKey로만.
- Entity/DTO를 presentation/domain으로 누설 — **금지**. 매핑(ACL)은 이 피처 `data/` 안에서 끝낸다.
- 여러 피처 공유 모델/컴포넌트 → `core:model`/`core:ui`. NavKey 정의 → `core:navigation`.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:model`·`core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`. `core:database`·`core:datastore`·`core:network`는 **실제 사용 시에만** 이 피처 build.gradle에 `projects.core.database` 등으로 명시 선언(현재 placeholder라 미선언).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). 겹치는 data 코드가 커지면 공유 Repository(core:data) 재도입 검토 — 지금은 YAGNI.

## 관례
- **Route만 public, 나머지 전부 `internal`**(계약 §4). 내부 구현은 모듈에 갇힌다.
- ViewModel은 `core:common`의 `BaseViewModel` 상속, 일회성 효과는 `BaseContract.SideEffect`.
- 화면 이탈은 `SideEffect.Navigate(NavKey)` → `InboxRoute`가 `onNavigate`로 hoist(피처는 백스택 미소유).

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · State · Intent · SideEffect (MVI, core:common Base 기반). **진입점 Route만 public, 나머지 전부 internal.**
- `domain/` — 이 화면 전용 규칙·조합 UseCase. 여러 core repository를 "캡처 화면 목적"으로 조합. UI 없이 테스트 가능.
- `data/` — **Repository**가 하위 datasource들(core:database DAO=local·Room·SSOT, core:network NetworkDataSource=remote, core:datastore DataStore=prefs)을 **조합**. offline-first(Room=SSOT)·Entity/DTO↔domain 매핑·sync를 Repository가 담당하고, `domain`(UseCase)이 이 Repository에 의존. **ACL(Entity↔domain, DTO↔domain) 매핑을 여기서** 수행. ⛔ Entity/DTO를 presentation/domain으로 누설 금지.

## 데이터 흐름 (write path)
Intent → `InboxViewModel.handleIntent` → UseCase(규칙) → **Repository(피처 data, 하위 datasource 조합) → core:database DAO(SSOT) + core:network(+ Entity/DTO↔domain 매핑)** → Room(SSOT).
화면 갱신은 리턴값이 아니라 **DAO가 노출한 Flow의 재방출**로 일어난다(offline-first 단방향). presentation/domain엔 순수 `core:model` 타입만 건너온다 — Entity/DTO는 `data/` 안에 갇힌다.

## 관련 모듈
- `:core:database`(캡처 저장/조회 SSOT, 실사용 시 선언)·`:core:navigation`(`InboxRoute` NavKey)·`:app`(`inboxEntry`를 백스택 목적지로 조립).
