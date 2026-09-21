# :feature:widget — 홈 화면 할 일 위젯

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈만의 제약을 적는다.

## 역할
- 홈 화면 위젯에 **오늘 남은 상위 할 일**을 그 위젯에 들어가는 만큼 그린다. 헤더 숫자는 크기와 무관하게 조건을 만족하는 행의 전체 개수다.
- `tasks` 변경을 관찰해 위젯을 갱신하는 **한 지점**을 소유한다. 쓰는 쪽은 갱신을 부르지 않는다.
- `app → feature:widget → core:database · core:common` — **화면 없는 피처**다(런처가 그리는 `RemoteViews` 는 앱 화면이 아니다). 진입점은 Route 가 아니라 `app` 이 부르는 `TodayTasksWidgetUpdates.start()` 하나다.
- **다른 feature 모듈을 모른다** — 판정 입력은 `TaskEntity` 컬럼 값뿐이다.

## 여기 두는 것
- `TodayTasksWidget`(Glance 화면) · `TodayTasksWidgetReceiver`(위젯 수신자) · `TodayTasksWidgetUpdates`(갱신 관찰자) · `WidgetTasksRepository`(`tasks` 읽기 + 도메인 매핑) · `WidgetSurface`(플랫폼 seam — 사는 이유는 유닛 테스트의 대역 교체 하나다) · `di/WidgetEntryPoint`(Glance 가 만드는 인스턴스의 의존 꺼내기) · 위젯 정보 XML · 이 모듈의 문구.
- **공개 표면은 `TodayTasksWidgetUpdates` 하나** — `app` 이 관찰을 켜는 데 필요한 최소다. 나머지는 전부 `internal`.

## 읽는 행의 판정
- `parent_id IS NULL` ∧ `status = 'active'` ∧ `planned_for` = 논리적 오늘 ∧ `deleted_at IS NULL` — 넷을 모두 만족하는 행만 싣는다. 하위 작업·완료·보관·삭제된 행은 위젯에서 자리를 차지하지 않는다.
- 논리적 오늘은 `core:common` 의 `logicalTodayKey` 가 정한다(새벽 4시 경계). **이 모듈은 자기 날짜 계산을 갖지 않는다.**
- 정렬은 중요도 오름차순(값이 없으면 맨 뒤) 다음 `sort_order` — 홈의 active 블록과 같은 근거다. 갈리면 같은 할 일이 앱과 위젯에서 다른 자리에 놓인다.
- 목록은 `WIDGET_READ_LIMIT` 에 잘리고 **헤더 숫자는 잘리지 않는다.** 그 상한은 위젯 정보 XML 의 `maxResizeHeight` 가 정하는 최대 줄 수 이상이어야 한다 — 상한을 키우면 이 값도 함께 키운다.
- 상태 wire 값(`'active'`)을 이 모듈이 직접 적는다. `:feature:todo` 의 변환과 값이 같지만 별개로 둔다 — 저장 코드를 바꾸는 리팩터가 위젯의 판정을 조용히 바꾸면 안 된다.

## 갱신
- 갱신을 부르는 자리는 **관찰자 하나**뿐이다. 다른 모듈은 위젯 갱신을 부르지 않는다(`feature ↛ feature` 라 부를 수도 없다).
- 관찰은 붙어 있는 위젯이 하나 이상일 때만 돈다. 시작 **시점**은 `app` 이 정하고 조건 판정은 이 모듈이 한다.
- **논리적 하루 경계를 데이터 관찰로 잡으려 하지 않는다.** 날짜가 바뀌는 것은 행 변경이 아니라 Room 이 발화하지 않는다 — 그 경계는 위젯 정보 XML 의 주기 갱신 30분이 받는다.

## 여기 두지 않는 것
- 행 생성 규칙(중요도 고정·배정일 스탬프·정렬 슬롯 선점) → `feature:todo`. **위젯은 `tasks` 에 새 행을 만들지 않는다.**
- 어느 목록을 보여줄지 고르는 위젯 설정 화면 → 없다. 언제나 오늘이다.
- 하위 작업 · 마감 축(`due_date`·`due_time`) · 잠금 화면 위젯.

## 함정
- **Glance 화면에서 `androidx.compose.ui`·Material3 컴포넌트를 부르지 않는다.** 결과물이 `RemoteViews` 라 컴파일은 통과하고 홈 화면에서 위젯이 그려지지 않는 것으로 드러난다. 이 모듈이 `core:ui` 를 의존하지 않는 이유다.
- **Glance 가 위젯 인스턴스를 직접 만든다** — 생성자 주입이 성립하지 않아 의존은 `widgetEntryPoint()` 로 꺼낸다.

## 관련 모듈
- `:core:database` — `TaskDao.observeWidgetTasks()` 와 `WidgetTaskRow` 의 정의처.
- `:core:common` — `logicalTodayKey`(논리적 오늘) · `toWallClockTime`(시각 표시 변환)의 정의처.
- `:app` — `UntangleApplication.onCreate` 가 `start()` 를 부른다.
