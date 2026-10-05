# :feature:todo — 할 일 홈(start destination) vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 오늘 할 일 **홈**(원탭 백스택의 start destination) · **보관함** 화면 · 하루 리셋 **회고(Revisit)** · **피드백 요청 시트**를 담는다. Chat(오버레이)·Timer·Settings로 나가는 허브. **하단 바(할 일 · 계획 · 채팅)는 app이 그린다** — 이 모듈에는 챗 진입 FAB가 없고(채팅 항목이 연다), 본문은 하단 바를 피하는 여백을 따로 두지 않는다(app Scaffold padding과 `consumeWindowInsets`가 맡는다).
- **할 일 데이터의 정본은 Room이고 서버 sync가 없다.** 원격은 피드백 전송(`POST report`) 한 경로뿐이라 `core:network`를 그 경로에만 쓴다.

## 여기 두는 것

### 진입점 — public 4개, 그 외 전부 `internal`
| 심볼 | 형상 |
| --- | --- |
| `TodoRoute` / `todoEntry` | 홈(Nav3 entry helper) |
| `ArchiveRoute` / `archiveEntry` | 보관함(별도 백스택 목적지) |
| `EditTodoSheetHost(todoId: String?, onDismiss, onNavigate, onShowSnackbar)` | 할 일 id를 받아 수정 시트를 그리는 컴포저블. 자기 VM(`EditTodoViewModel`)을 들고 할 일 탭(`TodoRoute`)과 계획 탭(app이 `planEntry` 슬롯에 끼움)이 함께 쓴다. `todoId`가 null이어도 늘 컴포즈한다 — 알림 거부 안내가 시트가 닫힌 뒤 비동기 저장에서 나온다 |
| `RevisitHost` | NavKey도 백스택 목적지도 아닌 **슬롯 게이트** — app이 앱 콘텐츠를 `content` 슬롯으로 주입하고(feature ↛ feature) 회고가 그 위를 덮는다 |

- **`todoEntry`는 값이 아니라 `State<…>`를 받는다**(`homeUncovered`와 외부 진입 pending 신호). Nav3 `NavDisplay`는 엔트리를 백스택 내용으로만 `remember`하므로 `entry { }`가 **값**을 캡처하면 백스택이 바뀌기 전까지 갱신되지 않는다 — 회고가 덮은 첫 컴포지션의 `false`가 굳어 챗 자동 오픈이 영영 막힌다. 같은 이유로 `RevisitHost`는 "지금 덮고 있는가"를 `content` 슬롯 **인자**로 넘긴다.
- **`RevisitHost`의 `content()` 호출 자리는 한 곳**이다(덮는 쪽만 `AnimatedVisibility`). `when` 분기마다 호출하면 Compose가 다른 그룹으로 취급해 NavDisplay/Navigator 백스택이 유실된다.
- "지금 챗을 띄워도 되는 상황인가"는 **호스트가 준다** — 회고 덮임·챗 오버레이 개폐·할 일 탭이 맨 위인지는 app만 아는 사실이다(배선은 `app/CLAUDE.md`). 빈 홈의 챗 자동 오픈과 피드백 시트는 이 신호가 참일 때만 동작한다.

### 패키지
| 패키지 | 내용 |
| --- | --- |
| `TodoAnalytics.kt`(루트) | 이 슬라이스 이벤트(`task_created`·`task_status_changed`·`task_list_viewed`·`task_detail_viewed`·`reminder_*`·`now_card_swapped`·`next_picked`·`home_view_changed`·`now_card_renegotiated`)의 이름·파라미터 키·wire 값 단일 출처. enum `.name`을 싣지 않고 `when`으로 명시 변환 — 심볼 리네임이 BigQuery 컬럼을 조용히 바꾸지 못하게. `task_status_changed`의 `source`는 카드 뷰 완료 버튼에서만 `card`이고 목록 뷰 체크는 싣지 않는다 |
| `presentation/` | `TodoScreen`·`TodoViewModel` · `contract/TodoContract`(State/Intent/SideEffect 통합, 전이는 `Event`+`reduce`) · `contract/state/`(`TodoHomeUiState`·`EditSheetUiState`·`FeedbackStageUiState`·`HomeCardUiState`·`PickSheetUiState` — 행동 큐·고르기 후보·재협상 시트의 파생이 여기 있다) · `edit/`(`EditTodoContract`·`EditTodoViewModel` — 수정 시트의 초안·저장·계측) · `archive/` · `revisit/` · `component/`(화면 전용 `internal` 컴포저블) · `ChatAutoOpenGate` |
| `domain/` | `model/`(서브패키지 없이 평탄) · `usecase/` · `repository/`(인터페이스 `TodoRepository`·`FeedbackRepository`) |
| `data/repository/` | 구현 `TodoRepositoryImpl`(core:database `TaskDao` 주입)·`FeedbackRepositoryImpl` |
| `data/mapper/` | `TaskMapper.kt` — `TaskEntity` ↔ 도메인 ACL · `HomeCardStateMapper.kt` — 저장 문자열 ↔ 도메인 enum 대응표·날짜 키 판정·뒤로 보낸 횟수 맵의 JSON 형식 |
| `data/remote/` | 피드백 전송 한 경로(`ReportRequest`·`ReportService`·`ReportRemoteDataSource`) |
| `data/di/` | `TodoRepositoryModule`(Repository `@Binds` 전부) · `ReportServiceModule` |

- **`presentation/component/FocusLabel.kt`(집중 시간 문구)는 공유 core로 올리지 않는다** — 집중 시간을 어떻게 적는지는 이 피처의 표시 정책이고, 문구 키를 모듈이 소유하는 것과 같은 축이다(`feature:timer`가 같은 4줄을 따로 갖는다).
- **피드백 요청 시트는 이 피처가 소유한다** — 진입 조건이 "할 일 생성"이라 여기 말고는 걸 자리가 없다. 전송은 feature:settings의 신고 경로와 **같은 서버 계약을 각자 복제**한다(피처는 서로를 모른다).

## 여기 두지 않는 것
- 다른 피처 import 금지 — `ChatRoute`·`TimerRoute`·`SettingsRoute`는 `core:navigation`의 **NavKey**로만 참조한다. 이동 방식(오버레이/시트)은 app 라우터가 정한다.
- `TaskEntity`를 presentation/domain으로 누설 금지 — ACL은 `data/` 안에서 끝낸다.
- 할 일의 원격 sync — 없다.

## 의존성
- feature convention 주입: `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`.
- 명시 선언: `core:database`(SSOT) · `core:datastore`(회고 표시 이력·피드백 마커·홈 카드 뷰의 덮어쓰기 값·설치 시드일 읽기) · `core:network`+retrofit(**피드백 전송 전용**)+kotlinx.serialization(피드백 전송 · `homeSentBackCounts` 맵 직렬화).
- 금지: 다른 `feature:*`, `app`.

## 관례·함정
- ViewModel은 `core:common` `BaseViewModel` 상속. 이동은 `SideEffect.Navigate(...)` → Route가 `onNavigate`로 hoist(피처는 백스택·오버레이 개폐를 모른다). 챗 자동 오픈도 쪼개기·회고 CTA의 챗 진입과 **같은 통로**다.
- **계측은 ViewModel만 호출한다** — `data/`·`domain/`·Composable은 `AnalyticsHelper`를 모른다. 파라미터에 필요한 저장 값과 실제 하위작업 ID는 usecase 반환값으로 VM에 올린다. 수동 하위작업도 편집 저장 성공 후 `task_created(source=manual, parent_id)`로 기록하며, 초안 ID는 계측에 쓰지 않는다. `task_id`를 싣는 모든 이벤트는 `is_sample`도 싣는다 — 하위 작업 이벤트는 소유 Todo의 값이다. 홈 VM의 이벤트는 홈 스냅샷에 없으면 false이고, 수정 시트의 `task_detail_viewed`·`todo_edit_opened`는 `EditTodoViewModel`이 id로 읽은 할 일의 값으로 보내며 행이 없으면 보내지 않는다.
- **하루 계산은 core:common 한 곳** — 날짜가 필요하면 `LocalDate.now()`가 아니라 `logicalToday()`/`logicalTodayKey()`를 쓴다(회고 화면의 날짜 표기 포함). 따로 계산하면 `planned_for` 축과 화면 날짜가 갈라질 수 있다.
- **`domain/`은 `com.untangle.core.*`를 import하지 않는다.** core:common 유틸이 필요한 저장 값 계산은 `data/repository/`, 화면 입력·표시용 변환(피커의 벽시계 → `Instant`, 저장 `Instant` → 표시 시각)은 presentation이 맡는다.
- **`ChatAutoOpenGate`는 `@Singleton` = 프로세스당 1회 가드.** ViewModel 로컬 플래그로는 부족하다 — `TodoViewModel`은 Nav3 엔트리에 묶여 보관함·설정에 다녀오는 것만으로 폐기되고, 그러면 방금 닫은 챗이 되돌아온다. 영구 저장도 하지 않는다(하루가 바뀌면 다시 띄워야 한다). 홈 자동 오픈·회고 CTA는 다른 조건을 모두 통과한 뒤 마지막에 소비하고, 외부 Home/Add/OpenTodo 요청은 요청한 표면을 Chat이 덮지 않도록 먼저 소비한다. 읽고 쓰는 곳이 인텐트 처리(메인 스레드)뿐이라 동기화하지 않는다.
- Todo의 Add/Edit 시트는 동시에 열리지 않는다. 외부 Add는 Edit을, 외부 OpenTodo는 `editingId`를 세워 Add를 대체하며 외부 Home은 둘을 닫는다. OpenTodo의 대상이 없으면 호스트 VM이 `Dismissed`를 보내 `CloseEdit`이 `editingId`를 비운다. 세 요청 모두 메뉴와 피드백 시트도 닫아 요청한 표면을 가리지 않게 한다.
- **`CloseRevisitUseCase`의 순서가 계약**: ① 지난 활성 일괄 보관 → ② 표시 이력 기록. 뒤집으면 "이력은 남았는데 지난 할 일은 활성인 채 홈에 섞인" 상태로 굳어 복구 경로가 사라진다.
- **`restore(id)`와 `setStatus(id, ACTIVE)`는 다르다.** 되돌리기는 상태와 `planned_for`를 **함께 오늘로** 옮기고 `planned_time`은 비운다 — 상태만 뒤집으면 홈(날짜 불일치)에도 보관함(더 이상 archived 아님)에도 없는 미아가 된다.
- 시트 편집은 **초안 커밋**이다: 초안의 주인은 `EditTodoViewModel`이고, `EditSheetUiState`가 `origin`(`getTodo(id)`로 연 시점 스냅샷)과 `draft`를 들고 `SaveTodoEditUseCase`가 diff만 쓴다. 초안은 프로세스 데스에서 폐기(재개 의미론 = "저장된 값에서 다시 연다"). VM이 Room을 관찰하지 않으므로 다른 곳에서 바뀌거나 지워져도 열린 시트의 초안은 그대로고 시트도 닫히지 않는다. 다만 보관된 행은 열지 않고, 저장 직전에 다시 읽어 지워졌거나 보관된 행에는 쓰지 않는다(안내 없음). 알림 시각은 그 할 일의 `plannedFor` 날짜 위(없으면 논리적 오늘)다.
- `ModalBottomSheet`은 자체 window다 — 시트 **바깥**에서 읽은 `LocalFocusManager`/`LocalSoftwareKeyboardController`는 메인 window를 가리켜 무동작이고, 스낵바는 시트에 가려 보이지 않는다(그래서 시트 안 삭제는 실행취소 없이 다이얼로그 확인).

## 데이터 흐름
**Write**: Intent → `TodoViewModel`(수정 시트는 `EditTodoViewModel`) → (규칙 있으면 UseCase / 얇은 write는 `TodoRepository` 직접) → `TodoRepositoryImpl` → `TaskDao` → Room. 화면 갱신은 리턴값이 아니라 **DAO Flow 재방출**로 돈다.

`TodoRepositoryImpl`이 지는 저장 계약: UUID id 생성 · UTC ISO-8601 밀리초 시각 스탬프(core:common `utcNowIsoMillis`) · `nextSortOrder` gap 슬롯 · soft delete · 쓰기 시 `planned_for`(논리적 오늘) 스탬프. **논리적 오늘은 저장·조회 키라 이 구현이 계산한다** — 날짜 인자를 받는 seam이 없고, 테스트만 내부 생성자로 `Clock`을 주입한다. `setRemindAt`은 지난 시각이면 쓰지 않고 `false`를 돌려준다. `Todo.isSample`은 읽기 전용 표식이고 `add`가 하위 작업에 부모 행의 값을 물려준다 — 부모가 서버에 없는데 자식만 올라가면 동기화가 실패한다. `Todo.plannedFor: LocalDate?`는 `planned_for`의 읽기 전용 값이고 깨진 값은 null이다. `getTodo(id)`는 하위 작업을 붙여 읽고 지워졌거나 없으면 null이다.

**홈 관찰(read)**: `observeHomeTasks()`가 `planned_for = 논리적 오늘`인 부모(active·done)와 그 하위작업을 **DAO 한 방출**로 받아 부모/자식으로 나눠 `Todo.subtasks`에 붙인 스트림 하나를 낸다.
- **반드시 한 Flow여야 한다** — 부모 active/done이나 하위작업을 따로 관찰해 합치면 status 전이 때 한 행이 양쪽에 동시에 존재하는 중간 상태가 새고, id를 key로 그리는 `LazyColumn`이 중복 key로 죽는다.
- 날짜는 구독 시점에 고정된다 — **앱을 켜 둔 채 자정을 넘기면 다음 구독에야 반영**된다(살아 있는 시계를 흘리는 복잡도가 이득보다 커서 허용).
- 하위작업과 보관함은 **날짜 무필터**(하위작업은 오늘 부모의 자식이면 실린다 — 되돌리기가 부모 행만 재스탬프한다. 보관함은 전 기간을 모아 보는 화면).
- **active/done 구분·개수·화면 정렬은 presentation `List<Todo>.toUiState`가 한다.**

**정렬 축은 두 층이다.** 완료 블록 뒤·중요도(높음→낮음)·`sort_order`는 **DAO `CASE`** 가 소유하고, 활성 행의 **알림 시각** 축과 완료 행의 `completed_at` 내림차순(값 없는 행은 맨 아래)은 **`toUiState`** 가 덧입힌다. 알림 축을 SQL로 내리지 않는 이유: `remind_at`은 서버가 보낸 문자열 그대로 저장돼 문자열 순서가 시간순을 보장하지 않는다. 완료 비교자 `recentlyCompletedFirst`는 `feature:timer`도 자기 모듈에서 같은 기준으로 복제한다 — 세 화면이 갈리면 같은 할 일이 화면마다 다른 순서로 보인다.

**상태 ACL**: `status`는 소문자 `'active'|'done'|'archived'`. 이 피처 소유 `TaskStatus`와의 왕복은 `TaskMapper`의 explicit `when`. **저장 표현이 계약이고 enum 이름은 아니다** — chat이 자기 enum으로 같은 컬럼을 읽고 쓰므로, 두 피처의 매퍼가 같은 문자열을 가리켜야 맞는다(enum을 공유해서가 아니라 `tasks` 스키마를 공유해서다).

**importance**: 도메인이 모델링하지 않는다. 앱이 쓰는 값은 `TodoRepositoryImpl.add`의 정수 상수(LOW) insert 하나뿐이고, `updateDetails`/`updateTitle`은 컬럼을 건드리지 않는다 — AI·서버가 채운 값을 부분 업데이트가 덮지 않게 하려는 것이다.

**예상 시간 표시**: 홈 카드 `🕐`는 **남은 시간**(완료 하위의 예상 시간을 뺀 잔여, 0 clamp), 수정 시트 칩은 **총량**(편집 대상 필드라 잔여를 넣으면 편집이 총량을 깎아 저장한다).

## 관련 모듈
`:core:database`(SSOT) · `:core:datastore`(회고 표시 이력·피드백 마커) · `:core:designsystem`/`:core:ui`(공유 아톰·stateful, 예상 시간 표기 정본 `estimateLabel`은 chat과 공유라 core:ui에 남는다) · `:core:navigation`(소비 키 `ChatRoute`·`TimerRoute`·`SettingsRoute`) · `:app`(`todoEntry`를 start destination으로 조립 + `RevisitHost`로 앱 콘텐츠를 감싸 슬롯 주입 + 계획 탭 엔트리의 `editSheet` 슬롯에 `EditTodoSheetHost`를 끼움).

알림 계측 지표의 계산 계약과 한계: `docs/analytics/planning-metrics.md`.
