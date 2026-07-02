---
name: module-integration-qa
description: "Untangle iOS(SwiftUI+TCA+Tuist) 멀티모듈의 의존성 규칙 위반, 모듈 간 API 계약 불일치, vertical slice 가시성 누설, 빌드 가능성을 점진적으로 검증하는 절차. Tuist 의존성 그래프 교차 검증(tuist graph·inspect implicit), TCA Reducer State/Action·@Dependency 클라이언트·AppRoute 경계면 양쪽 동시 읽기, swiftlint --strict, 모듈별 xcodebuild/tuist build를 담는다. 모듈 검증/QA/빌드 확인/정합성 점검 시 사용."
---

# Module Integration QA — 경계면 정합성 검증 절차 (iOS)

`integration-qa`가 따르는 절차. 핵심: 각 모듈이 개별 컴파일돼도 모듈 *사이* 계약이 어긋나면 아키텍처가 깨진다. **"존재 확인"이 아니라 "양쪽 동시 읽기 교차 비교"**. 시작 시 `module-dependency-contract` 스킬을 Read하여 정본 매트릭스를 확보한다. **iOS 특유의 주의:** swift-dependencies는 **런타임 DI**라 "미주입" 컴파일 에러가 없다 — Android(Hilt/Room KSP)와 달리 빌드가 계약 불일치를 덜 잡으므로 정적 교차검증 비중이 더 크다.

## 점진적 실행 (tier별, 누적 방지)
전체 완성 후 1회가 아니라 각 tier 직후 검증한다:
1. **Tuist 토대 완성 후** → `tuist generate`가 green(그래프 검증 통과)인가 + `Module` 팩토리/`Modules` enum 로드 검증
2. **각 core 모듈 완성 후** → 의존성 규칙 + `@DependencyClient`/Reducer 계약 + `tuist build --target {Module}`(또는 `xcodebuild -scheme {Module}`)
3. **각 피처 완성 후** → `AppRoute`/delegate/`@Dependency` 교차 검증 + 피처 빌드
4. **App 합성 후** → `tuist build`(scheme App) 전체 + `NavigationStack` destination / `.sheet` 완전성

## 검증 1: 의존성 규칙 (불변 위반은 최우선)
각 모듈 `Project.swift`의 `dependencies`에서 `.target(name:)`/`.project(...)`/`.external(name:)` 선언을 Grep/Read로 수집해 매트릭스와 대조. 다음은 즉시 위반:
- `Feature` → 다른 `Feature`
- `Core` → `Feature` 또는 `App`
- `Feature` → `App`
- 공유 도메인 타입 모듈(`Model`류) 재등장 또는 `Core`에 도메인 버킷 등장(#23 이후 금지 — 도메인=피처 `Domain/` 소유)
- `App` 외 모듈 → `Feature`

3중 방어 실행(guide §11.2):
- `tuist inspect dependencies --only implicit` — 선언 안 된 `import` 있으면 non-zero exit(`#if` 뒤 import는 못 봄에 유의).
- `tuist graph` — 그래프 시각화로 불법 엣지/사이클 육안 확인.
- `swiftlint --strict` — `feature_no_cross_feature_import`/`core_no_feature_import` 커스텀 룰(§11.2 정규식) 발화 확인.
- 보강: `grep -rnE 'import\s+(Chat|Todo)' feature/*/Sources core/*/Sources`로 target 의존엔 없어도 소스에 있는 피처 간/core→feature import 누설을 잡는다.

## 검증 2: API 계약 경계면 (양쪽 동시 읽기)
| 경계면 | 왼쪽(생산자) | 오른쪽(소비자) | 점검 |
|---|---|---|---|
| `@Dependency` 클라이언트 | `Database`/`Network`의 `@DependencyClient` 클로저 시그니처 | 피처 `Data/`·Reducer의 `@Dependency(\.x)` 호출부 | 클로저 파라미터/반환 타입 일치, `async throws` vs `AsyncStream` 구분, `DependencyValues` 확장 등록 여부 |
| `AppRoute`(delegate) | `Navigation`의 `AppRoute` enum 케이스 | 피처 `.delegate(.navigate(route))` send / `AppFeature` 라우팅 switch | 케이스·연관값 일치, `AppFeature`가 모든 route를 push/`.sheet`로 처리했는가 |
| TCA 합성 | 자식 `@Reducer` `State`/`Action`(`public`) | 부모 `Scope`/`.forEach`/`.ifLet` + `store.scope(state:action:)` | `State`/`Action` public 노출, KeyPath·CasePath 정합, `@Presents`↔`PresentationAction` 짝 |
| 네트워크(전송 요소, #25) | `Network`: 주입 transport `@Dependency` + `ApiResult<T>` + `TokenProvider`(datasource 아님) | 피처 `Data/`: own 서비스(`ApiResult<Dto>` 반환) + DTO→피처 `Domain/` ACL | `Network`가 datasource/공유 DTO/`NetworkResponse` 엔벨로프를 노출하지 않는가; DTO→도메인 매핑이 피처 `Data/`에 있고 DTO(Firestore/URLSession)가 `State`에 새지 않는가 |

특히 주의:
- 클라이언트가 `AsyncStream<[Note]>`(반응형 SSOT) 반환인데 소비자가 `async throws -> [Note]`로 기대 → 불일치.
- `AppFeature` `NavigationStack` `destination`/`.sheet`에 피처 목적지 하나라도 누락 → 네비게이션 무반응/런타임 미표시.
- `@DependencyClient`에 `DependencyKey`/`DependencyValues` 확장 등록 누락 → **컴파일은 통과**하고 `testValue`(미구현) 호출 시점에 실패 → 반드시 정적으로 확인.
- Firestore/URLSession DTO 타입이 TCA `State`에 노출됨 → ACL 누설(edge에만 있어야).

## 검증 3: Vertical Slice 가시성
- 피처의 `Presentation/`·`Domain/`·`Data/` 내 선언이 `internal`(또는 `package`)인가. 진입점 `View`+`@Reducer Feature`(및 그 `State`/`Action`)만 `public`이어야.
- `grep -rnE '^\s*public\s+(struct|class|enum|func|var)' feature/*/Sources` 로 비-internal 공개 선언을 찾아 진입점 외엔 `internal`/`package`인지 확인. `@Reducer public struct {X}Feature`/`public struct {X}View`만 허용.
- `State` **필드**가 불필요하게 `public`인지 점검(최대한 `internal`/`package`).
- 누설은 즉시 위반은 아니나(컴파일됨) 캡슐화 약화 → 리포트에 기록하고 수정 요청.

## 검증 4: 빌드
- 가능하면 tier별 `tuist build --target {Module}`(또는 `xcodebuild -scheme {Module} -destination 'generic/platform=iOS Simulator' build`), 최종 `tuist build`(App scheme).
- **주의:** Swift 컴파일러는 타입 불일치는 잡지만 swift-dependencies **미주입은 못 잡는다**(런타임 DI). Android의 Hilt/Room KSP 강제와 다르게 **빌드 성공만으로 계약 안전을 보장하지 못한다** → 검증 1·2·3(정적 교차검증)이 더 중요. Firebase 링크 시 `-ObjC` 플래그·테스트 타깃에도 `FirebaseCore` 링크("Missing FirebaseCore" 회피) 확인.
- 빌드 불가 환경(Xcode/시뮬레이터/네트워크 없음)이면 정적 검증(`tuist graph`/`inspect`/`swiftlint`)으로 대체하고 "빌드 미검증"을 명시.

## 리포트 형식
`_workspace/qa/qa-report-{tier}.md`:
```markdown
# QA 리포트 — {tier}
## 통과
- {항목}
## 위반 (수정 필요)
- [규칙] {파일}:{라인} — {설명} → {수정 방향} (책임: {엔지니어})
## 미검증
- {항목} — {사유: 예) Xcode 환경 없음}
## 빌드
- {명령}: {성공|실패} — {핵심 에러}
```

## 통신
- 위반 발견 즉시 책임 엔지니어에게 `파일:라인 + 규칙 + 수정 방법`을 SendMessage. 경계면 이슈는 **양쪽 엔지니어 모두**에게(예: `@DependencyClient` 시그니처 불일치는 생산 core + 소비 feature 둘 다).
- 직접 고치기보다 정정 요청으로 소유권 유지. 단 명백한 오타/누락은 직접 수정 후 통보.
- regression 방지: 재검증 시 이전 리포트의 위반이 해소됐는지 먼저 확인.
