---
name: design-to-feature
description: "디자인 스펙 → 완전한 iOS 피처 화면 end-to-end 오케스트레이션의 정본 — 사용자가 Figma 링크·디자인 이미지·claude.ai/design 목업 스크린샷을 주며 '이 화면 구현해줘', '디자인대로 만들어', '이 목업을 앱에 넣어줘', '새 화면 추가' 요청 시 반드시 이 절차를 사용하라. 후속 작업(화면 수정·상태 추가·디자인 개정 반영·'다시 디자인대로')에도 반드시 재사용. 경계: 컴포넌트 1개만은 swiftui-component, 토큰 값만은 design-token-sync, JSON→데이터 레이어 단독은 api-dto-code-gen — 이 스킬은 그것들을 순서대로 배선해 '디자인 → 빌드되고 눈으로 확인된 SwiftUI+TCA 화면'까지 끌고 가는 상위 절차다."
---

# Design to Feature — 디자인 → iOS 피처 화면 E2E 절차

Android `design-to-feature`의 iOS 대응. `Compose`→`SwiftUI`, `MVI ViewModel`→`TCA @Reducer`, `Nav3 NavKey`→`AppRoute` 값 + `StackState`/`@Presents`, `Hilt`→`swift-dependencies`. 디자인 입력을 받아 분석 → 골든 예제 복제 → 구현 → 검증까지.

하위 스킬 체인: `design-token-sync` → `feature-module-scaffold`/`navigation-conventions` → `swiftui-component` → `api-dto-code-gen` → `build-check` → `verify-screen`. 상위 정본은 항상 `module-dependency-contract`.

> ⚠️ 현 Today·Chat UI는 claude.ai/design 목업의 예시 구현[TEA-246]이고 제품 동작은 미확정이다. 이 절차로 만드는 화면도 사용자가 준 디자인의 충실한 구현일 뿐, 없는 제품 동작(AI·원격 정책)을 임의 확정하지 마라.

## §0. 입력 게이트 — 부족하면 질문하고 대기

1. **피처명** — 기존 피처(Todo/Chat)에 화면 추가인가, 새 피처 모듈인가? 불명확하면 묻는다.
2. **디자인 소스** (셋 중 무엇이든, 반드시 하나 이상):
   - **Figma URL** → MCP 도구: `get_screenshot`(전체 인상) + `get_design_context`(구조·값) + `get_variable_defs`(토큰).
   - **이미지/PDF** → `Read`로 직접 본다(PDF는 `pages`로).
   - **claude.ai/design 목업 스크린샷** → `Read`. (현 예시 UI와 같은 출처 — 기존 화면과의 일관성 판단에 유리)
3. **API 샘플 JSON (선택)** — 있으면 §3에서 `api-dto-code-gen` 투입. **없으면 원격을 지어내지 말고** Database seed 또는 스크립트 mock으로 구현하고 원격 접점마다 `// TODO-API-SPEC` 주석을 남긴다(원격 서버 미확정 — baseURL placeholder 상태).

## §1. 디자인 분석 → 스크린 인벤토리 (구현 전 산출물)

디자인 소스를 Read/캡처한 뒤 아래 인벤토리를 작성해 사용자에게 확인받는다:

| 항목 | 내용 |
|---|---|
| 섹션 분해 | 헤더/리스트/시트/입력바… 각 영역과 배치(어느 아톰으로 조립되는가) |
| 상태 4종 | **content / loading / empty / error** 각각의 모습 — 디자인에 없는 상태는 "토큰 기조로 단순하게" 초안을 제시(발명 최소화, 사용자 확인) |
| 인터랙션 | 탭/롱프레스/스와이프/입력 → `<Feature>Feature.Action` 후보 목록 |
| 도메인 모델 초안 | 화면이 요구하는 데이터 형태 → 피처 `Domain/`에 `internal`(iOS엔 `Model` 모듈 없음 — 공통 버킷 금지, 계약 준수) |
| 토큰 매칭 | 디자인의 모든 색/타이포/쉐이프/간격을 `UntangleColor`/`UntangleFont`/`UntangleRadius`/`UntangleSpacing` 슬롯에 매핑한 표 |
| 아톰 매칭 | swiftui-component §2 인벤토리 대조 — 재사용 / 신규 아톰 / 화면 전용 컴포넌트 구분 |

**토큰 미매칭이 하나라도 있으면 STOP** → `design-token-sync`를 **1회 선행**해 토큰을 확정(슬롯 구조 변경은 사용자 확인)한 뒤 이 절차로 복귀한다. 구현 중간에 토큰 작업을 끼워 넣지 마라 — 하드코딩 유혹의 근원이다.

## §2. 골든 예제 선택 + 모듈 결정

**어느 기존 슬라이스를 복제할 것인가** — 판단 기준:

| 신호 | 골든 예제 | 근거 실코드 |
|---|---|---|
| 화면 전체 목적지·리스트/컬렉션·영속 데이터·스택 push 라우트 | **feature:Todo** (offline-first Database 리스트 + 루트/홈) | `TodoFeature`(@Reducer 진입점)·`TodoView`(진입점)·`Presentation/`(하위 View)·`Domain/`(피처 전용 로직)·`Data/`(`@Dependency` Database 클라이언트 오케스트레이션) |
| 일시적 레이어(시트/오버레이)·대화형·mock 데이터 | **feature:Chat** (`@Presents` 시트로 표시, 백스택 아님) | `ChatFeature`+`ChatView`, App이 `.sheet(item:)`로 표시 |

- **라우트 vs 오버레이 판정과 `AppRoute` 값 추가 절차는 `navigation-conventions`가 정본**(스택 push=`StackState` vs 오버레이=`@Presents` 시트 — 애매하면 스택 push 기본). 새 목적지 값은 `Navigation`의 `AppRoute` enum에 추가(중립 지대 — 피처는 값만 안다, 대상 피처 import 금지).
- **새 피처 모듈이 필요하면**: 모듈 추가는 `tuist` 그래프·계약 매트릭스 행·`Project.swift`가 동반되는 아키텍처 구성 작업이다 — CLAUDE.md 하네스 트리거에 따라 **`ios-architecture-orchestrator` 스킬 경유가 필수**(tuist-architect 등록 + feature-engineer가 `feature-module-scaffold` 절차로 골격 + integration-qa 검증). 이 스킬 단독으로 모듈을 만들지 마라.
- **기존 피처에 화면 추가면**: `feature-module-scaffold`의 진입점/폴더/가시성 규약 + `navigation-conventions`의 런타임 불변식을 따르며 직접 진행.

## §3. 구현 (골든 예제 복제 + 하위 스킬 규약)

1. **TCA 사중주** — 화면당 `@Reducer struct <Feature>Feature`(진입점 `public`): `@ObservableState struct State`(필드는 최대한 `internal`) + `enum Action`(+ nested `Delegate`) + `var body: some ReducerOf<Self> { Reduce { … } }`. **진입점(`<Feature>Feature`+`<Feature>View`)만 `public`, 나머지 전부 `internal`.** §1 인벤토리의 인터랙션이 Action으로, 일회성 네비게이션은 `.send(.delegate(.navigate(route)))`(부모 `AppFeature`가 라우팅), 알럿/시트는 상태화(`@Presents`), fire-and-forget(분석·햅틱)은 `.run { _ in await client.log(...) }`.
2. **UI** — 전 View를 **swiftui-component 규약**으로: 토큰 경유(§1 매핑 표대로 `UntangleColor`/`UntangleFont`/…), 아톰 재사용 우선, 화면 전용은 `Presentation/`의 `internal`/`private` 하위 View, stateless View + `let store: StoreOf<…>`(iOS 17 Observation — `store.field` 직접 읽기, `ViewStore` 불필요).
3. **모든 상태 렌더** — `State`가 표현하는 content/loading/empty/error 4종이 실제로 그려지는지 확인. 디자인에 있는 상태만 만들고 끝내지 마라(§1에서 확인받은 초안대로).
4. **데이터** —
   - API 샘플 JSON 있음 → **`api-dto-code-gen`** 절차 전체(방어적 DTO·피처 소유 client·ACL·offline-first·`@Dependency`).
   - 없음 + 영속 필요 → Database seed 패턴 + 피처 `Data/`가 `@Dependency`로 Database 클라이언트 직접 주입(공유 Repository 모듈 없음 — 계약). Entity/스키마 추가는 core-data-engineer 소관 요청.
   - 없음 + 일시 데이터 → Chat식 스크립트 mock. 원격 접점엔 `// TODO-API-SPEC`.

## §4. 검증 체인 (순서 고정)

1. **`build-check`** — `tuist generate` → 피처 스킴 빌드 → 앱 빌드(필수 관문).
2. **`verify-screen`** — 시뮬레이터 설치·실행·캡처 → §0의 디자인 소스와 시각 비교(구조→색/타이포→간격→상태 순) → 차이 표 → **fix 루프 최대 2회**(수정→재빌드→재캡처). 2회 후 잔여 차이는 표+스크린샷으로 사용자 판단에 이관한다.

## Hard rules (위반 시 디자인보다 규칙이 이긴다)

- **의존성 계약 절대 준수**: `feature ↛ feature`·`core ↛ feature/App`·매트릭스 밖 의존 금지(`module-dependency-contract`). 디자인이 다른 피처 화면 요소를 직접 요구해도 `import Todo`/`import Chat` 금지 — `AppRoute` 값 이동 또는 DesignSystem/UI 승격으로 푼다.
- **raw hex/pt 금지, 토큰 경유**(swiftui-component §3) — 디자인 값이 토큰과 다르면 §1 STOP 규칙으로 돌아가 토큰을 고친다. 화면에서 덮어쓰지 않는다.
- **진입점(`<Feature>View`+`<Feature>Feature`)만 `public`**, State 필드·하위 View·자식 Reducer·클라이언트 호출 전부 `internal`/`private`(TCA 특성상 State/Action 타입 자체는 App 합성 위해 `public`이나 필드는 최대한 좁게).
- **디자인 vs 아키텍처 충돌 시 아키텍처 우선 + 보고**: 규칙 때문에 디자인과 달라진 지점(예: 피처 간 직접 전환 → `AppRoute` 경유, 공유 도메인 요구 → 피처별 소유)을 최종 보고에 명시해 사용자가 디자인을 조정할 수 있게 한다.
- 미확정 제품 동작(AI 응답·동기화 시점·인증)을 임의 확정하지 않는다 — placeholder + `TODO-API-SPEC` 주석 + 보고.

## 최종 보고 형식

- 스크린 인벤토리(§1) 확정본 · 선택한 골든 예제와 이유(§2) · 생성/수정 파일 목록 · 검증 결과(앱 빌드 green + verify-screen 비교 표) · 디자인과 의도적으로 달라진 지점(Hard rules) · 남긴 `TODO-API-SPEC` 목록.
