# :core:analytics — 계측 seam(단일 logEvent) + build type별 백엔드 교체

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
피처/ViewModel이 의존하는 **계측 인터페이스(seam)**. 소비자는 `AnalyticsHelper` 하나만 알고 구체 백엔드(Firebase/logcat/no-op)는 모른다. NIA식 단일 `logEvent(...)` API로 이벤트를 받아 build type에 따라 교체된 구현으로 흘려보낸다. North Star(할일 세분화·우선순위 정렬 횟수) 계측의 뿌리.

## 여기 두는 것
- `AnalyticsHelper` 인터페이스(단일 메서드). 현재 시그니처는 `logEvent(type: String)` — NIA식 `logEvent(event: AnalyticsEvent)` + `AnalyticsEvent/Param/Types/ParamKeys` 모델로 확장 예정(골격만, 아직 미도입).
- 구현 3종(모두 `internal`): `FirebaseAnalyticsHelper`(src/main, 실전송), `StubAnalyticsHelper`(src/main, logcat only), `NoOpAnalyticsHelper`(src/main, no-op 기본값).
- Hilt: `FirebaseAnalyticsModule`(src/main, `FirebaseAnalytics` 싱글턴 provide, lazy). @Binds 교체 모듈은 **build type source set**에만: `src/debug` → Stub, `src/release` → Firebase (src/main에 두면 이중 바인딩).

## 여기 두지 않는 것
- **Compose 확장(`logScreenView`/`logTaskBreakdown`/`logPriorityReordered`·`TrackScreenViewEvent`·`LocalAnalyticsHelper`)** → `core:ui`(파일: `AnalyticsExtensions.kt`). Compose 의존 분리 목적. 그 파일은 analytics-engineer 소유, 모듈은 foundation 소유(파일 단위 소유). 미도입 상태.
- 화면/피처별 이벤트 빌더 → 단일 피처 전용이면 그 피처 로컬, 2+ 피처 공용이면 core:ui.
- 서버리스 전송 계층(client/Auth) → 실전송을 서버리스로 바꾸면 `core:network` 재사용(직접 OkHttp 중복 금지).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음**(내부 core 의존 0 — #23로 `core:model` 제거). 외부: firebase-bom + firebase-analytics를 **`implementation`으로 캡슐화**(api 아님 → 피처로 전이 누설 금지).
- plugins: `untangle.android.library` + `untangle.android.hilt`.
- 금지: `core:common`/`ui`/`data` 등 다른 core·모든 feature·app 의존(계약: core↛상위). CompositionLocal용 `compose.runtime`은 확장이 core:ui에 있으므로 **여기 불필요**.

## 관례
- 구현은 전부 `internal`, 소비자엔 인터페이스만 노출. 교체는 `@Binds`(source set 분기)로.
- Firebase 이벤트명 제약(상수 도입 시 준수): ≤40자, 영숫자+`_`, 첫 글자는 문자, 예약 접두사(`firebase_`/`google_`/`ga_`) 금지.
- 소비 두 경로: (A) UI = `TrackScreenViewEvent()`/`LocalAnalyticsHelper.current`(core:ui), (B) ViewModel = `@Inject AnalyticsHelper`.

## 관련 모듈
- 내부 core 의존 없음(#23, `core:model` 제거) — 계측 seam은 도메인 타입을 몰라도 된다.
- `:core:ui` — logXxx·TrackScreenViewEvent 확장 위치(foundation 소유 모듈, 파일만 협조 편집). 이 확장 도입 시 매트릭스에 **core:ui → core:analytics 추가 필요**(현재 미등록) → gradle-architect 요청 대상.
- `:core:network` — 실전송을 서버리스로 전환 시 전송 계층 공유(network-engineer 협의).
- `feature:*` / `app` — 소비자(ViewModel 주입·TrackScreenViewEvent). analytics를 의존하되 Firebase는 못 본다.
