# :core:designsystem — Material3 테마 + stateless 아톰 컴포넌트

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- Material3 기반 **테마(색·타이포·모양)** 와 **stateless 아톰 컴포넌트**(버튼/카드/인풋 등)를 제공한다.
- ADHD 사용자를 위한 **인지부하 낮은 미니멀 기조**. 도메인·데이터·상태를 **전혀 모른다**.
- 현재 `theme/Theme.kt`의 `UntangleTheme`은 최소 Material3 래퍼 → 색/타이포 스킴으로 확장 예정.

## 여기 두는 것
- `theme/` — `UntangleTheme`, 색상/타이포그래피/셰이프 스킴, 디자인 토큰.
- **모션 토큰**(`UntangleMotion` — `durationFast/Medium/Slow` + `easing`, `UntangleTheme.motion`). 화면이 바뀌는 순간의 템포를 묶는 단일 출처다: 이 계층이 없던 동안 화면 전환은 라이브러리 기본값(700ms 크로스페이드 / 스와이프는 spring+0.7 축소)에 맡겨져 같은 뒤로가기가 버튼과 제스처에서 다르게 보였고, 나머지 값은 컴포넌트마다 흩어져 있었다. 값을 직접 쓰지 말고 `motion.spec(...)`을 쓴다 — 이징을 함께 내주므로 호출부가 감속 곡선을 빠뜨릴 수 없다. **화면 전환 자체(Nav3 `ContentTransform`)는 여기 두지 않는다**(designsystem은 Nav3를 모른다 — 조립은 app 소유, 값만 이 토큰에서 읽는다). 디자이너 정본이 없는 개발 판단값이라 `docs/design/designer-token-mapping-confirmation.md`에 확인 항목으로 등재돼 있다.
- **우선순위 색 토큰**(`priorityHigh`/`priorityMedium`/`priorityLow` = `PriorityColors` 트리플 슬롯)은 여기 유지 — 순수 색 슬롯이라 도메인을 모른다.
- stateless atom Composable — 상태를 안 가지고 파라미터로만 그린다(hoisting).

## 여기 두지 않는 것
- **stateful/도메인을 그리는 컴포넌트** → `core:ui` (예: ItemRow, EmptyState).
- **도메인 enum ↔ 색 매핑** → `core:ui`. designsystem은 도메인 타입(`Importance`)을 참조하지 않으므로(매트릭스: designsystem → nothing) 색 트리플 슬롯만 노출하고, `Importance` → `PriorityColors` 매핑은 도메인을 볼 수 있는 `core:ui`의 `UntangleColors.priority(Importance)` 확장(`component/PriorityColorMapping.kt`)이 소유한다(#110). **삭제(#110):** `enum PriorityLevel`·`UntangleColors.priority(PriorityLevel)` 멤버·`PriorityLevel.defaultBadgeLabel()` — 도메인 enum이 core:common `Importance`로 합쳐지며 designsystem 밖으로 나갔다(색 토큰 슬롯 `priorityHigh/Medium/Low`는 그대로).
- ViewModel·MVI·비즈니스 로직 → `core:common`/피처.
- 한 피처 전용 컴포넌트 → 그 피처의 `presentation/`.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음(다른 core 의존 0)**. 계약 §2에서 designsystem 행은 전부 빈칸.
- 외부: Compose(BOM/Material3) — `untangle.android.library.compose` convention이 제공.
- 금지: `:core:common`/`:core:ui`/`:core:navigation` 등 **모든 내부 모듈**. 최하위 UI 토대라 도메인을 몰라야 재사용된다.

## 관례
- 플러그인: `untangle.android.library.compose` (namespace `com.untangle.core.designsystem`).
- 모든 컴포넌트는 **stateless** + slot API. Preview 동반 권장.
- **M3-native 위젯은 호출부 명시 색 전달** — 테마 토큰이 CompositionLocal 직행이라 MaterialTheme 슬롯이 비어 있다. M3 위젯(ModalBottomSheet 등)을 쓸 땐 containerColor/scrimColor 등을 토큰으로 명시해야 한다(안 주면 M3 기본 보라 계열이 샌다).
- **의도적 light-only** — 테마·컴포넌트에 다크 스킴 파라미터가 없다. 다크 모드 도입은 토큰 계층 재설계가 선행돼야 하는 별도 결정.
- **디자이너 확인 대기 값** — shapes 근사 스냅·색 시맨틱 단계 선택 등 개발 판단분은 `docs/design/designer-token-mapping-confirmation.md`에 등재돼 확인을 기다린다. 해당 슬롯 값을 바꿀 땐 그 문서를 먼저 대조.
- 색/치수 하드코딩 금지 → 테마 토큰 경유.

## 관련 모듈
- `:core:ui` — 이 테마·아톰을 조합해 stateful 공유 컴포넌트를 만든다.
- `:app`·`:feature:*` — `UntangleTheme`으로 앱 전체를 감싸고 아톰을 소비.
