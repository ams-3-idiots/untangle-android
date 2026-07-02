---
name: design-token-sync
description: "디자인 소스의 토큰(색·타이포·간격·쉐이프)을 Untangle iOS 정본 토큰 파일로 동기화하는 절차 — '토큰 싱크', 'Figma 변수 적용해줘', '이 팔레트/폰트/색 반영해줘', '디자인 시스템 값 갱신', '브랜드 컬러 바꿔' 요청 시 반드시 이 절차를 사용하라. 후속 작업(값 재조정·추가 토큰 반영·잘못 매핑된 값 정정)에도 반드시 재사용. swiftui-component가 '없는 토큰 슬롯' 때문에 STOP했을 때의 선행 절차이기도 하다. 경계: 토큰을 소비하는 컴포넌트 추가·수정은 swiftui-component, 화면 전체 구현은 design-to-feature — 이 스킬은 DesignSystem 토큰 파일의 값 동기화만 담당한다."
---

# Design Token Sync — 디자인 토큰 동기화 절차 (iOS)

Android `design-token-sync`의 iOS 대응. Android는 `theme/` Kotlin 4파일이지만, iOS는 `core/DesignSystem/Sources/DesignSystem/`의 **정적 토큰 네임스페이스** 파일들이 정본이다(CompositionLocal 아님).

## 0. 정본 편집 대상 — `core/DesignSystem/Sources/DesignSystem/`

**대원칙: 슬롯 "값"만 갱신한다. 슬롯 "구조"(프로퍼티 추가/삭제/리네임)는 반드시 사용자 확인 후.** 구조 변경은 전 소비 지점(아톰·화면·`UntangleTheme` 하위호환 파사드)에 전파되는 public API 변경이다. **미사용으로 보이는 값도 삭제 금지**(디자인 스펙 슬롯이다).

| 파일 | 구조 (실코드) | 편집 규칙 |
|---|---|---|
| `UntangleColor.swift` | `enum UntangleColor` — 원시 팔레트(종이 `paper/paperSunk/paperEdge/ink/inkSoft/white`·브랜드 `sage/sageTint/sageDeep`·`lavender/lavenderSurface/lavenderInk`·`peach/peachTint/peachInk`·`sky/noteYellow/slab1/slab2`·`danger/dangerTint`) + **시맨틱 별칭**(`background/foreground/surfaceCard/surfaceMuted/surfaceInput/textBody/textMuted/primary/primaryForeground/primaryTint/secondary/secondaryForeground/accent/destructive/border/borderStrong`) + `slabGradient` | 값은 `Color(hex: 0x……)`(또는 `Color(hex:, opacity:)`) 리터럴만 갱신. **`Color(hex:)` init은 토큰 정의 전용** — 여기 밖에서 hex를 쓰면 위반. 반투명(`border`·`borderStrong`)은 `opacity:` + `// rgba(...)` 주석 관례 유지. **light-only 의도 — 다크 팔레트를 발명하지 마라**(slab 그라디언트가 앱 유일 다크 표면). 시맨틱 별칭은 원시 토큰을 참조하므로 브랜드 축(sage 등) 값만 바꾸면 별칭·`UntangleTheme` 파사드까지 자동 전파(별도 브리지 갱신 불필요 — Android의 `toColorScheme()`에 해당하는 수작업 없음) |
| `UntangleFont.swift` | `enum UntangleFont` — 번들 **Nunito**(`Font.untangle(size:weight:)`, 등록 실패 시 SF Rounded 폴백) + `Size`(xs12/sm14/base16/lg18/xl20/xxl24/xxxl32) + 시맨틱 폰트(`largeTitle/title/headerLarge/header/bodyLarge/body/meta/button/label`) | `Size` 값과 각 시맨틱 폰트의 `Size.x`·`weight:` 조합만 갱신. 시맨틱 슬롯은 고정 — 새 스타일은 가장 가까운 슬롯에 매핑하고 역할 주석을 갱신한다. 폰트 교체는 번들 리소스(`Nunito.ttf`) + 등록 로직 유지, 패밀리명은 폰트 데이터에서 자동 도출(하드코딩 오탈자 방지) |
| `UntangleMetrics.swift` | `enum UntangleSpacing`(xs4/sm8/md12/lg16/xl20/xxl24/xxxl32/huge40/gutter20) · `enum UntangleRadius`(sm8/md12/lg14/card16/xl20/sheet24/pill999) · `struct UntangleShadow`(`cardPrimary/cardSecondary/pop/fab/sheet`) · `enum UntangleMotion`(pressScale0.95/pressScaleSoft0.98/durations·`press/screen/sheetSpring`) | 값만 갱신. Spacing은 4pt 그리드 유지, Radius는 전부 둥근 관례(`pill`=Capsule 신호값 999 유지·`sheet`=상단 전용), Shadow는 warm 알파(`// rgba(...)` 주석 유지). 새 크기/그림자 슬롯 추가는 구조 변경 → 사용자 확인 |
| `UntangleCategory.swift` (선택) | `enum UntangleCategory`(work/personal/health/etc → `color`/`tint`/`emoji`/`title`) | 카테고리 표현 색만 조정 시 여기. 순수 표현용(도메인 아님) — 도메인 결합 추가 금지 |

접근 표현은 불변이다: `UntangleColor.x`/`UntangleFont.x`/`UntangleSpacing.x`/`UntangleRadius.x`(정적 네임스페이스). 소비자 쪽 표현을 바꾸는 작업이 아니다. `UntangleTheme`(DesignSystem.swift) 하위호환 파사드의 매핑(예: `Spacing.xl = UntangleSpacing.xxl`)은 다운스트림 계약이므로 건드리지 마라.

## 1. 입력별 토큰 추출 절차

**(a) Figma (MCP 연결됨)** — 도구 3종을 이 순서로:
1. `get_variable_defs`(노드 URL/ID) → 정의된 변수/스타일(색·타이포·스페이싱) 일람. **이게 있으면 정본** — 픽셀 추정보다 우선.
2. `get_design_context`(노드) → 실제 사용 값·타이포 상세 보강.
3. `get_screenshot` → 시각 대조용 캡처(적용 후 §4 비교에도 재사용).

**(b) 이미지/PDF/claude.ai/design 목업 스크린샷** — `Read`로 이미지를 직접 보고 추출:
- **role 기반으로 읽는다**: "배경은 무슨 색인가, 본문 텍스트는, 브랜드 강조는" — 픽셀 스포이드가 없으므로 hex는 근사치다. 근사 추출임을 보고에 명시하고, 정확 hex가 중요한 축(브랜드색)은 사용자에게 확정값을 요청하라.
- 타이포: 상대 크기·굵기 위계로 스케일을 역산(현 스케일 xs12/sm14/base16/lg18/xl20/xxl24/xxxl32 기준 대조).

## 2. 네이밍 매핑 표 (작성 필수 — 적용 전 사용자에게 보여라)

디자인 토큰명은 Untangle 슬롯명과 다르다. role로 매핑한다:

| role 힌트(디자인 소스) | Untangle 프로퍼티 |
|---|---|
| background / surface / canvas | `paper`·`paperSunk`·`paperEdge`·`white`(별칭 `background`·`surfaceCard`·`surfaceMuted`) |
| text-primary / text-secondary / disabled | `ink`·`inkSoft`(별칭 `textBody`·`textMuted`) |
| brand / primary (+tint/deep) | `sage`·`sageTint`·`sageDeep`(별칭 `primary`·`primaryTint`) |
| secondary / accent 계열 | `lavender*`·`peach*`·`sky`(별칭 `secondary`·`accent`) |
| highlight / emphasis / error | `noteYellow`·`slab1/slab2`·`danger`/`dangerTint`(별칭 `destructive`) |
| divider / outline / overlay | `border`·`borderStrong`(scrim은 시트 `.untangleSheet` 내부 0.30) |
| category 색 세트 | `UntangleCategory`(work/personal/health/etc → color/tint) |
| radius-s/m/l / full | `UntangleRadius.sm/md/lg/card/xl/sheet/pill` |
| spacing 스케일 / 화면 마진 | `UntangleSpacing.xs~xxxl` / `UntangleSpacing.gutter` |
| type scale | `UntangleFont.Size.xs~xxxl` + 시맨틱 폰트 |

매핑 표 템플릿(그대로 채워라):

| 디자인 토큰(소스) | 소스 값 | → Untangle 프로퍼티 | 현재 값 | 판정 |
|---|---|---|---|---|
| 예: `color/bg-warm` | `#F7F4EF` | `UntangleColor.paper` | `0xF7F4EF` | 동일 — 변경 없음 |
| 예: `color/cta` | `#5FA37E` | `UntangleColor.sage` | `0x68A084` | 값 갱신 |
| 예: `color/info-badge` | `#...` | **대응 슬롯 없음** | — | **구조 변경 — 사용자 확인 대기** |

## 3. 적용

- 매핑 표에서 "값 갱신" 행만, **정본 파일의 해당 슬롯 위치만** diff 최소로 수정한다. 컴포넌트/화면 파일은 건드리지 않는다(거기서 하드코딩 발견 시 swiftui-component 규약 위반으로 별도 보고만).
- "대응 슬롯 없음" 행은 임의로 프로퍼티를 추가하지 말고 **사용자 확인 후** 추가(추가 시 원시 토큰 + 필요하면 시맨틱 별칭까지 세트로).
- 삭제는 하지 않는다 — 소스에 없는 기존 토큰도 유지.

## 4. 검증 → 보고

- `tuist generate` 후 DesignSystem 스킴 빌드 → `build-check` 스킬로 앱 빌드 green(완료 보고 전 필수).
- 색·타이포 변경이 화면 인상을 바꾸므로 **가급적 `verify-screen`으로 시뮬레이터 캡처를 떠서** 디자인 소스(§1의 스크린샷/이미지)와 시각 대조한다(빠른 대조는 `UntangleGalleryView` 프리뷰로도 가능). 보고는 §2 매핑 표에 "적용됨/보류(확인 대기)/변경 없음" 상태를 채워 제출.

## 함정

- Figma 변수가 있는데 스크린샷에서 눈대중 추출 — `get_variable_defs`가 항상 우선.
- 다크 스킴/동적 컬러 추가 — Untangle은 의도적 light-only(warm paper·slab만 다크). 요구가 오면 구조 변경으로 사용자 확인.
- `Color(hex:)`를 컴포넌트/화면에서 사용 — 이 init은 토큰 정의 전용이다. 소비처의 raw hex는 위반(swiftui-component §3).
- 반투명 값을 불투명 hex로 뭉개기 — `border`·`borderStrong`·시트 scrim은 알파가 스펙이다(`opacity:` + rgba 주석 유지).
- `UntangleTheme` 파사드 매핑·`UntangleShadow` warm 알파를 임의 변경 — 다운스트림/시각 계약이다.
- 토큰 파일에 도메인 결합 추가 — `UntangleCategory`는 표현 enum이다. 피처/도메인 import가 생기면 위반(leaf 불변).
