# :feature:chat — AI 대화 bottom sheet vertical slice

## 역할
AI와 주고받으며 오늘 할 일을 만들고(쏟아내기) 쪼개는 대화 화면. 대화·신고 = 실 백엔드, 저장 = 실 Room.

- 진입점 `ChatSheet(itemId, splitIntro, onDismiss, onOpened)`는 **백스택 목적지가 아니라 네비게이션 leaf**다 — app 소유 `ModalBottomSheet`의 content로만 렌더하므로 `EntryProviderScope` helper가 없고 `ChatRoute`는 백스택에 add되지 않는다. 백스택 기반 화면 조회가 닿지 않아 조회 계측은 시트가 직접 심는다.
- 인자 없이 열면 언제나 인사 + 진입 칩 2개다 — 오늘 할 일 상태로 대화를 고르는 진입 판정은 없다. `itemId`(홈 카드 [쪼개기])는 진입을 바꾸지 않고 턴 하나를 얹을 뿐이다. `splitIntro`(itemId 없이 쪼개기 모드로 열기)도 진입을 바꾸지 않고 인사를 쪼개기 안내(`SampleSplitIntro`, `SplitIntro`와 id 공유)로 바꾸거나 이어가던 대화에 그 안내를 덧붙일 뿐이다.
- **오픈당 1회 리셋은 VM 필드가 아니라 `ChatSheet`의 `rememberSaveable initialized` 가드**다(오버레이 VM은 Activity 스코프라 open/close를 넘어 산다). 프로세스 데스 복원은 `SavedStateHandle[KEY_ENTERED]`가 `init`에서 대화를 다시 구독하게 한다.

## 대화 한 턴
- **입력 진입점은 `Intent.SendTurn(text)` 하나**다 — 입력바·칩·pill·홈 카드 [쪼개기]·카드 저장 뒤 보고 턴이 전부 여기로 모인다. 새 표면도 다른 전송 경로를 만들지 않는다.
- **`DumpCard`·`SplitCard`는 저장 전 초안이다** — `appliedTasks()`가 DUMPED에선 `EDITED`만, SPLIT에선 빈 목록을 주므로 서버 응답만으로는 기기에 아무것도 쓰이지 않고 CTA를 눌러야 반영된다. 저장하면 카드가 잠긴다(`saved`) — 무엇을 저장했는지가 스크롤백에 남아야 한다.
- 카드 저장은 대화의 `serverSessionId`가 아니라 **카드 자신의 `sessionId`**로 한다(그 사이 만료돼도 복원된 초안이 저장된다). `SplitCard.baseline`(이 턴에 **보낸** 부모)이 `applyTurn`의 `sent`가 된다.
- **[더 쪼개기]는 카드를 교체하지 않는다** — 답은 새 카드로 뒤에 붙고, 누르는 순간 그 카드가 `superseded`로 잠긴다. AI 응답 중이면 전송이 무시되므로 잠그지도 않는다. 요청이 실패하면 잠긴 카드만 남고 다시 요청하는 것이 회복 경로다.
- 할 일을 쓰는 write는 전부 `launchWrite`를 거친다(한 번에 하나 — 근거는 `writeInFlight` 주석).
- **버블·카드 id는 턴 스코프**(`turn#{n}` · `dump#{n}` · `split#{parentId}#{n}`)다 — 고정 id면 새 턴이 직전 턴의 👍를 물려받는다. `turnSeq`는 포인터 컬럼(`chat_pointer.turn_seq`)에 살아 프로세스 데스 뒤에도 0부터 다시 세지 않는다.
- 카드 초안 편집 `ChatTaskEditSheet`는 **순수 UI**라 Room·서버에 닿지 않고 ✓만이 `Intent.EditSplitCard`로 초안을 되민다. `feature:todo`의 같은 화면(휠 팝업 2종 포함)의 복제이고, 세 번째 소비처가 생기면 `core:ui` 승격 후보다. 쏟아내기 카드는 수정 표면이 없다.

## 대화 기록 보관
- 정본은 **피처 소유 Room**(`ChatDatabase`, `untangle_chat.db`). 화면은 `observeConversation(limit)` 구독이 준 창(`SessionHistoryUiState`)만 읽고, ViewModel은 저장소에 쓰기만 한다.
- **메시지는 로컬 `conversation_id`로 묶이고 현재 서버 세션 id는 포인터가 가진다.** 수신 버블·카드는 당시 `sessionId`·`turnIndex`를 payload에 따로 보관한다(없는 예전 payload는 nullable 기본값으로 읽는다). 서버 404(세션 만료)는 `server_session_id`만 비우고 같은 대화에 이어 쓴다. 늦게 온 답은 **전송 시점의 대화 id**로 쓰고, 포인터 갱신은 포인터가 그 대화를 가리킬 때만 적용된다.
- **전사에 보이는 것은 전부 저장한다**(카드의 체크/편집/저장 상태·시스템 라인 포함). 저장하지 않는 것은 live 마커(`Typing`, `activeSegment`)뿐이다. payload는 `MessageUiState`의 JSON이고 **각 서브타입의 `@SerialName`이 저장 계약**이다(기본 판별자가 클래스 전체 이름이라 리네임·패키지 이동이 저장 행을 깨뜨린다). 그래서 **히스토리에 실리는 카피는 리소스가 아니라 코드 상수**(`contract/constants/PresetMessages.kt`)이고, 은퇴시킬 때는 리터럴이 아니라 strings.xml 키를 지운다.
- 되돌리기 확인은 새 `conversation_id`를 만들어 포인터를 옮기고 옛 대화 행은 남긴다 — 새 대화의 `turn#n`이 옛 id와 겹치므로 👍·신고 표시를 함께 비운다.
- `chat_pointer.kind`는 PK이고 chat이 읽고 쓰는 값은 `1` 하나다 — 다른 값의 행은 읽지도 지우지도 않는다.
- **세션 소실(계정 삭제·강제 로그아웃)이 이 DB를 비우는 신호이고 판정은 이 피처가 한다.** `ChatHistoryWipe.start()`가 `UserPreferencesDataSource.session`이 null이면 `clearAllTables()`한다 — 전이가 아니라 **상태** 판정이라 비우기 전에 프로세스가 죽어도 다음 콜드 스타트가 마저 비운다. `tasks`는 강제 로그아웃에서 남는다.
- **구독 중인 대화의 포인터가 사라지면 VM은 구독을 놓고 State를 새로 만든다**(`Event.ConversationCleared`) — wipe를 넘어 산 VM이 옛 `conversationId`를 쥐면 다음 진입이 대화를 다시 열지 않고 발화가 포인터 없는 행에 쌓여 화면에 뜨지 않는다.
- 이 DB는 chat만 읽고 쓰며 `tasks`와 조인하지 않는다 — 다른 피처가 필요로 하는 순간 `core:database`로 올린다. 스키마는 `feature/chat/schemas/`로 export하고 `core:database`와 같은 마이그레이션 정책을 따른다.

## 화면 규약
- **아래 고정 리스트**(`LazyColumn(reverseLayout = true)`) — 키보드가 오르내려도 마지막 메시지가 가려지지 않는다. 대신 **항목을 역순으로 공급**하고 자동 스크롤 목표는 `scrollToItem(0)`이다(트리거 판정은 `tailKey` 주석).
- 리스트 key(`messageKey`)는 저장 행이면 `seq`, live 마커는 고정 문자열이다. **더 불러오기**는 `TRANSCRIPT_PAGE_SIZE`(30행)로 열고 위쪽 끝 `LOAD_MORE_THRESHOLD` 안에 들어설 때 그만큼 늘린다 — 남은 행이 있는지는 따지지 않는다.
- **꼬리 액션 표면**(진입 칩·쪼개기 후보 pill)은 `MessageUiState`가 아니라 State를 읽어 리스트 꼬리 item으로 그린다. 서버 선택지(`State.options`)만 **입력바 위 고정 패널**(`SplitOptionsPanel`)이다 — 스크롤백을 따라 흘러가면 답할 자리를 잃는다.
- 진입 칩·쪼개기 후보 pill(`splitPickVisible`)·플레이스홀더(`placeholderFor`)의 판정 근거는 전부 **저장 행**이라 앱이 종료된 뒤에도 복원된다.
- **시트 높이는 열릴 때 한 번 잰 값으로 동결한다**(`resolveSheetBaseHeight`) — live fraction이면 키보드 애니메이션마다 드래그 앵커가 재산정돼 시트가 Hidden으로 미끄러진다. 인셋 산식은 그 자리 주석.
- **IME 인셋 소유는 콘텐츠 `Column` 한 곳**이고, 포커스·키보드 핸들은 **시트 콘텐츠 안에서** 읽는다 — 챗은 자체 window라 바깥 핸들은 메인 window를 가리켜 IME를 내리지 못한다. 순서도 `hide()` → `clearFocus(force = true)`다.
- `rememberTranscriptDragGuard`(nested scroll)는 **제스처 시작 시점**에 리스트가 더 스크롤될 수 있었으면 그 제스처의 잔여 delta·속도를 전부 소비하고, **최상단에서 새로 시작한 드래그만** 시트로 넘긴다 — 리스트 드래그가 시트를 닫지 않게 한다.
- **스낵바는 시트가 직접 호스팅한다** — 자체 window라 app Scaffold의 `SnackbarHost`가 시트 **뒤에** 그려진다. **문서화된 예외**이고 다른 피처는 app `onShowSnackbar` hoist다.
- **AI 고지**는 프로세스 수명 동안 첫 상호작용 전까지만 보인다. 판정이 화면 top-level 변수(`aiDisclosureConsumed`)인 것은 오버레이 VM이 시트 오픈을 넘어 살아 "이번 실행에 보여줬는가"를 못 들기 때문이고, 시트 루트 `pointerInput`은 `PointerEventPass.Initial`에서 **소비하지 않고 관찰만** 한다.
- **피드백 행은 카드와 결과 버블에만** 붙는다(고정 프레이밍 문구는 AI 답변이 아니다). 👎는 **서버가 접수한 신고**만 `reportedIds`에 마킹된다(실패 = 재신고 허용).
- 신고 payload: `sessionId`는 **서버 AI 세션 id**여야 한다(다른 값은 `404 ai session not found`, AI 턴 전이면 null). `sessionText`는 대화 전체가 아니라 **신고 버튼이 붙은 카드 내용**이고, 카드가 `ReportTargetUiState`로 자신을 넘기므로 ViewModel은 전사를 뒤지지 않는다. 신고와 👍·신고 계측은 대상의 `sessionId`·`turnIndex`를 쓰고 현재 포인터로 보충하지 않는다. `content`가 비면 유형 wire 코드로 채운다(서버가 빈 값을 거절). **`ReportType`은 선언 순서가 계약**이다 — 신고 시트 라벨과 인덱스 정렬이라 순서를 바꾸면 다른 카테고리로 전송된다.

## 계측
- 이벤트 이름·파라미터 키·wire 값의 정본은 `presentation/ChatAnalytics.kt`다. 응답 `type`은 `ChatResponseType`의 명시 wire 값이고, `question`은 표시 가능한 턴이 아니지만 서버가 보낸 유형은 보존한다. `task_count`는 매핑된 최상위 항목 수다. `sessionTasks`는 샘플 할 일(과 하위 작업)을 빼고, `task_id` 이벤트의 `is_sample`은 false 고정이다. 샘플 id로 쪼개기에 들어와도 `getSplitTargetTitle`이 null을 돌려 요청을 보내지 않는다.
- `turn_index`는 **로컬 대화의 전송 시도 번호(1부터)**다 — 재열기·서버 세션 교체에 이어지고 되돌리기에서 초기화되며, 실패한 전송도 번호를 소비하고 HTTP 재시도는 같은 번호를 쓴다. 서버 저장 턴 ordinal과 같다고 가정하지 않는다. `session_id`는 받은 응답과 피드백에만 실제 요청의 서버 세션을 싣는다.
- `chat_closed`는 시트의 실제 dispose에서 한 번 기록한다 — 구성 변경은 종료가 아니고, `onOpened`는 `onSheetShown()`이 새 계측 수명을 만든 `DisposableEffect`에서만 부른다(회전은 수명 유지, 프로세스 복원은 새 수명). `turns`는 그 열림에서 수락한 전송(저장 후 자동 발화 포함), `cards_saved`는 그 열림에서 시작해 닫히기 전 성공한 저장 수, `elapsed_ms`는 단조 시계다. 복원된 기록과 이전 열림에서 늦게 끝난 저장은 섞지 않는다.
- `chat_card_edited`는 잠기지 않은 초안의 실제 변경 필드마다 하나이고 Room 갱신 행이 있을 때만 남긴다. `chat_report_submitted`는 서버 접수 성공에만 남긴다.
- `task_created`는 `applyTurn`이 반환한 `CreatedTask`마다 한 번(카드 저장·자동 반영 공통, 새 쪼개기 부모 포함)이고 값은 삽입한 행에서 읽는다. outcome 불명인 자동 반영은 `source`를 생략한다. 새 하위 단계가 체크돼 있으면 `markDone`의 실제 active→done 전이와 교집합을 내 `task_status_changed`를 남긴다.
- `task_created`·`chat_ai_thumbs_up`은 `feature:todo`·`feature:onboarding`·iOS와 **이름·파라미터를 공유하는 계약**이다 — 한쪽만 고치면 BigQuery에서 합쳐지지 않는다.
- TTI trace `chat:turn`은 **이 슬라이스 소유**다. 개폐는 `ChatViewModel`, 단계는 `ChatRepositoryImpl`이 **이름 없는 `stage` 오버로드**로 찍는다(그 계층은 trace 이름을 모른다).

## 여기 두는 것
- **public은 둘뿐**: `ChatSheet` · `ChatHistoryWipe`(app은 `onCreate`에서 `start()`만 부르고 언제 비울지는 모른다). 나머지 전부 `internal`.
- `domain/` — `model/` · `repository/`(인터페이스). `usecase/`는 두지 않는다 — ViewModel이 Repository를 직접 주입받는다.
  - `TaskStatus`는 todo의 enum과 브리지 없이 따로 두고 **저장 표현**(소문자 `'active'|'done'|'archived'`, `data/mapper/TaskMapper.kt`)만 맞춘다. 중요도는 chat이 읽지도 쓰지도 않아 enum이 없다.
- `data/repository/` — `ChatRepositoryImpl`이 core:database `TaskDao`(할 일 SSOT) · 피처 소유 `ChatConversationDao` · `ChatRemoteDataSource`를 조합한다. **시각 스탬프·ACL·에러 번역이 이 경계에서 종료**된다. 신고는 형제 `ReportRepositoryImpl`.
  - `applyTurn`은 한 트랜잭션이고 실제로 새로 삽입한 행의 메타데이터를 반환한다(신규 판정은 `TaskDao.insertIfAbsent` 성공 — soft-delete 복구·중복은 신규가 아니다). **`sent`가 기준선**이다 — 응답에 없는 항목은 손대지 않고(서버는 빼는 방식으로 삭제를 표현하지 않는다), 대기 중 사용자가 지운 항목은 되살리지 않으며, 보낸 뒤 사용자가 고친 값이 서버 스냅샷을 이긴다(D8: 제목·메모·소요 시간·알림 축별, 근거는 그 자리 주석). **반영 경로는 `TaskDao.updateSnapshot` 하나**이고 시간만 따로 저장하는 경로는 두지 않는다.
  - `CrashReporter` non-fatal은 원격 호출의 예상 못한 residual 실패만 보고한다(분류는 그 자리 주석).
- `data/remote/` — 대화 엔드포인트 둘(`POST ai-sessions` · `POST ai-sessions/{id}/chat`)과 신고 하나. 서버는 새 항목(부모·하위 단계·dumped 새 항목)을 `id = null`로 보내므로 **`ChatDtoMappers.kt`가 받는 순간 UUID를 발급**하고, 서버 `changeType`과 무관하게 CREATED로 변경 맵에 넣는다 — 발급한 id가 맵 키이고(카드가 그 맵으로 새 항목을 고른다) 제목 없는 항목만 버린다.

## 여기 두지 않는 것
- 시트 개폐 결정(오버레이 라우팅) — app 라우터.
- 강제 온보딩 챗 — `feature:onboarding` 소유다. chat에는 온보딩 진입·상태·계측이 없다.
- 알림 예약 — `feature:notification`이 `TaskDao.observeRemindable()`을 구독해 `remind_at` 변경에 스스로 재동기화한다.

## 의존성
- convention 주입(`core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`) 외 명시 선언: `core:database`(`TaskDao` 직접 소비) · `core:network`(+`retrofit-core`·`kotlinx-serialization-json`) · `core:datastore`(`ChatHistoryWipe`의 세션 관찰 — 읽기 전용).

## 관례
- chat은 leaf라 **dismiss를 발화하지 않는다**(저장 = 대화 지속, 닫기 = 시트의 스와이프/스크림/백프레스). `SideEffect`는 `ReportDone`·`ShowMessage` 둘이고 둘 다 시트를 유지한다.
- `ChatSheet`는 `Enter`와 `EnterSplitTarget`·`EnterSplitIntro`를 **둘로 나눠** 보내고, 뒤의 둘은 `entryRestoreJob`(진입 준비)을 기다린 뒤 턴을 얹는다 — 그 전엔 발화를 쓸 대화가 없다.
- **날짜 축**: chat이 만드는 모든 행은 **논리적 오늘**(`logicalTodayKey()`, 04:00 경계)에 배정된다 — 홈의 오늘 필터가 그 축을 읽는다.
- 유닛 테스트는 data 계층과 `ChatHistoryWipeTest`뿐이고 presentation 테스트는 두지 않는다.
