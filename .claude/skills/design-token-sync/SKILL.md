---
name: design-token-sync
description: "디자인 소스의 토큰(색·타이포·간격·쉐이프)을 Untangle 정본 토큰 파일 4개로 동기화하는 절차 — '토큰 싱크', 'Figma 변수 적용해줘', '이 팔레트/폰트/색 반영해줘', '디자인 시스템 값 갱신', '브랜드 컬러 바꿔' 요청 시 반드시 이 절차를 사용하라. 후속 작업(값 재조정·추가 토큰 반영·잘못 매핑된 값 정정)에도 반드시 재사용. compose-component가 '없는 토큰 슬롯' 때문에 STOP했을 때의 선행 절차이기도 하다. 경계: 토큰을 소비하는 컴포넌트 추가·수정은 compose-component, 화면 전체 구현은 design-to-feature — 이 스킬은 theme/ 4파일의 값 동기화만 담당한다."
---

# Design Token Sync — 디자인 토큰 동기화 절차

## 0. 정본 편집 대상 — `core/designsystem/src/main/kotlin/com/untangle/core/designsystem/theme/` 4파일

**대원칙: 슬롯 "값"만 갱신한다. 슬롯 "구조"(프로퍼티 추가/삭제/리네임)는 반드시 사용자 확인 후.** 구조 변경은 전 소비 지점(아톰·화면·`toColorScheme`/`toM3Shapes` 브리지)에 전파되는 공개 API 변경이다. **미사용으로 보이는 값도 삭제 금지**(디자인 스펙 슬롯이다).

| 파일 | 구조 (실코드) | 편집 규칙 |
|---|---|---|
| `UntangleColors.kt` | `data class UntangleColors`(시맨틱 슬롯: `paper/paperSunk/paperEdge/ink/inkSoft/white`·브랜드 `sage/sageTint/sageDeep`·`lavender*`·`peach*`·`sky*`·`noteYellow/slab1/slab2/danger`·`border/borderStrong/scrim`·`priorityP1~P4: PriorityColors(leftBorder/badgeBackground/badgeForeground)`·`checkUnchecked/checkChecked/doneText`) + **단일 라이트 팔레트 `UntangleLightColors`** + M3 브리지 `toColorScheme()` | 값은 `UntangleLightColors` 이니셜라이저에서만 갱신. 반투명 토큰은 ARGB hex + `// rgba(...)` 주석 관례 유지(예: `Color(0x338AB4C8) // rgba(138,180,200,0.20)`). **light-only 의도 — 다크 팔레트를 발명하지 마라.** 브랜드 축(sage 등)이 바뀌면 `toColorScheme()` 매핑도 함께 재검토 |
| `UntangleType.kt` | 다운로더블 GoogleFont **Nunito**(w400/500/600/700/800, `font_certs.xml`) + `UntangleTypography: Typography` — 타입스케일(xs12~3xl32)을 M3 슬롯에 매핑, 슬롯마다 역할 주석 | 슬롯 내부의 `fontSize/lineHeight/fontWeight`만 갱신. M3 `Typography`는 슬롯 고정 — 새 스타일은 가장 가까운 슬롯에 매핑하고 역할 주석을 갱신한다. 폰트 교체는 `GoogleFont("...")` 이름 + weight 목록 갱신(certs 배선은 유지) |
| `UntangleShapes.kt` | `data class UntangleShapes`(`sm 8/md 12/lg 14/card 16/xl 20/sheet 24(top-only)/pill 50%`) + `toM3Shapes()` | radius 값만 갱신. `sheet`의 top-only·`pill`의 percent 형태 유지 |
| `UntangleDimens.kt` | `data class UntangleDimens`(4dp 그리드 `space1~7`·`gutter`·`hairline`·`accentStripe`·엘리베이션 4종·컴포넌트 크기 7종) + companion `PRESS_SCALE_CONTROL/CARD` | 값만 갱신, 4dp 그리드 유지. 새 크기 슬롯 추가는 구조 변경 → 사용자 확인 |

접근 표현은 불변이다: `UntangleTheme.colors/.typography/.shapes/.dimens` (CompositionLocal + M3 래핑, `UntangleTheme.kt`). 소비자 쪽 표현을 바꾸는 작업이 아니다.

## 1. 입력별 토큰 추출 절차

**(a) Figma (MCP 연결됨)** — 도구 3종을 이 순서로:
1. `get_variable_defs`(노드 URL/ID) → 정의된 변수/스타일(색·타이포·스페이싱) 일람. **이게 있으면 정본** — 픽셀 추정보다 우선.
2. `get_design_context`(노드) → 실제 사용 값·타이포 상세 보강.
3. `get_screenshot` → 시각 대조용 캡처(적용 후 §4 비교에도 재사용).

**(b) 이미지/PDF/claude.ai/design 목업 스크린샷** — `Read`로 이미지를 직접 보고 추출:
- **role 기반으로 읽는다**: "배경은 무슨 색인가, 본문 텍스트는, 브랜드 강조는" — 픽셀 스포이드가 없으므로 hex는 근사치다. 근사 추출임을 보고에 명시하고, 정확 hex가 중요한 축(브랜드색)은 사용자에게 확정값을 요청하라.
- 타이포: 상대 크기·굵기 위계로 스케일을 역산(현 스케일 xs12/sm14/base16/lg18/xl20/2xl24/3xl32 기준 대조).

## 2. 네이밍 매핑 표 (작성 필수 — 적용 전 사용자에게 보여라)

디자인 토큰명은 Untangle 슬롯명과 다르다. role로 매핑한다:

| role 힌트(디자인 소스) | Untangle 프로퍼티 |
|---|---|
| background / surface / canvas | `paper`·`paperSunk`·`paperEdge`·`white` |
| text-primary / text-secondary / disabled | `ink`·`inkSoft`·`doneText` |
| brand / primary (+tint/deep) | `sage`·`sageTint`·`sageDeep` |
| secondary / accent 계열 | `lavender*`·`sky*`·`peach*`("now" 강조) |
| highlight / emphasis / error | `noteYellow`·`slab1/slab2`·`danger` |
| divider / outline / overlay | `border`·`borderStrong`·`scrim` |
| priority/severity 색 세트 | `priorityP1~P4`(`PriorityColors` 3색), `checkUnchecked/checkChecked` |
| radius-s/m/l / full | `shapes.sm/md/lg/card/xl/sheet/pill` |
| spacing 스케일 / 화면 마진 | `dimens.space1~7` / `dimens.gutter` |

매핑 표 템플릿(그대로 채워라):

| 디자인 토큰(소스) | 소스 값 | → Untangle 프로퍼티 | 현재 값 | 판정 |
|---|---|---|---|---|
| 예: `color/bg-warm` | `#F7F4EF` | `colors.paper` | `0xFFF7F4EF` | 동일 — 변경 없음 |
| 예: `color/cta` | `#5FA37E` | `colors.sage` | `0xFF68A084` | 값 갱신 |
| 예: `color/info-badge` | `#...` | **대응 슬롯 없음** | — | **구조 변경 — 사용자 확인 대기** |

## 3. 적용

- 매핑 표에서 "값 갱신" 행만, **정본 4파일의 해당 슬롯 위치만** diff 최소로 수정한다. 컴포넌트/화면 파일은 건드리지 않는다(거기의 하드코딩 발견 시 compose-component 규약 위반으로 별도 보고만).
- "대응 슬롯 없음" 행은 임의로 프로퍼티를 추가하지 말고 **사용자 확인 후** 추가(추가 시 `UntangleLightColors` 값 + 필요하면 `toColorScheme()` 매핑까지 세트로).
- 삭제는 하지 않는다 — 소스에 없는 기존 토큰도 유지.

## 4. 검증 → 보고

```bash
./gradlew :app:assembleDebug        # gradle-build-check 절차 (완료 보고 전 필수)
```

색·타이포 변경이 화면 인상을 바꾸므로 **가급적 `verify-screen`으로 에뮬 캡처를 떠서** 디자인 소스(§1의 스크린샷/이미지)와 시각 대조한다. 보고는 §2 매핑 표에 "적용됨/보류(확인 대기)/변경 없음" 상태를 채워 제출.

## 함정

- Figma 변수가 있는데 스크린샷에서 눈대중 추출 — `get_variable_defs`가 항상 우선.
- 다크 스킴/동적 컬러 추가 — Untangle은 의도적 light-only(warm paper). 요구가 오면 구조 변경으로 사용자 확인.
- `toColorScheme()`/`toM3Shapes()` 갱신 누락 — stock M3 위젯(ripple·시트·선택 핸들)이 구팔레트로 남는다.
- 반투명 값을 불투명 hex로 뭉개기 — `skySurface`·`border`·`scrim`은 알파가 스펙이다(rgba 주석 유지).
- 토큰 파일에 도메인 결합 추가 — `PriorityLevel`은 디자인 enum이다. `feature.*` import가 생기면 위반.
