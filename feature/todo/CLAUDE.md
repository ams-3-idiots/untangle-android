# :feature:todo — 할일(start destination) 화면 vertical slice (동작 미확정, 구조만)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 정리된 할일을 보여주는 **홈 화면**을 담는 세로 슬라이스. 원탭 네비게이션의 **start destination**(백스택 홈 = `TodoRoute`).
- 진입점 `TodoRoute(onNavigate)` — 백스택 목적지. `todoEntry`로 app entryProvider에 등록.
- 지금은 컴파일되는 placeholder(빈 MVI 골격). 여기서 Inbox(캡처)와 Chat(오버레이)으로 진입하는 허브.

## 여기 두는 것
- `TodoRoute.kt` / `todoEntry` — **유일한 public** 진입점 + Nav3 entry helper.
- `presentation/` — `TodoScreen`·`TodoViewModel`·`TodoState/Intent/SideEffect`. Intent는 `OpenInboxClicked`/`OpenChatClicked` → `SideEffect.Navigate(NavKey)` 방출.
- `domain/` — 할일 화면 전용 UseCase(`TodoUseCase` placeholder).
- `data/` — **Repository**가 하위 datasource들(core:database DAO=local, core:network NetworkDataSource=remote, core:datastore DataStore=prefs)을 조합 + Entity/DTO↔domain 매핑(`TodoRepository` placeholder).

## 여기 두지 않는 것
- 다른 피처 import 금지 — `InboxRoute`/`ChatRoute`는 `core:navigation`의 **NavKey**로만 참조(피처 클래스 아님). 이동 방식(push vs 시트)은 app 라우터가 결정.
- Entity/DTO를 presentation/domain으로 누설 — **금지**. 매핑(ACL)은 이 피처 `data/` 안에서 끝낸다.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:model`·`core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`. `core:database`·`core:datastore`·`core:network`는 **실제 사용 시에만** 이 피처 build.gradle에 `projects.core.database` 등으로 명시 선언(현재 placeholder라 미선언).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). 겹치는 data 코드가 커지면 공유 Repository(core:data) 재도입 검토 — 지금은 YAGNI.

## 관례
- **Route만 public, 나머지 전부 `internal`**(계약 §4).
- ViewModel은 `core:common`의 `BaseViewModel` 상속. 이동은 `SideEffect.Navigate(InboxRoute)` / `Navigate(ChatRoute())` → `TodoRoute`가 `onNavigate`로 hoist(피처는 백스택·오버레이 개폐 미소유).
- start destination이므로 앱 첫 화면. 여기서 방출한 `ChatRoute`는 app이 시트로, `InboxRoute`는 백스택 push로 처리.

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · State · Intent · SideEffect (MVI, core:common Base 기반). **진입점 Route만 public, 나머지 전부 internal.**
- `domain/` — 이 화면 전용 규칙·조합 UseCase. 여러 core repository를 "할일 화면 목적"으로 조합. UI 없이 테스트 가능.
- `data/` — **Repository**가 하위 datasource들(core:database DAO=local·Room·SSOT, core:network NetworkDataSource=remote, core:datastore DataStore=prefs)을 **조합**. offline-first(Room=SSOT)·Entity/DTO↔domain 매핑·sync를 Repository가 담당하고, `domain`(UseCase)이 이 Repository에 의존. **ACL(Entity↔domain, DTO↔domain) 매핑을 여기서** 수행. ⛔ Entity/DTO를 presentation/domain으로 누설 금지.

## 데이터 흐름 (write path)
Intent → `TodoViewModel.handleIntent` → UseCase(규칙) → **Repository(피처 data, 하위 datasource 조합) → core:database DAO(SSOT) + core:network(+ Entity/DTO↔domain 매핑)** → Room(SSOT).
화면 갱신은 리턴값이 아니라 **DAO가 노출한 Flow의 재방출**로(offline-first 단방향). presentation/domain엔 순수 `core:model` 타입만 건너온다 — Entity/DTO는 `data/` 안에 갇힌다.

## 관련 모듈
- `:core:database`(할일 저장/조회 SSOT, 실사용 시 선언)·`:core:navigation`(`TodoRoute` 홈·소비하는 `InboxRoute`/`ChatRoute` 키)·`:app`(`todoEntry`를 start destination으로 조립).
