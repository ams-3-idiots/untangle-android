# :feature:widget — 홈 화면 할 일 위젯

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈만의 제약을 적는다.

## 역할
- 홈 화면 위젯에 할 일 목록을 그 위젯에 들어가는 만큼 그린다 — 오늘 위젯은 **오늘 남은 상위 할 일**, 보관함 위젯은 **날짜 없는 남은 상위 할 일**(샘플 제외)이다. 두 목록은 겹치지 않는다. 헤더 숫자는 크기와 무관하게 조건을 만족하는 행의 전체 개수다.
- 오늘·보관함 위젯은 `TaskListWidget` 세션 하나를 쓰고, 읽는 행·체크 전이·머리 제목·링크(`TaskListWidgetSpec`)만 종류가 정한다. 체크가 어느 전이를 쓸지는 행의 날짜 값이 아니라 체크가 나온 위젯이 정한다.
- 캘린더 하루 위젯은 같은 행 가운데 **끝 시각이 지나지 않은 것**만 시작 시각 순서로 그린다. 끝 시각이 지나는 것만으로 목록이 바뀌므로 갱신 계기가 하나 더 있다(`## 갱신`).
- 할 일을 읽지 않는 1×1 바로가기 위젯(`ShortcutWidget`: + 와 마이크)도 둔다. 아이콘 하나가 진입 하나를 보낸다(아래 `## 바로가기 위젯`).
- 갱신은 `tasks` 변경 관찰자(`TodayTasksWidgetUpdates`)가 소유한다. 체크 동작은 갱신을 직접 부르지 않는다 — 열려 있는 Glance 세션이 같은 Room 관찰로 다시 그린다.
- `app → feature:widget → core:database · core:common · core:designsystem · core:analytics · core:deeplink` — **다른 feature 모듈을 모른다.** 판정 입력은 `TaskEntity` 컬럼 값뿐이다.
- 화면·NavKey가 없어 `untangle.android.feature`를 쓰지 않는다.
- **공개 표면은 `TodayTasksWidgetUpdates` 하나** — app이 관찰을 시작하는 데 필요한 최소다. 앱을 여는 링크는 `WidgetEntryPoint`로 얻은 목적지의 링크 인터페이스(`PlanLinks`·`TodoLinks`·`ChatLinks`)에 `Source.Widget(remainingCount, kind)`를 넘겨 만들고, 링크 문자열과 목적지 키는 모른다. 링크 형식과 왕복은 `feature:plan`의 `PlanEntryLinksTest`·`feature:todo`의 `TodoEntryLinksTest`·`feature:chat`의 `ChatEntryLinksTest`가 잠근다.
- 행 링크는 `PlanLinks.task`에 할 일 ID·`isSample`·`Source.Widget(남은 개수, 종류)`를 넘겨 만든다(형식은 `feature/plan/CLAUDE.md`). `is_sample`은 앱이 DB를 읽지 않고 샘플 여부를 알게 한다. 날짜는 싣지 않는다 — PendingIntent 동일성은 경로의 할 일 ID가 가르고, 계획 탭이 그 할 일을 다시 읽어 그 날짜로 옮긴다.

## 위젯 종류
- 세고 다시 그리고 계측하는 범위는 이 모듈의 `WidgetKind` 목록 하나가 정한다. 링크에는 `wire` 문자열만 실려 나가므로 목록은 다른 모듈이 모른다. 특정 위젯 클래스를 직접 세거나 다시 그리지 않는다.
- 종류 하나를 잇는 자리는 둘이다: `GlanceWidgetSurface.glanceWidget`의 `when`(그 종류의 Glance 위젯), 그 종류의 수신기가 부르는 `onFirstAttached(kind)`·`onDetached(kind)`·`onLastDetached()`. 매니페스트에 수신기를 더하는 것으로 끝나고 app은 바뀌지 않는다.
- 수신기의 클래스 이름과 패키지는 릴리스에 실린 뒤 바꾸지 않는다 — 이미 생성된 위젯이 새 버전과 이어지지 않는다. 그래서 먼저 릴리스된 `TodayTasksWidgetReceiver`만 `presentation`에 있고, 다른 종류는 수신기와 함께 종류별 패키지(`today`·`inbox`·`calendarday`·`shortcut`)에 있다. 여러 종류가 함께 쓰는 세션·그리기는 `presentation`, 색·글자는 `presentation.designsystem`이다.

## 화면은 Compose가 아니라 `RemoteViews`다
- Glance 코드가 `@Composable`이라 **Compose 컴파일러만** 붙이고 `untangle.android.library.compose` 규약은 쓰지 않는다 — `core:ui`와 Material3가 컴파일 클래스패스에 없어 위젯에서 부를 수 없는 컴포넌트를 부르는 실수가 **컴파일에서** 막힌다. 그 실수는 빌드가 아니라 홈 화면에서 위젯이 그려지지 않는 것으로 드러난다.
- `core:designsystem`은 색 토큰과 드로어블 때문에 의존한다. 위젯 화면은 여기서 `R`과 색 값만 가져오고, Compose 컴포넌트·아이콘·테마는 가져오지 않는다. 새 컴포넌트가 필요하면 이 모듈의 드로어블과 Glance 요소로 만든다.
- **`provideGlance`는 세션 하나당 한 번만 불린다.** 그 바깥에서 읽은 값은 세션 수명 내내 얼어붙어 갱신이 화면에 닿지 않는다 — 목록은 `provideContent` **안에서** 관찰한다. 바깥의 한 번 읽기는 첫 프레임이 빈 상태로 깜빡이지 않게 하는 용도다.
- **목록의 자식은 줄 하나당 하나다.** 구분선·행 사이 여백을 형제로 두면 자식 수가 두 배가 되어 Glance 컨테이너의 자식 상한(`WIDGET_MAX_ROWS`)에 걸린다 — 넘친 자식은 빌드도 런타임도 알리지 않고 **조용히 사라진다**.
- Glance가 위젯 인스턴스를 직접 만들어 생성자 주입이 성립하지 않는다 — 의존은 Hilt 진입점으로 꺼낸다.

## 읽는 행의 판정
- 오늘 위젯: `parent_id IS NULL` ∧ `status = 'active'` ∧ `planned_for` = 논리적 오늘 ∧ `deleted_at IS NULL` — 넷을 모두 만족하는 행만 싣는다. 샘플도 싣는다.
- 보관함 위젯: `parent_id IS NULL` ∧ `status = 'active'` ∧ `planned_for IS NULL` ∧ `deleted_at IS NULL` ∧ `is_sample = 0`(`TaskDao.observeActiveUndatedParents`). 정렬은 할 일 탭 active 블록과 같고(중요도, 없으면 맨 뒤 → `sort_order`) 행에 시각을 싣지 않는다. 앱 보관함 탭과 달리 샘플을 빼므로 샘플이 남은 사용자는 두 개수가 다르다.
- 논리적 오늘은 `core:common`의 `logicalTodayKey`가 정한다. **이 모듈은 자기 날짜 계산을 갖지 않는다.**
- 오늘 위젯의 정렬은 시작 시각(`planned_time`) 오름차순이고 시각 없는 행은 맨 뒤다. 같은 시각끼리는 홈의 active 블록과 같은 근거로 가른다.
- **읽기에 상한을 두지 않는다** — 그 길이가 곧 헤더 숫자라, 잘라 읽으면 숫자가 상한에서 멈춘다. 몇 줄을 그릴지는 화면이 정한다.
- 캘린더 하루 위젯은 같은 읽기에서 샘플 행과 끝 시각이 지난 행을 뺀다. 끝 시각은 시작 시각 + 소요시간(없거나 0이면 60분)이고 하위 할 일은 보지 않는다. 시간대는 읽을 때마다 기기 설정을 따른다(`DeviceClock`).
- 상태 wire 값을 이 모듈이 직접 적는다. `:feature:todo`의 변환과 값이 같지만 별개로 둔다 — 저장 코드를 바꾸는 리팩터가 위젯의 판정을 조용히 바꾸면 안 된다.

## 바로가기 위젯
- 1×1 한 칸에 고정하고 리사이즈를 열지 않는다. 위젯 전체가 누르는 자리 하나이고 아이콘 하나만 그린다(글자 없음). 접근성 라벨이 그 위젯의 이름이라 아이콘 모양이 아니라 동작을 말한다.
- 선택 목록 이름은 둘 다 `widget_shortcut_name`이고 설명 문구로 갈린다. 종류를 더하려면 `ShortcutWidget` 하위 클래스·수신기·위젯 정보 XML을 새로 둔다 — 한 종류 안에서 아이콘을 바꾸는 설정을 두지 않는다.
- + 는 오늘 위젯의 + 와 같은 `PlanLinks.add`, 마이크는 `ChatLinks.voice`다. 남은 개수·날짜를 싣지 않는다 — 0은 목록 위젯의 "모두 끝남"으로 읽히고, 오늘은 앱이 요청을 처리하는 순간에 다시 읽는다.
- 할 일을 그리지 않는 종류(`drawsTasks = false`)라 갱신 관찰을 켜지 않고 주기 갱신도 두지 않는다.

## 배치와 줄 수
- 배치는 **둘뿐**이고 가로 폭 하나가 그중 하나를 고른다. 세 번째 배치를 만들지 않는다.
- 높이는 Android 시안의 2행으로 고정하고 가로 리사이즈만 허용한다. 줄 수는 그 높이에서 **들어가는 만큼에서 멈춘다.** 가장 높은 행으로 나누지 않는 것은 좁은 배치의 행 높이가 시각 유무로 갈리기 때문이다.
- 캘린더 하루 위젯의 배치 경계(212dp)는 오늘 위젯과 따로다 — 5열 런처의 3셀(약 204dp)은 넓은 배치에서 제목이 잘려 좁은 배치로 그린다. 시각 열은 앱 언어·기기 설정과 관계없이 24시간 표기다.
- 화면을 그리는 치수와 줄 수를 세는 치수는 `WidgetMetrics`(캘린더 하루 위젯은 `CalendarDayMetrics`) 한 자리에서 나온다. 갈리면 계산은 다섯 줄이라 하고 화면은 네 줄을 그린다.
- 행 높이는 **글꼴 배율을 탄다** — 글자 크기가 `sp`인데 높이만 `dp`로 고정하면 접근성 글꼴에서 마지막 줄이 잘린다.
- 줄 수 계산은 내림이다 — 호스트가 보고한 높이가 실제와 어긋나도 줄이 잘리지 않고 여백이 남는다.
- 위젯 정보 XML의 **최소 너비는 기본 배치 폭보다 작아야** 한다. 최소 스팬과 현재 스팬이 같으면 런처가 가로 리사이즈 손잡이를 내주지 않아 넓은 배치에 닿을 길이 사라진다.

## 색과 자산
- 색의 정본은 `core:designsystem`이고 이 모듈은 Glance 색 공급자로 감싸기만 한다. 값을 다시 적지 않는다. 기기 배경에서 뽑은 동적 색을 쓰지 않는다.
- 테마를 컴포지션에서 읽지 않는다 — Glance는 `UntangleTheme`의 CompositionLocal 밖에서 그려진다.
- 글자 스타일은 이 모듈의 `WidgetTypography`가 소유한다. 스타일 밖 값은 가장 가까운 크기로 맞추되 가운데 값은 올린다. Glance 1.2.0은 굵기 400·500·700만 있어 SemiBold 600은 Medium 500으로 그린다. 글자 크기를 바꾸면 `WidgetMetrics`의 글자 높이도 `RemoteViews` 실측으로 맞춘다.
- `core:designsystem`에 **드로어블로 있는 자산만** 가져다 쓴다. Compose 컴포넌트로만 있는 것(체크박스·탱글 얼굴)은 이 모듈의 벡터 드로어블로 다시 만든다.
- 단색 글리프는 색을 드로어블에 박지 않고 틴트로 밖에서 입힌다. **그라데이션은 틴트가 닿지 않아 예외**이며, 그 값은 `TangleFace`와 같아야 하므로 한쪽을 고치면 다른 쪽도 고친다.
- 위젯 정보 XML에 `previewImage`·`previewLayout`을 두지 않는다. Android 12 이상의 런처는 위젯 자체를 그려 미리보기를 만들고, 정적 사본은 화면이 바뀔 때 낡는다.

## 갱신
- 갱신을 부르는 자리는 이 모듈 안에만 있다. 다른 모듈은 위젯 갱신을 부르지 않는다(widget은 api가 없고 이 모듈을 의존하는 모듈은 app뿐이라 부를 수도 없다).
- 체크하면 Room 전이를 즉시 시작하고, Glance 세션은 원래 행의 스냅샷을 200ms 동안 유지하며 체크 글리프 5프레임을 그린다(앱의 `UntangleCheckbox` 동작을 `RemoteViews` 제약 안에서 재현). 동시에 누른 행은 각각 움직이고 같은 행의 중복 탭은 무시한다.
- 체크 동작은 세션 안의 람다로 실행한다. `updateAppWidgetState` 뒤 `update()`를 호출하는 콜백은 프레임을 제때 런처로 보낼 수 없어 쓰지 않는다.
- 관찰은 할 일을 그리는 종류(`WidgetKind.drawsTasks`)의 위젯이 하나 이상일 때만 돈다. 시작 **시점**은 `app`이 정하고 조건 판정은 이 모듈이 한다. 첫 부착(`onFirstAttached`)은 세지 않고 켠다 — `onEnabled` 시점에는 처음 붙는 수신기가 Glance의 수신기 목록에 아직 없어 개수가 0으로 읽힌다. 한 종류의 마지막 위젯이 떨어지면(`onLastDetached`) 합을 다시 세어 0일 때만 끄되, 세는 사이에 첫 부착이 있었으면 끄지 않는다(막 붙은 위젯도 0으로 읽히기 때문이다).
- 할 일이 바뀌면 할 일을 그리는 종류를 모두 다시 그린다(어느 목록이 바뀌었는지 가리지 않는다).
- **논리적 하루 경계를 데이터 관찰로 잡으려 하지 않는다.** 날짜가 바뀌는 것은 행 변경이 아니라 Room이 발화하지 않는다 — 그 경계는 오늘·캘린더 하루 위젯 정보 XML의 주기 갱신이 받는다. 보관함 목록은 날짜·시각으로 바뀌지 않아 주기 갱신이 없다.
- 캘린더 하루 위젯의 끝 시각은 두 겹으로 받는다. 열린 세션은 시계를 다시 읽지 않아 `observeCalendarDay`가 끝 시각·자정마다 다시 방출하고, 잠든 시간을 세지 않는 `delay`는 알람·시간대 변경 수신이 `recalculateCalendarDay`로 바로잡는다. 세션 밖은 `CalendarDayRefreshAlarm`이 가장 이른 끝 시각이나 자정에 `RTC` 알람을 건다.
- 그 알람은 할 일 변경 방출·알람·시간대·정확 알람 권한 변경·그 수신기의 `onUpdate`·`onDisabled`마다 다시 정하고, 그 위젯이 없으면(`AppWidgetManager`에 묻는다) 취소한다.
- `SCHEDULE_EXACT_ALARM`은 이 모듈 매니페스트가 선언만 하고 요청하지 않는다. 권한이 없으면(Android 14 이상 새 설치) 비정확 알람으로 내려간다. 합쳐진 매니페스트라 `feature:notification`도 같은 권한을 본다.

## 여기 두지 않는 것
- 행 생성 규칙(중요도 고정·배정일·정렬 슬롯 선점) → `feature:todo`. **위젯은 `tasks`에 새 행을 만들지 않는다.**
- 어느 목록을 보여줄지 고르는 위젯 설정 화면 → 없다. 목록은 위젯 종류가 정한다.
- 하위 작업 표시 · 마감 축(`due_date`·`due_time`) · 잠금 화면 위젯.
- 기한이 지난 행의 시각을 다른 색으로 칠하는 것 — 위젯의 읽기 계약에 기한 상태가 없다.
- 위젯에서 완료를 **되돌리는** 경로 → 없다. 체크한 행은 목록에서 사라져 되돌릴 대상이 위젯에 남지 않는다.

## 쓰기와 앱으로 건너가는 경로
- 위젯이 하는 쓰기는 **상태를 done 으로 바꾸는 것 하나**다. 오늘 위젯은 `transitionStatusOfPlannedParent`(배정일 = 오늘), 보관함 위젯은 `completeUndatedParent`(배정일 없음)를 쓰고, 둘 다 판정을 쓰기 문장 안에서 다시 해 낡은 화면이 날짜가 생긴 행·이미 완료한 행을 바꾸지 않는다. 하위 할 일은 건드리지 않는다. 제목·메모·예상 시간·알림 시각·정렬 값은 건드리지 않고, 상태·완료 시각·수정 시각을 같은 호출에서 함께 쓴다. 상태 전이는 사용자 콘텐츠 편집 마커(`edited_at`)를 바꾸지 않는다.
- 앱을 여는 모든 경로는 목적지의 링크 인터페이스가 만든 링크를 인텐트 data 에 싣는다. **무엇을 할지를 extra 에 담지 않는다** — 지연 인텐트의 동일성 판정이 extra 를 보지 않아 두 경로가 서로를 덮어쓴다. 행 링크의 경로에 대상 할 일의 id 가 실린다.
- 오늘 위젯의 세 진입은 계획 탭으로 간다. 머리·빈 상태·여백은 오늘, `+` 는 오늘과 시작 시각 없는 추가 시트, 행 제목은 그 할 일의 수정 시트다. 캘린더 하루 위젯은 행 제목도 오늘을 연다(체크박스 밖은 모두 오늘). 보관함 위젯은 `+` 만 할 일 탭 추가 시트(`TodoLinks.add`)이고 머리·빈 상태·여백·행 제목은 모두 할 일 탭(`TodoLinks.home`)이다 — 계획 탭에는 날짜 없는 할 일이 보이지 않아 그리로 가는 링크를 걸지 않는다. 계획 탭으로 가는 진입은 `PlanLinks`, 할 일 탭(`TodoLinks.home`)과 그 추가 시트(`TodoLinks.add`)로 가는 진입은 `TodoLinks`로 링크를 만든다. 오늘 위젯의 행 제목은 알림과 같은 경로로 들어가지만 목적지는 `feature:plan` 이 링크를 해석해 가르고 이 모듈은 링크만 만든다.
- **출처는 `Source.Widget(remainingCount, kind)` 로만 밝힌다.** `kind` 는 그 위젯 종류의 `WidgetKind.wire` 이고 링크의 `widget_kind` 가 된다. `today`·`add` 는 타입이 위젯 출처만 받게 막지만 `task` 는 아무 `Source` 나 받으므로, 행 링크도 위젯이 `Source.Widget` 을 넘겨야 한다. 알림 출처로 만들면 `feature:plan` 이 그 진입을 알림 출처로 읽어 `reminder_opened` 에 섞인다 — 두 진입은 서로 다른 지표의 분자다.
- 체크박스 영역과 제목 영역은 각각 다른 동작에 걸린다 — 행 전체를 한 동작에 걸면 체크하려다 앱이 열린다.
- 여는 대상은 `MainActivity` 하나이며 **정규화된 이름 문자열**로 가리킨다(이 모듈은 `:app` 을 의존할 수 없다). Activity 를 리네임하면 이 문자열을 함께 고친다. 위젯으로 들어온 진입은 시작 전 화면이 백스택에서 빠진 뒤 열린다.

## 계측
- 이 모듈 이벤트의 이름·파라미터 키·wire 값은 `WidgetAnalytics` **한 곳**에 둔다. 호출부에 문자열을 직접 적으면 한쪽만 바뀌어도 컴파일과 테스트는 통과하고 데이터에서만 갈린다.
- `task_status_changed` 는 `:feature:todo` 의 것과 **이름도 키도 같다** — 두 모듈이 같은 분석 컬럼에 쓴다. 한쪽을 고치면 다른 쪽도 함께 고친다. 하위 작업 값을 비워 보내는 이유는 `WidgetAnalytics` KDoc에 있다.
- 여섯 이벤트(`widget_placed`·`widget_removed`·`widget_last_removed`·`widget_opened`·`widget_add_opened`·위젯 체크의 `task_status_changed`)는 `widget_kind`(`WidgetKind.wire`)로 종류를 가른다. 종류마다 이벤트 이름을 따로 두지 않는다.
- `widget_placed`·`widget_removed`·`widget_last_removed`는 개수를 세지 않고 종류마다 수신기의 `onEnabled`·`onDeleted`·`onDisabled` 신호로 보낸다. `widget_removed`는 마지막 위젯인지 가르지 않으므로, 분석은 `widget_placed`와 `widget_last_removed`를 짝지어 종류별 보유 여부를 복원한다. 보유 수는 사용자 속성으로도 이벤트 파라미터로도 싣지 않는다. 옛 `widget_count` 속성은 `start()`가 실행마다 빈 값으로 설정한다(같은 값이라 바뀌는 것이 없고, 비운 사실을 저장할 자리를 두지 않는다).
- 진입 이벤트(`widget_opened`·`widget_add_opened`)는 이 모듈이 아니라 링크를 받은 목적지(`feature:plan`·`feature:todo`)가 기록한다. 이 모듈은 값만 링크에 실어 보내고 목적지가 링크를 요청으로 옮긴다. 남은 개수는 **헤더 숫자와 같은 값**이다(화면에 보이던 행 수가 아니다).
- 진입 이벤트의 `task_id` 와 `is_sample` 은 행 탭일 때만 싣는다(Home·AddTodo 진입은 싣지 않는다). 위젯 체크의 `task_status_changed` 도 전이한 행의 `is_sample` 을 싣는다.
- **위젯 갱신과 노출은 계측하지 않는다.** 갱신 횟수는 사용자의 행동이 아니라 데이터가 바뀐 횟수다.

## 관련 모듈
- `:app` — `UntangleApplication.onCreate`가 `start()`를 부른다.
