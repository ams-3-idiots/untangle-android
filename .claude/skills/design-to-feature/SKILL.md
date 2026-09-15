---
name: design-to-feature
description: "디자인 스펙 → 완전한 피처 화면 end-to-end 오케스트레이션의 정본 — 사용자가 Figma 링크·디자인 이미지·claude.ai/design 목업 스크린샷을 주며 '이 화면 구현해줘', '디자인대로 만들어', '이 목업을 앱에 넣어줘', '새 화면 추가' 요청 시 반드시 이 절차를 사용하라. 후속 작업(화면 수정·상태 추가·디자인 개정 반영·'다시 디자인대로')에도 반드시 재사용. 경계: 컴포넌트 1개만은 compose-component, 토큰 값만은 design-token-sync, JSON→데이터 레이어 단독은 api-dto-code-gen — 이 스킬은 그것들을 순서대로 배선해 '디자인 → 빌드되고 눈으로 확인된 화면'까지 끌고 가는 상위 절차다."
---

# Design to Feature — 디자인 → 피처 화면 E2E 절차

디자인 입력을 받아 분석 → 골든 예제 복제 → 구현 → 검증까지. 하위 스킬 체인: `design-token-sync` → `feature-module-scaffold`/`navigation-conventions` → `compose-component` → `api-dto-code-gen` → `gradle-build-check` → `verify-screen`. 상위 정본은 항상 `module-dependency-contract`.

> ⚠️ 현 Today·Chat UI는 claude.ai/design 목업의 예시 구현[TEA-246]이고 제품 동작은 미확정이다. 이 절차로 만드는 화면도 사용자가 준 디자인의 충실한 구현일 뿐, 없는 제품 동작(AI·원격 정책)을 임의 확정하지 마라.

## §0. 입력 게이트 — 부족하면 질문하고 대기

1. **피처명** — 기존 피처(todo/chat)에 화면 추가인가, 새 피처 모듈인가? 불명확하면 묻는다.
2. **디자인 소스** (셋 중 무엇이든, 반드시 하나 이상):
   - **Figma URL** → MCP 도구: `get_screenshot`(전체 인상) + `get_design_context`(구조·값) + `get_variable_defs`(토큰).
   - **이미지/PDF** → `Read`로 직접 본다(PDF는 `pages`로).
   - **claude.ai/design 목업 스크린샷** → `Read`. (현 예시 UI와 같은 출처 — 기존 화면과의 일관성 판단에 유리)
3. **API 샘플 JSON (선택)** — 있으면 §3에서 `api-dto-code-gen` 투입. **없으면 원격을 지어내지 말고** 로컬 Room 저장 또는 스크립트 mock으로 구현하고 원격 접점마다 `// TODO-API-SPEC` 주석을 남긴다(해당 원격 스펙 미확정).

## §1. 디자인 분석 → 스크린 인벤토리 (구현 전 산출물)

디자인 소스를 Read/캡처한 뒤 아래 인벤토리를 작성해 사용자에게 확인받는다:

| 항목 | 내용 |
|---|---|
| 섹션 분해 | 헤더/리스트/시트/입력바… 각 영역과 배치(어느 아톰으로 조립되는가) |
| 상태 4종 | **content / loading / empty / error** 각각의 모습 — 디자인에 없는 상태는 "토큰 기조로 단순하게" 초안을 제시(발명 최소화, 사용자 확인) |
| 인터랙션 | 탭/롱프레스/스와이프/입력 → `XxxContract.Intent` 후보 목록 |
| 도메인 모델 초안 | 화면이 요구하는 데이터 형태 → 피처 `domain/`에 `internal`(공통 버킷 금지, 계약 §1.5) |
| 토큰 매칭 | 디자인의 모든 색/타이포/쉐이프/간격을 `UntangleTheme.colors/.typography/.shapes/.dimens` 슬롯에 매핑한 표 |
| 아톰 매칭 | compose-component §2의 9종 인벤토리 대조 — 재사용 / 신규 아톰 / 화면 전용 컴포저블 구분 |

**토큰 미매칭이 하나라도 있으면 STOP** → `design-token-sync`를 **1회 선행**해 토큰을 확정(슬롯 구조 변경은 사용자 확인)한 뒤 이 절차로 복귀한다. 구현 중간에 토큰 작업을 끼워 넣지 마라 — 하드코딩 유혹의 근원이다.

## §2. 골든 예제 선택 + 모듈 결정

**어느 기존 슬라이스를 복제할 것인가** — 판단 기준:

| 신호 | 골든 예제 | 근거 실코드 |
|---|---|---|
| 화면 전체 목적지·리스트/컬렉션·영속 데이터·백스택 라우트 | **feature:todo** (offline-first Room 리스트 + 우선순위 그룹) | `TodoRoute.kt`(Route+entry 헬퍼) · `presentation/TodoScreen.kt`(stateless)·`TodoContract.kt`·`TodoViewModel.kt` · `domain/`(Repository 인터페이스+UseCase) · `data/OfflineFirstTodoRepository.kt`(Room=SSOT) · `di/TodoDataModule.kt` |
| 일시적 레이어(시트/오버레이)·대화형·mock 데이터 | **feature:chat** (스크립트 mock, app 소유 ModalBottomSheet의 content로 렌더 — `ChatSheet(itemId, onDismiss)`) | `feature/chat/ChatSheet.kt` + `presentation/` (데이터 레이어 없는 mock) |

- 라우트 vs 오버레이 판정과 NavKey 추가 절차는 **`navigation-conventions`가 정본**(shape 2가지 — 애매하면 백스택 라우트 기본). 새 NavKey는 `core:navigation` `TopLevelRoutes.kt`에 `@Serializable`로.
- **새 피처 모듈이 필요하면**: 모듈 추가는 settings include·계약 매트릭스 행 추가·카탈로그가 동반되는 아키텍처 구성 작업이다 — CLAUDE.md 하네스 트리거에 따라 **`untangle-architecture-orchestrator` 스킬 경유가 필수**(gradle-architect 등록 + feature-engineer가 `feature-module-scaffold` 절차로 골격 + integration-qa 검증). 이 스킬 단독으로 모듈을 만들지 마라.
- **기존 피처에 화면 추가면**: `feature-module-scaffold`의 Route/Contract/파일 배치 규약 + `navigation-conventions`의 런타임 불변식을 따르며 직접 진행.

## §3. 구현 (골든 예제 복제 + 하위 스킬 규약)

1. **MVI Contract 세트** — 화면당 `XxxContract` 하나에 nested `State/Intent/Event/SideEffect`(배치·State 모양·네이밍은 계약 §4-A), `BaseViewModel<State, Intent, Event, SideEffect>` 상속 ViewModel, Route만 `public` 나머지 `internal`. §1 인벤토리의 인터랙션이 Intent로, 일회성(네비게이션·스낵바)은 SideEffect로.
2. **UI** — 전 컴포저블을 **compose-component 규약**으로: 토큰 경유(§1 매핑 표대로), 아톰 재사용 우선, 화면 전용은 `presentation/component/` 서브패키지 `internal` sibling 파일(작으면 Screen 파일 내부; 계약 §4-C), stateless Screen + stateful Route(`hiltViewModel()` + `uiState.collectAsStateWithLifecycle()` + `LaunchedEffect`로 sideEffect 수집 — `TodoRoute.kt` 동형).
3. **모든 상태 렌더** — `State`가 표현하는 content/loading/empty/error 4종이 실제로 그려지는지 확인. 디자인에 있는 상태만 만들고 끝내지 마라(§1에서 확인받은 초안대로).
4. **데이터** —
   - API 샘플 JSON 있음 → **`api-dto-code-gen`** 절차 전체(방어적 DTO·피처 소유 service·ACL·offline-first Repository·di).
   - 없음 + 영속 필요 → 피처 `data/` Repository가 `core:database` DAO를 조합해 로컬 저장(Entity/DAO 추가는 core-data-engineer 소관 요청). 데모 seed로 리스트를 미리 채우지 않는다 — 실 데이터/사용자 입력만(#123).
   - 없음 + 일시 데이터 → chat식 스크립트 mock. 원격 접점엔 `// TODO-API-SPEC`.

## §4. 검증 체인 (순서 고정)

1. **`gradle-build-check`** — `:feature:<name>:compileDevDebugKotlin` → `:app:assembleDevDebug` `:app:assembleProdRelease`(필수 관문, 두 축).
2. **`verify-screen`** — 에뮬 설치·실행·캡처 → §0의 디자인 소스와 시각 비교(구조→색/타이포→간격→상태 순) → 차이 표 → **fix 루프 최대 2회**(수정→재빌드→재캡처). 2회 후 잔여 차이는 표+스크린샷으로 사용자 판단에 이관한다.

## Hard rules (위반 시 디자인보다 규칙이 이긴다)

- **의존성 계약 절대 준수**: `feature ↛ feature`·`core ↛ feature/app`·매트릭스 밖 의존 금지(`module-dependency-contract` §1·§2). 디자인이 다른 피처 화면 요소를 직접 요구해도 import 금지 — NavKey 이동 또는 designsystem/core:ui 승격으로 푼다.
- **raw hex/`.sp` 금지, 토큰 경유**(compose-component §3) — 디자인 값이 토큰과 다르면 §1 STOP 규칙으로 돌아가 토큰을 고친다. 화면에서 덮어쓰지 않는다.
- **Route만 `public`**, Contract/Screen/ViewModel/`domain`/`data`(`remote`·`di`·`repository`) 전부 `internal`.
- **디자인 vs 아키텍처 충돌 시 아키텍처 우선 + 보고**: 규칙 때문에 디자인과 달라진 지점(예: 피처 간 직접 전환 → NavKey 경유, 공유 도메인 요구 → 피처별 소유)을 최종 보고에 명시해 사용자가 디자인을 조정할 수 있게 한다.
- 미확정 제품 동작(AI 응답·동기화 시점·인증)을 임의 확정하지 않는다 — placeholder + TODO 주석 + 보고.

## 최종 보고 형식

- 스크린 인벤토리(§1) 확정본 · 선택한 골든 예제와 이유(§2) · 생성/수정 파일 목록 · 검증 결과(`:app:assembleDevDebug`·`:app:assembleProdRelease` green + verify-screen 비교 표) · 디자인과 의도적으로 달라진 지점(Hard rules) · 남긴 `TODO-API-SPEC` 목록.
