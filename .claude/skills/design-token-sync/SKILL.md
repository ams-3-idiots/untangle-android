---
name: design-token-sync
description: "디자인 소스의 토큰(색·타이포·간격·쉐이프)을 Untangle 정본 토큰 파일 4개로 동기화하는 절차 — '토큰 싱크', 'Figma 변수 적용해줘', '이 팔레트/폰트/색 반영해줘', '디자인 시스템 값 갱신', '브랜드 컬러 바꿔' 요청 시 반드시 이 절차를 사용하라. 후속 작업(값 재조정·추가 토큰 반영·잘못 매핑된 값 정정)에도 반드시 재사용. compose-component가 '없는 토큰 슬롯' 때문에 STOP했을 때의 선행 절차이기도 하다. 경계: 토큰을 소비하는 컴포넌트 추가·수정은 compose-component, 화면 전체 구현은 design-to-feature — 이 스킬은 theme/ 4파일의 값 동기화만 담당한다."
---

# Design Token Sync — 디자인 토큰 동기화 절차

## 0. 정본 편집 대상 — `core/designsystem/src/main/kotlin/com/untangle/core/designsystem/theme/` 4파일

**대원칙: 슬롯 "값"만 갱신한다. 슬롯 "구조"(프로퍼티 추가/삭제/리네임)는 반드시 사용자 확인 후.** 구조 변경은 전 소비 지점(아톰·화면)에 전파되는 공개 API 변경이다. **미사용으로 보이는 값도 삭제 금지**(디자인 스펙 슬롯이다).

| 파일 | 구조 (실코드) | 편집 규칙 |
|---|---|---|
| `UntangleColors.kt` | **2계층**: 파일 내부 `private object UntanglePalette`(디자이너 원시 스케일 — Common 0/100 · Gray/Violet/Cyan/Red/Yellow/Green 각 50~900, 정본="[Design] UX-UI" Figma 변수 정의) → `data class UntangleColors` **중첩 시맨틱 그룹**(#96 — Figma Color 시맨틱 레이어 🔺07/10 1:1 미러): `staticWhite/staticBlack`(Static/*)·`label: LabelColors`(`strong/normal/neutral/alternative/assistive/disable`)·`line: LineColors`(`light/lighter`)·`background: BackgroundColors`(`basic/gray/darkgray/lightViolet/dim`)·브랜드 램프 `primary/secondary: BrandRamp`(`lighter/light/normal/strong/dark` — primary=Violet·secondary=Cyan)·중요도 3단계 `priorityHigh/priorityMedium/priorityLow: PriorityColors`(`light/normal/strong` = 50/300/500 스텝) + 앱 전용 extra `border/scrim`(반투명 합성 — Figma 레이어 밖, 근거 주석 필수)를 `UntangleLightColors`가 팔레트 참조로 채움 | 디자이너 스케일 값 변경 → **팔레트 hex만** 갱신. 역할 재지정(예: primary.normal을 Violet500으로) → **이니셜라이저의 팔레트 참조만** 변경. 리터럴 hex 금지(팔레트가 단일 출처). 반투명 토큰은 `팔레트색.copy(alpha=…)` + `// rgba(...)` 주석. **light-only — 다크 팔레트를 발명하지 마라.** M3 브리지 없음 — 브랜드 축이 바뀌면 소비 아톰(Button/Chip spec)을 재점검. 시맨틱 매핑 근거는 `docs/design/designer-token-mapping-confirmation.md`(디자이너 확인 문서) |
| `UntangleType.kt` | **Pretendard 가변 폰트 번들**(`res/font/pretendard_variable.ttf` + `FontVariation.weight` 400/500/600/700, `@OptIn(ExperimentalTextApi)`) + `@Immutable data class UntangleTypography`(**디자이너 명명 16슬롯**: `display1`·`title1~3`·`subtitle1~2`·`body1~4`·`button1~2`·`label1~2`·`caption1~2` — 정본="[Design] UX-UI" Figma 변수 정의, %lineHeight→정수 sp 환산) + `UntangleDefaultTypography` + `LocalUntangleTypography` | 슬롯 내부의 `fontSize/lineHeight/fontWeight/letterSpacing`만 갱신. 슬롯 구성은 디자이너 스케일과 1:1 고정 — 디자이너가 스타일을 추가/삭제하면 그때 구조 변경(사용자 확인). 폰트 교체는 번들 파일 + FontFamily 갱신 |
| `UntangleShapes.kt` | `data class UntangleShapes`(`sm 8/md 12/lg 16/card 24/xl 24/sheet 32(top-only)/pill 50%`) | radius 값만 갱신. `sheet`의 top-only·`pill`의 percent 형태 유지 |
| `UntangleDimens.kt` | `data class UntangleDimens`(4dp 그리드 `space1~8`·`gutter 20`·`hairline`·`accentStripe`·엘리베이션 4종·컴포넌트 크기: `checkCircle 28`·`fabSize 64`·`sendButton 48`·`iconTile 48`·`avatar 24`·`handle 48×6`·`progressTrack 6`) + companion `PRESS_SCALE_CONTROL/CARD` | 값만 갱신, 4dp 그리드 유지. 새 크기 슬롯 추가는 구조 변경 → 사용자 확인 |

접근 표현은 불변이다: `UntangleTheme.colors/.typography/.shapes/.dimens` — **전 토큰이 CompositionLocal 직행**(BBANGZIP 패턴, `UntangleTheme.kt`). `MaterialTheme`은 bare 호출(스톡 기본값)로만 존재하며 브랜드값을 모른다. 소비자 쪽 표현을 바꾸는 작업이 아니다.

## 1. 입력별 토큰 추출 절차

**(a) Figma (MCP 연결됨)** — 도구 3종을 이 순서로:
1. `get_variable_defs`(노드 URL/ID) → 정의된 변수/스타일(색·타이포·스페이싱) 일람. **이게 있으면 정본** — 픽셀 추정보다 우선.
2. `get_design_context`(노드) → 실제 사용 값·타이포 상세 보강.
3. `get_screenshot` → 시각 대조용 캡처(적용 후 §4 비교에도 재사용).

**(b) 이미지/PDF/claude.ai/design 목업 스크린샷** — `Read`로 이미지를 직접 보고 추출:
- **role 기반으로 읽는다**: "배경은 무슨 색인가, 본문 텍스트는, 브랜드 강조는" — 픽셀 스포이드가 없으므로 hex는 근사치다. 근사 추출임을 보고에 명시하고, 정확 hex가 중요한 축(브랜드색)은 사용자에게 확정값을 요청하라.
- 타이포: 상대 크기·굵기 위계로 스케일을 역산(현 16슬롯 스케일 12/14/16/18/20/24/32 기준 대조, 위계는 weight 시프트 600/700 헤더 vs 400/500 본문).

## 2. 네이밍 매핑 표 (작성 필수 — 적용 전 사용자에게 보여라)

디자인 토큰명은 Untangle 슬롯명과 다르다. role로 매핑한다:

| role 힌트(디자인 소스) | Untangle 프로퍼티 |
|---|---|
| background / surface / canvas | `background.basic/gray/darkgray/lightViolet/dim` |
| text-primary / text-secondary / disabled | `label.strong/normal/neutral/alternative/assistive/disable` |
| brand / primary 램프 | `primary.lighter/light/normal/strong/dark`(`BrandRamp`) |
| secondary / accent 램프 | `secondary.lighter/light/normal/strong/dark`(`BrandRamp`, Cyan) |
| static / on-color(유색 배경 위 글리프) | `staticWhite`·`staticBlack` |
| divider / outline / overlay | `line.light/lighter`·`border`(반투명 extra)·`scrim`(반투명 extra) |
| importance/severity / error 색 세트(중요도 높음/중간/낮음) | `priorityHigh/priorityMedium/priorityLow`(`PriorityColors` `light/normal/strong`) — 에러/위험도 `priorityHigh.strong` 재사용(별도 danger 슬롯 없음) |
| radius-s/m/l / full | `shapes.sm/md/lg/card/xl/sheet/pill` |
| spacing 스케일 / 화면 마진 | `dimens.space1~8` / `dimens.gutter` |

매핑 표 템플릿(그대로 채워라):

| 디자인 토큰(소스) | 소스 값 | → Untangle 프로퍼티 | 현재 값 | 판정 |
|---|---|---|---|---|
| 예: `Background/Gray` | `#F9F9FB` | `colors.background.gray` | `0xFFF9F9FB` | 동일 — 변경 없음 |
| 예: `Primary/Nomal` | `#5B4FC9` | `colors.primary.normal` | `0xFF9D80FC` | 값 갱신 |
| 예: `color/info-badge` | `#...` | **대응 슬롯 없음** | — | **구조 변경 — 사용자 확인 대기** |

## 3. 적용

- 매핑 표에서 "값 갱신" 행만, **정본 4파일의 해당 슬롯 위치만** diff 최소로 수정한다. 컴포넌트/화면 파일은 건드리지 않는다(거기의 하드코딩 발견 시 compose-component 규약 위반으로 별도 보고만).
- "대응 슬롯 없음" 행은 임의로 프로퍼티를 추가하지 말고 **사용자 확인 후** 추가(추가 시 `UntangleLightColors` 값까지 세트로).
- 삭제는 하지 않는다 — 소스에 없는 기존 토큰도 유지.

## 4. 검증 → 보고

```bash
./gradlew :app:assembleDevDebug :app:assembleProdRelease   # gradle-build-check 절차 (완료 보고 전 필수)
```

색·타이포 변경이 화면 인상을 바꾸므로 **가급적 `verify-screen`으로 에뮬 캡처를 떠서** 디자인 소스(§1의 스크린샷/이미지)와 시각 대조한다. 보고는 §2 매핑 표에 "적용됨/보류(확인 대기)/변경 없음" 상태를 채워 제출.

## 함정

- Figma 변수가 있는데 스크린샷에서 눈대중 추출 — `get_variable_defs`가 항상 우선.
- 다크 스킴/동적 컬러 추가 — Untangle은 의도적 light-only. 요구가 오면 구조 변경으로 사용자 확인.
- M3 슬롯에 브랜드값 주입 시도 — `MaterialTheme`은 bare다(브리지 제거, TEA-293). M3-native 위젯(ModalBottomSheet 등)은 호출부에서 명시 색(`containerColor`/`scrimColor` — `UntangleBottomSheet` 참고)을 받아야 하며, 토큰은 CompositionLocal로만 흐른다.
- 반투명 값을 불투명 hex로 뭉개기 — `border`·`scrim`은 알파가 스펙이다(rgba 주석 유지).
- 토큰 파일에 도메인 결합 추가 — designsystem은 도메인 타입을 모른다. 색 슬롯(`priorityHigh`/`Medium`/`Low`)만 두고, 도메인 enum↔색 매핑은 그 enum을 소유한 피처가 갖는다. `feature.*` import가 생기면 위반.
