# :core:designsystem — Material3 테마 + stateless 아톰

> 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈의 역할과 함정만 적는다.

## 역할
Material3 위에 올린 **테마**(색·타이포·모양·치수)와 **stateless 아톰 컴포넌트**. 도메인·데이터·상태를 전혀 모르고, ADHD 사용자용 인지부하 낮은 미니멀 기조를 따른다.

## 여기 두는 것
| 경로 | 내용 |
| --- | --- |
| `theme/` | `UntangleTheme` + CompositionLocal 4종(colors·typography·shapes·dimens) |
| `icon/UntangleIcons` | Figma "[Design] UX-UI" [Icon] 시트를 매핑한 아이콘 |
| `component/` | stateless 아톰 · `TangleFace`(브랜드 마스코트) · `pressScaleClickable` 유틸 |

- **`UntangleTheme`은 토큰을 CompositionLocal로 직행 제공하고 `MaterialTheme`는 bare wrapper다** — 브랜드 토큰이 M3 슬롯을 거치지 않으므로 M3-native 위젯(`ModalBottomSheet` 등)을 쓸 땐 containerColor·scrimColor 등을 호출부가 토큰으로 **명시**해야 한다(안 주면 M3 기본 보라가 샌다).
- **모션은 토큰이 아니다** — 쓰는 쪽이 `tween`을 직접 선언한다(`UntangleDialog` 등장 180ms). `tween`의 기본 이징이 `FastOutSlowInEasing`이라 이징은 적지 않는다. 화면 전환 spec은 `core:navigation`의 `util/ScreenTransitions.kt`이고 designsystem은 Nav3를 모른다. 값 목록은 `docs/design/designer-token-mapping-confirmation.md`에 있다.
- **우선순위 색 토큰**(`priorityHigh`/`priorityMedium`/`priorityLow` = `PriorityColors` 트리플)은 순수 색 슬롯이라 도메인을 모른다. `redVivid`(Figma `Red/Vivid`)도 같다 — 어디에 쓰는지는 호출부가 정한다(`feature:todo`의 삭제 동작과 `feature:plan`의 지금 시각 표시·드래그 시각 라벨).
- `UntangleIcons` getter KDoc의 Figma node id는 재export 시 대조 앵커다 — 아이콘을 갈아끼울 때 함께 갱신한다.
- **`UntangleBottomBar`는 라우트를 모른다** — 슬롯 API(`UntangleBottomBar { UntangleBottomBarItem …; UntangleBottomBarActionItem }`)라 어떤 항목을 어떤 순서로 둘지와 이동은 호출부가 정한다 — 탭 바는 app(`navigation/TopLevelNavItem`, `ui/UntangleApp`), 선택 모드의 동작 막대는 `feature:todo`. 채팅 탭도 `UntangleBottomBarItem`이며 `keepIconColors = true`로 색 있는 탱글 얼굴 아이콘(`UntangleIcons.TangleFace`)을 틴트 없이 32로 그리고, `UntangleBottomBarActionItem`은 탭이 아니라 누르면 동작하는 버튼이라 선택 상태가 없다. 동작 항목도 `keepIconColors = true`면 탱글 얼굴을 틴트 없이 22로 그리고, 비활성이면 단색으로 칠하지 않고 흐리게 그린다(선택 모드의 채팅).
- `TangleFace`는 정사각을 채운다. 원형이 필요하면 **호출부에서 클립**한다(designsystem은 shape를 강제하지 않는다).

### Figma 변수 ↔ 팔레트·색 슬롯

팔레트는 Figma 변수를 미러링하는 private 값이고, 호출부는 `UntangleTheme.colors`의 의미 슬롯을 쓴다. 호출처 없는 팔레트 값에는 슬롯을 만들지 않는다.

| Figma 변수 | 팔레트 | 값 | 색 슬롯 |
| --- | --- | --- | --- |
| Gray Scale/90 | `Gray90` | `#f2f2f5` | 없음 |
| Gray Scale/100 | `Gray100` | `#f1f1f5` | `background.darkgray` |
| Gray Scale/150 | `Gray150` | `#ececf1` | `line.grid` |
| Gray Scale/250 | `Gray250` | `#dadae0` | 없음 |
| Gray Scale/450 | `Gray450` | `#a3a3b5` | `label.time` |
| Gray Scale/500 | `Gray500` | `#8c8ca0` | `label.secondary` |
| Gray Scale/600 | `Gray600` | `#6a6a7d` | `label.neutral` |
| Common/0 | `Common0` | `#ffffff` | `staticWhite`・`background.basic` |
| Common/100 | `Common100` | `#121212` | `staticBlack` |
| Common/Black | `CommonBlack` | `#000000` | `commonBlack` |
| Red/Vivid | `RedVivid` | `#f0506e` | `redVivid` |
| Violet/50 | `Violet50` | `#f4f2ff` | `background.lightViolet` |
| Violet/200 | `Violet200` | `#d5c9ff` | `tangleGlow`(탱글 얼굴 그라데이션 전용) |
| Violet/500 | `Violet500` | `#7c5cfc` | `primary.strong` |

`label.secondary`는 계획 탭·날짜 시트·일정 줄·타이머·할 일 카드의 Gray500 보조 글자와 아이콘을 공유한다. 할 일 카드의 알림 시각 **글자**는 `label.neutral`이다. 고른 날의 원과 선택한 블록 테두리는 `commonBlack`을 쓰며 `staticBlack`과 혼용하지 않는다. `UntangleBadge`의 기본 `backgroundColor`는 `background.lightViolet`, `contentColor`는 `primary.strong`이다.

### Figma 글자 스타일 ↔ Pretendard

Figma의 SF Pro 스타일(Body·Label·Caption·Button2)은 같은 크기·굵기·행간의 Pretendard 스타일로 그린다. `UntangleTheme`은 앱의 첫 지원 언어가 일본어이면 별도 ID인 `font/pretendard_jp_variable.ttf`의 Pretendard JP를 선택하고, 나머지는 기존 Pretendard를 사용한다. 두 글꼴의 리소스 ID를 합치면 Compose의 프로세스 공용 캐시가 언어 전환 뒤에도 이전 글꼴을 재사용한다. 글꼴을 선택할 때 각 스타일의 크기·굵기·행간·자간은 유지한다. SF Pro 글꼴 자체를 Android에 넣지 않는다. `button1`·`button2`의 행간은 140%(16sp / 22.4sp)다.

디자인 시스템 밖에서는 `fontSize`를 덮어쓰지 않는다. 스타일에 없는 크기는 같은 굵기에서 그보다 작은 가장 가까운 스타일 크기로 내리고, 최소 크기는 12sp다(13→12, 15→14, 17→16, 10→12). 맞출 스타일이 없으면 Figma 스타일을 먼저 더한다. 타이머 시간 숫자의 48sp / 58sp 행간은 예외다. Glance 위젯은 Compose 테마 밖의 로컬 스타일과 별도 크기 스냅 규칙을 쓴다(`feature/widget/CLAUDE.md`).

### Figma Rounding 변수 ↔ shape 토큰

| Figma 변수 | `UntangleShapes` | 모양 |
| --- | --- | --- |
| Rounding/4 | `xxs` | 모든 모서리 4dp |
| Rounding/5 | `xs` | 모든 모서리 5dp |
| Rounding/10 | `sm` | 모든 모서리 10dp |
| Rounding/12 | `md` | 모든 모서리 12dp |
| Rounding/15 | `lg` | 모든 모서리 15dp |
| Rounding/20 | `card` | 모든 모서리 20dp |
| Rounding/30 | `sheet` | 위쪽 모서리만 30dp |

`pill`은 고정 반경 변수가 아닌 50% 원형 토큰이다. Rounding/0은 비대칭 모양에서 기존 토큰의 특정 모서리만 0으로 바꾸어 쓰고, 호출처가 없는 Rounding/35·40은 토큰을 두지 않는다. Rounding/25는 Compose 테마를 읽을 수 없는 Glance 위젯이 모듈 내 상수로 쓴다.

- **designsystem 밖 화면 표면의 모서리는 `UntangleTheme.shapes` 토큰만 쓴다.** 한 모서리만 다른 모양은 토큰을 `copy`해 파생한다. 예외는 아이콘 내부 기하와 Compose 테마를 쓸 수 없는 Glance 위젯이며, 위젯 모서리도 Figma Rounding 변수 값을 쓴다.

### 함정
- `UntangleTextField`의 값은 `String`이 아니라 **`TextFieldValue`**다 — `String` 오버로드는 IME 조합 범위를 들고 있지 않아 한글을 조합하는 중에 개행이 들어가면 조합 중이던 글자가 다음 줄에 한 번 더 커밋된다(실측). 조합 범위는 호출부가 든다.
- 같은 필드의 shape은 `clip`이 아니라 **배경에만** 건다 — 클립은 콘텐츠까지 잘라, 패딩 없는 플레인 필드에서 `pill`(50%)이 글자 좌우와 캐럿을 깎는다(실측).
- **`UntangleDialog`는 디자인 정본이 없다** — Figma "[Design] UX-UI"에 title/body/buttons 다이얼로그가 없어 앱이 임의 설계한 임시안이다(Etc/Dialogue는 토스트 pill이라 다이얼로그가 아니다).

## 여기 두지 않는 것
- stateful·도메인을 그리는 컴포넌트 → `core:ui`
- 도메인 enum ↔ 색 매핑 → 그 enum을 소유한 피처의 `presentation/`
- ViewModel·MVI·비즈니스 로직 → `core:common`/피처
- 한 피처 전용 컴포넌트 → 그 피처의 `presentation/`

## 의존성
- **내부 모듈 의존 0** — `:core:common`을 포함해 전부 금지. 최하위 UI 토대라 아무것도 몰라야 재사용된다.
- 외부: Compose BOM/Material3 — `untangle.android.library.compose` convention이 제공(namespace `com.untangle.core.designsystem`).

## 관례
- 모든 컴포넌트는 stateless + slot API, Preview 동반.
- 색·치수 하드코딩 금지 → 테마 토큰 경유.
- 치수 raw scale은 `space1`~`space16` 이름 체계의 4~64dp이고, 실제 토큰은 `space1`~`space10`·`space12`·`space13`·`space14`·`space16`이다. 간격과 크기가 이 scale을 함께 쓰며 화면 좌우는 `gutter`(24)를 쓴다. 토큰 밖 간격은 작은 쪽 토큰으로 내리고, 0보다 크고 4보다 작으면 4로 둔다. 크기는 변형이 있으면 `UntangleIconSize`(small 16·medium 20·large 24), `UntangleCheckboxSize`(small 20·medium 24·large 28), `UntangleButtonSize`(Small 40·Medium 48·Large 56)를 고르고, 변형이 없으면서 scale 값이면 `space*` 토큰을 쓴다. scale 밖 Figma exact 크기는 내림하지 않고 그 요소를 그리는 파일의 private named constant로 둔다. 0·계산한 위치·터치 영역·드래그 기하는 scale 적용 대상이 아니다.
- **가장 추상화된 계층이라 한 컴포넌트만 쓰는 값은 올리지 않는다** — 한 컴포넌트 전용 치수·상수·유틸은 그 컴포넌트 파일의 private로 둔다(`UntangleCard`의 `ACCENT_STRIPE_WIDTH`, `UntangleBottomSheet`의 `SHEET_HANDLE_HEIGHT`). `UntangleDimens`에는 둘 이상이 쓰는 값만 둔다(`PRESS_SCALE_CARD`는 `UntangleCard`와 `core:ui`의 `DateSheet`·`EditSheet`·`ScheduleRows`가 쓴다). 호출처가 없는 아톰은 두지 않고 지운다.
- **의도적 light-only** — 다크 스킴 파라미터가 없다. 다크 모드는 토큰 계층 재설계가 선행돼야 하는 별도 결정.
- 디자이너 확인 대기 값(shapes 근사 스냅·색 시맨틱 단계)은 `docs/design/designer-token-mapping-confirmation.md`에 등재돼 있다 — 그 슬롯을 바꿀 땐 먼저 대조.

## 관련 모듈
`:core:ui`가 이 아톰을 조합해 stateful 공유 컴포넌트를 만들고, `:app`·`:feature:*`는 `UntangleTheme`으로 앱을 감싸 아톰을 소비한다.
