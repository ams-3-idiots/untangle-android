# :feature:chat — AI 생각정리 bottom sheet vertical slice (동작 미확정, 구조만)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 캡처한 생각을 AI로 풀어주는 **대화 화면**을 담는 세로 슬라이스.
- 진입점 `ChatSheet(itemId, onDismiss)` — 다른 두 피처와 달리 **백스택 목적지가 아니라 네비게이션 leaf**. app 소유 `ModalBottomSheet`의 *content*로만 렌더(NIA SettingsDialog 스타일). 그래서 `EntryProviderScope` helper가 없고 `ChatRoute`는 백스택에 add되지 않는다.
- 지금은 컴파일되는 placeholder(빈 MVI 골격, 유일한 외부 신호 = `onDismiss`).

## 여기 두는 것
- `ChatSheet.kt` — **유일한 public** 진입점. 시트 state는 app이 소유, chat은 content만 제공.
- `presentation/` — `ChatScreen`·`ChatViewModel`·`ChatContract`. State/Intent/SideEffect는 **`ChatContract` 하나**로 통합(`ChatContract.State`/`.Intent`/`.SideEffect`, `Dismiss` 일회성 효과). 화면 전용 컴포저블(챗 버블·플로우 카드 등)은 `ChatScreen.kt` 내부 `private` 선언(공유 아톰은 core:designsystem). 대화 transcript 모델/리듀서(`ChatMessage`·`chatScript`)는 컴포저블이 아니라 별도 `ChatMessage.kt` 유지. chat은 mock이라 실 Repository 없음(data는 placeholder).
- `domain/` — 대화 화면 전용 UseCase(`ChatUseCase` placeholder).
- `data/` — **Repository**가 하위 datasource들(remote=**자기 Retrofit service**(core:network 제공 `Retrofit`로 생성, `Response<Dto>` 반환 → `checkResponse` 언랩), local=core:database DAO, prefs=core:datastore DataStore)을 조합 + DTO/Entity↔domain 매핑 + 예외(`HttpResponseException`/`IOException`/기타)→도메인 에러 번역. 자기 service interface·DTO도 여기 소유(`ChatRepository` placeholder).

## 여기 두지 않는 것
- **AI/원격 접근을 특별대우하지 않는다.** 원격(AI 구체화·분해 포함)은 이 피처 `data/` **Repository**가 **자기 Retrofit service**(core:network가 제공하는 `Retrofit`로 만든 `@GET …: Response<Dto>`)를 호출해 `checkResponse`로 언랩하고, DTO↔domain 매핑·예외→도메인 에러 번역(`runCatching`)을 여기서 끝낸다. core:network는 전송 요소(구성된 `Retrofit`·인터셉터[Header/Auth]·`checkResponse`·`error/` 타입·`TokenProvider` seam)만 제공 — CallAdapter/결과 래퍼·공유 network datasource·공통 성공 래퍼 없음(#25·TEA-250). Retrofit/OkHttp raw 타입·DTO·전송 예외는 `data/` 밖으로 누설 금지.
- 다른 피처 import 금지. 시트 개폐 결정(오버레이 라우팅)은 chat이 아니라 app 라우터.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` (#23로 `core:model` 제거 — 도메인 타입은 이 피처 `domain/` 소유). `core:network`(AI/원격)·`core:database`·`core:datastore`는 **실제 사용 시에만** `projects.core.network` 등으로 명시 선언(현재 placeholder라 미선언).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). DTO/Entity를 presentation/domain으로 누설 금지. (겹치는 원격 코드 커지면 공유 core:data 재도입 검토 — 지금은 YAGNI.)

## 관례
- **Sheet만 public, 나머지 전부 `internal`**(계약 §4). `presentation/` 전부 internal 유지.
- ViewModel은 `core:common`의 `BaseViewModel` 상속. chat은 네비게이션 leaf라 이동 없음 — `SideEffect`는 `Dismiss`뿐(`onDismiss`로 hoist).
- `itemId: String?` = 어떤 항목에 대한 대화인지(null = 새 대화). app이 `ChatRoute.itemId`에서 전달.

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · **Contract**(MVI, core:common Base 기반). State/Intent/SideEffect는 `ChatContract` 한 파일로 통합. 화면 전용 컴포저블은 Screen 파일 내부 `private` 선언(공유는 core:designsystem/ui). 실 Repository=domain·구현=data(@Binds) 규칙은 실 데이터가 생길 때 적용 — 현재 chat은 mock이라 해당 없음. **진입점 Sheet만 public, 나머지 전부 internal.**
- `domain/` — 이 화면 전용 규칙·조합 UseCase. 여러 core repository를 "대화 화면 목적"으로 조합. UI 없이 테스트 가능.
- `data/` — **Repository**가 하위 datasource들(remote=**자기 Retrofit service**(core:network 제공 `Retrofit`로 생성, `Response<Dto>` → `checkResponse` 언랩), local=core:database DAO·SSOT, prefs=core:datastore DataStore)을 **조합**. offline-first(Room=SSOT)·DTO/Entity↔domain 매핑·예외→도메인 에러 번역·sync를 Repository가 담당하고, `domain`(UseCase)이 이 Repository에 의존. AI/원격 오케스트레이션도 여기서 수행하고 **DTO↔domain·Entity↔domain 매핑(ACL)을 여기서** 끝낸다. 자기 service interface·`@Serializable` DTO도 이 패키지 소유(공유 network datasource·성공 래퍼·CallAdapter 없음, #25·TEA-250). ⛔ DTO/Entity/전송 예외를 presentation/domain으로 누설 금지.

## 데이터 흐름 (write path)
Intent → `ChatViewModel.handleIntent` → UseCase(규칙) → **Repository(피처 data, 하위 datasource 조합) → 자기 Retrofit service(AI 요청, core:network 제공 `Retrofit`, `Response` 반환 → `checkResponse` 언랩) + core:database DAO(SSOT)(+ DTO/Entity↔domain 매핑)** → Room(SSOT).
화면 갱신은 리턴값이 아니라 **DAO가 노출한 Flow의 재방출**로(offline-first 단방향). presentation/domain엔 순수 **피처 domain 타입**만 건너온다 — DTO/Entity는 `data/` 안에 갇힌다.

## 관련 모듈
- `:core:network`(AI/원격, 실사용 시 선언)·`:core:database`(SSOT)·`:core:navigation`(`ChatRoute(itemId)` 오버레이 키)·`:app`(`ChatSheet`를 `ModalBottomSheet` content로 조립, entry 아님).
