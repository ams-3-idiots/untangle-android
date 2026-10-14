# :feature:chat — AI 대화 bottom sheet vertical slice

## 역할
AI와 주고받으며 오늘 할 일을 만들고(쏟아내기) 쪼개는 대화 화면. 대화·신고 = 실 백엔드, 저장 = 실 Room.

- 진입점 `ChatSheet(itemId, splitIntro, onDismiss, onOpened)`는 **백스택 목적지가 아니라 네비게이션 leaf**다 — app 소유 `ModalBottomSheet`의 content로만 렌더하므로 `EntryProviderScope` helper가 없고 `ChatRoute`는 백스택에 add되지 않는다. 백스택 기반 화면 조회가 닿지 않아 조회 계측은 시트가 직접 심는다.
- 인자 없이 열면 언제나 인사 + 진입 칩 2개다 — 오늘 할 일 상태로 대화를 고르는 진입 판정은 없다. `itemId`(수정 시트 [쪼개기])는 진입을 바꾸지 않고 턴 하나를 얹을 뿐이다. `splitIntro`(대상 없는 쪼개기)는 `SampleSplitIntro`(`SplitIntro`와 같은 id)로 인사를 갈거나 대화에 덧붙인다.
- **오픈당 1회 리셋은 VM 필드가 아니라 `ChatSheet`의 `rememberSaveable initialized` 가드**다(오버레이 VM은 Activity 스코프라 open/close를 넘어 산다).

## 대화 한 턴
- **입력 진입점은 `Intent.SendTurn(text)` 하나**다 — 입력바·칩·pill·수정 시트 [쪼개기]·카드 저장 뒤 보고 턴이 전부 여기로 모인다. 새 표면도 다른 전송 경로를 만들지 않는다.
- **`DumpCard`·`SplitCard`는 저장 전 초안이다** — `appliedTasks()`가 DUMPED·UPDATED에선 `CHANGED`만, SPLIT에선 빈 목록을 주므로 새로 제안한 항목은 CTA를 눌러야 기기에 쓰인다(UPDATED는 카드 없이 고친 것만 반영한다). 저장하면 카드가 잠긴다(`saved`) — 무엇을 저장했는지가 스크롤백에 남아야 한다.
- **쏟아내기 카드 행과 쪼개기 카드 부모 행의 날짜 줄(`CardDateLine`)은 그릴 때 응답 값에서 만든다** — `TaskUiState`는 표기한 글자가 아니라 `plannedFor`(`YYYY-MM-DD`)·`plannedTime`(`HH:mm`)을 응답 그대로 가져 줄과 저장이 같은 값을 읽는다.
- 카드 저장은 대화의 `serverSessionId`가 아니라 **카드 자신의 `sessionId`**로 한다(그 사이 만료돼도 복원된 초안이 저장된다). `SplitCard.baseline`·`baselineSubtasks`(이 턴에 **보낸** 부모와 하위 단계)가 `applySplit`의 기준선이다. `baselineSubtasks`가 null이면 지울 것이 없다.
- **[더 쪼개기]는 카드를 교체하지 않는다** — 답은 새 카드로 뒤에 붙고, 누르는 순간 그 카드가 `superseded`로 잠긴다. AI 응답 중이면 전송이 무시되므로 잠그지도 않는다.
- 할 일을 쓰는 write는 전부 `launchWrite`를 거친다(한 번에 하나 — 근거는 `writeInFlight` 주석).
- **버블·카드 id는 턴 스코프**(`turn#{n}` · `dump#{n}` · `split#{parentId}#{n}`)다 — 고정 id면 새 턴이 직전 턴의 👍를 물려받는다. `turnSeq`는 포인터 컬럼에 살아 프로세스 데스 뒤에도 0부터 다시 세지 않는다.
- 카드 초안 편집 `ChatTaskEditSheet`는 **순수 UI**라 Room·서버에 닿지 않고 ✓만이 `Intent.EditSplitCard`로 초안을 되민다. 셸과 하위 작업 행 메뉴는 `feature:plan` `EditTaskSheet`의 사본이고 일정 세 줄·소요 시간 휠은 `core:ui`다. 삭제 버튼·작업 시작·집중 시간·SplitButton은 없다(저장 전 제안이라 id·누적이 없다). 쏟아내기 카드는 수정 표면이 없다.
- 초안·일정 규칙 `util/ChatEditDraft.kt`는 plan `EditSchedule.kt`의 사본이라 한쪽을 고치면 다른 쪽도 고친다. 알림은 "시작 N분 전"이다. 날짜 없는 부모는 일정 줄에 기본 날(기준선의 날짜, 없으면 논리적 오늘)을 보이되 날짜나 시작 시각을 정하기 전엔(정했다 지워 "기본 날·시각 없음"으로 돌아와도) 초안 날짜를 null로 둔다 — 박으면 저장이 기존 부모의 날짜·시각을 덮는다.

## 대화 기록 보관
- 정본은 **피처 소유 Room**(`ChatDatabase`, `untangle_chat.db`). 화면은 `observeConversation(limit)` 구독이 준 창(`SessionHistoryUiState`)만 읽고, ViewModel은 저장소에 쓰기만 한다.
- **메시지는 로컬 `conversation_id`로 묶이고 현재 서버 세션 id는 포인터가 가진다.** 수신 버블·카드는 당시 `sessionId`·`turnIndex`를 payload에 따로 보관한다. 서버 404(세션 만료)는 `server_session_id`만 비우고 같은 대화에 이어 쓴다. 늦게 온 답은 **전송 시점의 대화 id**로 쓰고, 포인터 갱신은 포인터가 그 대화를 가리킬 때만 적용된다.
- **전사에 보이는 것은 전부 저장한다**(카드의 체크/편집/저장 상태·시스템 라인 포함). 저장하지 않는 것은 live 마커(`Typing`, `activeSegment`)뿐이다. payload는 `MessageUiState`의 JSON이고 **각 서브타입의 `@SerialName`이 저장 계약**이다(그 자리 KDoc). **히스토리에 실리는 카피는 리소스가 아니라 코드 상수**(`contract/constants/PresetMessages.kt`)이고, 은퇴시킬 때는 리터럴이 아니라 strings.xml 키를 지운다.
- 되돌리기 확인은 새 `conversation_id`를 만들어 포인터를 옮기고 옛 대화 행은 남긴다 — 새 대화의 `turn#n`이 옛 id와 겹치므로 👍·신고 표시를 함께 비운다.
- `chat_pointer.kind`는 PK이고 chat이 읽고 쓰는 값은 `1` 하나다 — 다른 값의 행은 읽지도 지우지도 않는다.
- **세션 소실(계정 삭제·강제 로그아웃)이 이 DB를 비우는 신호이고 판정은 이 피처가 한다.** `ChatHistoryWipe.start()`가 `TokenManager.authState`가 `Unauthenticated`이면 `clearAllTables()`한다(`Loading`은 거른다) — 판정은 전이가 아니라 **상태**다(근거는 그 클래스 KDoc). `tasks`는 강제 로그아웃에서 남는다.
- **구독 중인 대화의 포인터가 사라지면 VM은 구독을 놓고 State를 새로 만든다**(`Event.ConversationCleared`) — wipe를 넘어 산 VM이 옛 `conversationId`를 쥐면 다음 진입이 대화를 다시 열지 않고 발화가 포인터 없는 행에 쌓여 화면에 뜨지 않는다.
- 이 DB는 chat만 읽고 쓰며 `tasks`와 조인하지 않는다 — 다른 피처가 필요로 하는 순간 `core:database`로 올린다. 스키마는 `feature/chat/schemas/`로 export하고 `core:database`와 같은 마이그레이션 정책을 따른다.

## 화면 규약
- **아래 고정 리스트**(`LazyColumn(reverseLayout = true)`) — 키보드가 오르내려도 마지막 메시지가 가려지지 않는다. 대신 **항목을 역순으로 공급**하고 자동 스크롤 목표는 `scrollToItem(0)`이다(트리거 판정은 `tailKey` 주석).
- **꼬리 액션 표면**(진입 칩·쪼개기 후보 pill)은 `MessageUiState`가 아니라 State를 읽어 리스트 꼬리 item으로 그린다. 서버 선택지(`State.options`)만 **입력바 위 고정 패널**(`SplitOptionsPanel`)이다 — 스크롤백을 따라 흘러가면 답할 자리를 잃는다.
- 진입 칩·쪼개기 후보 pill(`splitPickVisible`)·플레이스홀더(`placeholderFor`)의 판정 근거는 전부 **저장 행**이라 앱이 종료된 뒤에도 복원된다. 쪼개기 후보(`splitTargets`)는 오늘 일정과 투두리스트 항목만 읽는 `splitTargetTasks`가 채운다.
- **시트 높이는 열릴 때 한 번 잰 값으로 동결한다**(`resolveSheetBaseHeight`) — live fraction이면 키보드 애니메이션마다 드래그 앵커가 재산정돼 시트가 Hidden으로 미끄러진다. 인셋 산식은 그 자리 주석.
- **IME 인셋 소유는 콘텐츠 `Column` 한 곳**이고, 포커스·키보드 핸들은 **시트 콘텐츠 안에서** 읽는다 — 챗은 자체 window라 바깥 핸들은 메인 window를 가리켜 IME를 내리지 못한다. 순서도 `hide()` → `clearFocus(force = true)`다.
- **스낵바는 시트가 직접 호스팅한다** — 자체 window라 app Scaffold의 `SnackbarHost`가 시트 **뒤에** 그려진다. **문서화된 예외**이고 다른 피처는 app `onShowSnackbar` hoist다.
- **AI 고지**는 프로세스 수명 동안 첫 상호작용 전까지만 보인다. 시트 루트 `pointerInput`은 `PointerEventPass.Initial`에서 **소비하지 않고 관찰만** 한다.
- **피드백 행은 카드와 결과 버블에만** 붙는다. 👎는 **서버가 접수한 신고**만 `reportedIds`에 마킹된다(실패 = 재신고 허용).
- 신고 payload: `sessionId`는 **서버 AI 세션 id**여야 한다(다른 값은 `404 ai session not found`, AI 턴 전이면 null). `sessionText`는 대화 전체가 아니라 **신고 버튼이 붙은 카드 내용**이고, 카드가 `ReportTargetUiState`로 자신을 넘기므로 ViewModel은 전사를 뒤지지 않는다. 신고와 👍·신고 계측은 대상의 `sessionId`·`turnIndex`를 쓰고 현재 포인터로 보충하지 않는다. **`ReportType`은 선언 순서가 계약**이다(그 자리 KDoc).

## 계측
- 이벤트 이름·파라미터 키·wire 값의 정본은 `presentation/ChatAnalytics.kt`다. 응답 `type`은 `ChatResponseType`의 명시 wire 값이고, `question`은 표시 가능한 턴이 아니지만 서버가 보낸 유형은 보존한다.
- `turn_index`는 **로컬 대화의 전송 시도 번호(1부터)**다 — 재열기·서버 세션 교체에 이어지고 되돌리기에서 초기화된다. `session_id`는 받은 응답과 피드백에만 실제 요청의 서버 세션을 싣는다.
- `chat_closed`는 시트의 실제 dispose에서 한 번 기록한다 — `onOpened`는 `onSheetShown()`이 새 계측 수명을 만든 `DisposableEffect`에서만 부른다. `turns`는 그 열림에서 수락한 전송(저장 후 자동 발화 포함), `cards_saved`는 그 열림에서 시작해 닫히기 전 성공한 저장 수다.
- `chat_card_edited`는 잠기지 않은 초안의 실제 변경 필드마다 하나이고 Room 갱신 행이 있을 때만 남긴다. `CardField`에는 날짜·시작 시각이 없어(iOS·GA4 공유 어휘라 넓히지 않는다) 그것만 바꾼 확정은 이벤트 없이 저장만 된다(따라 옮겨진 알림은 `reminder`로 남는다). `chat_report_submitted`는 서버 접수 성공에만 남긴다.
- `task_created`는 `applyTurn`·`applySplit`이 반환한 `CreatedTask`마다 한 번(카드 저장·자동 반영 공통, 새 쪼개기 부모 포함)이고 값은 삽입한 행에서 읽는다. outcome이 updated이거나 불명인 자동 반영은 `source`를 생략한다. 새 하위 단계가 체크돼 있으면 `markDone`의 실제 active→done 전이와 교집합을 내 `task_status_changed`를 남긴다.
- `task_created`·`chat_ai_thumbs_up`은 `feature:todo`·iOS와 **이름·파라미터를 공유하는 계약**이다.
- TTI trace `chat:turn`은 **이 슬라이스 소유**다. 개폐는 `ChatViewModel`, 단계는 `ChatRepositoryImpl`이 **이름 없는 `stage` 오버로드**로 찍는다(그 계층은 trace 이름을 모른다).

## 여기 두는 것
- **public은 둘뿐**: `ChatSheet` · `ChatHistoryWipe`. 나머지 전부 `internal`.
- `domain/` — `model/` · `repository/`(인터페이스). `usecase/`는 두지 않는다 — ViewModel이 Repository를 직접 주입받는다.
  - `TaskStatus`는 todo의 enum과 브리지 없이 따로 두고 **저장 표현**(소문자 `'active'|'done'|'archived'`, `data/mapper/TaskMapper.kt`)만 맞춘다.
- `data/repository/` — `ChatRepositoryImpl`이 core:database `TaskDao`(할 일 SSOT) · 피처 소유 `ChatConversationDao` · `ChatRemoteDataSource`를 조합한다. **시각 스탬프·ACL·에러 번역이 이 경계에서 종료**된다. 신고는 형제 `ReportRepositoryImpl`.
  - `applyTurn`·`applySplit`은 한 트랜잭션이고 실제로 새로 삽입한 행의 메타데이터를 반환한다(신규 판정은 `TaskDao.insertIfAbsent` 성공 — soft-delete 복구·중복은 신규가 아니다). **`sent`(`applySplit`은 baseline)가 기준선**이다 — 대기 중 사용자가 지운 항목은 되살리지 않고, 보낸 뒤 사용자가 고친 값이 서버 스냅샷을 이긴다(D8: 제목·메모·소요 시간·알림·날짜·시각 쌍 축별, 근거는 그 자리 주석). **지우는 경로는 `applySplit` 하나**다 — 기준선 하위 작업 중 카드에 없는 것을 `TaskDao.softDeleteActiveSubtasks`로 지운다. `applyTurn`은 응답에 없는 항목에 손대지 않는다. **반영 경로는 `TaskDao.updateSnapshot` 하나**이고 시간만 따로 저장하는 경로는 두지 않는다(날짜·시각은 `setPlannedDateTime`, 아래 날짜 축). 기존 행의 `sort_order`는 쓰지 않고 새 행은 삽입마다 `nextSortOrder(parentId)`를 읽으며, 값이 그대로인 쓰기는 생략한다(`updated_at`이 오르면 동기화가 같은 행을 다시 올린다).
- `data/remote/` — 대화 엔드포인트 둘(`POST ai-sessions` · `POST ai-sessions/{id}/chat`)과 신고 하나. 서버는 새 항목(부모·하위 단계·dumped 새 항목)을 `id = null`로 보내므로 **`ChatDtoMappers.kt`가 받는 순간 UUID를 발급**하고, 서버 `changeType`과 무관하게 CREATED로 변경 맵에 넣는다 — 발급한 id가 맵 키이고(카드가 그 맵으로 새 항목을 고른다) 제목 없는 항목만 버린다.

## 여기 두지 않는 것
- 시트 개폐 결정(오버레이 라우팅) — app 라우터.
- 알림 예약 — `feature:notification`이 `TaskDao.observeRemindable()`을 구독해 `remind_at` 변경에 스스로 재동기화한다.

## 의존성
- convention 주입(`core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`) 외 명시 선언: `core:database`(`TaskDao` 직접 소비) · `core:network`(+`retrofit-core`·`kotlinx-serialization-json`) · `core:auth`(`ChatHistoryWipe`의 `authState` 관찰).

## 관례
- chat은 leaf라 **dismiss를 발화하지 않는다**(저장 = 대화 지속, 닫기 = 시트의 스와이프/스크림/백프레스). `SideEffect`(`ReportDone`·`ShowMessage`)도 시트를 유지한다.
- `ChatSheet`는 `Enter`와 `EnterSplitTarget`·`EnterSplitIntro`를 **나눠** 보내고, 뒤의 둘은 `entryRestoreJob`을 기다린 뒤 얹는다.
- **날짜 축**: AI는 할 일을 **투두리스트 항목**(`plannedFor` null = 할 일 탭)과 **일정**(날짜 있음, 오늘 포함 = 계획 탭)으로 나눠 읽는다. 새 큰 할 일은 카드의 `plannedFor`(지난 날짜도 그대로)에 배정되고, 카드에 날짜가 없으면 투두리스트 항목(`planned_for` NULL)이다. `plannedTime`은 카드에 날짜가 있을 때만 카드 값이다. 이미 있는 ACTIVE 큰 할 일은 카드에 날짜가 있을 때 두 값을 한 쌍으로 덮고(시각 없는 카드는 null) 카드의 `scheduleCleared`면 둘 다 지운다(투두로 이동). 응답의 날짜 없음은 "그대로"라 지움은 이 플래그로만 온다. 보낸 행의 날짜·시각이 그사이 바뀌었으면(날짜 없이 보낸 행에 날짜가 생긴 것 포함) 쌍도, 그 변경을 따라간 응답의 알림도 쓰지 않는다 — `applySplit`의 날짜 없는 기준선은 일정 필드가 없던 옛 카드일 수 있어 이 판정에서 뺀다. 날짜 없는 카드는 기존 날짜를 두고, 하위 단계의 새 행은 오늘이다. 날짜가 있고 소요 시간이 없는 카드는(수정 시트에서 지운 경우 포함) 새 행과 `applySplit`에서만 60분이다. `sessionTasks`는 오늘 active 행(≤20) 뒤에 투두리스트 항목, 그 뒤에 지난 7일~앞 14일의 다른 날 일정을 가까운 날 먼저 이어 합계 15건까지 싣는다(서버 상한 20에서 새 후보 자리 5건을 남긴다). 할 일 탭은 날짜 없는 행만 읽어 일정 행을 그리지 않는다.
- 화면 테스트는 시각 높이와 터치 영역처럼 코드 단언만으로 잠글 수 없는 레이아웃 불변식에만 둔다.
