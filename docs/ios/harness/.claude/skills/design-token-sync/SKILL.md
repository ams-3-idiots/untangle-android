---
name: design-token-sync
description: "디자인 소스의 토큰(색·타이포·간격·쉐이프)을 Untangle iOS 정본 토큰 파일로 동기화하는 절차 — '토큰 싱크', 'Figma 변수 적용해줘', '이 팔레트/폰트/색 반영해줘', '디자인 시스템 값 갱신', '브랜드 컬러 바꿔' 요청 시 반드시 이 절차를 사용하라. 후속 작업(값 재조정·추가 토큰 반영·잘못 매핑된 값 정정)에도 반드시 재사용. swiftui-component가 '없는 토큰 슬롯' 때문에 STOP했을 때의 선행 절차이기도 하다. 경계: 토큰을 소비하는 컴포넌트 추가·수정은 swiftui-component, 화면 전체 구현은 design-to-feature — 이 스킬은 DesignSystem 토큰 파일의 값 동기화만 담당한다."
---

# Design Token Sync — 디자인 토큰 동기화 절차 (iOS)

Android `design-token-sync`의 iOS 대응 — **형상 1:1 미러**(TEA-293, 사용자 결정). Android `theme/*.kt`를 `core/DesignSystem/Sources/DesignSystem/Theme/`의 **동명 테마 5파일**이 그대로 미러한다(폴더도 Android `theme`/`component` 패키지 미러 — 프리미티브는 `Component/`, 갤러리만 루트[iOS 편차]): 토큰 = **struct 인스턴스**(data class 대응, 디폴트 값 = 디자이너 매핑), 전달 = **EnvironmentValues 4키**(`\.untangleColors`·`\.untangleTypography`·`\.untangleShapes`·`\.untangleDimens` = CompositionLocal 1:1 대응) + **`UntangleTheme { }` 래퍼**(App 루트/프리뷰 주입). 플랫폼 제약 편차(폰트 등록·lineSpacing 환산 등)는 계약 `core-foundation-api.md` §3.7에 기록돼 있다.

## 0. 정본 편집 대상 — `core/DesignSystem/Sources/DesignSystem/Theme/`

**대원칙: 슬롯 "값"만 갱신한다 — 값 변경 = struct 인스턴스 프로퍼티의 디폴트 1곳.** 슬롯 "구조"(프로퍼티 추가/삭제/리네임)는 반드시 사용자 확인 후 — 전 소비 지점(프리미티브·화면)에 전파되는 public API 변경이다. **미사용으로 보이는 값도 삭제 금지**(디자인 스펙 슬롯이다 — 소비 슬롯이 아직 없는 Cyan 스케일도 팔레트 충실성 위해 유지). **형상 1:1**: Android 정본이 바뀌면 타입·프로퍼티 명명까지 따라간다(임의 iOS식 재설계 금지, 플랫폼 제약만 편차+기록).

| 파일 (Android 대응) | 구조 (실코드) | 편집 규칙 |
|---|---|---|
| `UntangleColors.swift` (`UntangleColors.kt`) | **2계층**: 파일 내부 `private enum UntanglePalette`(디자이너 원시 스케일 — Common 0/100 · Gray/Violet/Cyan/Red/Yellow/Green 각 50~900, 정본="[Design] UX-UI" Figma 변수 정의) → `struct UntangleColors` 시맨틱 슬롯(**디자이너 Color 시맨틱 레이어 중첩 그룹** — `staticWhite/staticBlack`·`label: LabelColors{strong/normal/neutral/alternative/assistive/disable}`·`line: LineColors{light/lighter}`·`background: BackgroundColors{basic/gray/darkgray/lightViolet/dim}`·브랜드 램프 `primary`·`secondary: BrandRamp{lighter/light/normal/strong/dark}`·`priorityHigh/priorityMedium/priorityLow: PriorityColors{light/normal/strong}`·앱 전용 extra `border/scrim`)의 **인스턴스 프로퍼티 디폴트**가 팔레트 참조(Android `UntangleLightColors` initializer 대응) + `let UntangleLightColors = UntangleColors()` + `EnvironmentValues.untangleColors` | 디자이너 스케일 값 변경 → **팔레트 hex(`Color(hex: 0x…)`)만** 갱신. 역할 재지정(예: primary를 Violet600으로) → **슬롯 디폴트의 팔레트 참조만** 변경(값 교체 = 코드 1곳). **리터럴 hex는 팔레트에만** — `UntanglePalette` 밖 `Color(hex:)`는 위반. 반투명(`border`=gray300@30%·`scrim`=gray900@30%)은 `.opacity(…)` + `// rgba(...)` 주석 유지. **light-only — 다크 팔레트를 발명하지 마라.** 시맨틱 매핑 근거는 Android `docs/design/designer-token-mapping-confirmation.md`(디자이너 확인 문서) |
| `UntangleType.swift` (`UntangleType.kt`) | `struct UntangleTextStyle`(Compose TextStyle 브릿지 — `weight`+`size`+고정 `lineHeight`(pt)+`letterSpacingEm`→`tracking`) + `struct UntangleTypography`(**디자이너 명명 16슬롯 인스턴스 프로퍼티**: `display1`·`title1~3`·`subtitle1~2`·`body1~4`·`button1~2`·`label1~2`·`caption1~2`, 디폴트 = Figma 변수 정의) + `let UntangleDefaultTypography` + `EnvironmentValues.untangleTypography` + `.untangleTextStyle(\.슬롯)`(env 해석)/`(style)`(값) 모디파이어 | 슬롯 디폴트의 `weight`/`size`/`lineHeight`/`letterSpacingEm`만 갱신. **환산 주의:** `%lineHeight` → 고정 pt(예 display1 130%×32 → 41.6 → `lineHeight: 42`), `letterSpacing(em)` → 생성자가 `size × em`로 pt 변환(디자이너 em 값을 `letterSpacingEm:`에 그대로 — 음수 가능). 슬롯 구성은 디자이너 스케일과 1:1 고정 — 디자이너가 스타일을 추가/삭제하면 그때 구조 변경(사용자 확인). 적용부의 lineSpacing 환산(`max(0, 목표−자연 행높이)`)은 iOS 편차(§3.7) — 건드리지 마라 |
| `UntangleShapes.swift` (`UntangleShapes.kt`) | `struct UntangleShapes` — **Shape "타입" 토큰**(AnyShape, CornerBasedShape 대응): `sm(8)/md(12)/lg(16)/card(24)/xl(24)` = `RoundedRectangle(.continuous)` · `sheet` = `UnevenRoundedRectangle`(top 32 only) · `pill` = `Capsule()` + `EnvironmentValues.untangleShapes` | radius 값만 갱신(AnyShape 생성부의 수치). `sheet`의 top-only·`pill`의 Capsule 형태 유지. 시트 상단 수치는 internal `UntangleSheetMetric.topRadius`(32)와 짝(`UntangleShapes.sheet`와 `.presentationCornerRadius`가 공유 — iOS 편차) — 둘을 함께 갱신 |
| `UntangleDimens.swift` (`UntangleDimens.kt`) | `struct UntangleDimens`(**Android 명명 그대로**: 4pt 그리드 `space1~8`(4~32)·`gutter 20`·`hairline 1`·`accentStripe 3`·엘리베이션 `cardElevation 2/popElevation 12/fabElevation 10/sheetElevation 16`·크기 `checkCircle 28`·`fabSize 64`·`sendButton 48`·`iconTile 48`·`avatar 24`·`handleWidth/Height 48×6`·`progressTrack 6`) + `static let pressScaleControl 0.95/pressScaleCard 0.98`(Android `PRESS_SCALE_*` 미러) + `EnvironmentValues.untangleDimens` | 값만 갱신, 4pt 그리드 유지. **elevation은 명명·값이 Dimens에**(Android 미러), 그림자 **구현**은 iOS 편차 파일 `UntangleMotion.swift`의 `UntangleShadow` 담당 — 시각을 바꾸려면 양쪽 대조. 새 크기 슬롯 추가는 구조 변경 → 사용자 확인 |
| `UntangleTheme.swift` (`UntangleTheme.kt`) | `struct UntangleTheme<Content>` 래퍼 — 4토큰 environment 주입(CompositionLocalProvider 대응) + `.untangleTextStyle(\.body1)`(ProvideTextStyle 미러) + `.tint(colors.primary.normal)`(LocalTextSelectionColors 미러 — 커서/셀렉션 전역 토큰화). 인자 없이 감싸면 라이트 테마 | 값 동기화 대상 아님(배선 파일). 기본 텍스트 슬롯(body1)·tint 축이 디자인 스펙에서 바뀔 때만 수정. **Android `object UntangleTheme` 정적 게터는 무대응**(SwiftUI 제약, §3.7) — 정적 접근자를 재도입하지 마라 |
| `UntangleMotion.swift` (**iOS 편차 파일** — Android 무대응) | `UntangleMotion`(duration `fast .15/screen .18/sheet .32`·`press/screen/sheetSpring` Animation) + `UntangleShadow` **팩토리**(`cardPrimary/cardSecondary/pop/fab/sheet` — `(_ colors: UntangleColors)` 인자, 색은 시맨틱 opacity 파생) + press-shrink(`PressableModifier`·`PressShrinkButtonStyle`, 스케일은 `UntangleDimens.pressScale*` 참조) | duration·그림자 radius/y/opacity만 갱신. **그림자 색 리터럴 hex 발명 금지**(colors 파생 유지). Android는 `Modifier.shadow(elevation)`·리플이 암묵 제공 — 이 파일 전체가 기록된 편차다(§3.7). 새 편차 요소 추가 시 계약 §3.7에 기록 |
| **폰트 번들** `Resources/Fonts/Pretendard-{Regular,Medium,SemiBold,Bold}.otf` + `UntangleFontRegistrar.swift`(**iOS 편차** — Android 무대응) | Pretendard **정적 4 weight** OTF(Android는 variable font 축 — 편차). `Project.swift`의 `resources: ["Resources/**"]` 글롭이 프레임워크 번들에 넣고, Tuist 합성 접근자 `DesignSystemFontFamily.Pretendard.{regular\|medium\|semiBold\|bold}`가 PostScript 이름(`Pretendard-Regular/-Medium/-SemiBold/-Bold`)으로 노출. `UntangleFontRegistrar.registerFonts()`가 런타임 CoreText 등록(`registerAllCustomFonts()` 래핑, 1회 lazy) | 폰트 교체 = **4 weight OTF 파일 교체** + PostScript 이름/`DesignSystemFontFamily` 접근자 갱신. **정적 폰트라 weight 축 보간 금지** — 각 weight는 자기 파일/이름이어야 한다. 번들 리소스라 App Info.plist `UIAppFonts` 등록 불가(런타임 등록 전제) |

접근 표현은 불변이다: **`@Environment` 4키가 유일 소비 경로**(`@Environment(\.untangleColors) var colors` → `colors.background.gray` 식). 구 정적 네임스페이스(`UntangleColor`/`UntangleSpacing`/`UntangleRadius`/enum `UntangleDimens`)·구 파사드(`UntangleFont`·enum `UntangleTheme`·`PrimaryButtonStyle`)는 전부 삭제됐다 — 재도입 금지. 소비자 쪽 표현을 바꾸는 작업이 아니다.

## 1. 입력별 토큰 추출 절차

**(a) Figma (MCP 연결됨)** — 도구 3종을 이 순서로:
1. `get_variable_defs`(노드 URL/ID) → 정의된 변수/스타일(색·타이포·스페이싱) 일람. **이게 있으면 정본** — 픽셀 추정보다 우선. 색은 원시 스케일(Gray/Violet/…)로 정의돼 있으면 그대로 `UntanglePalette`에 매핑.
2. `get_design_context`(노드) → 실제 사용 값·타이포 상세(size·%lineHeight·letterSpacing em) 보강.
3. `get_screenshot` → 시각 대조용 캡처(적용 후 §4 비교에도 재사용).

**(b) 이미지/PDF/claude.ai/design 목업 스크린샷** — `Read`로 이미지를 직접 보고 추출:
- **role 기반으로 읽는다**: "배경은 무슨 색인가, 본문 텍스트는, 브랜드 강조는" — 픽셀 스포이드가 없으므로 hex는 근사치다. 근사 추출임을 보고에 명시하고, 정확 hex가 중요한 축(브랜드 violet 램프)은 사용자에게 확정값을 요청하라.
- 타이포: 상대 크기·굵기 위계로 스케일을 역산(현 16슬롯 스케일 12/14/16/18/20/24/32 기준 대조, 위계는 weight 시프트 SemiBold/Bold 헤더 vs Medium/Regular 본문).

## 2. 네이밍 매핑 표 (작성 필수 — 적용 전 사용자에게 보여라)

디자인 토큰명은 Untangle 슬롯명과 다르다. role로 매핑한다:

| role 힌트(디자인 소스) | Untangle 프로퍼티 |
|---|---|
| background / surface / canvas | `colors.background.basic`(카드/시트)·`background.gray`(화면)·`background.darkgray`(가라앉은 컨테이너)·`background.lightViolet`(브랜드 틴트)·`staticWhite`(유색 배경 위 글리프) |
| text-primary / text-secondary / disabled | `colors.label.{strong/normal/neutral/alternative/assistive/disable}` |
| brand / primary 램프 (violet) | `colors.primary.{lighter/light/normal/strong/dark}`(기본 액션 = `.normal` V400) |
| secondary / accent 계열(아이콘 서클 틴트) | `colors.secondary.{lighter/light/normal/strong/dark}`(Cyan) · 아이콘 서클 틴트는 `primary`/`priorityMedium`/`priorityLow` 계열 재사용 |
| highlight / emphasis / error | `colors.priorityMedium.normal`(옐로우 강조)·`staticBlack`/`label.normal`(다크 슬랩)·`priorityHigh.strong`(위험) |
| divider / outline / overlay | `colors.line.light/lighter`(구분선)·`border`(@30% 헤어라인)·`label.assistive`(강한 테두리)·`scrim`(바텀시트 @30%) |
| priority/severity 색 세트 | `colors.priorityHigh/priorityMedium/priorityLow` (또는 `colors.priority(level)`) = `PriorityColors{light,normal,strong}` · 체크박스 링/채움 = `label.disable`/`primary.normal` |
| radius-s/m/l / full | `shapes.sm/md/lg/card/xl/sheet/pill`(Shape 타입 토큰 — 수치는 생성부) |
| spacing 스케일 / 화면 마진 | `dimens.space1~8` / `dimens.gutter` |
| elevation | `dimens.cardElevation/popElevation/fabElevation/sheetElevation`(+시각은 UntangleShadow) |
| type scale (size·%lineHeight·letterSpacing) | `typography.<16슬롯>`(size + 고정 lineHeight + letterSpacingEm) |

매핑 표 템플릿(그대로 채워라):

| 디자인 토큰(소스) | 소스 값 | → Untangle 프로퍼티 | 현재 값 | 판정 |
|---|---|---|---|---|
| 예: `color/Gray-50` | `#F9F9FB` | `UntanglePalette.gray50` | `0xF9F9FB` | 동일 — 변경 없음 |
| 예: `color/brand` (역할) | Violet-600 | `UntangleColors.primary.normal` 디폴트 | `= violet400` | 역할 재지정 — 참조만 변경 |
| 예: `type/display1` | 32 / 130% / -2% | `UntangleTypography.display1` 디폴트 | `32/42/-0.02` | 값 갱신 |
| 예: `color/info-badge` | `#...` | **대응 슬롯 없음** | — | **구조 변경 — 사용자 확인 대기** |

## 3. 적용

- 매핑 표에서 "값 갱신/역할 재지정" 행만, **정본 파일의 해당 지점만** diff 최소로 수정한다. 색 값 변경은 `UntanglePalette` hex 1곳, 역할 재지정은 `UntangleColors` 슬롯 디폴트의 팔레트 참조 1곳 — 소비처(env 경유)는 churn 0. 컴포넌트/화면 파일은 건드리지 않는다(거기서 하드코딩 발견 시 swiftui-component 규약 위반으로 별도 보고만).
- **디자이너 확인 항목**은 임의로 값을 지어내지 말고 Android `docs/design/designer-token-mapping-confirmation.md` 방식으로 처리한다 — #96(Android #96/PR #104)에서 구 확인 대기 매핑은 **해소**됐다: `peach` 은퇴(액센트는 `priorityMedium` Yellow 로 흡수), `danger`→`priorityHigh.strong`(뮤트 Red500 #C75D5D), Priority/Low = Green, 기본 액션 = `primary.normal`(V400). 남은 디자이너 확인 질문은 Android 매핑 문서가 소유하며 iOS 는 중복하지 않는다. 구조(2계층 + struct 디폴트)가 값 변동을 흡수하므로 디자이너 확정 시 팔레트/참조 1곳만 교체하면 된다.
- "대응 슬롯 없음" 행은 임의로 프로퍼티를 추가하지 말고 **사용자 확인 후** 추가(추가 시 팔레트 단계 + 슬롯 디폴트 참조까지 세트로 — Android 정본과 명명 일치 확인).
- 삭제는 하지 않는다 — 소스에 없는 기존 토큰/스케일도 유지.

## 4. 검증 → 보고

- `tuist generate` 후 DesignSystem 스킴 빌드 → `build-check` 스킬로 앱 빌드 green(완료 보고 전 필수). 폰트 번들 교체 시 `UntangleFontRegistrar.registerFonts()` 등록 경로가 새 PostScript 이름과 일치하는지 확인.
- 색·타이포 변경이 화면 인상을 바꾸므로 **가급적 `verify-screen`으로 시뮬레이터 캡처를 떠서** 디자인 소스(§1의 스크린샷/이미지)와 시각 대조한다(빠른 대조는 `UntangleTheme { UntangleGalleryView() }` 프리뷰로도 가능). 보고는 §2 매핑 표에 "적용됨/보류(확인 대기)/변경 없음" 상태를 채워 제출.

## 함정

- Figma 변수가 있는데 스크린샷에서 눈대중 추출 — `get_variable_defs`가 항상 우선.
- 리터럴 hex를 팔레트 밖에 — `Color(hex:)`는 `UntanglePalette` 정의 전용이다. 슬롯 디폴트·그림자·컴포넌트의 raw hex는 위반.
- 다크 스킴/동적 컬러 추가 — Untangle은 의도적 light-only(`staticBlack`/`background.dim` 만 다크 표면). 요구가 오면 구조 변경으로 사용자 확인.
- 반투명 값을 불투명 hex로 뭉개기 — `border`·`scrim`은 알파가 스펙이다(`.opacity()` + rgba 주석 유지).
- `UntangleShadow` 색을 리터럴로 발명 — 그림자색은 팩토리의 `colors` 파생이다(리터럴 hex 없음).
- 폰트를 variable-font로 되돌려 weight 축 보간 시도 — iOS는 **정적 4 weight**가 기록된 편차다(§3.7). 각 weight는 자기 OTF/PostScript 이름.
- **형상 1:1 위반** — 구 정적 네임스페이스/파사드/별칭 재도입, Android에 없는 iOS식 토큰 구조 창작, `object UntangleTheme` 정적 게터 흉내 전부 금지. 플랫폼 제약으로 Android 형상을 못 따르면 **반드시 계약 §3.7에 편차를 기록**하고 진행.
- 토큰 파일에 도메인 결합 추가 — `PriorityLevel`은 순수 디자인 토큰이다. `feature.*`/도메인 import가 생기면 위반(leaf 불변).
