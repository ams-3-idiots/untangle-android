---
name: swiftui-component
description: "Untangle iOS에 SwiftUI 컴포넌트 1개를 추가·수정하는 규약의 정본 — 버튼/카드/칩/뱃지/시트/리스트로우/다이얼로그 등 'UI 컴포넌트 만들어/고쳐', '이 버튼 추가', 'variant 추가', '아톰 승격' 요청 시 반드시 이 규약을 따르라. 후속 작업(스타일 수정·파라미터 추가·재사용 승격·#Preview 추가)에도 반드시 재사용. 경계: 화면 전체(View+Reducer+데이터) 구현은 design-to-feature, 토큰 값 자체의 갱신은 design-token-sync, 화면 시각 확인은 verify-screen — 이 스킬은 'SwiftUI View 하나를 올바른 위치에 올바른 토큰으로' 만드는 규약만 담당한다."
---

# SwiftUI Component — SwiftUI 컴포넌트 추가 규약

Android `compose-component`의 iOS 대응 — **형상 1:1 미러**(TEA-293, 사용자 결정: 타입·파일 구조·전달 메커니즘까지 Android 그대로, 플랫폼 제약 지점만 편차+기록). `@Composable`→`View`, `Modifier`→`ViewModifier`/체이닝, CompositionLocal→**EnvironmentValues 4키**(`\.untangleColors`·`\.untangleTypography`·`\.untangleShapes`·`\.untangleDimens`), `UntangleTheme(content)`→`UntangleTheme { }` 래퍼, `@Preview`→`#Preview`. 콜사이트 접근만 편차: Android는 `object UntangleTheme.colors` 정적 게터지만 SwiftUI엔 컴포지션-로컬 정적 게터가 없어 **`@Environment` 프로퍼티가 정식 경로**다(계약 §3.7 기록).

새 SwiftUI View 하나를 만들기 전에 이 규약을 통과시켜라. 골든 예제: 아톰은 `core/DesignSystem/Sources/DesignSystem/Component/`의 **아토믹 프리미티브 15종**(Android `component/` 패키지 폴더 미러; 테마 토큰은 `Theme/`, 커스텀 아이콘은 `Icon/UntangleIcons.swift`[#48])(`UntangleButton.swift`·`UntangleIconButton.swift`·`UntangleTextField.swift`·`UntangleBadge.swift`·`UntangleCheckbox.swift`·`UntangleChip.swift`·`UntangleCard.swift`·`UntangleBottomSheet.swift`·`UntangleProgressBar.swift`·`UntangleIconCircle.swift`·`UntangleSpinner.swift`[#35]·`UntangleLoadingDots.swift`·`UntangleDialog.swift`·`UntangleDialogueChip.swift`·`TangleFace.swift`[#48]·`UntangleExpandVisibility.swift`[#64] — 파일당 1컴포넌트, 각 `#Preview` 동반, 내부 토큰 접근도 `@Environment`), 화면 컴포넌트는 각 피처의 `Sources/<Feature>/Presentation/`.

**아토믹 원칙(TEA-293 재구조화)**: DesignSystem에는 화면에서 역산된 특화물이 아니라 **정말 기본(atomic) 프리미티브만** 둔다. 특화 조합물(채팅 입력바·우선순위 배지 등)은 소비 화면의 View 파일 내부 `private`로 조합한다(예: Chat의 `ChatInputBar` = `UntangleTextField`+`UntangleIconButton`, Todo의 우선순위 배지 = `UntangleBadge` + `colors.priority(level)`). DesignSystem에서 제거된 특화물↔프리미티브 대체표는 `core-foundation-api.md` §3.6.

## 1. 배치 결정 (먼저 답하라: 누가 쓰는가?)

| 판정 | 위치 | 소유 |
|---|---|---|
| 여러 피처가 쓰는 **stateless 디자인 아톰** | `core/DesignSystem/Sources/DesignSystem/Component/` (도메인·상태를 모름, leaf·의존 0) | core-foundation-engineer |
| 여러 피처가 쓰는 **stateful/도메인 인지 컴포넌트** 또는 **도메인-free 조합·상태 뷰** | `core/UI` (현재, 정본 정합 #52: `UntangleInputBar`(TF/Aichat 흰 pill + `primary.light` 헤어라인, Send 가 필드 blank 시 disable-look[`label.disable` fill+staticWhite]/입력 시 `primary.normal`, 커스텀 `UntangleIcons.send`)·`UntangleCheckRow` [TEA-326·#64 `checkSize` 축] + 상태 뷰 `UntangleEmptyState`(**탱글 마스코트 `TangleFace` 기본**, `useMascot: false` = 아이콘서클 폴백)·`UntangleErrorState`(danger 아이콘서클)·`UntangleLoadingState`(**`UntangleLoadingDots`** 조합 — 구 `UntangleSpinner` 대체, 스피너 아톰은 소비처 0 존치) [#35·#52, 도메인-free·아이콘/문구/`onRetry` 호이스트, Empty/Error 는 internal **slot 기반 `StatusColumn`**(illustration/below 슬롯 + `StatusMascot`/`StatusIconCircle` internal 헬퍼 — `UntangleStatusView.swift`) 공유] + **상세 편집 셸·픽커** [#84·#42]: `UntangleDetailSheet`(도메인-free slot 상세 편집 시트 **콘텐츠 뷰** — header X[커스텀 `UntangleIcons.x` #52] + `headerMenu` 슬롯·옵션 importance-tint 체크·inline title/메모[TF/Memo: `background.gray` box·`shapes.md`·placeholder "필요한 내용을 메모하세요" #52]·chip row·`content` 슬롯; 값 전부 hoisted `Binding`, 프레젠테이션은 호출부 `.untangleBottomSheet` 소유[이중 래핑 금지 #34]) + picker chips(`AttributePicker.swift`): `PriorityPickerChip`(`PriorityLevel?`)·`EstimatePickerChip`(`Int?` 분)·`AttributeDropdownMenu<T>`(제네릭 popover 콘텐츠)·`PickerOption<T>`·**`MemoToggleChip`**(`(hasMemo: Bool, onTap:)` — #64: 형제 private `AttributeChip` 경로로 정렬[Disable=흰+`line.light`+`label.alternative` / Active=`background.lightViolet`+`primary.normal`]·라벨 항상 "메모"·커스텀 `UntangleIcons.memo`; add 시트 소비. 구 `UntangleChip` 조합 폐기) + `estimateLabel`/`ESTIMATE_PRESETS` — 앵커 칩은 private `AttributeChip`(토큰 조합 #52: Btn/Priority=우선순위 `.light` fill+`.strong` 콘텐츠·Btn/Time Active=`background.gray`+`label.neutral`·Disable=`background.basic`+`line.light` 헤어라인+`label.alternative`), 전부 도메인-free(피처 `Importance`↔`PriorityLevel` 매핑은 호출부) @ `core/UI/Sources/UI/Component/`. 커스텀 아이콘 원형 버튼(Send·헤더 X)은 core/UI 로컬 `GlyphIconButton`(`CoreUIGlyph.swift` — 아톰 `UntangleIconButton` 이 `systemImage: String` 축이라 커스텀 `Image`·2-상태 fill 미수용, #52 편차)) | core-foundation-engineer |
| **한 화면 전용** | 그 피처 `Sources/<Feature>/Presentation/`의 **`internal`/파일-스코프 `private` 하위 View** — 진입 View엔 화면 조립만 남기고, 화면 전용(비공유) subview는 **`Presentation/Component/` 폴더의 논리 그룹별 sibling 파일(`internal`)**로 분리(#30, Android `compose-component` 미러). 작은 View는 진입 파일 내부 nested도 허용 — View가 커질 때 분리. 별도 모듈 금지 | feature-engineer |

- 정본 규칙(module-dependency-contract): **2개 이상 피처가 쓰면 core, 한 피처만 쓰면 그 피처.** 예단 승격 금지 — 두 번째 소비자가 나타날 때 DesignSystem/UI로 올린다. 특화물(입력바·배지·세그먼트·챗버블 등)은 소비 화면 `private`가 기본이며, 디자인시스템 승격은 이 2-소비자 기준을 넘을 때만이다.
- DesignSystem은 **도메인 타입 import 금지**(leaf, 의존 0 — `import SwiftUI`만). 도메인 결합이 필요하면 `PriorityLevel`처럼 순수 디자인 토큰 enum으로 분리하고(색·라벨만, 도메인 아님) 피처가 `PriorityLevel.allCases[todo.priority.ordinal]`로 도메인→표현을 브리지한다. 우선순위 배지 = `UntangleBadge` + `colors.priority(level)` 매핑.
- iOS엔 `Model` 모듈이 없다 — 도메인은 피처 `Domain/` 소유. DesignSystem에 도메인을 끌어들이지 마라.

## 2. 기존 프리미티브 재사용 우선 — 아토믹 16종 인벤토리 (실코드 시그니처, #48 정본 정합)

새로 만들기 전에 이 표에서 조합 가능한지 먼저 확인하라. **글리프는 `UntangleIcons.<name>`(커스텀 26종 template `Image`, `Icon/UntangleIcons.swift` — Figma [Icon] 31:1011 정본, #48)이 정본** — 단, Button/IconButton/Chip 의 아이콘 파라미터는 아직 `systemImage: String`(SF Symbol 축)이라 `Image` 축 추가·소비처 SF Symbol 교체는 화면 이슈 소관(Badge 는 `leadingIcon: Image?` 로 이미 수용). 이니셜라이저 시그니처는 **실코드 정본**이다. 공통 편차(계약 §3.7): **테마 유래 파라미터 기본값은 `nil`** — Swift 기본 인자는 environment를 못 읽으므로 body에서 env로 해석한다(Android는 composable 기본값이 테마 직접 읽음):

| 프리미티브 | 핵심 이니셜라이저 | 용도 |
|---|---|---|
| `UntangleButton` | `(_ text, systemImage: String? = nil, style: .solid\|.outlined\|.text = .solid, tone: .primary\|.secondary\|.assistive = .primary, size: .large\|.medium\|.small = .large, isEnabled = true, action)` | pill 버튼 — 3축 변형(tone은 Android `Role` 대응 — SwiftUI ButtonRole 혼동 방지 명명). size: Large 56/`button1`·Medium 48/`button2`·Small 40/`subtitle2`(hPad `space6/space5/space4`=24/20/16). 앱이 쓰는 조합만 색 확정(Solid/Primary·Solid/Secondary·Solid/Assistive[+헤어라인]·Text/Assistive), 미사용 조합은 가장 가까운 스펙 폴백 + `// TODO(디자이너 컴포넌트 시트)`(Outlined 전열·Text/Primary·Text/Secondary는 현재 폴백) |
| `UntangleIconButton` | `(systemImage:, style: .solid\|.deep\|.neutral\|.plain = .neutral, size: CGFloat = 40, accessibilityLabel: String? = nil, isEnabled = true, action)` | 원형 아이콘 버튼. Solid(primary.normal+staticWhite — Btn/Send Default 대응)·Deep(primary.dark+staticWhite)·Neutral(background.darkgray+label.strong)·Plain(투명+label.neutral). `isEnabled=false` 시각 스펙(#48): Solid/Deep=`label.disable` 배경+staticWhite 글리프(Send Disable 정합)·Neutral/Plain=글리프만 `label.disable` 뮤트(opacity 페이드 없음). **FAB는 별도 컴포넌트가 아니다** — `UntangleIconButton(style: .solid, size: dimens.fabSize)`(64) + 호출부 `.uShadow(.fab(colors))` glow |
| `UntangleTextField` | `(text: Binding<String>, placeholder = "", textStyle: UntangleTextStyle? = nil, backgroundColor: Color? = nil, shape: AnyShape? = nil, isError = false, isEnabled = true, axis: Axis = .horizontal, focused: FocusState<Bool>.Binding? = nil)` | 완전 hoisted 입력 필드 — text 바인딩·포커스·에러 전부 외부(화면) 소유. nil→env 해석(body2/background.darkgray/pill). placeholder=`label.assistive`(빈값 시 커스텀 오버레이 — 네이티브 placeholder 색 불가 편차)·입력 텍스트=`label.normal`(#48). draft는 소비처 조합물(입력바) 몫 |
| `UntangleBadge` | `(_ text, leadingIcon: Image? = nil, background: Color? = nil, foreground: Color? = nil, textStyle: UntangleTextStyle? = nil)` | 정적 pill 라벨(클릭 불가, hPad 10/vPad 6). nil→env(primary.lighter/primary.dark/**caption2** — #48, 구 caption1). `leadingIcon` = 12pt 선행 글리프 슬롯(#48 — ⚑는 소비 화면에서 `UntangleIcons.flag` 전달). 우선순위 배지는 호출부가 `colors.priority(level).light`/`.strong` + `PriorityLevel.<level>.defaultBadgeLabel`로 조합 |
| `UntangleCheckbox` | `(isChecked: Bool, size: CGFloat? = nil, color: Color? = nil, shape: UntangleCheckboxShape = .circle, onToggle)` | 토글 — **shape 축(#48)**: `.circle`(28 원형·2pt 링↔primary.normal fill)·`.box`(Btn/Checkbox_b 정합 — 라운드5 사각·hairline 스트로크↔fill, 디자인 22pt 는 콜사이트가 size 명시·AI 쪼개기 확정용). 글리프=`UntangleIcons.check`. `color` 지정 시 미완 링+완료 채움을 그 색으로(중요도 인코딩) + cross-fade [#31] |
| `UntangleChip` | `(_ text, style: .primary\|.lavender\|.mint\|.dark\|.neutral = .primary, systemImage: String? = nil, iconTint: Color? = nil, isEnabled = true, action)` | 선택 알약 칩 — Quick-Int 4상태 정합(#48): Neutral=Default(background.basic+label.disable 헤어라인+label.neutral/`label2`, pressed 시 background.gray)·Primary=Active(background.lightViolet+primary.light 헤어라인+primary.normal/`label1`)·`isEnabled=false`=Disable(전 스타일 collapse — 흰 fill·무보더·label.disable 텍스트). metrics: hPad space3(12)/vPad 10·아이콘 20. Lavender·Mint·Dark는 레거시(subtitle2 유지) |
| `UntangleCard` | `(backgroundColor: Color? = nil, borderColor: Color? = nil, leftAccentColor: Color? = nil, contentPadding: EdgeInsets = 20/16, onTap: (()->Void)? = nil, onLongPress: (()->Void)? = nil, @ViewBuilder content)` | 흰 서피스 카드 — **#48 플랫화**: `shapes.card`(20 라운드)·**무섀도·보더 opt-in**(borderColor nil 기본=무보더, non-nil 시 헤어라인)·패딩 20/16(space5/space4) + 옵션 3pt(`dimens.accentStripe`) 좌측 우선순위 스트라이프. 핸들러가 있으면 0.98 press-shrink |
| `UntangleBottomSheet` / `View.untangleBottomSheet` | `UntangleBottomSheet { content }` · `.untangleBottomSheet(isPresented: Binding<Bool>, detents: Set<PresentationDetent>? = nil, onDismiss: (()->Void)? = nil) { content }` | 브랜드 바텀시트(top **30** 라운드[#48 재피닝]·48×6 핸들·흰 표면). detents 기본 `nil` = self-sizing(콘텐츠 자연 높이 — Android wrap-content 미러 [#31 정정]), 명시 시 opt-out. 컨테이너 = 표면만, 모디파이어 = `.sheet` presentation 배선까지(`.presentationCornerRadius(30)` — 수치는 internal `UntangleSheetMetric`, iOS 편차). 표시 상태는 호출부 소유 |
| `UntangleProgressBar` | `(progress: Double, trackColor: Color? = nil, fillColor: Color? = nil)` | 리니어 프로그레스(트랙 높이 `dimens.progressTrack`=**8**[#48]), pill 라운드, 0…1 클램프. nil→env(**background.gray**[#48]/primary.normal) |
| `UntangleSpinner` | `(size: CGFloat = 32, strokeWidth: CGFloat = 3)` [#35] | 무한(indeterminate) 원형 스피너 = `ProgressView(.circular).tint(colors.primary.normal)`. `size`는 `.scaleEffect(size/20)` 환산, `strokeWidth`는 시스템 circular가 미노출 → **best-effort no-op(API parity용)**. 확정형은 `UntangleProgressBar` |
| `UntangleLoadingDots` | `(dotSize: CGFloat = 5, color: Color? = nil)` [#48] | 3도트 순차 상승 로딩 애니(Etc/Loading 실측 — 1200ms 사이클·3pt hop, `TimelineView(.animation)`). nil→env `label.assistive`. AI 응답 대기 등 인라인 로딩 — chat TypingIndicator 의 범용형(소비처 교체는 화면 이슈) |
| `UntangleDialog` / `View.untangleDialog` | `UntangleDialog(title:, text: String? = nil, confirmLabel = "확인", dismissLabel: String? = "취소", destructive = false, onConfirm:, onDismiss:)` · `.untangleDialog(isPresented:, title:, text:, confirmLabel:, dismissLabel:, destructive:, onConfirm:)` | 확인 다이얼로그(제목/본문/버튼 — UntangleButton 조합, destructive=confirm fill 을 priorityHigh.strong 로). 서피스 View + presentation 모디파이어 2분할(SwiftUI self-present 불가 — BottomSheet 관례). **디자인 정본 부재 — 사용자 승인 임의 설계(#48), 디자이너 디자인 도착 시 재정합** |
| `UntangleDialogueChip` | `(_ text)` [#48] | 토스트형 오버레이 메시지 필(Etc/Dialogue 정합 — `background.dim` @50%+staticWhite/body4). backdrop blur 4pt는 미표현 편차. 배치/타이밍은 호출부 소관 |
| `TangleFace` | `(eyesUp: Bool, size: CGFloat = 68)` [#48] | 탱글 마스코트 얼굴(Etc/Tangle 정합 — `Canvas` 프로그래매틱: primary 램프 라디얼 그라디언트+눈 2개, eyesUp=Up/Down 변형). 원형은 호출부 `.clipShape(Circle())`. FAB·빈 상태 소비는 화면 이슈 소관 |
| `UntangleIconCircle` | `(backgroundColor: Color? = nil, contentColor: Color? = nil, size: CGFloat? = nil, @ViewBuilder content)` | 틴트 원형 아이콘 배경("soft spot" — primary/priorityMedium/priorityLow 틴트 계열). nil→env(background.lightViolet/primary.normal/`dimens.iconTile`=48). contentColor가 글리프색으로 주입 |
| `UntangleExpandVisibility` | `(visible: Bool, animateCollapse: Bool = true, @ViewBuilder content)` [#64] | 세로 펼침/접힘 모션 래퍼(Android `AnimatedVisibility`+expand/shrinkVertically 미러) — fade 없는 높이 reveal. `animateCollapse: true`(기본)=양방향(홈 섹션)·`false`=펼칠 때만(카드 하위작업). SwiftUI `.transition(.move(edge:.top))`+`.clipped()`+방향별 `.animation`(`UntangleMotion.expand`/`.collapse` 200/180ms — measure 대비 concurrency-safe 편차)·`reduceMotion` 대응 |

- 모션 modifier(아톰 아님, `UntangleMotion.swift` — iOS 편차 파일): `.uPress()`(0.95 press-shrink·비-버튼 표면)·`.uPressSoft()`(0.98·카드). 버튼/칩/아이콘버튼 라벨은 내부적으로 `PressShrinkButtonStyle`(리플 대체)을 얹는다. 스케일 값 자체는 `UntangleDimens.pressScaleControl/.pressScaleCard`(Android `PRESS_SCALE_*` 미러). **iOS 기본 하이라이트 대신 press-shrink가 Untangle 모션이다.**

## 3. 토큰 하드 규칙 (실코드 접근 표현 — 이대로만)

테마는 `UntangleTheme { }` 래퍼(Android `fun UntangleTheme(content)` 대응)가 **전 토큰을 environment로 하위 트리에 공급**하고, 추가로 `.untangleTextStyle(\.body1)`(ProvideTextStyle 미러 — 무스타일 Text 기본)과 `.tint(colors.primary.normal)`(LocalTextSelectionColors 미러 — 커서/셀렉션)를 얹는다. **light-only** — 다크 분기를 만들지 마라. 소비 View는 필요한 키를 선언하고 읽는다:

```swift
@Environment(\.untangleColors) private var colors        // UntangleColors
@Environment(\.untangleTypography) private var typography // UntangleTypography
@Environment(\.untangleShapes) private var shapes         // UntangleShapes
@Environment(\.untangleDimens) private var dimens         // UntangleDimens
```

- **색**: `colors.<슬롯>` (예: `colors.primary.normal`, `colors.background.gray`, `colors.label.strong`, `colors.border`, `colors.priority(level).strong`). 색은 **2계층**이지만 소비처는 **시맨틱 슬롯만** 본다(원시 스케일 `UntanglePalette`는 `UntangleColors.swift` 파일 내부 `private`). 슬롯(디자이너 Color 시맨틱 레이어 중첩 그룹): 고정색 `staticWhite/staticBlack` · 텍스트/아이콘 `label.{strong/normal/neutral/alternative/assistive/disable}` · 구분선 `line.{light/lighter}` · 표면 `background.{basic/gray/darkgray/lightViolet/dim}` · 브랜드(violet) `primary.{lighter/light/normal/strong/dark}`(기본 액션 = `primary.normal`) · 세컨더리(cyan) `secondary.{lighter/light/normal/strong/dark}` · 우선순위 `priorityHigh/priorityMedium/priorityLow`(또는 `priority(_:)`)`→PriorityColors{light,normal,strong}` · 헤어라인 `border`(@30%) · 스크림 `scrim`(@30%). **raw `Color(hex:)`·`Color(red:...)`·리터럴 hex 절대 금지**(`Color(hex:opacity:)` init은 팔레트 정의 전용·internal). `border`/`scrim`의 알파는 이미 토큰이다 — `.opacity()`로 새 알파를 발명하지 마라. 시스템 시맨틱(`.foregroundStyle(.primary)` 등) 경유도 금지.
- **타이포**: `.untangleTextStyle(\.<슬롯>)` — env의 16슬롯 스케일에서 해석해 폰트+자간(`.tracking`)+행높이(`.lineSpacing`)를 한 번에 적용(Android `style = UntangleTheme.typography.x` 대응). 슬롯: `display1`(화면 헤더 32/Bold)·`title1~3`(24·20·18/SemiBold)·`subtitle1~2`(16·14/SemiBold — 칩 텍스트=`subtitle2`)·`body1~4`(16·14 × Medium·Regular — 기본 본문=`body1`, 입력 필드=`body2`)·`button1~2`(16 SemiBold·Medium, 대형 CTA=`button1`)·`label1~2`(14 Medium·Regular)·`caption1~2`(12 Medium·Regular — 배지/메타=`caption1`). 파라미터로 받은 해석값은 `.untangleTextStyle(style)`(값 오버로드). **raw `.font(.system(size:))`·리터럴 pt·새 `UntangleTextStyle` 창작 금지.** 기존 아톰의 `.font(.system(size: 18, weight:))`는 SF Symbol 아이콘 크기 관례(텍스트 아님) — 텍스트에는 쓰지 마라.
- **쉐이프**: `shapes.<슬롯>` — **Shape "타입" 토큰**(AnyShape, Android CornerBasedShape 대응)이므로 수치가 아니라 쉐이프를 그대로 쓴다: `.background(color, in: shapes.pill)`·`.clipShape(shapes.card)`·`shapes.pill.stroke(...)`. 슬롯(#48 디자이너 Round 스케일 전면 재피닝): `xs(5·신설)/sm(10)/md(12)/lg(15)/card(20)/xl(20)/sheet(top 30 only)/pill(Capsule)`. **raw `RoundedRectangle(cornerRadius: 12)`·`.cornerRadius(n)` 금지.** 완전 원형(`Circle()` — IconButton·Checkbox `.circle`·IconCircle)만 관례 허용. 시트 프레젠테이션 수치(30)는 internal `UntangleSheetMetric`이 담당 — 직접 리터럴 금지.
- **간격/크기**: `dimens.<슬롯>` 우선 — `space1~8`(4pt 그리드: 4/8/12/16/20/24/28/32, `space8`=32 섹션 리듬)·`gutter`(20, 화면 좌우 여백)·`hairline`(1)·`accentStripe`(3)·엘리베이션(`cardElevation`·`popElevation`·`fabElevation`·`sheetElevation` — 명명·값은 Dimens, 그림자 구현은 `UntangleShadow`)·크기(`checkCircle 28`·`fabSize 64`·`sendButton 48`·`iconTile 48`·`avatar 24`·`handleWidth/Height 48×6`·`progressTrack 8`[#48 재피닝, 구 6]). 대응 슬롯이 없는 1회성 미세 패딩(버튼 높이 56/48/40, 칩 vPad 10 등 컴포넌트 스펙 수치)만 리터럴 pt 허용 — 같은 값이 반복되면 dimens 슬롯 승격 후보다.
- **그림자**: `.uShadow(UntangleShadow.cardPrimary(colors))` 식 — **팩토리 함수가 `colors` 인자를 받는다**(색은 시맨틱 토큰 opacity 파생, 리터럴 hex 없음): `cardPrimary/cardSecondary/pop/fab/sheet`. **카드 아톰은 #48 플랫화로 무섀도** — `.untangleCardShadow()`(env 컬러 이중 그림자) 헬퍼는 API 로 남아 있으나 `UntangleCard` 가 더 이상 소비하지 않는다(현 소비처 0). FAB glow는 `.uShadow(.fab(colors))`(호출부에서 얹음 — 프리미티브에 미포함). **raw `.shadow(color:radius:...)` 금지.**
- **모션**: `UntangleMotion.press/.screen/.sheetSpring`(duration 토큰 포함), press-shrink는 `.uPress()`(0.95)/`.uPressSoft()`(0.98·카드) 또는 버튼 라벨엔 `PressShrinkButtonStyle`. **iOS 기본 하이라이트/`.buttonStyle(.borderedProminent)` 대신 press-shrink.**
- **필요한 토큰 슬롯이 없으면 STOP.** 값을 하드코딩해 때우지 말고 `design-token-sync`를 먼저 실행해 토큰을 확장(슬롯 구조 변경은 사용자 확인)한 뒤 복귀하라.

> **정적 네임스페이스/파사드 없음.** 구 `UntangleColor`/`UntangleSpacing`/`UntangleRadius`/enum `UntangleDimens`/구 파사드 `UntangleTheme`(enum)·`UntangleFont`·`PrimaryButtonStyle`은 전부 제거됐다 — env 4키가 유일 소비 경로다. 구→신 치환은 계약 `core-foundation-api.md` §7 매핑 표.

## 4. 구조 규약

- **파라미터 순서**(프리미티브 15종 실코드 정본): ①필수 주 콘텐츠/상태 — 텍스트형은 **첫 unlabeled 인자**(`_ text`), 상태형은 라벨드 바인딩/값(`text: Binding<String>`·`isChecked`·`progress`) → ②기본값 있는 선택 파라미터(`systemImage`·`style`·`tone`·`size`·`shape`·색/쉐이프 오버라이드) → ③`isEnabled: Bool = true`(있으면) → ④**trailing closure를 마지막**(`action: @escaping () -> Void`·`onToggle`·컨테이너의 `@ViewBuilder content`). **테마 유래 기본값은 시그니처에 `nil`로 두고 body에서 env 해석**(Swift 기본 인자는 env 접근 불가 — 계약 §3.7 편차). SwiftUI trailing-closure 관용에 맞춘다.
- **stateless 기본 + 상태 호이스팅**: 상태는 값(`isChecked: Bool`)이나 `Binding`으로 받고 이벤트는 `action`/`onToggle` 클로저로 올린다. 프리미티브는 UI-로컬 상태도 소유하지 않는다(`UntangleTextField`도 완전 hoisted). draft 같은 UI-로컬 상태는 화면 레벨 조합물이 소유(채팅 입력바가 draft를 갖는 패턴). 도메인 상태는 어느 레벨에서도 내부 소유 금지. 예외는 순수 시각 전용 상태(`PressableModifier`의 `isPressed`).
- **variant는 동거 `enum` + `private func …spec(...)`**: `UntangleButtonStyle`/`Tone`/`Size` → `colorSpec(style,tone)`·`sizeSpec(size)`, `UntangleChipStyle` → `spec(style)` 패턴(Android `private fun spec` 미러 — env `colors`를 읽어야 하므로 인스턴스 메서드). Boolean 플래그 증식 금지. 3축 버튼은 **미확정 조합을 가장 가까운 스펙으로 폴백 + `// TODO(디자이너 컴포넌트 시트)`** — 임의 색을 지어내지 마라.
- **doc 주석**: 아톰 상단에 파일 헤더(역할·소유 `core-foundation-engineer`·Android 대응 파일·편차 기록) + 각 public struct 요약(기존 아톰 톤 유지).
- **`#Preview`**: 신규/수정 파일에 named `#Preview`를 동반하고 **`UntangleTheme { }`로 래핑한다**(Compose의 `UntangleTheme { }` 래핑과 동일해진 지점 — 무스타일 Text 기본·tint까지 실앱과 같은 조건). 배경은 `UntangleLightColors.background.gray`(프리뷰 클로저는 env를 못 읽으므로 디폴트 인스턴스 사용). `@State`가 필요한 프리미티브(TextField·Checkbox·BottomSheet)는 파일 스코프 `…PreviewHarness` View로 감싼다(클로저 내 타입 선언 불가). `UntangleGalleryView`가 통합 쇼케이스다.
  ```swift
  #Preview("Xxx") {
      UntangleTheme {
          VStack(spacing: 12) {
              UntangleXxx(...) {}
          }
          .padding(20)
          .frame(maxWidth: .infinity, maxHeight: .infinity)
          .background(UntangleLightColors.background.gray)
      }
  }
  ```
- **가시성**: DesignSystem/UI 프리미티브는 `public struct`(진입점), 내부 구현(`PressShrinkButtonStyle`·`PressableModifier`·`UntangleSheetMetric`·`ColorSpec`/`spec(...)` 계산)은 `internal`/`private`. 피처 화면 전용 컴포넌트는 `internal`(`Presentation/Component/` sibling 파일, #30) 또는 진입 View 파일 내부 `private`.

## 5. 검증

- DesignSystem 프리미티브 추가/수정 → `tuist generate` 후 DesignSystem 스킴 빌드. 피처 화면 컴포넌트 → 해당 피처 스킴 빌드.
- 이후 `build-check` 스킬로 앱 빌드 green을 확인(완료 보고 전 필수). 시각 확인이 필요하면 `verify-screen`.

## 함정

- 색·크기를 "임시로" 하드코딩 — 임시는 없다. 토큰이 없으면 design-token-sync가 선행이다. `Color(hex:)`는 팔레트 정의 전용이다.
- 구 정적 네임스페이스(`UntangleColor.x`·`UntangleSpacing.md` 등) 사용 — 전부 삭제됐다. env 4키(`colors.x`/`dimens.space3` 등)가 유일 경로(치환은 계약 §7 매핑 표).
- 테마 유래 기본값을 시그니처에 직접(`= UntangleColors().primary` 등) — Swift 기본 인자는 env를 못 읽고 테마 주입도 무시된다. `nil` 기본값 + body에서 env 해석이 규약이다.
- 원시 팔레트 단계(`violet500` 등)를 직접 집기 — 팔레트는 `private`다. 시맨틱 슬롯(`colors.primary.normal`)만 소비하라.
- DesignSystem 아톰에 피처/도메인 import — 즉시 위반(leaf 불변). `PriorityLevel` 같은 표현 토큰 enum으로 분리하라(§1).
- `#Preview`를 `UntangleTheme { }` 없이 — env 기본값 덕에 색은 나오지만 기본 텍스트 스타일·tint가 실앱과 달라진다. 래핑이 규약이다.
- 3축 버튼의 미확정 조합에 임의 색 주입 — 폴백 + `TODO`가 규약이다.
- 한 화면 전용 특화물(입력바·배지·챗버블·세그먼트)을 DesignSystem에 올림 — 소비 화면 `private`가 기본, 두 번째 소비자가 나타날 때만 승격(§1).
- 기존 프리미티브 이니셜라이저 시그니처 변경(파라미터 순서/기본값) — 전 피처가 소비하므로 호환성 유지, 변경 필요 시 사용자 확인.
- Android에 없는 새 편차를 만들며 기록 생략 — 플랫폼 제약 편차는 반드시 계약 §3.7과 파일 헤더에 남긴다(형상 1:1 원칙).
