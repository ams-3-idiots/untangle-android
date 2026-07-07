# :feature:chat — AI 생각정리 bottom sheet vertical slice (동작 미확정, 구조만)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 캡처한 생각을 AI로 풀어주는 **대화 화면**을 담는 세로 슬라이스.
- 진입점 `ChatSheet(itemId, onDismiss)` — 다른 두 피처와 달리 **백스택 목적지가 아니라 네비게이션 leaf**. app 소유 `ModalBottomSheet`의 *content*로만 렌더(NIA SettingsDialog 스타일). 그래서 `EntryProviderScope` helper가 없고 `ChatRoute`는 백스택에 add되지 않는다.
- 지금은 컴파일되는 placeholder(빈 MVI 골격, 유일한 외부 신호 = `onDismiss`).

## 여기 두는 것
- `ChatSheet.kt` — **유일한 public** 진입점. 시트 state는 app이 소유, chat은 content만 제공.
- `presentation/` — `ChatScreen`·`ChatViewModel`·`ChatContract` + **`component/`**(화면 전용 컴포저블). State/Intent/SideEffect는 **`ChatContract` 하나**로 통합(`ChatContract.State`/`.Intent`/`.SideEffect`, `Dismiss` 일회성 효과). 화면 전용 컴포저블(챗 버블·확정 카드·모드 칩 패널·타이핑 인디케이터·입력 스트립 등)은 `presentation/component/` 서브패키지의 **`internal` sibling 파일**(`ChatHeader.kt`=헤더/컨텍스트 카드·`ChatTranscript.kt`=transcript 디스패치+말풍선+타이핑+처리 배지·`ChatConfirmation.kt`=확정 UI+CommitBar+WhatNow 픽·`ChatBottomBar.kt`=진입 인사/모드 칩 패널+Split 옵션 행+입력 스트립; #75)로 분리 — `ChatScreen.kt`엔 화면 조립(진입 composable)만 남는다(공유 아톰은 core:designsystem, 공유 stateful은 core:ui `UntangleInputBar`·`UntangleCheckRow`). 대화 transcript 모델/리듀서(`ChatMessage`·`SuggestionCard`·`chatScript`·`SPLIT_TARGETS` 등)는 컴포저블이 아니라 `presentation/` 루트의 `ChatMessage.kt` 유지(이동 대상 아님). chat은 mock이라 실 Repository 없음(`data/repository/`·`data/remote/`는 placeholder — 백엔드 없어 `data/remote/` **연기**).
- `domain/` — `model/`(대화 도메인 값 타입·에러 타입 — 실 데이터 확정 시) · `usecase/`(대화 화면 전용 UseCase, `ChatUseCase` placeholder) · `repository/`(Repository 인터페이스 `ChatRepository` placeholder).
- `data/repository/` — Repository **구현**이 하위 datasource들(local=core:database DAO, prefs=core:datastore DataStore, 원격이 붙으면 `data/remote/datasource`의 RemoteDataSource)을 조합 + DTO/Entity↔domain 매핑 + 예외(`HttpResponseException`/`IOException`/기타)→도메인 에러 번역(`runCatching` 단일 지점). **현재 placeholder**.
- `data/remote/`(**연기**) — 백엔드가 없어 아직 배선하지 않는다. 실 AI/원격이 생기면 `service/`·`dto/`·`datasource/`(RemoteDataSource)와 형제 패키지 `data/di/`(ServiceModule·RepositoryModule)를 todo와 동일 레이아웃으로 채운다(계약 §4·§4-D).

## 여기 두지 않는 것
- **AI/원격 접근을 특별대우하지 않는다.** 원격(AI 구체화·분해 포함)은 이 피처 `data/repository/` **Repository 구현**이 `data/remote/datasource`의 **RemoteDataSource**(자기 Retrofit service `data/remote/service`(`@GET …: Response<Dto>`)를 호출해 `checkResponse`로 언랩)를 통해 DTO를 받고, DTO↔domain 매핑·예외→도메인 에러 번역(`runCatching` 단일 지점)을 `data/repository/`에서 끝낸다(현재 미배선 — `data/remote/` 연기). core:network는 전송 요소(구성된 `Retrofit`·인터셉터[Header/Auth]·`checkResponse`·`error/` 타입·`TokenProvider` seam)만 제공 — CallAdapter/결과 래퍼·공유 network datasource·공통 성공 래퍼 없음(#25·TEA-250). Retrofit/OkHttp raw 타입·DTO·전송 예외는 `data/remote/`·`data/repository/` 밖으로 누설 금지.
- 다른 피처 import 금지. 시트 개폐 결정(오버레이 라우팅)은 chat이 아니라 app 라우터.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존(feature convention이 주입): `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` (#23로 `core:model` 제거 — 도메인 타입은 이 피처 `domain/` 소유). `core:network`(AI/원격)·`core:database`·`core:datastore`는 **실제 사용 시에만** `projects.core.network` 등으로 명시 선언(현재 placeholder라 미선언).
- 금지: 다른 `feature:*`, `app` 의존(계약 §1.1/§1.4). DTO/Entity를 presentation/domain으로 누설 금지. (겹치는 원격 코드 커지면 공유 core:data 재도입 검토 — 지금은 YAGNI.)

## 관례
- **Sheet만 public, 나머지 전부 `internal`**(계약 §4). `presentation/` 전부 internal 유지.
- ViewModel은 `core:common`의 `BaseViewModel` 상속. chat은 네비게이션 leaf라 이동 없음 — `SideEffect`는 `Dismiss`뿐(`onDismiss`로 hoist).
- `itemId: String?` = 어떤 항목에 대한 대화인지(null = 새 대화). app이 `ChatRoute.itemId`에서 전달.

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · **Contract**(MVI, core:common Base 기반) · **`component/`**(화면 전용 컴포저블). State/Intent/SideEffect는 `ChatContract` 한 파일로 통합. 화면 전용 컴포저블은 `presentation/component/` 서브패키지의 `internal` sibling 파일로(파일이 커지면 분리, #75; 공유 stateful/atom은 core:ui / core:designsystem). 실 Repository 인터페이스=`domain/repository`·구현=`data/repository/`(@Binds는 `data/di`) 규칙은 실 데이터가 생길 때 적용 — 현재 chat은 mock이라 `data/remote/` 연기. **진입점 Sheet만 public, 나머지 전부 internal.**
- `domain/` — `model/`(대화 도메인 값 타입·에러 타입) · `usecase/`(이 화면 전용 규칙·조합 UseCase) · `repository/`(Repository 인터페이스). UI 없이 테스트 가능.
- `data/repository/` — Repository **구현**이 하위 datasource들(local=core:database DAO·SSOT, prefs=core:datastore DataStore, 원격이 붙으면 `data/remote/datasource`의 RemoteDataSource)을 **조합**. offline-first(Room=SSOT)·DTO/Entity↔domain 매핑·예외→도메인 에러 번역(`runCatching` 단일 지점)·sync를 구현이 담당하고, `domain/usecase`가 `domain/repository` 인터페이스에 의존. **ACL(DTO↔domain·Entity↔domain)을 여기·`data/remote/`에서** 끝낸다. Hilt `@Module`은 `data/di`. ⛔ DTO/Entity/전송 예외를 presentation/domain으로 누설 금지. **현재 placeholder**.
- `data/remote/`(**연기**) — `service/`(자기 Retrofit service, `@GET…: Response<Dto>`) · `dto/`(`@Serializable` DTO + 매퍼) · `datasource/`(RemoteDataSource — service 호출 + `checkResponse` 언랩). 형제 패키지 **`data/di/`**(ServiceModule·RepositoryModule; 공유 network datasource·성공 래퍼·CallAdapter 없음, #25·TEA-250). 백엔드 없어 미배선 — 실 AI/원격이 생기면 todo와 동일 레이아웃으로 채운다.

## 데이터 흐름 (write path)
Intent → `ChatViewModel.handleIntent` → UseCase(규칙) → **Repository(피처 `data/repository/`, 하위 datasource 조합) → RemoteDataSource(`data/remote/datasource`, AI 요청 service 호출 + `checkResponse` 언랩; service는 core:network 제공 `Retrofit`로 생성) + core:database DAO(SSOT)(+ DTO/Entity↔domain 매핑)** → Room(SSOT). *(원격 경로는 `data/remote/` 배선 시 — 현재 연기)*
화면 갱신은 리턴값이 아니라 **DAO가 노출한 Flow의 재방출**로(offline-first 단방향). presentation/domain엔 순수 **피처 domain 타입**만 건너온다 — DTO/Entity는 `data/remote/`·`data/repository/` 안에 갇힌다.

## 관련 모듈
- `:core:network`(AI/원격, 실사용 시 선언)·`:core:database`(SSOT)·`:core:navigation`(`ChatRoute(itemId)` 오버레이 키)·`:app`(`ChatSheet`를 `ModalBottomSheet` content로 조립, entry 아님).
