# :core:ui — 여러 피처가 공유하는 stateful 컴포넌트

> 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할·경계
- designsystem 아톰과의 구분선은 **상태·조합의 유무**이지 도메인 결합이 아니다 — 이 모듈도 도메인 타입은 모른다.
- **도메인 타입은 시그니처에 올라올 수 없다**: core는 feature를 의존할 수 없고(계약 §1.2) 공유 도메인 버킷도 없다. 컴포넌트는 원시값·리소스 id·slot만 받아 그린다. 도메인 enum을 받아야 하는 경계는 그 enum을 소유한 피처가 갖는다.
- **소비 피처가 하나면 조합 컴포넌트라도 여기 올라오지 않는다** — 2번째 소비자가 생길 때 승격한다.

## 여기 두는 것
| 자리 | 제약 |
| --- | --- |
| `component/` 공유 컴포넌트 (`UntangleCheckRow`·`UntangleScreenHeader`·`UntangleReportSheet`·상태 뷰 2종(빈·로딩)+`StatusColumn`·`AttributePicker.kt`의 칩(`AttributeChip`·`AttributeDropdownMenu`·`MemoToggleChip`·`EstimatePickerChip`)) | 값 전부 hoisted, 문구·아이콘·콜백은 호출부가 넘긴다. 저장·포커스 타이밍 같은 **정책은 컴포넌트가 갖지 않는다**(계약 세부는 각 파일 KDoc). |
| `estimateLabel(minutes)` (`AttributePicker.kt`) | 분 → 라벨 변환의 **앱 전체 단일 구현**. 소비처는 이 함수를 호출할 뿐 자체 포맷을 두지 않는다 — 벌이 갈리면 카드와 시트 칩이 같은 값을 다르게 표기한다. 문구가 리소스라 `@Composable`이다. |
| `focusLabel(seconds)`·`focusDurationLabel(minutes)` (`LocaleFormatting.kt`) | 누적 집중 시간의 표시 문구. `focusLabel`은 나머지 초를 버리고 1분에 못 미치면 `null`이라 호출자는 배지를 그리지 않는다. todo `TodoCard`·timer `TimerSubtaskList`·이 모듈의 `EditSheet`가 함께 쓴다. |
| `WheelColumn(width, items, selected, onSelect, label)` · `WHEEL_POPUP_HEIGHT` · `clockHour12`·`isAfternoon`·`clockLabel` (`WheelColumn.kt`) | 휠 팝업의 한 열과 높이, 12시간제 시각 라벨. `WheelColumn`과 높이는 `internal`이고 `ClockWheelPopup`과 `DurationWheelPopup`이 함께 쓴다. 시계·알림 휠은 좌우 `space3`, 소요시간 휠은 `space4`, 선택 띠는 `space2`를 쓴다. `clockHour12`·`isAfternoon`은 이 모듈의 `clockRangeLabel`이 쓴다. `clockLabel(time)`(컴포저블)과 `Context.clockLabel(time)`은 같은 `ui_time_*` 키를 고르고, 일정 줄, plan(타임라인·끌기 라벨·입력 칩·`PlanRoute` 스낵바 문구), chat `PlannedDateLine.kt`가 쓴다. |
| `Context.clockRangeLabel(start, end)` (`ClockRangeLabel.kt`) | 시각 범위 문자열("오전 10:00 ~ 11:30")의 앱 전체 단일 구현. 끝이 시작과 같은 오전·오후면 끝의 오전·오후를 생략하고, 자정을 넘긴 끝도 받은 시각 그대로 적는다("오후 11:00 ~ 오전 1:00"). 소비처는 chat `PlannedDateLine.kt`(날짜 줄은 chat에 남는다)와 plan 목록 보기의 시각 범위(`ClockRange`)이고, 피처에 사본을 두지 않는다 — 사본이 생기면 두 화면의 오전·오후 표기가 갈린다. 문구는 `ui_time_range`·`ui_time_range_end_same_meridiem`이고 `ClockRangeLabelTest`(Robolectric)가 잠근다. |
| `ClockWheelPopup(time, onSelect, onDismissRequest, minuteStep)` (`ClockWheelPopup.kt`, `internal`) | 오전/오후·시·분 시각 휠 팝업. 소비처는 `StartTimeRow` 하나이고 `minuteStep` 5분 눈금으로 쓴다(기본은 1분 눈금). 눈금 처리와 `onSelect` 시점은 KDoc. 휠 문구는 `ui_wheel_*`다. |
| `DurationWheelPopup(minutes, maxHours, minMinutes, onSelect, onDismissRequest, minuteStep, horizontalPadding)` (`DurationWheelPopup.kt`) | 시간·분 길이 휠 팝업. 소요시간(12시간·5분 눈금·최소 5분, 좌우 `space4`, `EditSheet`)과 알림 간격(23시간·1분 눈금·최소 0분, 좌우 `space3`, `ReminderRow`)이 인자만 달리해 쓴다. 0시간일 때는 최소보다 짧은 분을 목록에서 빼고(소요시간 휠의 0분), 시간 열을 0으로 돌려 합계가 최소보다 작아지면 최소로 올려 내보낸다. 휠은 바뀐 `selected`·목록을 따라 그 눈금으로 옮겨진다. 그래서 소요시간 휠로는 값을 비울 수 없다. |
| `DateSheet(day, startTime, remindBeforeMinutes, today, onConfirm, onDismiss, onClear)` (`DateSheet.kt`) · `ScheduleRow`·`ScheduleTrailingGlyph`·`StartTimeRow`·`ReminderRow`·`EditSheetRowSpec` (`ScheduleRows.kt`) · `DayNumber`·`DayOfWeek.labelRes()` (`DayCircle.kt`) · `ScheduleDraft` (`ScheduleDraft.kt`) | 날짜·시작 시각·알림 시트와 그 일정 줄, 수정 시트 일정 초안의 규칙(`ScheduleDraft`, 소비처는 todo·plan·chat 수정 시트). `LocalDate`·`LocalTime`·알림 간격 `Int?`(분)만 주고받아 호출부 State 타입이 시그니처에 올라오지 않는다. 초안·표시 월은 시트 안 `rememberSaveable`이 쥐고 확정(✓·빠른 선택)만 `onConfirm`으로 나간다. 날짜 지움은 `onConfirm`의 날짜 타입을 넓히지 않고 `onClear`로 따로 받는다 — 날짜가 있는 채로 열었고 `onClear`를 넘긴 호출부에서만 빠른 선택 "오늘" 자리에 "없음"이 보이고, 누르면 바로 닫힌다. 날짜·시작 시각·알림을 비우는 일은 호출부가 한다. `EditSheet`는 `EditSheetSchedule.onClear`를 그대로 넘긴다. 문구는 이 모듈의 `ui_` 키(`ui_date`·`ui_cd_close`·`ui_date_sheet_*`·`ui_schedule_*`·`ui_reminder_*`·`ui_week_day_*`·`ui_none`)다. 소비처는 plan(입력 시트·주 줄)·todo(밀어서 연 시트)·`EditSheet`. 줄 높이·줄 이름 글자 스타일·알림 메뉴 위치는 `ScheduleRowSpec`이, 값·글리프 색 기본(Gray500 보조색)은 `ScheduleRow`·`ScheduleTrailingGlyph`가 정한다. 줄 이름은 날짜 시트의 `DateSheetRowSpec`에서 `body2`(Regular 16), 수정 시트의 `EditSheetRowSpec`에서 `body1`(Medium 16)이다. |
| `EditSheet` · `EditSheetSubtask` · `EditSheetSchedule` · `UntangleDeleteButton` (`EditSheet.kt`) | 할 일·계획·채팅의 「할 일 수정」 시트. 초안은 호출부(계획·할 일은 ViewModel, 채팅은 래퍼 컴포저블)가 쥐고 이 시트는 값과 콜백만 받는다. 완료 체크·쪼개기·삭제·작업 시작은 콜백, 일정 줄은 `EditSheetSchedule`, 집중 시간은 0이 아닌 값을 넘긴 호출부에서만 그린다. 하위 작업은 받은 순서대로 그리고, 행을 길게 눌러 끌어 놓으면 `onReorderSubtasks`로 놓은 뒤의 id 순서를 알린다(`sh.calvin.reorderable`의 `ReorderableColumn`) 완료 행은 끌리지 않고 미완료 행은 완료 행 아래로 놓이지 않는다 — 호출부가 완료 행을 완료 시각으로 다시 늘어놓기 때문이다. 닫기·저장·폐기·삭제 콜백은 시트가 내려간 뒤에 부르고, 고친 값이 있는 채 닫으려 하면 `onRequestClose`를 바로 불러 호출부가 폐기 확인을 띄우게 한다. 문구는 `ui_edit_sheet_*`와 삭제의 `ui_delete`다. 삭제 버튼 `UntangleDeleteButton`은 채팅 녹음 바의 휴지통도 쓴다. 바깥 여백은 호출부가 준다. |
| `AddTaskSheet(minutes, onMinutesChange, onSubmit, onDismiss, leadingChip, overlay)` (`AddTaskSheet.kt`) | 할 일 탭·계획 탭의 + 입력 시트(Figma Sheet/Add). 제목·메모 초안과 포커스 순서는 시트가 쥐고, 소요시간 값은 호출부가 쥔다. 두 탭 모두 보내기 버튼과 IME 완료로 저장하고, 계획 탭은 날짜 칩(`leadingChip`)을 더하며 날짜 시트를 `overlay`로 띄운다. `overlay`가 받은 콜백은 위 창이 닫힌 뒤 제목에 키보드를 다시 붙인다. 시트는 펼친 상태로 시작하고, 열고 닫을 때의 위치를 키보드 진행률(`ImeRide`)에 묶는다 — 시트 자체 애니메이션과 IME 애니메이션이 겹치면 앵커 재시작으로 시트가 키보드에 가려진다. |
| `ExpandChevron(expanded, onToggle, contentDescription, size, collapsedTint, expandedTint)` (`ExpandChevron.kt`) | 하위 작업 카드의 펼침 꺾쇠. Arrow_d를 펼치면 180° 돌리고 두 색 사이를 바꾼다. 크기와 색은 쓰는 탭이 넘긴다 — todo `TodoCard`는 24dp·`label.neutral` 한 색, plan 목록 카드는 20dp·`label.strong` 한 색이다(Figma flow 02). 섹션 머리줄의 화살표는 이 컴포넌트가 아니다(plan이 그린다). |
| `SelectionHeader(count, onClose, onToggleSelectAll)` · `SelectionActionBar(enabled, chatEnabled, onMoveDate, onChat, onDelete)` (`SelectionBars.kt`) · `HeaderMenu(expanded, items, onDismissRequest)` · `HeaderMenuItem(label, icon, onClick)` (`HeaderMenu.kt`) | 할 일 탭과 계획 탭이 함께 쓰는 선택 모드의 머리 자리(✕ · N개 선택됨 · 모두 선택), 하단 바 자리의 동작 막대(날짜 옮기기 · 채팅 · 삭제), 헤더 ⋯ 메뉴. 상태를 갖지 않는다 — 고른 개수·항목 사용 가능 여부·메뉴 열림은 쓰는 탭이 넘기고, 메뉴를 닫는 것도 쓰는 탭이 한다. 선택 막대 아래의 탭 제목은 쓰는 탭이 그린다. 메뉴 항목과 그 순서는 쓰는 탭이 정하되 작업 선택 · 소식 · 설정은 이 순서로 넘기고 문구는 `ui_menu_*`를 함께 쓴다. 메뉴 폭(240)과 위치(⋯ 오른쪽의 + 버튼 오른쪽 끝, 두 버튼 상단)는 부품이 정한다. 동작 막대는 `UntangleBottomBar` 컨테이너에 그려 선택 모드에 들고 날 때 목록 아래 높이가 바뀌지 않고, 삭제는 `redVivid`다. 문구는 `ui_selection_*`·`ui_cd_close`·`ui_delete`(수정 시트와 함께 쓴다)다. |
| `component/UiTextExtensions.kt` | `core:common`이 compose-free라 ViewModel·Repository가 만든 문구는 해석되지 않은 `UiText`로 올라오고, 푸는 일은 이 층이 한다(`asString()`=컴포지션 / `resolve(context)`=코루틴). |
| `AnalyticsExtensions.kt` | `LocalAnalyticsHelper`·`LocalSessionRecorder`는 **fallback 없음**(미제공 시 `error`). `TrackScreenViewEvent`가 GA4와 세션 리플레이를 **한 자리에서** 몬다 — 같은 화면이 두 이름을 가지면 나중에 둘을 조인할 수 없다. 기본값·이벤트 이름은 `AnalyticsExtensionsTest`가 잠근다. |
| `JankStatsExtensions.kt` + `jank/` 패키지 | 집계형 수집기(`JankReporter`·`LocalJankReporter` + `src/debug`=logcat / `src/release`=no-op `@Binds` sink). 이 모듈이 `untangle.android.hilt`를 적용하는 이유다. |

- **계측 호출은 Route/호스트 컴포저블에 둔다** — CompositionLocal이 fallback 없이 사는 조건이다. stateless 화면에 넣으면 그 화면의 프리뷰가 provider를 요구해 깨진다. Compose 테스트는 명시적으로 provide해야 하고, app이 `MainActivity.setContent`에서 Hilt 인스턴스를 provide한다.

## 여기 두지 않는 것
- stateless 아톰·테마 → `core:designsystem`.
- 한 피처만 쓰는 컴포넌트 → 그 피처 `presentation/`.
- 도메인 enum ↔ 색/문구 매핑 → 그 enum을 소유한 피처. designsystem이 순수 색 슬롯(`priorityHigh/Medium/Low`)만 노출하는 것과 짝이다.
- ViewModel·도메인 규칙·데이터 접근 → `core:common` / 피처 `domain`·`data`.

## 의존성
- 의존 가능: `:core:common`, `:core:designsystem`(implementation), `:core:analytics`(**api**), `androidx.metrics.performance`(**api**).
- 두 `api`는 취향이 아니다 — `AnalyticsHelper`·JankStats 타입이 이 모듈 확장의 public 시그니처에 올라가 소비자가 타입을 보지 못하면 호출할 수 없다. 계측 seam 자체는 compose-free로 `:core:analytics`에 남고 **Compose 결합분만** 여기 온다.
- 금지: `:core:navigation`, data 계층, 모든 `:feature:*`·`:app`.
- 소비처: `untangle.android.feature`를 적용한 `:feature:*`(notification·widget 제외)와 `:app`(공유 컴포넌트 · jank/analytics 확장).

## 함정
- ⚠️ 시트 안의 포커스·키보드 핸들(`LocalFocusManager`·`LocalSoftwareKeyboardController`)은 **반드시 시트 콘텐츠 안에서** 읽는다 — `ModalBottomSheet`은 자체 window라 바깥에서 읽은 핸들은 메인 window를 가리켜 IME를 내리지 못한다. 내릴 때 순서는 `hide()` → `clearFocus(force = true)`(hide는 입력 세션 위임이라 포커스를 먼저 풀면 no-op).
