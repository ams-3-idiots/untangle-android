# :feature:widget — 홈 화면 할 일 위젯

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈만의 제약을 적는다.

## 역할
- 홈 화면 위젯에 **오늘 남은 상위 할 일**을 그 위젯에 들어가는 만큼 그린다. 헤더 숫자는 크기와 무관하게 조건을 만족하는 행의 전체 개수다.
- `tasks` 변경을 관찰해 위젯을 갱신하는 **한 지점**을 소유한다. 쓰는 쪽은 갱신을 부르지 않는다.
- `app → feature:widget → core:database · core:common` — **다른 feature 모듈을 모른다.** 판정 입력은 `TaskEntity` 컬럼 값뿐이다.
- 진입점은 Route가 아니라 `app`이 부르는 `TodayTasksWidgetUpdates.start()` 하나다. 화면·NavKey가 없어 `untangle.android.feature`를 쓰지 않는다.
- **공개 표면은 `TodayTasksWidgetUpdates` 하나** — `app`이 관찰을 켜는 데 필요한 최소다. 나머지는 전부 `internal`.

## 화면은 Compose가 아니라 `RemoteViews`다
- Glance 코드가 `@Composable`이라 **Compose 컴파일러만** 붙이고 Compose UI 런타임은 의존하지 않는다. `core:ui`도 Material3도 클래스패스에 없어야 위젯에서 부를 수 없는 컴포넌트를 부르는 실수가 **컴파일에서** 막힌다 — 그 실수는 빌드가 아니라 홈 화면에서 위젯이 그려지지 않는 것으로 드러난다.
- **`provideGlance`는 세션 하나당 한 번만 불린다.** 그 바깥에서 읽은 값은 세션 수명 내내 얼어붙어 갱신이 화면에 닿지 않는다 — 목록은 `provideContent` **안에서** 관찰한다. 바깥의 한 번 읽기는 첫 프레임이 빈 상태로 깜빡이지 않게 하는 용도다.
- **목록의 자식은 줄 하나당 하나다.** 구분선·행 사이 여백을 형제로 두면 자식 수가 두 배가 되어 Glance 컨테이너의 자식 상한(`WIDGET_MAX_ROWS`)에 걸린다 — 넘친 자식은 빌드도 런타임도 알리지 않고 **조용히 사라지고**, 마지막 구분선만 홀로 남는다.
- Glance가 위젯 인스턴스를 직접 만들어 생성자 주입이 성립하지 않는다 — 의존은 Hilt 진입점으로 꺼낸다.

## 읽는 행의 판정
- `parent_id IS NULL` ∧ `status = 'active'` ∧ `planned_for` = 논리적 오늘 ∧ `deleted_at IS NULL` — 넷을 모두 만족하는 행만 싣는다.
- 논리적 오늘은 `core:common`의 `logicalTodayKey`가 정한다(새벽 4시 경계). **이 모듈은 자기 날짜 계산을 갖지 않는다.**
- 정렬은 홈의 active 블록과 같은 근거다. 갈리면 같은 할 일이 앱과 위젯에서 다른 자리에 놓인다.
- **읽기에 상한을 두지 않는다** — 그 길이가 곧 헤더 숫자라, 잘라 읽으면 숫자가 상한에서 멈춘다. 몇 줄을 그릴지는 화면이 정한다.
- 상태 wire 값을 이 모듈이 직접 적는다. `:feature:todo`의 변환과 값이 같지만 별개로 둔다 — 저장 코드를 바꾸는 리팩터가 위젯의 판정을 조용히 바꾸면 안 된다.

## 갱신
- 갱신을 부르는 자리는 이 모듈 안에만 있다. 다른 모듈은 위젯 갱신을 부르지 않는다(`feature ↛ feature`라 부를 수도 없다).
- 관찰은 붙어 있는 위젯이 하나 이상일 때만 돈다. 시작 **시점**은 `app`이 정하고 조건 판정은 이 모듈이 한다.
- **논리적 하루 경계를 데이터 관찰로 잡으려 하지 않는다.** 날짜가 바뀌는 것은 행 변경이 아니라 Room이 발화하지 않는다 — 그 경계는 위젯 정보 XML의 주기 갱신이 받는다.

## 여기 두지 않는 것
- 행 생성 규칙(중요도 고정·배정일 스탬프·정렬 슬롯 선점) → `feature:todo`. **위젯은 `tasks`에 새 행을 만들지 않는다.**
- 어느 목록을 보여줄지 고르는 위젯 설정 화면 → 없다. 언제나 오늘이다.
- 하위 작업 · 마감 축(`due_date`·`due_time`) · 잠금 화면 위젯.

## 관련 모듈
- `:core:database` — `TaskDao.observeActiveParents()`와 `TaskEntity`의 정의처.
- `:core:common` — `logicalTodayKey`(논리적 오늘) · `toWallClockTime`(시각 표시 변환)의 정의처.
- `:app` — `UntangleApplication.onCreate`가 `start()`를 부른다.

