---
name: compose-component
description: "Untangle에 Composable 1개를 추가·수정하는 규약의 정본 — 버튼/카드/칩/배지/시트/리스트아이템/다이얼로그 등 'UI 컴포넌트 만들어/고쳐', '이 버튼 추가', 'variant 추가', '아톰 승격' 요청 시 반드시 이 규약을 따르라. 후속 작업(스타일 수정·파라미터 추가·재사용 승격·Preview 추가)에도 반드시 재사용. 경계: 화면 전체(스크린+MVI+데이터) 구현은 feature-module-scaffold, 화면 시각 확인은 verify-screen — 이 스킬은 '컴포저블 하나를 올바른 위치에 올바른 토큰으로' 만드는 규약만 담당한다."
---

# Compose Component — Composable 추가 규약

새 Composable 하나를 만들기 전에 이 규약을 통과시켜라. 골든 예제: 아톰은 `core/designsystem/src/main/kotlin/com/untangle/core/designsystem/component/`의 범용 프리미티브 11종, 화면 컴포저블은 `feature/todo/.../presentation/TodoScreen.kt`.

**아토믹 원칙(TEA-293 재구조화)**: designsystem에는 화면에서 역산된 특화물이 아니라 **정말 기본(atomic) 컴포넌트만** 둔다. 특화 조합물(채팅 입력바·우선순위 배지 등)은 소비 화면의 `presentation/component/` 서브패키지에 `internal`로(작으면 Screen 파일 내부) 조합한다(예: ChatScreen의 `ChatInputBar` = TextField+IconButton, chat 확정 카드의 중요도 배지 = `UntangleBadge`+core:ui `colors.priority(importance)` — 구 예시였던 TodoScreen `PriorityBadge`는 #99 circle 전환·#138 우선순위 UI 은퇴로 사라졌다).

## 1. 배치 결정 (먼저 답하라: 누가 쓰는가?)

| 판정 | 위치 |
|---|---|
| 여러 피처가 쓰는 **stateless 디자인 아톰** | `core/designsystem/component/` (도메인·상태를 모름) |
| 여러 피처가 쓰는 **stateful 컴포넌트**(도메인-free) | `core:ui` (현재 4종 + picker chips, 정본 정합 #98: `UntangleInputBar`(TF/Aichat 상태·Send, `autoFocus` 옵션 #138)·`UntangleCheckRow`·`UntangleEmptyState`(탱글 마스코트 `TangleFace`)·`UntangleLoadingState`(`UntangleLoadingDots` 조합) + `AttributePicker.kt`의 `EstimatePickerChip`·`AttributeDropdownMenu<T>`·`PickerOption<T>`(도메인-free — `Int?` 기반; **`PriorityPickerChip`은 #138에서 삭제** — 우선순위 UI 제품 은퇴) @ `core/ui/.../component/`, TEA-326·#77·#84·#98·#138) |
| **한 화면 전용** | 그 피처 `presentation/component/` 서브패키지의 **`internal` sibling 파일**(작으면 Screen 파일 내부) — 파일이 커지면 논리 그룹으로 분리(계약 §4-C, [TEA-246 · #75]). 별도 모듈 아님·Route만 public |

- 정본 규칙(module-dependency-contract §3): **2개 이상 피처가 쓰면 core, 한 피처만 쓰면 그 피처.** 예단 승격 금지 — 두 번째 소비자가 나타날 때 designsystem/core:ui로 올린다.
- **core:designsystem·core:ui 둘 다 도메인 타입을 import하지 않는다**(designsystem은 의존 0, core:ui는 feature를 의존할 수 없고 공유 도메인 버킷도 없다 — 계약 §1.5). 도메인 결합이 필요하면 designsystem엔 **순수 색 슬롯만**(`priorityHigh/Medium/Low` = `PriorityColors` 트리플) 두고, 도메인 enum→슬롯 매핑은 **그 enum을 소유한 피처**의 `presentation/component/PriorityColorMapping.kt`가 `internal` 확장 + **명시 `when`** 으로 소유한다(ordinal 인덱싱 금지 — enum 선언 순서가 바뀌면 조용히 틀린 색이 된다). todo·chat이 각자 한 벌씩 갖는 것이 정상이다.

## 2. 기존 아톰 재사용 우선 — 범용 프리미티브 17종 인벤토리 (실코드 시그니처, TEA-293 아토믹 재구조화 → #97 정본 정합)

새로 만들기 전에 이 표에서 조합 가능한지 먼저 확인하라. **아이콘은 `UntangleIcons.<name>`(커스텀 26종, `icon/UntangleIcons.kt` — Figma [Icon] 31:1011 정본, #97)이 정본** — 신규 코드에서 Material Icons 사용 금지(피처 잔존분은 #99/#100에서 교체).

| 아톰 | 핵심 시그니처 | 용도 |
|---|---|---|
| `UntangleButton` | `(text, onClick, modifier, style: Solid|Outlined|Text = Solid, role: Primary|Secondary|Assistive = Primary, size: Large|Medium|Small = Large, leadingIcon: ImageVector? = null, enabled = true)` | pill 버튼 — 3축 변형. size: Large 56/button1 · Medium 48/button2 · Small 40/subtitle2. 구현 spec은 사용 조합만(Solid/Primary·Solid/Assistive[+헤어라인]·Solid/Secondary·Text/Assistive), 미사용 조합은 폴백+`TODO(디자이너 컴포넌트 시트)`. **디자인 시트의 Btn/Box(Tiny/Small — 흰 박스형)는 별도 패밀리로 #99 소비처와 함께 도입 예정(#97 사용자 결정)** |
| `UntangleIconButton` | `(icon, onClick, modifier, contentDescription = null, style: UntangleIconButtonStyle = Neutral, size = 40.dp, enabled = true)` | 원형 아이콘 버튼. Solid(primary.normal+staticWhite)·Deep(primary.dark+staticWhite, send류)·Neutral(background.darkgray+label.strong)·Plain(투명). `enabled=false` 시각 스펙(#97): Solid/Deep=label.disable 배경+staticWhite 글리프(Send Disable 정합)·Neutral/Plain=글리프 뮤트. **FAB는 별도 컴포넌트가 아니라 Solid + `dimens.fabSize` + 호출부 글로우 섀도 modifier 사례**(TodoScreen 참고; 새 디자인의 FAB=탱글 마스코트는 `TangleFace` 조합 — #99) |
| `UntangleTextField` | `(value, onValueChange, modifier, placeholder = "", textStyle = typography.body2, shape = shapes.pill, backgroundColor = colors.background.darkgray, keyboardOptions, keyboardActions, singleLine = true, enabled = true, focusRequester: FocusRequester? = null)` | 완전 hoisted 단일행 입력 필드(draft 상태는 소비처 소유). placeholder=label.assistive·입력 텍스트=label.normal(#97). `focusRequester`(#138)는 호출부가 포커스를 잡기 위한 옵션 seam(기본 `null` — 기존 호출부 불변). TF 3종 컨테이너(Aichat pill+보더/Memo 12박스/Taskplus 언더라인)는 #98 조합 소관 |
| `UntangleBadge` | `(text, modifier, backgroundColor = colors.primary.lighter, contentColor = colors.primary.dark, textStyle = typography.caption2, leadingIcon: ImageVector? = null)` | 정적 pill 라벨(+선행 아이콘 12dp 슬롯, #97 — ⚑는 소비 화면에서 `UntangleIcons.Flag` 전달). 중요도 배지(High/Medium/Low)는 피처가 **자기** `internal` 확장 `colors.priority(importance)`(`.light` 배경+`.strong` 글자)+자기 라벨 리소스로 조합한다 — 아톰은 색·문구를 받기만 하고 중요도라는 개념을 모른다(#138 이후 소비처는 feature:chat 확정 카드뿐) |
| `UntangleChip` | `(text, onClick, modifier, style: UntangleChipStyle = Primary, leadingIcon = null, iconTint = null, enabled = true)` | 선택/답변 칩 — Quick-Int 4상태 정합(#97): Neutral=Default(흰 bg+label.disable 보더+label.neutral/label2, pressed 시 background.gray)·Primary=Active(background.lightViolet+primary.light 보더+primary.normal/label1)·`enabled=false`=Disable(보더 없음+label.disable 텍스트). Lavender·Mint·Dark는 레거시(소비처 0) |
| `UntangleCheckbox` | `(checked, onToggle, modifier, size = dimens.checkCircle, color: Color? = null, shape: UntangleCheckboxShape = Circle)` | 토글 — **shape 축(#97)**: Circle(28dp 원형, label.disable 2dp 링 ↔ primary.normal fill)·Box(Checkbox_b 정합 — shapes.xs(5dp) 사각·1px 스트로크 ↔ primary.normal fill, AI 쪼개기 확정용·22dp 호출). 글리프=`UntangleIcons.Check`. `color`는 링·fill을 함께 물들이는 **범용 틴트 seam**(기본 `null`=중립 슬롯) — 구 소비처였던 feature:todo 중요도 인코딩(TEA-295 §4-C)은 #138 우선순위 UI 은퇴로 사라져 현재 실호출부 0, seam은 유지 |
| `UntangleCard` | `(modifier, onClick?, onLongClick?, shape = shapes.card, backgroundColor = colors.background.basic, borderColor: Color? = null, leftAccentColor: Color? = null, contentPadding, content: ColumnScope.() -> Unit)` | 흰 서피스 카드 — #97 플랫화: radius 20(`shapes.card`)·**섀도 없음·보더 opt-in**(기본 null, Gray50 배경 위 플랫)·패딩 20/16 + 옵션 3dp 좌측 스트라이프 |
| `UntangleBottomSheet` | `(onDismissRequest, modifier, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), content: ColumnScope.() -> Unit)` | 테마드 ModalBottomSheet(30dp 상단 코너[#97 재피닝]·48×6 핸들·**명시 `containerColor`/`scrimColor` 전달** — bare MaterialTheme이라 필수). 기본 `skipPartiallyExpanded=true`(TEA-295 §4-C). 호출부에 `@OptIn(ExperimentalMaterial3Api::class)` 필요 |
| `UntangleProgressBar` | `(progress: Float, modifier, trackColor = colors.background.gray, fillColor = colors.primary.normal)` | 8dp(`dimens.progressTrack`, #97) 리니어 프로그레스, pill 라운드, 0f..1f coerce |
| `UntangleSpinner` | `(modifier, color = colors.primary.normal, size = 32.dp, strokeWidth = 3.dp)` | 무한 원형 스피너(M3 `CircularProgressIndicator` 테마 래퍼, track 투명) — `UntangleProgressBar`의 무한형 짝. (#98로 `UntangleLoadingState`가 `UntangleLoadingDots`로 전환 — 현재 소비처 0, 아톰 존치) |
| `UntangleLoadingDots` | `(modifier, color = colors.label.assistive, dotSize = 5.dp)` | 3도트 순차 상승 로딩 애니(Etc/Loading 4프레임 실측, #97) — AI 응답 대기 등 인라인 로딩. core:ui `UntangleLoadingState`가 소비(#98); chat TypingIndicator 교체는 #100 |
| `UntangleDialog` | `(title, onConfirm, onDismissRequest, modifier, text? = null, confirmLabel = "확인", dismissLabel? = "취소", destructive = false)` | 확인 다이얼로그(제목/본문/버튼 — UntangleButton 조합, destructive=확정 버튼 danger 틴트). **디자인 정본 부재 — 사용자 승인 임의 설계(#97), 디자이너 디자인 도착 시 재정합** |
| `UntangleDialogueChip` | `(text, modifier)` | 토스트형 오버레이 메시지 필(Etc/Dialogue 183:12669 정합 — dim 50% bg+staticWhite/body4). backdrop blur 4dp는 미표현 편차 |
| `UntangleIconCircle` | `(modifier, backgroundColor = colors.background.lightViolet, contentColor = colors.primary.normal, size = dimens.iconTile, content)` | 48dp 틴트 원형 아이콘 배경("soft spot" — 다른 계열은 `priorityMedium`/`priorityLow`의 `light`+`strong` 틴트) |
| `TangleFace` | `(eyesUp: Boolean, modifier, size = 68.dp)` | 탱글 마스코트 얼굴(Etc/Tangle 정합 — Canvas 프로그래매틱: primary 램프 라디얼 그라디언트+눈 2개, Eye=Up/Down 변형, #97). FAB·빈 상태 소비는 #99/#100 |
| `UntangleBottomBar` / `UntangleBottomBarItem` / `UntangleBottomBarTangleItem` | `UntangleBottomBar(modifier, content: RowScope.() -> Unit)` · `RowScope.UntangleBottomBarItem(selected, onClick, icon: ImageVector, label: String, modifier)` · `RowScope.UntangleBottomBarTangleItem(label, onClick, modifier)` | 하단 바(Bar/Nav Android — M3 `NavigationBar` 래퍼: background.basic 배경 + 위 hairline, 항목 label.strong · 표시기 line.normal · 라벨 caption1). NIA `NiaNavigationBar`처럼 슬롯 API라 라우트를 모른다 — 탭 목록은 app `navigation/TopLevelNavItem`. 탭 아이콘은 24로 맞춘다. 탱글 항목은 채팅 같은 동작 버튼(Button 역할, 선택 없음, 24 레이아웃에 32로 넘쳐 그림)이고, testTag는 `modifier`로 넘기면 시맨틱 정리보다 바깥에 붙어 남는다(#521) |
| `UntangleSnackbar` | `(data: SnackbarData, modifier)` | `SnackbarHost`의 `snackbar` 슬롯용 흰 pill(Etc/Dialogue — popElevation 그림자, 메시지 body3 + 선택 동작 subtitle2/primary.strong). 바깥 여백은 호스트를 두는 쪽이 정한다(#521) |
| `pressScale` / `pressScaleClickable` | `Modifier.pressScale(pressedScale = 0.95f, enabled, onClick?, onLongClick?)` · `Modifier.pressScaleClickable(onClick, pressedScale = 0.95f, enabled = true, role = Role.Button)` | press-shrink 모션 modifier(아톰 아님). 컨트롤 0.95(`PRESS_SCALE_CONTROL`)·카드 0.98(`PRESS_SCALE_CARD`). **ripple 대신 이걸 쓴다**(pressScaleClickable이 indication=null로 억제) |

## 3. 토큰 하드 규칙 (실코드 접근 표현 — 이대로만)

테마는 `UntangleTheme(content)` 함수 + 동명 object 접근자다(**bare MaterialTheme + 전 토큰 CompositionLocal 직행**, BBANGZIP 패턴 — `theme/UntangleTheme.kt`). **light-only** — 다크 분기를 만들지 마라.

- **색**: `UntangleTheme.colors.<그룹>.<슬롯>` (예: `.primary.normal`, `.background.gray`, `.label.strong`, `.border`, `.priorityHigh.strong`(도메인 enum 경유는 core:ui 확장 `.priority(importance).strong`) — #96 중첩 시맨틱 그룹: `staticWhite/staticBlack`·`label`·`line`·`background`·`primary/secondary` 램프·`priorityHigh/Medium/Low`·extra `border/scrim`). `LocalUntangleColors` 기반 커스텀 팔레트다. **raw `Color(0xFF...)` 절대 금지.** `MaterialTheme.colorScheme.*`도 금지 — MaterialTheme은 bare(스톡 기본값)라 브랜드값이 없다. M3-native 위젯을 쓰면 호출부에서 명시 색을 전달하라(`UntangleBottomSheet`의 `containerColor`/`scrimColor` 참고).
- **타이포**: `UntangleTheme.typography.<슬롯>` — 디자이너 명명 16슬롯 커스텀 `UntangleTypography`(`LocalUntangleTypography`, **Pretendard 가변 폰트 번들**): `display1`(화면 헤더 32/700)·`title1~3`(24·20·18/600)·`subtitle1~2`(16·14/600 — 칩 텍스트=subtitle2)·`body1~4`(16·14 × 500·400 — 기본 본문=body1, 입력 필드=body2)·`button1~2`(16/600·500, 대형 CTA=button1)·`label1~2`(14/500·400)·`caption1~2`(12/500·400 — 배지/메타=caption1). `UntangleType.kt` 슬롯 주석이 정본. 새 `TextStyle`/raw `.sp` 창작 금지. 슬롯 `.copy(...)` 인라인 오버라이드는 디자인 스펙이 명시한 예외에서만.
- **쉐이프**: `UntangleTheme.shapes.<xs|sm|md|lg|card|xl|sheet|pill>` — #97에서 디자이너 Round 스케일로 전면 재피닝(xs5·sm10·md12·lg15·card20·xl20·sheet30 top-only·pill). raw `RoundedCornerShape(n.dp)` 금지. 완전 원형(`UntangleIconButton`·`UntangleCheckbox`·아이콘 서클)만 `CircleShape` 관례 허용.
- **간격/크기**: `UntangleTheme.dimens.<슬롯>` 우선 — `space1~8`(4dp 그리드, space8=32 섹션 리듬)·`gutter`(20)·`hairline`·`accentStripe`·엘리베이션(`cardElevation`·`popElevation`·`sheetElevation`)·크기(`checkCircle 28`·`fabSize 64`·`sendButton 48`·`iconTile 48`·`avatar`·`handleWidth/Height 48×6`·`progressTrack 6`). 대응 슬롯이 없는 1회성 미세 패딩만 리터럴 `.dp` 허용(골든 예제 관례) — 같은 값이 반복되면 dimens 슬롯 승격 후보다.
- **필요한 토큰 슬롯이 없으면 STOP.** 값을 하드코딩해 때우지 말고 `core:designsystem`의 `theme/Untangle*.kt` 토큰 파일에 슬롯을 먼저 추가(슬롯 구조 변경은 사용자 확인)한 뒤 복귀하라.

## 4. 구조 규약

- **파라미터 순서**(프리미티브 10종 전부 이 순서): ①필수 콘텐츠/상태(`text`·`checked`·`value`) → ②필수 콜백(`onClick`·`onToggle`·`onValueChange`·`onDismissRequest`) → ③`modifier: Modifier = Modifier` → ④기본값 있는 선택 파라미터(`style`·`role`·`size`·`leadingIcon`·색/쉐이프 오버라이드) → ⑤`enabled: Boolean = true` → ⑥trailing `content` 슬롯 람다(`ColumnScope.() -> Unit`).
- **stateless 기본 + hoisting**: 상태는 파라미터로 받고 이벤트는 `on...` 콜백으로 올린다. designsystem 프리미티브는 UI-로컬 상태도 소유하지 않는다(TextField도 완전 hoisted) — draft 같은 UI-로컬 상태는 화면 레벨 조합물이 소유(ChatScreen의 private `ChatInputBar`가 `rememberSaveable` draft를 갖는 패턴). 도메인 상태는 어느 레벨에서도 내부 소유 금지.
- **variant는 enum + private spec 함수**: `UntanglePillButtonStyle` → `private fun ...spec(c: UntangleColors)` 패턴(UntanglePillButton.kt·UntangleChip.kt). Boolean 플래그 증식 금지.
- **KDoc**: 아톰에는 DESIGN-SPEC § 참조 + 파라미터 의도를 한 문단으로(기존 아톰 톤 유지).
- **@Preview**: `private` + `UntangleTheme` 래핑으로 동반한다(designsystem CLAUDE.md "Preview 동반 권장"; tooling-preview는 compose convention이 이미 주입 — 의존 추가 불필요). 단 기존 아톰엔 Preview가 없다 — 신규/수정 파일에만 추가하고 일괄 소급 금지.
  ```kotlin
  @Preview(showBackground = true)
  @Composable
  private fun UntangleXxxPreview() {
      UntangleTheme { UntangleXxx(...) }
  }
  ```
- **가시성**: 피처 내 컴포저블은 `internal`(Screen)·`private`(화면 전용). designsystem 아톰은 public이되 표면적 최소.

## 5. 검증

```bash
./gradlew :core:designsystem:compileDevDebugKotlin   # 아톰 추가/수정 시
./gradlew :feature:<name>:compileDevDebugKotlin      # 피처 화면 컴포저블 시
```

이후 `gradle-build-check` 절차대로 `:app:assembleDevDebug`·`:app:assembleProdRelease`까지(완료 보고 전 필수). 시각 확인이 필요하면 `verify-screen`.

## 함정

- 색을 "임시로" 하드코딩 — 임시는 없다. 토큰이 없으면 토큰 추가가 선행이다.
- designsystem 아톰에 `feature.*`/도메인 import — 즉시 위반. 토큰 enum으로 분리하라(§1).
- Material ripple 복원(`clickable` 기본 indication) — Untangle 모션은 press-shrink다. `pressScaleClickable`을 써라.
- 한 화면 전용 컴포저블을 `core`로 승격하거나 별도 **모듈**로 분리 — 같은 피처 `presentation/component/`의 `internal` sibling 파일이 기본(계약 §4-C). `public` 노출 금지(Route만 public).
- 기존 아톰 시그니처 변경(파라미터 순서/기본값) — 전 피처가 소비하므로 호환성 유지, 변경 필요 시 사용자 확인.
