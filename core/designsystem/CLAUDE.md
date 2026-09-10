# :core:designsystem — Material3 테마 + stateless 아톰 컴포넌트

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- Material3 기반 **테마(색·타이포·모양)** 와 **stateless 아톰 컴포넌트**(버튼/카드/인풋 등)를 제공한다.
- ADHD 사용자를 위한 **인지부하 낮은 미니멀 기조**. 도메인·데이터·상태를 **전혀 모른다**.
- `theme/UntangleTheme.kt`의 `UntangleTheme`은 완성된 테마다 — CompositionLocal 5종(colors·typography·shapes·dimens·motion)을 직행 제공하고, `MaterialTheme`는 M3-native 위젯이 해석할 스톡 테마가 필요해서만 bare wrapper로 감싼다(브랜드 토큰이 M3 슬롯을 거치지 않는다).

## 여기 두는 것
- `theme/` — `UntangleTheme`, 색상/타이포그래피/셰이프 스킴, 디자인 토큰.
- **모션 토큰**(`UntangleMotion` — `durationFast/Medium/Slow` + `easing`, `UntangleTheme.motion`). 화면이 바뀌는 순간의 템포를 묶는 단일 출처다: 이 계층이 없던 동안 화면 전환은 라이브러리 기본값(700ms 크로스페이드 / 스와이프는 spring+0.7 축소)에 맡겨져 같은 뒤로가기가 버튼과 제스처에서 다르게 보였고, 나머지 값은 컴포넌트마다 흩어져 있었다. 값을 직접 쓰지 말고 `motion.spec(...)`을 쓴다 — 이징을 함께 내주므로 호출부가 감속 곡선을 빠뜨릴 수 없다. **화면 전환 자체(Nav3 `ContentTransform`)는 여기 두지 않는다**(designsystem은 Nav3를 모른다 — 조립은 app 소유, 값만 이 토큰에서 읽는다). 디자이너 정본이 없는 개발 판단값이라 `docs/design/designer-token-mapping-confirmation.md`에 확인 항목으로 등재돼 있다.
- **우선순위 색 토큰**(`priorityHigh`/`priorityMedium`/`priorityLow` = `PriorityColors` 트리플 슬롯)은 여기 유지 — 순수 색 슬롯이라 도메인을 모른다.
- `icon/UntangleIcons` — Figma "[Design] UX-UI" [Icon] 시트를 매핑한 아이콘 인벤토리(`@Composable get() = ImageVector.vectorResource(...)`, 현재 33종, `Shield` 포함). 각 getter KDoc에 Figma node id를 남겨 재export 시 대조 앵커로 쓴다.
- `component/TangleFace` — 브랜드 마스코트(Canvas 프로그래매틱 드로잉, 68×68 기준 그리드로 그려 정사각을 채운다). 원형이 필요하면 **호출부에서 클립**한다(designsystem은 shape를 강제하지 않는다).
- stateless atom Composable(`component/`) — 상태를 안 가지고 파라미터로만 그린다(hoisting). 현재 인벤토리: `UntangleButton`·`UntangleIconButton`·`UntangleIconCircle`·`UntangleCard`·`UntangleCheckbox`·`UntangleChip`·`UntangleBadge`·`UntangleTextField`·`UntangleBottomSheet`·`UntangleDialog`·`UntangleDialogueChip`·`UntangleProgressBar`·`UntangleSpinner`·`UntangleLoadingDots`·`UntangleWheelPicker`(제네릭 단일 열 iOS 스타일 휠 — 라벨 포맷은 `itemContent` 슬롯이 결정, 선택 판별은 `onGloballyPositioned` 기반) + 유틸(`PressScale`·`UntangleExpandVisibility`).
- `UntangleTextField`는 `contentPadding`(기본값 = 기존 렌더와 동일)·`placeholderStyle`(기본 `null` = `textStyle`에 색만 덧입힘)·`cursorColor` 세 옵션 파라미터로 테두리 없는 플레인 필드 변형을 지원한다. 값은 `String`이 아니라 **`TextFieldValue`**다 — `String` 오버로드는 IME 조합 범위를 들고 있지 않아 한글을 조합하는 중에 개행이 들어가면 조합 중이던 글자가 다음 줄에 한 번 더 커밋된다(실측). 조합 범위는 **호출부가 든다**: 아톰이 그 상태를 소유하면 stateless 규약이 깨지고, 바깥 값과 맞추려 컴포지션 중에 상태를 쓰게 된다. shape은 `clip`이 아니라 배경에만 건다 — 클립은 콘텐츠까지 잘라, 패딩 없는 플레인 필드에서 기본 `pill`(50%)이 글자 좌우와 캐럿을 깎는다(실측).
  - **함정 — `UntangleDialog`는 디자인 정본이 없다**: Figma "[Design] UX-UI"에 title/body/buttons 다이얼로그 컴포넌트가 없어(Etc/Dialogue는 토스트 pill → `UntangleDialogueChip`이 그 대응) 이 컴포넌트는 앱이 임의 설계한 임시안이다. 디자이너 다이얼로그가 도착하면 `docs/design/designer-token-mapping-confirmation.md`와 대조해 재정합한다.

## 여기 두지 않는 것
- **stateful/도메인을 그리는 컴포넌트** → `core:ui`(예: `UntangleDetailSheet`·`UntangleCheckRow`·`UntangleEmptyState`).
- **도메인 enum ↔ 색 매핑** → 그 enum을 소유한 **피처**(`presentation/component/PriorityColorMapping.kt`의 `internal` 확장). designsystem은 어떤 도메인 타입도 참조하지 않으므로(매트릭스: designsystem → nothing) **색 트리플 슬롯만** 노출한다. 매핑은 `when` 명시 분기가 원칙(ordinal 인덱싱 금지 — enum 선언 순서가 바뀌면 조용히 틀린 색이 된다). designsystem에 `enum PriorityLevel`이나 `PriorityLevel` 오버로드를 되돌려 두지 않는다.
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
