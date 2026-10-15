---
name: compose-component
description: "Untangle에 Composable 1개를 추가·수정하는 규약의 정본 — 버튼/카드/칩/배지/시트/리스트아이템/다이얼로그 등 'UI 컴포넌트 만들어/고쳐', '이 버튼 추가', 'variant 추가', '아톰 승격' 요청 시 반드시 이 규약을 따르라. 후속 작업(스타일 수정·파라미터 추가·재사용 승격·Preview 추가)에도 반드시 재사용. 경계: 화면 전체(스크린+MVI+데이터) 구현은 feature-module-scaffold, 화면 시각 확인은 verify-screen — 이 스킬은 '컴포저블 하나를 올바른 위치에 올바른 토큰으로' 만드는 규약만 담당한다."
---

# Compose Component — Composable 추가 규약

새 Composable 하나를 만들기 전에 이 규약을 통과시켜라. 견본은 코드에서 찾는다: 아톰은 `core/designsystem/src/main/kotlin/com/untangle/core/designsystem/component/`, 공유 stateful 컴포넌트는 `core/ui/src/main/kotlin/com/untangle/core/ui/component/`, 화면 컴포저블은 각 피처의 `presentation/`(`*Screen.kt`와 `component/`).

**아토믹 원칙**: designsystem에는 화면에서 역산된 특화물이 아니라 **정말 기본(atomic) 컴포넌트만** 둔다. 특화 조합물은 소비 화면의 `presentation/component/` 서브패키지에 `internal`로(작으면 Screen 파일 내부) 아톰을 조합해 만든다.

## 1. 배치 결정 (먼저 답하라: 누가 쓰는가?)

| 판정 | 위치 |
|---|---|
| 여러 피처가 쓰는 **stateless 디자인 아톰** | `core/designsystem/component/` (도메인·상태를 모름) |
| 여러 피처가 쓰는 **stateful 컴포넌트**(도메인-free) | `core:ui` (`core/ui/.../component/`) |
| **한 화면 전용** | 그 피처 `presentation/component/` 서브패키지의 **`internal` sibling 파일**(작으면 Screen 파일 내부) — 파일이 커지면 논리 그룹으로 분리(계약 §4-C). 별도 모듈 아님·Route·entry 함수만 public |

- 정본 규칙(module-dependency-contract §3): **2개 이상 피처가 쓰면 core, 한 피처만 쓰면 그 피처.** 예단 승격 금지 — 두 번째 소비자가 나타날 때 designsystem/core:ui로 올린다.
- **core:designsystem·core:ui 둘 다 도메인 타입을 import하지 않는다**(designsystem은 의존 0, core:ui는 feature를 의존할 수 없고 공유 도메인 버킷도 없다 — 계약 §1.5). 도메인 결합이 필요하면 core엔 **순수 색 슬롯 같은 원시값만** 두고, 도메인 enum→슬롯(색·문구) 매핑은 **그 enum을 소유한 피처**의 `presentation/component/`가 `internal` 확장 + **명시 `when`** 으로 소유한다(ordinal 인덱싱 금지 — enum 선언 순서가 바뀌면 조용히 틀린 색이 된다). 피처마다 자기 enum의 매핑을 한 벌씩 갖는 것이 정상이다.

## 2. 기존 컴포넌트 재사용 우선

새로 만들기 전에 조합 가능한 기존 컴포넌트가 있는지 먼저 찾는다. 인벤토리를 이 스킬에 복사해 두지 않는다 — 정본은 코드다.

- 파일 목록: `ls core/designsystem/src/main/kotlin/com/untangle/core/designsystem/component core/ui/src/main/kotlin/com/untangle/core/ui/component`
- 컴포저블 이름: `grep -rn -E '^(internal )?fun (RowScope\.)?[A-Z]' core/designsystem/src/main/kotlin/com/untangle/core/designsystem/component core/ui/src/main/kotlin/com/untangle/core/ui/component`
- 시그니처·변형 축·상태별 시각 스펙은 그 파일의 선언과 KDoc이 정본이고, 모듈 수준 제약은 `core/designsystem/CLAUDE.md`·`core/ui/CLAUDE.md`다.
- 기존 사용례: `grep -rn '<컴포넌트명>(' feature core app --include='*.kt'`
- **아이콘은 `UntangleIcons.<name>`(`core/designsystem/.../icon/UntangleIcons.kt`)이 정본**이다. 신규 코드에서 Material Icons를 쓰지 않는다.

## 3. 토큰 하드 규칙 (접근 표현 — 이대로만)

테마는 `UntangleTheme(content)` 함수 + 동명 object 접근자다(**bare MaterialTheme + 전 토큰 CompositionLocal 직행** — `theme/UntangleTheme.kt`). **light-only** — 다크 분기를 만들지 마라.

- **색**: `UntangleTheme.colors.<그룹>.<슬롯>` — 슬롯 목록은 `theme/UntangleColors.kt`. `LocalUntangleColors` 기반 커스텀 팔레트다. **raw `Color(0xFF...)` 절대 금지.** `MaterialTheme.colorScheme.*`도 금지 — MaterialTheme은 bare(스톡 기본값)라 브랜드값이 없다. M3-native 위젯을 쓰면 호출부에서 명시 색을 전달하라(근거: `core/designsystem/CLAUDE.md`).
- **타이포**: `UntangleTheme.typography.<슬롯>` — 디자이너 명명 슬롯의 커스텀 `UntangleTypography`(`LocalUntangleTypography`). 슬롯 정의와 용도는 `theme/UntangleType.kt`가 정본이다. 새 `TextStyle`/raw `.sp` 창작 금지. 슬롯 `.copy(...)` 인라인 오버라이드는 디자인 스펙이 명시한 예외에서만(크기 스냅 규칙: `core/designsystem/CLAUDE.md`).
- **쉐이프**: `UntangleTheme.shapes.<슬롯>` — 슬롯은 `theme/UntangleShapes.kt`. raw `RoundedCornerShape(n.dp)` 금지. 완전 원형(원형 아이콘 버튼·체크박스·아이콘 서클)만 `CircleShape` 관례 허용. 예외 범위: `core/designsystem/CLAUDE.md`.
- **간격/크기**: `UntangleTheme.dimens.<슬롯>` — 슬롯은 `theme/UntangleDimens.kt`. scale 밖 값·크기 변형 토큰·한 컴포넌트 전용 치수의 규칙은 `core/designsystem/CLAUDE.md`의 "관례"가 정본이다. 한 컴포넌트만 쓰는 치수는 dimens가 아니라 그 컴포넌트 파일의 private 상수다.
- **필요한 토큰 슬롯이 없으면 STOP.** 값을 하드코딩해 때우지 말고 `core:designsystem`의 `theme/Untangle*.kt` 토큰 파일에 슬롯을 먼저 추가(슬롯 구조 변경은 사용자 확인)한 뒤 복귀하라.

## 4. 구조 규약

- **파라미터 순서**(아톰 전부 이 순서): ①필수 콘텐츠/상태(`text`·`checked`·`value`) → ②필수 콜백(`onClick`·`onToggle`·`onValueChange`·`onDismissRequest`) → ③`modifier: Modifier = Modifier` → ④기본값 있는 선택 파라미터(`style`·`role`·`size`·`leadingIcon`·색/쉐이프 오버라이드) → ⑤`enabled: Boolean = true` → ⑥trailing `content` 슬롯 람다(`ColumnScope.() -> Unit`).
- **stateless 기본 + hoisting**: 상태는 파라미터로 받고 이벤트는 `on...` 콜백으로 올린다. designsystem 프리미티브는 UI-로컬 상태도 소유하지 않는다(TextField도 완전 hoisted) — draft 같은 UI-로컬 상태는 화면 레벨 조합물이 소유한다. 도메인 상태는 어느 레벨에서도 내부 소유 금지.
- **variant는 enum + private spec 함수**: 스타일 enum마다 `private fun <Style>.spec(...)`가 색·치수 묶음을 돌려준다(견본: `UntangleChip.kt`). Boolean 플래그 증식 금지.
- **KDoc**: 아톰에는 디자인 근거(Figma 컴포넌트 시트·node id)와 파라미터 의도를 한 문단으로(기존 아톰 톤 유지).
- **@Preview**: `private` + `UntangleTheme` 래핑으로 동반한다(tooling-preview는 compose convention이 이미 주입 — 의존 추가 불필요). 수정하는 파일에 Preview가 없으면 그 파일에만 추가하고, 이 변경과 무관한 파일에 일괄 소급하지 않는다.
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

이후 `gradle-build-check` §2 절차대로 `:app:assembleDevDebug`·`:app:hiltJavaCompileProdRelease`까지(완료 보고 전 필수). 시각 확인이 필요하면 `verify-screen`.

## 함정

- 색을 "임시로" 하드코딩 — 임시는 없다. 토큰이 없으면 토큰 추가가 선행이다.
- designsystem 아톰에 `feature.*`/도메인 import — 즉시 위반. 토큰 enum으로 분리하라(§1).
- Material ripple 복원(`clickable` 기본 indication) — Untangle 모션은 press-shrink다. `core/designsystem/.../component/PressScale.kt`의 `pressScaleClickable`을 써라.
- 한 화면 전용 컴포저블을 `core`로 승격하거나 별도 **모듈**로 분리 — 같은 피처 `presentation/component/`의 `internal` sibling 파일이 기본(계약 §4-C). `public` 노출 금지(진입점인 Route·entry 함수만 public).
- 기존 아톰 시그니처 변경(파라미터 순서/기본값) — 전 피처가 소비하므로 호환성 유지, 변경 필요 시 사용자 확인.
<!-- learn-eval 2026-10-06 -->
- `DropdownMenu`의 `offset.y`를 위로 뒤집힌 메뉴에도 아래 방향 간격으로 쓰기 — M3 1.4.0은 앵커 아래(topToAnchorBottom)와 앵커 위(bottomToAnchorTop) 후보에 같은 y를 **더한다**. 위로 뜬 메뉴에 양수 간격을 주면 앵커와 겹치고, 앵커 기준 후보가 창 위아래 여백 48dp 안에 들지 않으면 창 가장자리 후보로 넘어가 오프셋이 무시된다("간격을 바꿔도 메뉴가 안 움직인다"). 위로 띄우는 표면은 호출부가 y 부호를 뒤집는다(`core/ui` `ScheduleRows.kt`의 `ScheduleRowSpec.isMenuAbove`). 근거: M3 소스 `internal/MenuPosition.kt`의 `DropdownMenuPositionProvider.calculatePosition`.
