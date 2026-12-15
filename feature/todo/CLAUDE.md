# :feature:todo — 할 일 Inbox(start destination) vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 이 모듈에만 있는 제약을 적는다.

## 역할
- 날짜 없는 할 일의 **Inbox**(원탭 백스택의 start destination) · **피드백 요청 시트** · **Play 인앱 리뷰 요청**을 담는다. 인앱 리뷰는 피드백 시트와 같은 진입 판정(`CheckFeedbackDue`)에서 피드백을 청하지 않은 진입에만 청해 둘이 한 진입에 겹치지 않는다. Chat·Notice·Timer·Settings로 나가는 허브. **하단 바(할 일 · 계획 · 채팅)는 app이 그린다** — 이 모듈에는 챗 진입 FAB가 없고 본문은 하단 바를 피하는 여백을 따로 두지 않는다(`app/CLAUDE.md`).
- **할 일 데이터의 정본은 Room이고 서버 sync가 없다.** 원격은 피드백 전송(`POST report`) 한 경로뿐이고, 전송은 `core:report`가 한다.

## 여기 두는 것

### 진입점 — public은 Inbox 한 쌍뿐, 그 외 전부 `internal`
| 심볼 | 형상 |
| --- | --- |
| `TodoRoute` / `todoEntry` | Inbox. Route는 콜백만 받고 `todoEntry`가 그 콜백을 `Navigator` 이동에 잇는다. api는 키 `TodoNavKey(request: TodoRequest?)`를 둔다 |

- `todoEntry`의 contentKey는 `clazzContentKey`로 고정한다.
- `TodoRoute`는 가려져 dispose되면(회전 제외) `Intent.DismissSheets`로 시트·피드백 확인을 닫는다. 탭·설정 복귀에 낡은 시트를 남기지 않는다.
- 피드백 시트 확인은 할 일 탭이 RESUMED일 때만 한다(`withResumed`) — 전환 중에는 뒤에 깔린 탭도 컴포즈된다. 알림 권한 대화상자가 떠 있는 동안은 응답 뒤로 미뤄진다.

### 외부 진입 링크 (`TodoEntryLinks`)
- `TodoEntryLinks`가 `TodoLinks`·`EntryLinkHandler`를 구현한다(`untangle://todo`·`untangle://todo/tasks/add`, `TodoEntryLinksTest`). `widget_kind`가 없으면 출처 없이 목적지만 열고, 있으면 값을 검사하지 않고 그대로 나른다.
- `onExternalRequest`는 처리한 마지막 id를 `SavedStateHandle`에 남겨 거르고, `DismissSheets`로 열린 시트를 초안 저장 없이 닫은 뒤 `Add`면 추가 시트를 연다. 추가 시트가 이미 열려 있었으면 같은 프레임에 닫고 열어 그 초안이 그대로 남는다. 시트는 앱 안에서 열 때와 같고(`task_created.source=manual`) 진입 이벤트는 `logTodoEntry`가 `logPlanEntry`와 같은 이름·값으로 남긴다.

### 알림 혜택 바텀시트와 권한 요청
- `TodoViewModel` 인스턴스가 처음 권한을 확인할 때 `core:datastore`의 `pushEnabled`가 `null`(묻기 전)이면 OS 대화상자 대신 `PushPermissionSheet`를 띄운다. 이미 권한을 허용한 기존 사용자도 답한 적이 없으면 한 번 본다. 다른 시트·메뉴가 떠 있으면 띄우지 않고, 다음 화면 복귀(`NotificationPermissionChanged`)에서 다시 시도한다.
- **OS 권한은 "동의하고 알림 받기"를 누른 그 자리에서만 묻는다** — "다음에 할게요"·바깥 탭·뒤로 가기·답하지 않고 탭을 떠나 시트가 닫히는 것(`DismissSheets`)은 모두 `false`로 남겨 다시 묻지 않고 OS 권한도 묻지 않는다 — 서버 등록은 답이 없는 `null`을 보내지 못한다. 저장이 실패하면 시트를 닫지 않고 OS 권한도 묻지 않는다. 요청 횟수는 세지 않는다 — 두 번 거부하면 OS가 대화상자 없이 거부를 돌려준다.
- 요청은 일회성 `SideEffect.RequestNotificationPermission`으로 보내고 권한이 허용되지 않았거나 모를 때(`null`) 보낸다. Route는 Android 13 이상이면 런타임 권한을 묻고, 그 아래에서는 앱 알림이 꺼져 있을 때만 `NotificationPermissionDialog`로 설정을 안내한다. 동의 시트가 떠 있는 동안은 피드백 시트를 띄우지 않는다.
- 권한 API는 Route, 판정·계측은 ViewModel, 선언은 app 소유다. 출처 `startup`을 유지하고 `notif_permission`은 탭 복귀·권한 결과에 갱신한다.
- 할 일 탭이 화면에서 빠진 동안의 launcher 결과는 탭 복귀 때 지연 계측하며, 복귀 없이 앱을 종료하면 소실될 수 있다.

### 패키지
- 구조는 피처 표준 패키지(`.claude/rules/module-dependencies.md`)를 따른다. 이 모듈만의 점: `TodoAnalytics.kt`(패키지 루트)가 이 슬라이스 이벤트의 이름·파라미터 키·wire 값 단일 출처이고 enum `.name`을 싣지 않고 `when`으로 명시 변환한다 — 심볼 리네임이 BigQuery 컬럼을 조용히 바꾸지 못하게. `data/mapper/TaskMapper.kt`가 `TaskEntity` ↔ 도메인 ACL을 맡는다. `data/remote/`는 없다 — 피드백 전송은 `core:report`다.
- **집중 시간 문구는 `core:ui`의 `focusLabel(seconds)`(`LocaleFormatting.kt`)를 쓴다** — todo 카드·timer 하위 작업 행·`EditSheet`가 모두 같은 문구를 쓰므로 한 곳에 둔다.
- **피드백 요청 시트는 이 피처가 소유한다** — 진입 조건이 "할 일 생성"이라 여기 말고는 걸 자리가 없다. 전송은 chat·settings와 같은 `core:report`의 `ReportRemoteDataSource`를 쓰고, 경로 표식(`intent: `)과 유형 `OTHER`는 이 피처가 정한다.

## 여기 두지 않는 것
- 다른 feature의 impl 금지 — 채팅·소식·타이머·설정으로는 `todoEntry`가 각 feature api의 키로만 간다. 탭을 바꿀지 쌓을지는 `Navigator`가 정한다.
- `TaskEntity`를 presentation/domain으로 누설 금지 — ACL은 `data/` 안에서 끝낸다.

## 의존성
- 명시 선언: 자기 api · 이동 대상 `chat`·`notice`·`settings`·`timer`의 api · `core:database`(SSOT) · `core:datastore`(자기 파일 `untangle_todo`를 팩토리로 만든다 — 피드백·인앱 리뷰 마커·완료한 할 일 숨김이라 `CacheCleaner`로 등록 · 공용 설치 시드일 읽기) · `core:cache`(그 등록) · `core:deeplink`(외부 진입 링크) · `core:report`(**피드백 전송 전용**) · kotlinx.serialization(외부 진입 링크 인자) · `androidx.activity.compose`(`BackHandler`·권한 launcher) · `play-review`·`kotlinx-coroutines-play-services`(인앱 리뷰, Route만 부른다).
- 금지: 위 api 외 `feature:*`, `app`.

## 관례·함정
- ViewModel은 `core:common` `BaseViewModel` 상속. 이동은 의도 효과(`NavigateToChat`·`NavigateToNotice`·`NavigateToSettings`·`NavigateToTimer`) → Route 콜백 → `todoEntry`의 `Navigator` 확장 함수다. `NavigateToChat`은 `ChatRequest`와 같은 용도별 하위 타입이고, Route가 새 요청 id를 붙여 `ChatRequest`로 바꾼다. ViewModel과 화면은 NavKey·`Navigator`를 모른다. 스낵바(`ShowMessage`·`ShowUndo`)는 Route가 수집기 안 자식 `launch`로 띄운다 — 직접 기다리면 뒤 효과가 스낵바가 닫힐 때까지 밀린다.
- **빈 Inbox는 챗을 저절로 열지 않는다** — 빈 상태의 버튼(`Intent.OpenChat`, `source = empty_state`)으로만 연다.
- **밀기는 `TodoSwipeBox`(`AnchoredDraggable`)를 `inboxItems`가 상위 카드마다 씌운다.** 열린 카드는 `State.swipeOpenId` 하나이고 다른 카드를 밀거나 빈 곳을 누르거나 스크롤하면 닫힌다. TalkBack은 밀지 못하므로 날짜 옮기기·삭제도 카드 `semantics`의 `CustomAccessibilityAction`으로 둔다. 날짜 버튼은 `State.dateSheetTodoId`로, 선택 모드의 일괄 옮기기는 `isSelectionDateSheetVisible`로 `core:ui`의 같은 `DateSheet`를 연다. 날짜 시트가 열렸거나 선택 중이면 피드백 시트는 띄우지 않는다.
- **옮기기·지우기는 바로 저장하고, 실행 취소는 바로 전 값을 다시 쓰는 새 저장이다.** 마지막 동작 하나만 든다(`LastAction`). 삭제가 마지막이거나 쓰는 중인 할 일의 `SwipeDelete`는 무시한다. `undoActionId`는 쓰기 **전에** 세우고 실행 취소를 쓴 뒤 비운다. Route는 앞 실행 취소 스낵바를 `undoJob` 취소로 닫고(`SideEffect.DismissUndo`도 같다) 새로 띄운다. 쓰기가 실패하면 `undoActionId`가 여전히 그 동작일 때만 비우고 `DismissUndo`로 앞 스낵바를 닫는다(`startAction`이 `lastAction`을 먼저 비워 그 스낵바는 되돌리지 못한다).
- **선택 모드는 `State.selectedIds`(null = 아님)다.** app에는 "선택 중인가" Boolean 하나(`onSelectionModeChange`)만 알린다 — 고른 개수·동작은 넘기지 않고, Route가 `onDispose`에서 false로 되돌려 재진입 첫 프레임에 남은 true가 하단 바를 숨기지 않게 한다. **고르는 대상은 목록이 그리는 행(`State.visibleItems`)뿐이다** — 숨긴 완료 할 일이 모두 선택·일괄 지우기에 딸려 가지 않게 `pruneSelection`이 Inbox 방출·숨김 변경마다 선택을 줄이고, 그릴 행이 없으면 모드를 끝낸다. 완료·수정·밀기·날짜·삭제 같은 의도는 `handleIntent`가 버린다(`isIgnoredInSelection`). 일괄 옮기기·지우기·채팅은 선택 모드를 **먼저** 끝낸 뒤 실행한다 — 옮기기·지우기의 스낵바가 돌아온 하단 바 위에 뜨고, 채팅 탭에는 하단 바가 돌아와 있다. 채팅은 `State.selectionChatIds`를 앞에서 `CHAT_TASK_LIMIT`(10)개까지 `ChatRequest.AttachTasks`로 넘기고(`source = todo_select`) 넘친 것은 버린다. 그 목록이 비면 동작 막대의 채팅은 비활성이다. 추가 시트 열기와 `SheetsDismissed`(떠날 때의 `DismissSheets`)도 선택을 끝낸다
- **계측은 ViewModel만 호출한다** — `data/`·`domain/`·Composable은 `AnalyticsHelper`를 모른다. 파라미터에 필요한 저장 값과 실제 하위작업 ID는 usecase 반환값으로 VM에 올린다. `task_id`를 싣는 모든 이벤트는 `is_sample`도 싣는다 — 하위 작업 이벤트는 소유 Todo의 값이고, Inbox 스냅샷에 없으면 false다.
- **하루 계산은 core:common 한 곳** — 날짜가 필요하면 `LocalDate.now()`가 아니라 `logicalToday()`/`logicalTodayKey()`를 쓴다. 따로 계산하면 `planned_for` 축과 화면 날짜가 갈라질 수 있다.
- **`domain/`은 `com.untangle.core.*`를 import하지 않는다.** core:common 유틸이 필요한 저장 값 계산은 `data/repository/`, 화면 입력·표시용 변환은 presentation이 맡는다.
- **하루가 바뀌어도 앱은 할 일 행을 고쳐 쓰지 않는다** — 지난 날의 미완료는 그 `planned_for`에 active로 남아 계획 탭의 그 날짜에 보인다.
- 시트 편집은 **초안 커밋**이다: `EditSheetUiState`가 `origin`(연 시점 스냅샷)과 `draft`를 들고 `SaveTodoEditUseCase`가 diff만 쓴다. 초안은 프로세스 데스에서 폐기(재개 의미론 = "저장된 값에서 다시 연다"). Room 재방출은 초안을 덮지 않는다. `feature:plan`이 `SaveTodoEditUseCase`의 사본(`SavePlanEditUseCase`)을 갖는다 — 저장 의미를 바꾸면 사본도 함께 고친다. 시트는 `core:ui`의 `EditSheet`이고 계획 탭·채팅과 같은 일정 줄을 그린다. 일정 규칙은 `core:ui`의 `ScheduleDraft`이고 `presentation/util/EditSchedule.kt`가 `Todo`와 그 값을 오간다. 날짜가 없으면 새 알림을 걸지 못하고 저장된 알림은 끄기만 된다. 날짜·시작 시각·알림은 셋 중 하나라도 바뀌면 `setSchedules` 한 번으로 쓴다.
- `ModalBottomSheet`은 자체 window다 — 시트 **바깥**에서 읽은 `LocalFocusManager`/`LocalSoftwareKeyboardController`는 메인 window를 가리켜 무동작이고, 스낵바는 시트에 가려 보이지 않는다(그래서 시트 안 삭제는 실행취소 없이 다이얼로그 확인).

## 데이터 흐름
**Write**: Intent → `TodoViewModel` → (규칙 있으면 UseCase / 얇은 write는 `TodoRepository` 직접) → `TodoRepositoryImpl` → `TaskDao` → Room. 화면 갱신은 리턴값이 아니라 **DAO Flow 재방출**로 돈다.

`TodoRepositoryImpl`이 지는 저장 계약: UUID id · UTC ISO-8601 밀리초 스탬프 · `nextSortOrder` gap 슬롯 · soft delete · `add`의 날짜 스탬프(상위 할 일은 `planned_for`·`planned_time`·`remind_at`이 모두 null, 하위 작업은 `planned_for`에 논리적 오늘 — 하위 작업의 날짜 규칙은 아직 정해지지 않았다). 조회할 날짜는 호출자가 넘긴다. `setSchedules(day, startTime, remindAts)`는 한 트랜잭션에서 행마다 `setPlannedDateTime`과 `setRemindAt`을 같은 now로 쓴다 — 나눠 쓰면 어긋난 조합이 서버로 올라간다. `Todo.isSample`은 읽기 전용 표식이고 `add`가 하위 작업에 부모 행의 값을 물려준다 — 부모가 서버에 없는데 자식만 올라가면 동기화가 실패한다.

**Inbox 관찰(read)**: `observeInboxTasks(doneSince)`가 그 날짜 0시(기기 시간대) 이후 완료분까지, 날짜 없는(`planned_for` null) 부모(active·done)와 그 하위작업을 **DAO 한 방출**로 받아 부모/자식으로 나눠 `Todo.subtasks`에 붙인 스트림 하나를 낸다.
- **반드시 한 Flow여야 한다** — 부모 active/done이나 하위작업을 따로 관찰해 합치면 status 전이 때 한 행이 양쪽에 동시에 존재하는 중간 상태가 새고, id를 key로 그리는 `LazyColumn`이 중복 key로 죽는다.
- Inbox 목록은 날짜가 있는 부모를 오늘이어도 읽지 않는다(계획 탭 몫). 완료한 부모는 기기 시간대 오늘 0시 이후 `completed_at`만 읽는다 — 그 0시를 UTC ISO 밀리초로 바꿔 `observeInbox(doneSince)`에 넘긴다.
- 0시는 구독 시점에 고정된다 — **앱을 켜 둔 채 자정을 넘기면 어제 완료한 할 일이 다음 구독까지 남는다**.
- 하위작업은 **부모 상태·날짜 무필터**다 — 읽는 부모의 자식이면 status·날짜와 관계없이 실린다(done 자식이 빠지면 n/m이 틀어진다).
- **active/done 구분·개수·화면 정렬은 presentation `List<Todo>.toUiState`가 한다.** 완료한 할 일 숨김(`State.isDoneHidden` ← `observeDoneHidden()`)은 `Success.visibleItems`가 `done`을 빼는 것이고 `inboxItems`와 선택 대상이 함께 쓴다 — `visible_count`·`Empty` 판정은 저장된 할 일 기준이라 숨겨도 그대로다.

**정렬 축은 두 층이다.** 완료 블록 뒤·`sort_order`는 **DAO** 가 소유하고, 완료 행의 `completed_at` 내림차순(값 없는 행은 맨 아래)은 **`toUiState`** 가 덧입힌다. 활성 행은 `sort_order` 하나라 중요도·알림 시각으로 다시 정렬하지 않는다 — 사용자가 끌어 놓은 순서가 정본이다. 보관함 위젯(`observeActiveUndatedParents`)도 같은 순서다. 완료 비교자 `recentlyCompletedFirst`는 `feature:timer`와 `feature:plan`(수정 시트)도 자기 모듈에서 같은 기준으로 복제한다.

**끌어서 순서 바꾸기는 `sh.calvin.reorderable`을 쓴다.** 보관함은 활성 카드를 길게 눌러 끌고(선택 모드·밀어 연 카드 제외, 완료 카드는 끌지도 그 자리에 놓지도 못한다), 끄는 동안의 순서는 `TodoListBody`가 들고 있다가 놓으면 `Intent.ReorderInbox`로 바로 Room에 쓴다. 쓰기는 `TaskDao.reorder`이고 그 행들이 가진 `sort_order`를 나눠 가지므로 목록 밖 형제(날짜 있는 할 일)와의 앞뒤가 그대로다. 수정 시트의 하위 작업 순서는 초안(`DraftReorderSubtasks`)이고 `SaveTodoEditUseCase`가 저장 때 같은 경로로 쓴다.

**상태 ACL**: `status`는 소문자 `'active'|'done'|'archived'`. 이 피처 소유 `TaskStatus`와의 왕복은 `TaskMapper`의 explicit `when`. **저장 표현이 계약이고 enum 이름은 아니다** — chat이 자기 enum으로 같은 컬럼을 읽고 쓰므로, 두 피처의 매퍼가 같은 문자열을 가리켜야 맞는다.

**engagement 신호**: 추가·수정 시트가 하나라도 열려 있는 동안 `EngagementDao`의 activity 행(source `todo_sheet:<저장소 인스턴스 UUID>`, kind `editing`)을 켠다 — source가 ViewModel마다 달라야 늦게 도는 앞 ViewModel의 정리가 새 ViewModel의 행을 지우지 않는다. `TodoViewModel`이 `State`의 열림 여부가 바뀔 때 `EditingActivityRepository`로 쓰고 `onCleared`에서 끈다. 쓰기 실패는 CrashReporter에만 남긴다.

**importance**: 도메인이 모델링하지 않는다. 앱이 쓰는 값은 `TodoRepositoryImpl.add`의 정수 상수(LOW) insert 하나뿐이고, `updateDetails`/`updateTitle`은 컬럼을 건드리지 않아 AI·서버가 채운 값을 덮지 않는다.

**예상 시간 표시**: Inbox 카드 `🕐`는 **남은 시간**(완료 하위의 예상 시간을 뺀 잔여, 0 clamp), 수정 시트 칩은 **총량**(편집 대상 필드라 잔여를 넣으면 편집이 총량을 깎아 저장한다).

## 관련 모듈
`:core:designsystem`/`:core:ui`(`estimateLabel`은 chat과, `DateSheet`·`ExpandChevron`·`SelectionHeader`·`SelectionActionBar`·`HeaderMenu`는 plan과 공유한다. 선택 막대 아래의 탭 제목 `InboxTitle`은 이 모듈이 그린다.) · 각 feature api의 키(`ChatNavKey`·`NoticeNavKey`·`TimerNavKey`·`SettingsNavKey`) · `:app`(`todoEntry`를 start destination으로 조립).

알림 계측 지표의 계산 계약과 한계: `docs/analytics/planning-metrics.md`.
