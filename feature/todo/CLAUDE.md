# :feature:todo — 할 일 홈(start destination) vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 날짜 없는 할 일의 **홈**(원탭 백스택의 start destination) · **피드백 요청 시트**를 담는다. Chat(오버레이)·Timer·Settings로 나가는 허브. **하단 바(할 일 · 계획 · 채팅)는 app이 그린다** — 이 모듈에는 챗 진입 FAB가 없고(채팅 항목이 연다), 본문은 하단 바를 피하는 여백을 따로 두지 않는다(`app/CLAUDE.md`).
- **할 일 데이터의 정본은 Room이고 서버 sync가 없다.** 원격은 피드백 전송(`POST report`) 한 경로뿐이라 `core:network`를 그 경로에만 쓴다.

## 여기 두는 것

### 진입점 — public은 홈 한 쌍뿐, 그 외 전부 `internal`
| 심볼 | 형상 |
| --- | --- |
| `TodoRoute` / `todoEntry` | 홈(Nav3 entry helper) |

- **`todoEntry`는 값이 아니라 `State<…>`를 받는다**(`homeUncovered`와 외부 진입 pending 신호). `entry { }`가 **값**을 캡처하면 백스택이 바뀌기 전까지 갱신되지 않는다 — 홈이 덮인 첫 컴포지션의 `false`가 굳어 챗 자동 오픈이 영영 막힌다.
- "지금 챗을 띄워도 되는 상황인가"는 **호스트가 준다** — 챗 오버레이 개폐·외부 요청 대기·할 일 탭이 맨 위인지는 app만 아는 사실이다(배선은 `app/CLAUDE.md`). 빈 홈의 챗 자동 오픈과 피드백 시트는 이 신호가 참일 때만 동작한다.

### 패키지
| 패키지 | 내용 |
| --- | --- |
| `TodoAnalytics.kt`(루트) | 이 슬라이스 이벤트의 이름·파라미터 키·wire 값 단일 출처. enum `.name`을 싣지 않고 `when`으로 명시 변환 — 심볼 리네임이 BigQuery 컬럼을 조용히 바꾸지 못하게 |
| `presentation/` | `TodoScreen`·`TodoViewModel` · `contract/TodoContract`(State/Intent/SideEffect 통합, 전이는 `Event`+`reduce`) · `contract/state/` · `component/`(화면 전용 `internal` 컴포저블) · `ChatAutoOpenGate` |
| `domain/` | `model/`(서브패키지 없이 평탄) · `usecase/` · `repository/`(인터페이스 `TodoRepository`·`FeedbackRepository`) |
| `data/repository/` | 구현 `TodoRepositoryImpl`(`TaskDao`·`TransactionRunner`·`UserPreferencesDataSource` 주입)·`FeedbackRepositoryImpl` |
| `data/mapper/` | `TaskMapper.kt` — `TaskEntity` ↔ 도메인 ACL |
| `data/remote/` | 피드백 전송 한 경로 |

- **`presentation/component/FocusLabel.kt`(집중 시간 문구)는 공유 core로 올리지 않는다** — 집중 시간을 어떻게 적는지는 이 피처의 표시 정책이다(`feature:timer`가 같은 4줄을 따로 갖는다).
- **피드백 요청 시트는 이 피처가 소유한다** — 진입 조건이 "할 일 생성"이라 여기 말고는 걸 자리가 없다. 전송은 feature:settings의 신고 경로와 **같은 서버 계약을 각자 복제**한다(피처는 서로를 모른다).

## 여기 두지 않는 것
- 다른 피처 import 금지 — `ChatRoute`·`TimerRoute`·`SettingsRoute`는 `core:navigation`의 **NavKey**로만 참조한다. 이동 방식(오버레이/시트)은 app 라우터가 정한다.
- `TaskEntity`를 presentation/domain으로 누설 금지 — ACL은 `data/` 안에서 끝낸다.

## 의존성
- feature convention 주입: `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`.
- 명시 선언: `core:database`(SSOT) · `core:datastore`(피드백 마커·설치 시드일 읽기 · 완료한 할 일 숨김 읽기·쓰기) · `core:network`+retrofit(**피드백 전송 전용**)+kotlinx.serialization(피드백 전송) · `androidx.activity.compose`(`BackHandler`).
- 금지: 다른 `feature:*`, `app`.

## 관례·함정
- ViewModel은 `core:common` `BaseViewModel` 상속. 이동은 `SideEffect.Navigate(...)` → Route가 `onNavigate`로 hoist(피처는 백스택·오버레이 개폐를 모른다). 스낵바(`ShowMessage`·`ShowUndo`)는 Route가 수집기 안 자식 `launch`로 띄운다 — 직접 기다리면 뒤 효과가 스낵바가 닫힐 때까지 밀린다.
- **챗 자동 오픈은 홈이 `Empty`로 보이는 것만으로는 부족하다.** 홈은 날짜 없는 할 일만 읽어서 오늘 할 일을 계획 탭에만 둔 사용자도 `Empty`다 — `TodoRepository.hasTodayTodos()`도 false일 때만 연다. 실행 취소 스낵바가 떠 있거나 곧 뜰 동안(`undoActionId != null`)에도 열지 않는다(챗 시트가 스낵바를 덮는다). 조회가 도는 사이 상황이 바뀔 수 있어, 조회 뒤 같은 조건을 다시 보고 그 뒤 마지막에 `ChatAutoOpenGate`를 소비한다.
- **밀기는 `TodoSwipeBox`(`AnchoredDraggable`, 닫힘·열림 두 자리)를 `homeItems`가 상위 카드마다 씌운다.** 열린 카드는 `State.swipeOpenId` 하나이고 다른 카드를 밀거나 목록 빈 곳을 누르거나 스크롤하면 닫힌다. TalkBack은 밀지 못하므로 날짜 옮기기·삭제도 카드 `semantics`의 `CustomAccessibilityAction`으로 둔다. 날짜 버튼은 `State.dateSheetTodoId`를 세워 `TodoScreen`이 `core:ui`의 `DateSheet(null, null, null, …)`를 열게 한다 — 선택 모드의 일괄 옮기기는 `isSelectionDateSheetVisible`로 같은 시트를 연다. 날짜 시트가 열렸거나 선택 중이면 피드백 시트는 띄우지 않는다.
- **옮기기·지우기는 바로 저장하고, 실행 취소는 바로 전 값을 다시 쓰는 새 저장이다.** 마지막 동작 하나만 들고(`LastAction`은 id 목록을 든다 — 옮기기는 날짜·시각 null과 행마다 이전 `remindAt`, 지우기는 `delete`·`deleteAll`이 돌려준 삭제 시각). 삭제가 마지막이거나 쓰는 중인 할 일의 `SwipeDelete`는 무시한다(닫히는 버튼을 다시 눌러도 앞 삭제의 실행 취소가 남는다). `undoActionId`는 쓰기 **전에** 세우고(쓰기 뒤 Room 방출이 스낵바보다 먼저 빈 홈을 만든다) 되돌린 행 중 하나라도 홈에 다시 보인 뒤에 비운다 — 기다림은 `UNDO_REAPPEAR_TIMEOUT_MS`까지다. Route는 앞 실행 취소 스낵바를 띄운 코루틴(`undoJob`)을 취소해 닫고(`SideEffect.DismissUndo`도 같다) 새로 띄우며 그 `finally`가 `Undo`/`UndoClosed`를 보낸다 — app의 스낵바 호스트는 줄을 세우므로 취소해야 새 스낵바가 바로 뜬다.
- **선택 모드는 `State.selectedIds`(null = 아님)다.** app에는 "선택 중인가" Boolean 하나(`onSelectionModeChange`)만 알린다 — 고른 개수·동작은 넘기지 않고, Route가 `onDispose`에서 false로 되돌려 재진입 첫 프레임에 남은 true가 하단 바를 숨기지 않게 한다(app은 `topKey == TodoRoute`일 때만 이 값을 본다). **고르는 대상은 목록이 그리는 행(`State.visibleItems`)뿐이다** — 숨긴 완료 할 일이 모두 선택·일괄 지우기에 딸려 가지 않게 `pruneSelection`이 홈 방출·숨김 변경마다 선택을 줄이고, 그릴 행이 없으면 모드를 끝낸다. 시작은 하위 작업을 펼친 카드를 접고 `lastAction`을 비우며 떠 있는 실행 취소 스낵바를 `DismissUndo`로 닫는다. 완료·수정·펼치기·하위 작업·밀기·날짜·삭제 의도는 `handleIntent`가 버린다 — 화면이 선택 중 밀기·사용자 지정 동작을 내지 않고, ViewModel 가드는 안전망이다. 일괄 옮기기·지우기는 선택 모드를 **먼저** 끝낸 뒤 써서 실행 취소 스낵바가 돌아온 하단 바 위에 뜬다. 외부 진입(`OpenFromReminder`·추가 시트·`SheetsDismissed`)도 선택을 끝낸다 — 계획 탭이 위에 쌓였다 돌아올 때 선택이 남지 않게.
- **계측은 ViewModel만 호출한다** — `data/`·`domain/`·Composable은 `AnalyticsHelper`를 모른다. 파라미터에 필요한 저장 값과 실제 하위작업 ID는 usecase 반환값으로 VM에 올린다. `task_id`를 싣는 모든 이벤트는 `is_sample`도 싣는다 — 하위 작업 이벤트는 소유 Todo의 값이고, 홈 스냅샷에 없으면 false다.
- **하루 계산은 core:common 한 곳** — 날짜가 필요하면 `LocalDate.now()`가 아니라 `logicalToday()`/`logicalTodayKey()`를 쓴다. 따로 계산하면 `planned_for` 축과 화면 날짜가 갈라질 수 있다.
- **`domain/`은 `com.untangle.core.*`를 import하지 않는다.** core:common 유틸이 필요한 저장 값 계산은 `data/repository/`, 화면 입력·표시용 변환(피커의 벽시계 → `Instant`, 저장 `Instant` → 표시 시각)은 presentation이 맡는다.
- **`ChatAutoOpenGate`는 `@Singleton` = 프로세스당 1회 가드.** ViewModel 로컬 플래그로는 부족하다 — `TodoViewModel`은 Nav3 엔트리에 묶여 설정에 다녀오는 것만으로 폐기되고, 그러면 방금 닫은 챗이 되돌아온다. 영구 저장도 하지 않는다(하루가 바뀌면 다시 띄워야 한다). 외부 Home/Add/OpenTodo 요청은 요청한 표면을 Chat이 덮지 않도록 먼저 소비한다. 읽고 쓰는 곳이 인텐트 처리(메인 스레드)뿐이라 동기화하지 않는다.
- **하루가 바뀌어도 앱은 할 일 행을 고쳐 쓰지 않는다** — 지난 날의 미완료는 그 `planned_for`에 active로 남아 계획 탭의 그 날짜에 보인다.
- 시트 편집은 **초안 커밋**이다: `EditSheetUiState`가 `origin`(연 시점 스냅샷)과 `draft`를 들고 `SaveTodoEditUseCase`가 diff만 쓴다. 초안은 프로세스 데스에서 폐기(재개 의미론 = "저장된 값에서 다시 연다"). Room 재방출은 초안을 덮지 않는다. `feature:plan`이 `SaveTodoEditUseCase`의 사본(`SavePlanEditUseCase`)을 갖는다 — 알림 말고 저장 의미를 바꾸면 사본도 함께 고친다. **알림은 사본과 갈린다**: 날짜 없는 할 일에는 새 알림을 걸지 못하므로(계획 탭 화면 4-1 R4) 초안의 알림은 연 시점 값과 null 둘뿐이고, `SaveTodoEditUseCase`는 끄는 쓰기만 한다. 계획 탭 수정 시트(`EditTaskSheet`)는 속성 카드를 뺀 나머지가 이 시트의 사본이다 — 헤더·제목·하위 할 일·메모·삭제·작업 시작을 바꾸면 그쪽도 함께 고친다.
- `ModalBottomSheet`은 자체 window다 — 시트 **바깥**에서 읽은 `LocalFocusManager`/`LocalSoftwareKeyboardController`는 메인 window를 가리켜 무동작이고, 스낵바는 시트에 가려 보이지 않는다(그래서 시트 안 삭제는 실행취소 없이 다이얼로그 확인).

## 데이터 흐름
**Write**: Intent → `TodoViewModel` → (규칙 있으면 UseCase / 얇은 write는 `TodoRepository` 직접) → `TodoRepositoryImpl` → `TaskDao` → Room. 화면 갱신은 리턴값이 아니라 **DAO Flow 재방출**로 돈다.

`TodoRepositoryImpl`이 지는 저장 계약: UUID id 생성 · UTC ISO-8601 밀리초 시각 스탬프(core:common `utcNowIsoMillis`) · `nextSortOrder` gap 슬롯 · soft delete · `add`의 날짜 스탬프(상위 할 일은 `planned_for`·`planned_time`·`remind_at`이 모두 null, 하위 작업은 `planned_for`에 논리적 오늘 — 하위 작업의 날짜 규칙은 아직 정해지지 않았다). **논리적 오늘은 저장·조회 키라 이 구현이 계산한다** — 날짜 인자를 받는 seam이 없다. `setSchedules(day, startTime, remindAts)`는 한 트랜잭션에서 행마다 `setPlannedDateTime`과 `setRemindAt`을 같은 now로 쓴다 — 나눠 쓰면 어긋난 조합이 서버로 올라간다. `Todo.isSample`은 읽기 전용 표식이고 `add`가 하위 작업에 부모 행의 값을 물려준다 — 부모가 서버에 없는데 자식만 올라가면 동기화가 실패한다.

**홈 관찰(read)**: `observeHomeTasks()`가 날짜 없는(`planned_for` null) 부모(active·done)와 그 하위작업을 **DAO 한 방출**로 받아 부모/자식으로 나눠 `Todo.subtasks`에 붙인 스트림 하나를 낸다.
- **반드시 한 Flow여야 한다** — 부모 active/done이나 하위작업을 따로 관찰해 합치면 status 전이 때 한 행이 양쪽에 동시에 존재하는 중간 상태가 새고, id를 key로 그리는 `LazyColumn`이 중복 key로 죽는다.
- 홈 목록은 날짜가 있는 부모를 오늘이어도 읽지 않는다(계획 탭 몫). 완료한 부모는 기기 시간대 오늘 0시 이후 `completed_at`만 읽는다 — 그 0시를 UTC ISO 밀리초로 바꿔 `observeHome(doneSince)`에 넘기고, 상한은 두지 않는다.
- 0시는 구독 시점에 고정된다 — **앱을 켜 둔 채 자정을 넘기면 어제 완료한 할 일이 다음 구독까지 남는다**.
- 하위작업은 **부모 상태·날짜 무필터**다 — 읽는 부모의 자식이면 status·날짜와 관계없이 실린다(done 자식이 빠지면 n/m이 틀어진다).
- **active/done 구분·개수·화면 정렬은 presentation `List<Todo>.toUiState`가 한다.** 완료한 할 일 숨김(`State.isDoneHidden` ← `observeDoneHidden()`)은 `Success.visibleItems`가 `done`을 빼는 것이고 `homeItems`와 선택 대상이 함께 쓴다 — `visible_count`·`Empty` 판정·챗 자동 오픈은 저장된 할 일 기준이라 숨겨도 그대로다.

**정렬 축은 두 층이다.** 완료 블록 뒤·중요도(높음→낮음)·`sort_order`는 **DAO `CASE`** 가 소유하고, 활성 행의 **알림 시각** 축과 완료 행의 `completed_at` 내림차순(값 없는 행은 맨 아래)은 **`toUiState`** 가 덧입힌다. 알림 축을 SQL로 내리지 않는 이유: `remind_at`은 서버가 보낸 문자열 그대로 저장돼 문자열 순서가 시간순을 보장하지 않는다. 완료 비교자 `recentlyCompletedFirst`는 `feature:timer`와 `feature:plan`(수정 시트)도 자기 모듈에서 같은 기준으로 복제한다.

**상태 ACL**: `status`는 소문자 `'active'|'done'|'archived'`. 이 피처 소유 `TaskStatus`와의 왕복은 `TaskMapper`의 explicit `when`. 앱이 `archived`를 쓰지는 않지만 서버와 다른 기기가 계속 보내므로 값과 매핑은 남는다. **저장 표현이 계약이고 enum 이름은 아니다** — chat이 자기 enum으로 같은 컬럼을 읽고 쓰므로, 두 피처의 매퍼가 같은 문자열을 가리켜야 맞는다.

**importance**: 도메인이 모델링하지 않는다. 앱이 쓰는 값은 `TodoRepositoryImpl.add`의 정수 상수(LOW) insert 하나뿐이고, `updateDetails`/`updateTitle`은 컬럼을 건드리지 않는다 — AI·서버가 채운 값을 부분 업데이트가 덮지 않게 하려는 것이다.

**예상 시간 표시**: 홈 카드 `🕐`는 **남은 시간**(완료 하위의 예상 시간을 뺀 잔여, 0 clamp), 수정 시트 칩은 **총량**(편집 대상 필드라 잔여를 넣으면 편집이 총량을 깎아 저장한다).

## 관련 모듈
`:core:designsystem`/`:core:ui`(공유 아톰·stateful — 예상 시간 표기 `estimateLabel`은 chat과, 날짜 시트 `DateSheet`는 plan과 공유한다) · `:core:navigation`(`ChatRoute`·`TimerRoute`·`SettingsRoute`) · `:app`(`todoEntry`를 start destination으로 조립).

알림 계측 지표의 계산 계약과 한계: `docs/analytics/planning-metrics.md`.
