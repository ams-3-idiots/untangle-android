---
name: swiftui-component
description: "Untangle iOS에 SwiftUI 컴포넌트 1개를 추가·수정하는 규약의 정본 — 버튼/카드/칩/뱃지/시트/리스트로우/다이얼로그 등 'UI 컴포넌트 만들어/고쳐', '이 버튼 추가', 'variant 추가', '아톰 승격' 요청 시 반드시 이 규약을 따르라. 후속 작업(스타일 수정·파라미터 추가·재사용 승격·#Preview 추가)에도 반드시 재사용. 경계: 화면 전체(View+Reducer+데이터) 구현은 design-to-feature, 토큰 값 자체의 갱신은 design-token-sync, 화면 시각 확인은 verify-screen — 이 스킬은 'SwiftUI View 하나를 올바른 위치에 올바른 토큰으로' 만드는 규약만 담당한다."
---

# SwiftUI Component — SwiftUI 컴포넌트 추가 규약

Android `compose-component`의 iOS 대응. `@Composable`→`View`, `Modifier`→`ViewModifier`/체이닝, `MaterialTheme`/CompositionLocal→**정적 토큰 네임스페이스**(`UntangleColor`/`UntangleFont`/…), `@Preview`→`#Preview`.

새 SwiftUI View 하나를 만들기 전에 이 규약을 통과시켜라. 골든 예제: 아톰은 `core/DesignSystem/Sources/DesignSystem/`의 컴포넌트 파일들(`Buttons.swift`·`Chips.swift`·`Controls.swift`·`Inputs.swift`·`Sheet.swift`·`Chat.swift`·`Todo.swift`·`Components.swift`), 화면 컴포넌트는 각 피처의 `Sources/<Feature>/Presentation/`.

## 1. 배치 결정 (먼저 답하라: 누가 쓰는가?)

| 판정 | 위치 | 소유 |
|---|---|---|
| 여러 피처가 쓰는 **stateless 디자인 아톰** | `core/DesignSystem/Sources/DesignSystem/` (도메인·상태를 모름, leaf·의존 0) | core-foundation-engineer |
| 여러 피처가 쓰는 **stateful/도메인 인지 컴포넌트** | `core/UI` | core-foundation-engineer |
| **한 화면 전용** | 그 피처 `Sources/<Feature>/Presentation/`의 **`internal`/`private` 하위 View**(View 파일 내부 nested 또는 Presentation 폴더 파일) — 별도 모듈 금지. 파일 분리는 같은 피처의 여러 화면이 재사용할 때만 | feature-engineer |

- 정본 규칙(module-dependency-contract): **2개 이상 피처가 쓰면 core, 한 피처만 쓰면 그 피처.** 예단 승격 금지 — 두 번째 소비자가 나타날 때 DesignSystem/UI로 올린다.
- DesignSystem은 **도메인 타입 import 금지**(leaf, 의존 0 — `import SwiftUI`만). 도메인 결합이 필요하면 `UntangleCategory`처럼 순수 표현용 토큰 enum으로 분리하고(색·이모지·라벨만, 도메인 아님) 피처가 도메인→표현으로 브리지한다.
- iOS엔 `Model` 모듈이 없다 — 도메인은 피처 `Domain/` 소유(`internal`). DesignSystem에 도메인을 끌어들이지 마라.

## 2. 기존 컴포넌트 재사용 우선 — 인벤토리 (실코드 시그니처)

새로 만들기 전에 이 표에서 조합 가능한지 먼저 확인하라. 이니셜라이저 시그니처는 **실코드 정본**이다:

| 컴포넌트 | 파일 | 핵심 이니셜라이저 | 용도 |
|---|---|---|---|
| `UntanglePillButton` | Buttons | `(_ title, systemImage: String? = nil, variant: Variant = .primary, fill: Bool = false, action)` · Variant: primary/secondary/ghost | 알약 CTA |
| `UntangleSlabButton` | Buttons | `(_ title, systemImage: String = "sparkles", fill: Bool = false, action)` | AI 생성/정리(앱 유일 다크 slab 그라디언트) |
| `UntangleIconButton` | Buttons | `(systemName:, tint: = textBody, background: = surfaceCard, bordered: Bool = true, size: CGFloat = 40, action)` | 원형 아이콘 버튼 |
| `UntangleFab` | Buttons | `(systemName: String = "plus", title: String? = nil, action)` | 우하단 FAB(title 주면 확장 pill·fab glow) |
| `UntangleChip` | Chips | `(_ title, emoji: String? = nil, color: = sage, tint: = sageTint, isSelected: Bool = false, action)` + `(category: UntangleCategory, isSelected:, action)` | 선택 칩 |
| `UntangleBadge` | Chips | `(_ text, color: = textBody, tint: = surfaceMuted)` | 정적 pill 라벨 |
| `PriorityBadge` | Chips | `(daysLeft: Int)` | D-day 뱃지(라벨·긴급도 색 자동) |
| `UntangleCard` | Components | `(padding: CGFloat = UntangleSpacing.lg, @ViewBuilder content)` + `.untangleCard(padding:)` 모디파이어 | white 표면 카드(radius16·warm 이중 그림자·hairline) |
| `CheckCircle` | Todo | `(isChecked: Bool, action)` | 체크 토글(circle↔checkmark.circle.fill) |
| `UntangleTextField` | Inputs | `(_ placeholder, text: Binding<String>, systemImage: String? = nil)` | 한 줄 입력 |
| `UntangleInputBar` | Inputs | `(text: Binding<String>, placeholder: = "…", onSend: (() -> Void)? = nil)` | 하단 입력바(send 옵션·canSend 게이트) |
| `UntangleSegmentedControl` | Controls | `(items: [Item], selection: Binding<Item>, title: @escaping (Item) -> String)` | pill 세그먼트 |
| `UntangleProgressBar` | Controls | `(value: Double, tint: = primary, height: CGFloat = 10)` | 진행 바(0…1 클램프) |
| `UntangleTabBar` | Controls | `(selection: Binding<Tab>)` · Tab: todo/chat | 하단 탭바 |
| `UntangleBottomSheet` | Sheet | `(@ViewBuilder content)` + `.untangleSheet(isPresented: Binding<Bool>, content:)` | 브랜드 바텀시트(radius24·그랩바·scrim 0.30·spring) |
| `ChatBubble` | Chat | `(_ text, role: Role)` · Role: ai/user/thought | 말풍선 |
| `TypingDots` | Chat | `(color: = textMuted)` | AI 타이핑 3점 |

## 3. 토큰 하드 규칙 (실코드 접근 표현 — 이대로만)

iOS 토큰은 **정적 네임스페이스**다(CompositionLocal/Environment 아님 — Android와 다른 지점). `UntangleColor.<슬롯>`처럼 타입 멤버로 직접 접근한다.

- **색**: `UntangleColor.<슬롯>`. 시맨틱 별칭 우선(`background`·`foreground`·`surfaceCard`·`surfaceMuted`·`surfaceInput`·`textBody`·`textMuted`·`primary`·`primaryForeground`·`primaryTint`·`secondary`·`accent`·`destructive`·`border`·`borderStrong`), 필요 시 원시 브랜드(`sage/sageTint/sageDeep`·`lavender*`·`peach*`·`sky`·`noteYellow`·`slab1/slab2`·`danger*`)·`slabGradient`. **raw `Color(hex:)`·`Color(red:...)`·리터럴 hex 절대 금지** — `Color(hex:opacity:)` init은 토큰 정의 전용(internal). border/scrim의 알파는 이미 토큰이다(`border`·`borderStrong`) — `.opacity()`로 새 알파를 발명하지 마라.
- **타이포**: `UntangleFont.<시맨틱>`(`largeTitle`·`title`·`headerLarge`·`header`·`bodyLarge`·`body`·`meta`·`button`·`label`) 또는 `Font.untangle(UntangleFont.Size.<x>, weight:)`. 스케일은 `UntangleFont.Size.xs/sm/base/lg/xl/xxl/xxxl`(12/14/16/18/20/24/32). **raw `.font(.system(size:))`·리터럴 pt 금지.** 기존 아톰의 `.font(.system(size: 16, weight:))`는 SF Symbol 아이콘 크기 조정 관례(텍스트 아님) — 텍스트에는 쓰지 마라.
- **쉐이프**: pill/원형은 `Capsule()`·`Circle()`, 사각 둥근 모서리는 `RoundedRectangle(cornerRadius: UntangleRadius.<슬롯>, style: .continuous)`, 시트 상단만 둥글게는 `UnevenRoundedRectangle(topLeadingRadius:.sheet, topTrailingRadius:.sheet, style:.continuous)`. `UntangleRadius`: `sm 8/md 12/lg 14/card 16/xl 20/sheet 24/pill 999`(pill은 `Capsule()`를 쓰라는 신호값). **raw `.cornerRadius(12)`·리터럴 radius 금지**, `.continuous` 스타일 유지.
- **간격/크기**: `UntangleSpacing.<슬롯>` 우선(`xs 4/sm 8/md 12/lg 16/xl 20/xxl 24/xxxl 32/huge 40/gutter 20`). 화면 좌우 여백은 `gutter`. 대응 슬롯이 없는 1회성 미세 패딩만 리터럴 pt 허용(골든 예제 관례 — `UntangleIconButton`의 `size * 0.42` 등) — 같은 값이 반복되면 슬롯 승격 후보다.
- **그림자**: `.uShadow(.cardPrimary/.cardSecondary/.pop/.fab/.sheet)` 또는 카드 이중 그림자 `.untangleCardShadow()`. **raw `.shadow(color:radius:...)` 금지.**
- **모션**: `UntangleMotion.press/.screen/.sheetSpring`, press-shrink는 `.uPress()`(0.95)/`.uPressSoft()`(0.98·카드) 또는 버튼 라벨엔 `.buttonStyle(PressShrinkButtonStyle())`. **iOS 기본 하이라이트/`.buttonStyle(.borderedProminent)` 대신 press-shrink가 Untangle 모션이다.**
- **필요한 토큰 슬롯이 없으면 STOP.** 값을 하드코딩해 때우지 말고 `design-token-sync`를 먼저 실행해 토큰을 확장(슬롯 구조 변경은 사용자 확인)한 뒤 복귀하라.

> `UntangleTheme`(DesignSystem.swift)는 **하위호환 파사드 enum**(`Palette`/`Spacing`/`Radius`/`Typography`·`.untanglePrimary`)일 뿐이다. 신규 코드는 실토큰(`UntangleColor`/`UntangleFont`/`UntangleSpacing`/`UntangleRadius`)을 직접 쓴다 — 파사드로 우회하지 마라.

## 4. 구조 규약

- **파라미터 순서**(실코드 정본, 아톰 전부 이 순서): ①필수 주 콘텐츠를 **첫 unlabeled 인자**(`_ title`·`_ text`·`_ placeholder`) → ②필수 상태/바인딩(`isChecked`·`text: Binding<String>`·`selection: Binding<Item>`) → ③기본값 있는 선택 파라미터(`systemImage`·`variant`·`color`·`tint`·`fill`·`isSelected`·`size`·`bordered`) → ④**trailing closure를 마지막**(`action: @escaping () -> Void` 또는 컨테이너의 `@ViewBuilder content`). SwiftUI trailing-closure 관용에 맞춘다.
- **stateless 기본 + 상태 호이스팅**: 상태는 값(`isChecked: Bool`)이나 `Binding`으로 받고 이벤트는 `action`/`onSend` 클로저로 올린다. 컴포넌트가 도메인 상태를 `@State`로 소유하지 마라. 예외는 순수 UI-로컬 상태(`TypingDots`의 애니메이션 `phase`, `PressableModifier`의 `isPressed`처럼 시각 전용).
- **variant는 nested `enum` + computed spec 프로퍼티**: `UntanglePillButton.Variant`(primary/secondary/ghost)가 `background`/`foreground`/`border`를 계산하는 패턴. Boolean 플래그 증식 금지. 카테고리 계열은 편의 이니셜라이저(`UntangleChip(category:)`)로 색/틴트/이모지를 채운다.
- **doc 주석**: 아톰 상단에 파일 헤더(역할·소유·leaf 여부) + 각 public struct에 한 줄 요약(기존 아톰 톤 유지 — "// 알약형 기본 버튼. primary…").
- **`#Preview`**: 신규/수정 파일에 named `#Preview`를 동반한다. `UntangleColor.background` 위에 얹고 관련 아톰을 묶어 보여준다. 정적 토큰이라 Theme 래퍼가 필요 없다(Compose의 `UntangleTheme { }` 래핑과 다른 지점). 기존 아톰 파일엔 개별 Preview가 없고 `UntangleGalleryView`가 통합 카탈로그다 — 일괄 소급 금지, 신규만.
  ```swift
  #Preview("Xxx") {
      VStack(spacing: UntangleSpacing.lg) {
          UntangleXxx(...) {}
      }
      .padding()
      .frame(maxWidth: .infinity, maxHeight: .infinity)
      .background(UntangleColor.background)
  }
  ```
- **가시성**: DesignSystem/UI 아톰은 `public struct`(진입점), 내부 구현(`CardModifier`·`PressShrinkButtonStyle`·spec 계산)은 `internal`/`private`. 피처 화면 전용 컴포넌트는 `internal`(Presentation 폴더) 또는 View 파일 내부 `private`.

## 5. 검증

- DesignSystem 아톰 추가/수정 → `tuist generate` 후 DesignSystem 스킴 빌드. 피처 화면 컴포넌트 → 해당 피처 스킴 빌드.
- 이후 `build-check` 스킬로 앱 빌드 green을 확인(완료 보고 전 필수). 시각 확인이 필요하면 `verify-screen`.

## 함정

- 색·크기를 "임시로" 하드코딩 — 임시는 없다. 토큰이 없으면 design-token-sync가 선행이다.
- DesignSystem 아톰에 피처/도메인 import — 즉시 위반(leaf 불변). 표현 토큰 enum으로 분리하라(§1).
- iOS 기본 버튼 하이라이트/시스템 시트 복원 — Untangle 모션은 press-shrink, 시트는 `.untangleSheet`(브랜드 프레젠테이션)다.
- 정적 토큰을 Environment로 착각해 `@Environment(\.…)`로 접근 시도 — iOS 토큰은 정적 네임스페이스다. `UntangleColor.x` 직접 접근.
- 한 화면 전용 View를 DesignSystem에 올림 — 두 번째 소비자가 나타날 때만 승격(§1).
- 기존 아톰 이니셜라이저 시그니처 변경(파라미터 순서/기본값) — 전 피처가 소비하므로 호환성 유지, 변경 필요 시 사용자 확인.
