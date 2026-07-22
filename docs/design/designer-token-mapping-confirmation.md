# 디자이너 확인 요청 — 시맨틱 토큰 매핑 (TEA-293 → #96)

> "[Design] UX-UI" Figma의 Font/Palette 시스템을 앱 토큰에 반영하면서 개발이 판단했던 매핑 문서입니다.
> **#96 갱신(2026-07-10)**: Figma에 **Color 시맨틱 레이어(🔺07/10)가 추가**되어, 아래 TEA-293 표의 "개발 판단 시맨틱"을 폐기하고 **디자이너 시맨틱 구조를 그대로 채택**했습니다(코드 `UntangleColors`가 Static/Label/Line/Background/Primary/Secondary/Priority 그룹을 1:1 미러). 아래 §#96 절이 현행 정본이고, 그 아래 TEA-293/TEA-295 표는 **이력 보존용**입니다.

## #138 우선순위 UI 은퇴 — 우선순위 색 토큰 존치 여부 (2026-07-22)

#135(#133 홈 디자인 싱크)로 홈이 flat 리스트가 되며 중요도 3섹션(지금/이어서/나중에)이 사라졌고, 이어진 #138에서 **우선순위를 조작·표시하는 UI가 제품에서 전부 은퇴**했습니다: 할 일 추가/상세 시트의 우선순위 칩(core:ui `PriorityPickerChip`) 삭제 · 상세 시트 헤더 체크서클의 중요도 틴트 제거 · 홈 카드 리딩 체크서클 중립색 복귀. 데이터는 그대로입니다 — `tasks.importance` 컬럼·서버 계약은 불변이고 AI/서버가 계속 값을 채웁니다(사용자가 만든 할 일은 `LOW` 고정).

**토큰은 이번에 하나도 바꾸지 않았습니다.** 다만 소비 지형이 크게 줄었습니다:

| 토큰 | #138 이전 소비처 | 현재 소비처 |
|---|---|---|
| core:ui `UntangleColors.priority(Importance)` 확장 | todo 홈 카드 체크서클 틴트 · todo/chat 상세 시트 우선순위 칩 · chat 확정 카드 배지 | **chat 확정 카드 ⚑ 배지 하나뿐** |
| designsystem `priorityHigh`/`priorityMedium`/`priorityLow` 트리플 슬롯 | 위 + danger 톤 재사용 | 위 배지 + **danger 톤 재사용**(`UntangleDialog(destructive)`·`UntangleErrorState` 기본 아이콘 틴트·삭제 메뉴 글자/글리프 — 전부 `priorityHigh.strong`) · `UntangleChip.Mint`(`priorityLow`) · `UntangleIconCircle` 계열 예시 |

### 디자이너 확인 필요 (#138 신규 질문)

| # | 질문 |
|---|---|
| 1 | **우선순위 개념을 제품에서 완전히 뺄 예정인가요?** 지금은 "UI만 은퇴, 데이터는 유지"(AI가 붙인 중요도를 chat 확정 카드 배지에서만 보여줌) 상태입니다. 완전히 뺀다면 `priorityHigh/Medium/Low` **색 3종의 존치 여부**를 결정해야 합니다 — 배지가 사라져도 `priorityHigh`는 사실상 **danger(경고·삭제·에러) 톤**으로 쓰이고 있어서, 그 경우엔 "우선순위 색"이 아니라 **`danger`/`warning` 시맨틱 슬롯으로 리네임**하는 편이 정확합니다(현재 앱엔 별도 danger 슬롯이 없습니다 — #96 절 참고). |
| 2 | 반대로 **우선순위 UI를 되살릴 계획**이 있다면(예: 정렬·필터·배지 복귀) 알려주세요. 색 토큰과 `Importance`→색 매핑(core:ui 확장)은 지우지 않고 남겨 뒀으므로 되살리는 비용은 낮습니다. |

## #133 홈("오늘 할 일") 화면 목업 정합 — 편차 기록 + 질문 (2026-07-22)

claude.ai/design 목업(`Tangle Prototype.dc.html`, `data-screen-label="4. 오늘 할 일 (홈)"`)대로 홈 화면을 재구현하면서(#133) 목업 값과 현행 토큰이 어긋난 지점입니다. **색·타이포·shape 토큰 값은 이번에 하나도 바꾸지 않았고**(신설은 목업 체인 글리프 `UntangleIcons.Link` 아이콘 1종뿐), 아래는 전부 "어떻게 처리했는지 + 확인 요청"입니다.

| # | 지점 | 목업 값 | 현행 처리 | 판정 |
|---|---|---|---|---|
| 1 | 완료 카드 룩 | 배경 `#D5C9FF`(Violet200) + 제목 `#9D80FC` + 취소선 | **현행 룩 유지**(흰 카드 + 중요도 틴트 채움 체크 + `label.neutral` 취소선 제목) — 사용자 결정 | 미채택 — 확인 필요 |
| 2 | 중요도 낮음(Low) 체크 링 색 | 카드2 회색 `#B2B2C0`(= `label.alternative`) | `#96` 결정대로 **Low = Green500**(`priorityLow.strong`) | 편차 — 확인 필요 |
| 3 | 체크 링 굵기 | 2px | **1px**(`dimens.hairline` — #97 Q3 사용자 확정) | 현행 유지 — 재확인 요청 |
| 4 | 타이포 3건 | 타이틀 22/700 · 날짜 줄 13/500 · 하위 행 라벨 13/500 | 각각 `title1`(24 SemiBold) · `body3`(14 Medium) · `body3` | 최근접 스냅 — 확인 필요 |
| 5 | 진행률 칸 높이 | 6px | 홈 전용 **로컬 상수 6dp**(`dimens.progressTrack`=8은 **불변**) | 토큰 미변경 — 슬롯화 여부 확인 |
| 6 | 헤더 요약 줄 | "N개 완료 · M개 남음" | **미구현**(사용자 결정 — 진행률 칸이 단독 전달) | 미채택 — 의도 확인 |
| 7 | 예상 시간 "약" 접두 | 카드2 "약 1시간" | "1시간"(접두 미구현) | 프로토타입 문구로 판단 — 확인 필요 |

### 디자이너 확인 필요 (#133 신규 질문)

| # | 질문 |
|---|---|
| 1 | **완료 카드**를 목업처럼 라벤더 배경(`#D5C9FF`) + 보라 제목(`#9D80FC`)으로 갈까요? 이번엔 사용자 결정으로 **현행 룩(흰 카드 + 취소선)을 유지**했습니다. 채택하려면 **토큰 신설이 필요**합니다 — 제목의 `#9D80FC`는 `primary.normal`(Violet400)과 동치라 그대로 쓸 수 있지만, 배경 `#D5C9FF`는 원시 팔레트에 `Violet200`으로만 있고 **대응하는 시맨틱 슬롯이 없습니다**(primary 램프가 lighter=V100 / light=V300 / normal=V400이라 V200 단계가 비어 있음). |
| 2 | 목업 카드2의 체크 링이 **회색 `#B2B2C0`**(= `label.alternative` = Gray400)입니다 — 이게 **"중요도 미지정" 상태**를 뜻하나요, 아니면 **낮음(Low)이 회색**이어야 하나요? 현행 코드는 `#96` 결정(Priority/Low = Green 계열)대로 **Low = Green500**이고, 스키마상 **미지정은 LOW로 폴백**합니다(미지정 전용 색이 없음). |
| 3 | 체크 링 굵기가 목업에선 **2px**인데 현행은 **1px**입니다(`dimens.hairline` — 위 #97 Q3에서 24×24·1px로 확정한 값). 1px 유지가 맞나요? |
| 4 | 목업 폰트가 토큰 사다리의 중간값이라 **최근접 토큰으로 스냅**했습니다: 타이틀 **22/700 → `title1`(24 SemiBold)**, 날짜 줄 **13/500 → `body3`(14 Medium)**, 하위 행 라벨 **13/500 → `body3`**. 새 슬롯이 필요한 값인가요, 스냅으로 충분한가요? |
| 5 | 홈 진행률 칸 높이가 목업 **6px**인데 `dimens.progressTrack`은 **8**입니다(#97 Etc/Progress 실측). 이번에 카드 진행률 바가 제거되면서 홈에 `progressTrack` 소비처가 남지 않아 **토큰은 그대로 두고 홈 전용 6dp 로컬 상수**를 썼습니다 — 별도 슬롯이 필요한가요, 8로 통일할까요? |
| 6 | 목업 헤더의 요약 줄 **"N개 완료 · M개 남음"** 은 사용자 결정으로 뺐습니다(진행률 칸이 같은 정보를 단독 전달) — 의도상 반드시 필요한 줄인가요? |
| 7 | 카드2의 **"약 1시간"** 에서 **"약" 접두**는 프로토타입 문구로 보고 미구현했습니다("1시간"으로 표기) — 실제 카피에 필요한가요? |

## #97 컴포넌트 시트 정합 — radius 재피닝 + 컴포넌트 질문 (2026-07-10) — 현행 정본(radius·컴포넌트)

"[Component] Btn/Chip/Etc" 시트와 [Icon] 시트(`31:1011`)를 아톰에 정합하면서(#97), 코드 radius 토큰을 디자이너 **Round 스케일(Basic 0/5/10/15/20/25/30/35/40 + Extra 4/12)** 로 전면 재피닝했습니다. 실측이 확인된 슬롯과 "스케일 최근접 스냅"(확인 필요)을 구분해 기록합니다:

| 슬롯 | 구 값 → 새 값 | 판정 | 근거 |
|---|---|---|---|
| `xs` | (신설) → **5** | **실측** | Btn/Checkbox_b `110:876` rx5 · Chip(Btn)/Level `82:932` r5 · 카드 "다음 작업" 행 — 소비 전환은 #99/#100 |
| `sm` | 8 → **10** | 근사 스냅 — **확인 대기** | 스케일에 8 없음 → Basic 10 채택 |
| `md` | 12 → 12 (불변) | 확정 | Extra 12와 일치 |
| `lg` | 16 → **15** | 근사 스냅 — **확인 대기** | 스케일에 16 없음 → Basic 15 채택 |
| `card` | 24 → **20** | **실측** | 컴포넌트 시트 카드류 r20 |
| `xl` | 24 → **20** | card 연동 | 별도 실측 없음 — card와 동치 유지 |
| `sheet` | 32 → **30** (top-only 유지) | 근사 스냅 — **확인 대기** | 스케일에 32 없음 → Basic 30 채택 |
| `pill` | percent 50 (불변) | 확정 | 완전 라운드 관례 |
| `dimens.progressTrack` | 6 → **8** | **실측** | Etc/Progress 트랙 높이 8 |

### 디자이너 확인 필요 (#97 신규 질문)

| # | 질문 |
|---|---|
| 1 | **Level 칩 Medium 글자색**이 High/Low(각 Priority `strong`=500)와 달리 **Nomal(Yellow300)** 로 정의돼 있습니다 — 의도인가요, 오기인가요? |
| 2 | **Btn/Icon** 프레임 설명은 40×40인데 실노드는 **44×44 흰 사각 r10**입니다 — 어느 쪽이 정본인가요? ~~(사각 스타일 아이콘 버튼 Btn/Box·Btn/Icon 코드 반영은 #99로 이연 — 답변 확정 후 진행)~~ **→ 사용자 결정으로 확정(#99/#100): 44×44 흰 사각 r10 채택.** `UntangleIconButton`에 `UntangleIconButtonShape { Circle, Box }` shape 축 신설(Box=44dp·`shapes.sm` r10·`background.basic`, 유틸 아이콘 버튼 배선). 디자이너 40 vs 44 최종 확인은 여전히 환영. |
| 3 | **Btn/Checkbox_r** 디자인은 24×24·1px 링인데 현행 구현은 28dp·2dp 링입니다 — 홈 카드 재구현(#99) 때 24/1px로 맞출까요? **→ 사용자 결정으로 확정(#99): Circle 링 2dp→1px(`dimens.hairline`) 재피닝.** 기본 `size`는 `dimens.checkCircle`(28dp) 유지(전역 리사이즈 회피) — todo 카드는 이미 `size=24dp` 명시 전달이라 24×24·1px 정본 정합. |
| 4 | **확인 다이얼로그(제목/본문/버튼) 디자인이 없습니다** — 앱에 필요해 시스템 토큰 정합의 임의 설계(`UntangleDialog`)를 사용자 승인 하에 도입했습니다(#97). 디자인 제작을 요청드립니다(도착 시 재정합). |
| 5 | **Etc/Dialogue**의 backdrop blur 4dp는 Compose 표준으로 표현이 없어 미적용(플랫폼 편차)이고, 오버레이 알파가 **50%** 로 scrim(30%)과 다릅니다 — 별도 시맨틱 슬롯이 필요한 값인지 확인 부탁드립니다. |
| 6 | **Btn/Send Pressed 색(primary.strong)** 은 코드에서 press-shrink 모션(0.95 스케일)으로 대체 중입니다 — 색 스왑 대신 모션 유지로 괜찮은가요? |

기록(질문 아님): **TextField 컨테이너 3종**(Aichat=pill+보더 / Memo=12 라운드 박스 / Taskplus=언더라인)은 아톰이 아니라 조합 소관으로 판정 — 화면 재구현 #98에서 `UntangleTextField`의 `shape`/`backgroundColor` 파라미터 조합으로 처리합니다.

## #96 시맨틱 레이어 재구조 (2026-07-10) — 현행 정본

원시 팔레트는 변경 없음(Figma 변수 정의와 완전 동일 확인). 시맨틱 슬롯을 디자이너 그룹 구조로 재편하면서 **값이 실제로 바뀐 역할**은 아래와 같습니다:

| 역할(구 슬롯 → 새 슬롯) | 구 값 → 새 값 | 근거 |
|---|---|---|
| **기본 액션색 (primary → primary.normal)** — FAB·체크 완료·프로그레스 fill·커서 | **Violet 500 → Violet 400** | 디자이너 Primary/Nomal 채택(사용자 결정). 구 500은 `primary.strong`으로 존치 |
| 체크 완료 fill (checkChecked → primary.normal) | Violet 500 → Violet 400 | primary 결정에 연동 |
| 진한 브랜드 변형 (primaryDeep·lavenderInk → primary.dark) — send 버튼·배지 글자 | Violet 700 → Violet 600 | 램프 dark=600 (디자이너 5단 램프 lighter/light/normal/strong/dark) |
| 보조 텍스트 (inkSoft → label.neutral) — 섹션 헤더·카운터 | Gray 500 → Gray 600 | 디자이너 Label 사다리에 500 없음 → Neutral(600) 채택 |
| 완료 텍스트 (doneText → label.neutral) | Gray 500 → Gray 600 | 위와 동일 |
| 중요도 배지 글자 (badgeForeground → priority*.strong) | High Red600·Medium Yellow700·Low Gray600 → **각 500** | Priority 트리플이 light/normal/strong = 50/300/500으로 단일화 |
| **중요도 낮음 (priorityLow)** | **Gray 400/100/600 → Green 50/300/500** | **헤드라인 변경** — Figma Priority/Low가 Green 계열로 정의됨(구 "그레이 후퇴" 판단 폐기) |
| 시트 스크림 base (scrim) | Common100(#121212) @30% → **Background/Dim=Gray900(#1A1A24) @30%** | 디자이너 Dim 슬롯 기준으로 교체 |
| 아이콘 서클 웜/그린 계열 글자 (peachInk·mintInk) | Yellow 700·Green 700 → 각 500 | priorityMedium/Low `.strong` 재사용으로 흡수 |

값 등가 remap(전수)과 새 구조 정의는 GitHub issue #96 및 `core/designsystem/.../theme/UntangleColors.kt` 참조. 삭제된 앱 발명 슬롯: paper*·ink*·white·primaryDeep/Light/Tint·lavender*·peach*·mint*·noteYellow·slab1/2·danger·borderStrong·check*·doneText (반투명 합성 `border`/`scrim`만 앱 전용 extra로 생존).

### 디자이너 확인 필요 (#96 신규 질문)

| # | 질문 |
|---|---|
| 1 | **기본 액션색을 Primary/Nomal(V400 #9D80FC)로 채택**했습니다(구 V500). FAB·체크·프로그레스가 모두 한 단계 밝아지는데 의도와 맞나요? (Strong V500이 기본이면 이니셜라이저 1곳 교체) |
| 2 | 보조·완료 텍스트를 Label/Neutral(**Gray600**)로 올렸습니다(구 Gray500 — Label 사다리에 500이 없음). 의도 맞나요? |
| 3 | **중요도 낮음을 Green 계열로 전환**했습니다(Figma Priority/Low). 구 "그레이로 시각 후퇴" 방향과 상충하는데 Green이 정본 맞나요? |
| 4 | 에러/위험색은 별도 슬롯 없이 `priorityHigh.strong`(Red500 뮤트)을 재사용합니다 — TEA-293 질문 승계: 에러에도 이 톤인가요, 별도 시스템 레드가 생기나요? |
| 5 | Secondary(Cyan) 램프를 시맨틱 그룹으로 실체화했지만 아직 소비 UI가 없습니다 — 어떤 용도로 설계하셨나요? (TEA-293 Cyan 질문 승계) |
| 6 | Figma 변수 표기 "Nomal"(Label·Primary)·"Lighviolet"(Background) 오탈자로 보입니다 — 코드는 `normal`/`lightViolet`로 명명했습니다. Figma 쪽 정정 가능한가요? |
| 7 | 웜(구 피치) 계열 아이콘 서클은 여전히 Yellow(오커) 대체입니다(팔레트에 오렌지 없음) — TEA-293 질문 승계. |

## 타이포 싱크 (#96)

Figma Font 정본(🔺07/10) 대조 결과 델타 1건만 반영: `subtitle1` letter spacing 0% → **-1%**. 나머지 15슬롯 변경 없음.

---

# 이하 이력 보존 (TEA-293/TEA-295 — #96로 대체됨)

## 색 매핑 (TEA-293 — 대체됨)

| 역할(앱 시맨틱 토큰) | 선택한 스케일 | 값 | 질문/비고 |
|---|---|---|---|
| 화면 배경 (paper) | Gray 50 | #F9F9FB | |
| 가라앉은 표면 — 입력바/버튼 배경 (paperSunk) | Gray 100 | #F1F1F5 | |
| 표면 경계 — 체크 테두리 등 (paperEdge) | Gray 200 | #E4E4E9 | |
| 본문 텍스트 (ink) | Gray 900 | #1A1A24 | Common 100(#121212)이 아니라 Gray 900을 본문으로 봤습니다 |
| 보조 텍스트 (inkSoft) | Gray 500 | #8C8CA0 | 400/600 중 선택 여지 |
| **브랜드 주 액션 (primary)** — FAB·체크 완료·프로그레스 | **Violet 500** | #7C5CFC | **가장 중요한 확인**: 주 액션이 500인지 600(#6A45E7)인지 |
| 브랜드 진한 변형 (primaryDeep) — send 버튼 | Violet 700 | #5734C4 | |
| 브랜드 밝은 변형 (primaryLight) — 액티브 칩 텍스트 | Violet 400 | #9D80FC | |
| 브랜드 틴트 (primaryTint) — 액티브 칩 배경 | Violet 100 | #EAE4FF | |
| 아이콘 서클 · 퍼플 계열 | Violet 400 / 50 / 700 | | 아이콘색/원 배경/텍스트 |
| 아이콘 서클 · 웜 계열 (구 피치) | Yellow 500 / 50 / 700 | #BE8A42… | **팔레트에 오렌지가 없어 Yellow로 대체** — 의도 맞나요? |
| 아이콘 서클 · 그린 계열 | Green 500 / 50 / 700 | #6F958B… | |
| **에러/위험 (danger)** | **Red 500** | #C75D5D | 목업의 선명한 빨강(#BA1A1A)보다 **많이 뮤트**됩니다 — 에러에도 이 톤인가요, 별도 시스템 레드가 생기나요? |
| 우선순위 P1 (긴급) | Red 500 / 50 / 600 | | 좌보더/배지배경/배지글자 |
| 우선순위 P2 (중요) | Yellow 500 / 50 / 700 | | |
| 우선순위 P3 (여유) | Violet 400 / 100 / 700 | | |
| 우선순위 P4 (가벼움) | Gray 400 / 100 / 600 | | |
| 완료 텍스트 (doneText) | Gray 500 | #8C8CA0 | |
| 구분선/헤어라인 (border) | Gray 300 @30% | | 반투명 사용 관례 유지 |
| 시트 스크림 (scrim) | Common 100 @30% | | |
| **Cyan 스케일** | (미사용) | | 현재 소비하는 역할이 없습니다 — 어떤 용도로 설계하셨나요? |

## 중요도 3단계 매핑 (TEA-295 — 대체됨: #96에서 트리플이 light/normal/strong=50/300/500으로 재정의, Low는 Green 전환)

> 제품 정본(`docs/product/screen-flow-v1.md` §0.3)이 할 일의 중요도를 **높음/중간/낮음 3단계**로 확정하면서, 위 표의 "우선순위 P1~P4" 4행을 아래 3행이 **대체**합니다(토큰 슬롯 `priorityP1~P4` → `priorityHigh/Medium/Low`). 색 트리플(좌보더/배지배경/배지글자)은 TEA-293에서 이미 검토 요청드린 조합을 재사용했고, 새 팔레트 단계 조합은 만들지 않았습니다 — 개발 판단 매핑이므로 단계 선택이 의도와 다르면 알려주세요.

| 중요도(앱 시맨틱 토큰) | 선택한 스케일 (좌보더/배지배경/배지글자) | 근거 | 질문/비고 |
|---|---|---|---|
| 높음 (priorityHigh) | Red 500 / 50 / 600 | 구 P1(긴급) 트리플 승계 — 경각용이되 뮤트 레드(#C75D5D)라 "실패감 금지" 원칙(REQ-TD-7)과 정합 | |
| 중간 (priorityMedium) | Yellow 500 / 50 / 700 | 구 P2(중요) 트리플 승계 — 웜 뉴트럴 톤 | **중간이 기본값**(수동 추가·AI 제안 모두 기본 "중간")이라 리스트에서 가장 자주 보입니다 — 옐로(오커) 계열로 괜찮은가요? |
| 낮음 (priorityLow) | Gray 400 / 100 / 600 | 구 P4(가벼움) 트리플 승계 — 시각적으로 후퇴 | |
| (은퇴) 구 P3 | Violet 400 / 100 / 700 | 브랜드 주 액션색(Violet — FAB·체크·프로그레스)과의 충돌 회피를 위해 3단계 축소 시 제외 | 브랜드색을 중요도 표기에 재사용하지 않는 판단, 맞나요? |

배지 기본 라벨은 **높음/중간/낮음**으로 교체했습니다(구 "지금 가장 중요/중요/여유 될 때/언젠가 · 가벼움" 마이크로카피 폐기).

## 타이포 (TEA-293 — 정보 공유; #96에서 subtitle1 -1% 델타만 추가 반영)

Pretendard(가변 폰트 번들) + Display1~Caption2 16종을 Figma 변수 정의 그대로 코드 슬롯화했습니다(`typography.title2` 식 1:1). Button1/2의 line-height 100%는 단일행 버튼 전제로 적용했습니다.

## 회신 방법

이 문서에 코멘트하거나 GitHub issue #96에 답글로. 확정되면 `design-token-sync` 절차로 값만 재조정합니다(구조 변경 없음 — `UntangleLightColors` 이니셜라이저의 팔레트 참조만 교체).
