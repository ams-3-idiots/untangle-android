# :feature:chat — AI 대화 bottom sheet vertical slice

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기엔 그 계약과 코드로 복원되지 않는 이 모듈 고유의 제약만 둔다.

## 역할
AI와 주고받으며 오늘 할 일을 만들고(쏟아내기) 쪼개는 대화 화면. 대화·신고 = 실 백엔드, 저장 = 실 Room.

- 진입점 `ChatSheet(itemId, onDismiss, onOpened)`는 **백스택 목적지가 아니라 네비게이션 leaf**다 — app 소유 `ModalBottomSheet`의 content로만 렌더하므로 `EntryProviderScope` helper가 없고 `ChatRoute`는 백스택에 add되지 않는다. 화면 조회 계측을 시트가 직접 심는 것도 백스택 기반 조회가 닿지 않기 때문이다.
- 인자 없이 열면 언제나 인사 + 진입 칩 2개다. 오늘 할 일 상태로 대화를 자동으로 고르는 진입 판정은 없다 — 무엇을 할지는 사용자가 칩에서 고른다. `itemId`(홈 카드 [쪼개기])는 진입 자체를 바꾸지 않고 턴 하나를 얹을 뿐이다.
- **오픈당 1회 리셋을 만드는 것은 VM 필드가 아니라 `ChatSheet`의 `rememberSaveable initialized` 가드**다(오버레이 VM은 Activity 스코프라 open/close를 넘어 산다). 프로세스 데스 복원에선 그 가드도 복원돼 `Enter`가 다시 오지 않으므로, ViewModel이 `SavedStateHandle[KEY_ENTERED]`로 진입 여부를 기억해 `init`에서 대화를 다시 구독한다.

## 대화 한 턴
- **입력 진입점은 `Intent.SendTurn(text)` 하나**다 — 입력바·진입 칩·쪼개기 후보 pill·서버 선택지 pill·홈 카드 [쪼개기]·카드 저장 뒤 보고 턴이 전부 여기로 모인다. **예외 없음**: 새 표면을 붙일 때도 다른 전송 경로를 만들지 않는다.
- 파이프라인: `onSendTurn` → 세션이 없을 때만 `createSession()` → **전송 순간에** `sessionTasks()` 스냅샷(미리 떠 두면 대기 중 사용자가 바꾼 내용을 못 싣는다) → `chat(sessionId, text, sent)` → `Event.TurnReceived`.
- 서버 턴 셋: `ChatTurn.Chat`(말풍선 + 선택지) · `Tasks`(`outcome` = DUMPED/SPLIT) · `Unknown`(목록을 건드리지 않고 업데이트 안내 문구만 남긴다).
- **`DumpCard`·`SplitCard`는 저장 전 초안이다.** `appliedTasks()`가 DUMPED에선 `EDITED`만, SPLIT에선 빈 목록을 주므로 **서버 응답만으로는 기기에 아무것도 쓰이지 않는다** — 사용자가 CTA를 눌러야 반영된다. 저장하면 카드가 잠긴다(`saved`): 이미 반영된 목록을 다시 고르게 두면 무엇을 저장했는지가 스크롤백에서 사라진다.
- **카드가 저장에 쓰는 세션은 카드 자신의 `sessionId`**(카드를 만든 턴의 서버 세션)다 — 대화의 `serverSessionId`가 그 사이 만료돼도 복원된 초안이 저장된다. `SplitCard.baseline`(이미 있던 부모를 이 턴에 **보낸** 값)이 `applyTurn`의 `sent`로 넘어가 아래 D8 병합의 기준선이 된다.
- **[더 쪼개기]는 카드를 교체하지 않는다** — 답은 언제나 새 카드로 뒤에 붙고, 누르는 순간 그 카드가 `superseded`로 잠긴다(저장·수정·[더 쪼개기]가 사라지고 저장 행에 남는다). AI 응답 중이면 전송이 무시되므로 잠그지도 않는다. 요청이 실패하면 잠긴 카드만 남고, 다시 요청하는 것이 회복 경로다.
- **write는 한 번에 하나**(`writeInFlight` + `launchWrite`) — 저장 CTA에 디바운스가 없고 상태는 write가 반환된 뒤에야 서므로 더블탭이 같은 항목을 두 벌 쓴다. 해제는 `finally`라 취소·예외에도 잠기지 않는다.
- **버블·카드 id는 턴 스코프**(`turn#{n}` · `dump#{n}` · `split#{parentId}#{n}`)다. 고정 id면 새 턴이 직전 턴의 👍를 물려받는다. `turnSeq`는 `SavedStateHandle`이 아니라 포인터 컬럼(`chat_pointer.turn_seq`)에 살아, 프로세스 데스 뒤 0부터 다시 세지 않는다.
- 카드 초안 편집은 `ChatTaskEditSheet`가 맡는다 — **순수 UI**라 Room·서버에 닿지 않고 ✓만이 `Intent.EditSplitCard`로 초안을 되민다. `feature:todo`의 같은 화면과 형상이 같지만 `feature ↛ feature`라 코드를 공유하지 않는다(휠 팝업 2종도 여기 복제돼 있고, 세 번째 소비처가 생기면 `core:ui` 승격 후보다). 쏟아내기 카드는 수정 표면이 없다.

## 대화 기록 보관
- 정본은 **피처 소유 Room**(`ChatDatabase`, `untangle_chat.db`, `data/local/`). 화면은 ViewModel 메모리가 아니라 `observeConversation(limit)` 구독이 준 창(`SessionHistoryUiState`)만 읽고, ViewModel은 저장소에 쓰기만 한다.
- **메시지는 로컬 `conversation_id`로 묶이고 현재 서버 세션 id는 포인터가 가진다. 수신 버블·카드는 당시 `sessionId`·`turnIndex`를 payload에 따로 보관한다.** 서버가 404(세션 만료)를 주면 `server_session_id`만 비우고 메시지는 같은 대화에 이어 쓴다 — 만료마다 기록 전체가 새 서버 세션 아래로 복사되며 중복이 쌓이는 문제가 구조적으로 없다. 늦게 온 답은 **전송 시점의 대화 id**로 쓰고, 포인터 갱신은 포인터가 그 대화를 가리킬 때만 적용된다.
- **전사에 보이는 것은 전부 저장한다**(인사·진입 안내·발화·답변·카드의 체크/편집/저장 상태·시스템 라인). 저장하지 않는 것은 live 마커(`Typing`, `activeSegment`)뿐이다. payload는 `MessageUiState`의 JSON이고 **각 서브타입의 `@SerialName`이 저장 계약**이다(기본 판별자가 클래스 전체 이름이라 리네임·패키지 이동이 저장 행을 깨뜨린다). 그래서 **히스토리에 실리는 카피는 리소스가 아니라 코드 상수**(`contract/constants/PresetMessages.kt`)이고, 은퇴시킬 때는 리터럴이 아니라 strings.xml 키를 지운다.
- 되돌리기 확인은 새 `conversation_id`를 만들어 포인터를 옮기고 옛 대화 행은 남긴다 — 새 대화의 `turn#n`이 옛 id와 겹치므로 👍·신고 표시를 함께 비운다.
- `chat_pointer.kind`는 PK이고 chat이 읽고 쓰는 값은 `1` 하나다 — 다른 값의 행이 기기에 남아 있어도 읽지도 지우지도 않는다.
- **세션 소실(계정 삭제·강제 로그아웃 모두)이 이 DB를 비우는 신호이고 판정은 이 피처가 한다.** `ChatHistoryWipe.start()`가 `UserPreferencesDataSource.session`을 관찰하다 세션이 null이면 `clearAllTables()`를 부른다 — 전이가 아니라 **상태** 판정이라 비우기 전에 프로세스가 죽어도 다음 콜드 스타트가 마저 비운다. app은 `onCreate`에서 `start()`만 부르고 언제 비울지는 모른다. `tasks`는 강제 로그아웃에서 남는다.
- **구독 중인 대화의 포인터가 사라지면 ViewModel은 구독을 놓고 State를 새로 만든다**(`Event.ConversationCleared`). 오버레이 VM은 wipe를 넘어 살아남는데, 옛 `conversationId`를 쥔 채 두면 다음 진입이 "이미 구독 중"으로 판정해 대화를 다시 열지 않고, 이후 발화·답이 포인터 없는 행에 쌓여 화면에 뜨지 않는다.
- 이 DB는 chat만 읽고 쓰며 `tasks`와 조인하지 않는다 — 다른 피처가 이 테이블을 필요로 하는 순간 `core:database`로 올린다. 스키마는 `feature/chat/schemas/`로 export하고 `core:database`와 같은 마이그레이션 정책을 따른다.

## 화면 규약
- **아래 고정 리스트**(`LazyColumn(reverseLayout = true)`) — 대화의 끝이 뷰포트 바닥에 못 박혀 키보드가 오르내려도 마지막 메시지가 가려지지 않는다. 대신 **항목을 역순으로 공급**해야 시간 순서가 위→아래로 읽히고, 자동 스크롤 목표는 `scrollToItem(0)`이다.
- 자동 스크롤 트리거는 **꼬리 항목의 key**(`tailKey`)가 바뀔 때만이다 — 개수로 보면 위로 더 불러온 행에도 끌려 내려가고, 타이핑→결과처럼 개수가 같은 교체를 놓친다.
- 리스트 key(`messageKey`)는 저장 행이면 `seq`, live 마커는 고정 문자열이다. **더 불러오기**는 `TRANSCRIPT_PAGE_SIZE`(30행)로 열고 리스트가 위쪽 끝 `LOAD_MORE_THRESHOLD`(5항목) 안에 들어설 때 그만큼 늘린다 — 남은 행이 있는지는 따지지 않는다(끝까지 불러온 뒤의 요청은 화면을 바꾸지 않는다).
- **꼬리 액션 표면**(진입 칩·쪼개기 후보 pill)은 `MessageUiState`가 아니라 State를 읽어 리스트 꼬리 item으로 그린다. 서버 선택지(`State.options`)만 예외로 **입력바 위 고정 패널**(`SplitOptionsPanel`)이다 — 액션 표면이라 스크롤백을 따라 흘러가면 답할 자리를 잃는다.
- 진입 칩·쪼개기 후보 pill(`splitPickVisible`)·플레이스홀더 3분기(`placeholderFor`)의 판정 근거는 전부 **저장 행**이라 앱이 종료된 뒤에도 복원된다.
- **시트 높이는 열릴 때 한 번 잰 값으로 동결한다**(`resolveSheetBaseHeight` — 순수 함수, `ChatScreen.kt`) — live fraction이면 키보드 애니메이션마다 드래그 앵커가 재산정돼 시트가 Hidden으로 미끄러진다. 인셋 산식(키보드는 내비 바 자리를 **대체**한다)과 단조 수렴 근거는 그 자리 주석.
- **IME 인셋 소유는 콘텐츠 `Column` 한 곳**이고, 포커스·키보드 핸들은 **시트 콘텐츠 안에서** 읽는다 — 챗은 자체 window라 바깥에서 읽은 핸들은 메인 window를 가리켜 IME를 내리지 못한다. 순서도 `hide()` → `clearFocus(force = true)`다.
- `rememberTranscriptDragGuard`(nested scroll) — **제스처 시작 시점**에 리스트가 더 스크롤될 수 있었으면 그 제스처 동안 잔여 delta·속도를 전부 소비하고, **최상단에서 새로 시작한 드래그만** 시트로 넘긴다. 리스트 드래그가 시트를 끌어내려 닫아버리던 문제와 리스트 끝 떨림을 함께 잡는다.
- **스낵바는 시트가 직접 호스팅한다** — 챗은 자체 window(`ModalBottomSheet`)라 app Scaffold의 `SnackbarHost`가 시트 **뒤에** 그려져 보이지 않는다. **문서화된 예외**이고, 다른 피처는 여전히 app `onShowSnackbar` hoist다.
- **AI 고지**는 프로세스 수명 동안 첫 상호작용 전까지만 보인다(스토어 생성형 AI 정책 대응 — 대화를 시작하기 전에 읽는 문장이고, 시작된 뒤에도 남으면 그 자리를 계속 뺏는다). 판정이 ViewModel이 아니라 화면 top-level 변수(`aiDisclosureConsumed`)인 것은 오버레이 VM이 시트 오픈을 넘어 살아 "이번 실행에 보여줬는가"를 못 들기 때문이고, 시트 루트 `pointerInput`은 `PointerEventPass.Initial`에서 **소비하지 않고 관찰만** 하므로 탭·스크롤·드래그가 그대로 통과한다.
- **피드백 행은 카드와 결과 버블에만** 붙는다(고정 프레이밍 문구는 클라이언트 카피지 AI 답변이 아니다). 👎는 **서버가 접수한 신고**만 `reportedIds`에 마킹된다(실패 시 마킹 없음 = 재신고 허용).
- 신고 payload: `sessionId`는 **서버 AI 세션 id**여야 한다 — 다른 값이면 백엔드가 `404 ai session not found`로 거절한다(AI 턴 전이면 null, 서버 수용). `sessionText`는 대화 전체가 아니라 **신고 버튼이 붙은 카드 내용**이고, 카드가 `Intent.ReportMessage(ReportTargetUiState(turnId, message))`로 자기 자신을 넘기므로 ViewModel은 전사를 다시 뒤지지 않는다. 신고 요청과 👍·신고 계측은 그 대상의 `sessionId`·`turnIndex`를 사용하고 현재 포인터로 보충하지 않는다. 메타데이터가 없는 예전 payload는 nullable 기본값으로 읽으며 모르는 값은 생략한다. `content`가 비면 유형 wire 코드로 채운다(서버가 빈 `content`를 거절). **`ReportType`은 선언 순서가 계약**이다 — 신고 시트 라벨 리스트와 인덱스 정렬이라 순서를 바꾸면 다른 카테고리로 전송된다.

## 계측
- 이벤트 이름·파라미터 키·wire 값의 정본은 `presentation/ChatAnalytics.kt`다. 응답 `type`은 `ChatResponseType`의 명시 wire 값(`chat`·`question`·`tasks`·`unknown`)을 쓴다. `question`은 표시 가능한 턴으로 취급하지 않지만 서버가 보낸 유형은 보존한다. `task_count`는 매핑된 최상위 항목 수다.
- `turn_index`는 **로컬 대화의 전송 시도 번호(1부터)**다. 재열기·서버 세션 교체에 이어지고 대화 되돌리기에서 초기화된다. 실패한 전송도 번호를 소비하며 HTTP 재시도는 같은 번호를 쓴다. 서버의 저장 턴 순번이 아니므로 `session_id`와 결합해도 서버 ordinal과 동일하다고 가정하지 않는다. `session_id`는 받은 응답과 피드백에만 실제 요청의 서버 세션을 싣는다.
- `chat_closed`는 시트의 실제 dispose에서 한 번 기록한다. Activity 구성 변경은 종료가 아니며, `onOpened`는 `onSheetShown()`이 새 계측 수명을 만든 `DisposableEffect`에서만 호출한다. 회전은 같은 ViewModel의 수명을 유지하고, 프로세스 복원은 새 수명이므로 열기를 다시 기록한다. `turns`는 그 열림 동안 수락한 전송(저장 후 자동 발화 포함), `cards_saved`는 그 열림에서 시작해 닫히기 전 저장에 성공한 카드 수, `elapsed_ms`는 단조 시계의 경과다. 복원된 기록과 이전 열림에서 늦게 끝난 저장은 새 열림의 집계에 섞지 않는다.
- `chat_card_edited`는 잠기지 않은 초안의 실제 변경 필드마다 하나이며 Room 갱신 행이 있을 때만 남긴다. 무변경 확인·취소·삭제된 기록은 편집이 아니다. `chat_report_submitted`는 서버 접수 성공에만 남긴다.
- `task_created`는 `applyTurn`이 반환한 `CreatedTask`마다 한 번 기록한다. 카드 저장·턴 자동 반영이 같은 경로를 쓰며 새 쪼개기 부모도 포함한다. `memo_length`·예상 시간·부모 id는 삽입한 행의 값이고 원문은 싣지 않는다. 신규 하위 단계의 빈 메모는 확인된 null이므로 0이다. 응답 outcome이 불명인 자동 반영은 `source`를 생략한다.
- 쪼개기 저장에서 새로 생성된 하위 단계가 체크돼 있으면 `markDone`의 실제 active→done 전이 결과와 교집합을 내 `task_status_changed`를 기록한다. 기존 행의 상태·출처는 생성 결과로 추정하지 않는다.
- `task_created`·`chat_ai_thumbs_up`은 `feature:todo`·`feature:onboarding`과 **이름·파라미터를 공유하는 계약**이고 iOS와도 공유한다 — 한쪽만 고치면 BigQuery에서 출처들이 합쳐지지 않는다.
- TTI trace 이름 `chat:turn`은 **이 슬라이스 소유**다(core:analytics에 중앙 enum이 없다). 개폐는 `ChatViewModel`, 단계는 `ChatRepositoryImpl`이 **이름 없는 `stage` 오버로드**로 찍는다(그 계층은 trace 이름을 모른다). `onEnter`의 `tti.cancelAll()`은 결과를 못 보고 나간 턴을 회수한다 — 오버레이 VM이 시트 close를 넘어 살아남아 다음 오픈의 턴 시간에 섞인다.

## 여기 두는 것
- **public은 둘뿐**: `ChatSheet`(화면 진입점) · `ChatHistoryWipe`(app이 `onCreate`에서 `start()`만 부른다). 나머지 전부 `internal`.
- `presentation/` — 시트 높이 순수 함수는 `ChatScreen.kt`에, 고정 발화는 `contract/constants/`에, 이벤트 계약은 `ChatAnalytics.kt`에 둔다. `component/`는 화면 전용 컴포저블이라 공유 stateful(core:ui)·아톰(core:designsystem)으로 올리지 않는다.
- `domain/` — `model/`(전부 피처 고유) · `repository/`(인터페이스). **`usecase/`는 비어 있다** — ViewModel이 Repository를 직접 주입받는 얇은 조작이다.
  - **상태 enum `TaskStatus`도 이 피처 소유**다. todo가 같은 뜻의 enum을 따로 갖는 것은 **의도**이고 변환 브리지는 없다 — 맞춰야 하는 것은 enum이 아니라 **저장 표현**(소문자 `'active'|'done'|'archived'`). 중요도는 chat이 읽지도 쓰지도 않아 enum이 없다.
  - `StoredMessage`(쓰기 입력)와 `StoredRow(seq, message)`(읽기 결과)가 갈리는 이유는 자리 번호다 — 쓰는 시점엔 seq가 없고 저장소가 append 때 `최대 + 1`로 매긴다.
- `data/repository/` — `ChatRepositoryImpl`이 core:database `TaskDao`(할 일 SSOT, 주입) · 피처 소유 `ChatConversationDao` · `ChatRemoteDataSource`를 조합한다. **시각 스탬프·ACL·에러 번역이 이 경계에서 종료**된다. 신고는 형제 `ReportRepositoryImpl`.
  - `applyTurn`은 한 트랜잭션이고 반환값은 실제로 새로 삽입한 행의 메타데이터 목록이다. 신규 쓰기는 `TaskDao.insertIfAbsent`의 성공으로 판정해 soft-delete 행을 복구하거나 중복 생성으로 세지 않는다. **`sent`가 기준선**이다 — 응답에 없는 항목은 손대지 않고(서버는 빼는 방식으로 삭제를 표현하지 않는다), 대기 중 사용자가 지운 항목은 되살리지 않으며, 보낸 뒤 사용자가 고친 값이 서버 스냅샷을 이긴다(D8: 제목·메모·소요 시간·알림 네 축에 축별로). 축별 판정 근거는 그 자리 주석. **반영 경로는 `TaskDao.updateSnapshot` 하나**이고 시간만 따로 저장하는 경로는 두지 않는다.
  - 원격 호출은 `runCatchingCancellable` — 취소는 도메인 실패가 아니다(접으면 화면을 떠난 사실이 가짜 non-fatal 리포트와 `TtiOutcome.FAILURE`로 남는다).
- `data/remote/` — 대화 엔드포인트는 **둘**(`POST ai-sessions` · `POST ai-sessions/{id}/chat`)에 신고 하나. 서버는 새로 만든 항목(부모·하위 단계·dumped 새 항목)을 `id = null`로 보내므로 **`ChatDtoMappers`가 받는 순간 UUID를 발급**하고, 그 항목을 서버 `changeType`과 무관하게 CREATED로 변경 맵에 넣는다 — 발급한 id가 곧 맵 키이고(카드가 그 맵으로 새 항목을 고른다) 제목 없는 항목만 버린다.
- `data/mapper/TaskMapper.kt` — `TaskStatus` → 저장 표현. 명시 `when`(never `.name`/`.ordinal`)이라 enum 추가·재배열이 조용한 오매핑 대신 컴파일 에러가 된다.

## 여기 두지 않는 것
- 다른 피처 import. 시트 개폐 결정(오버레이 라우팅)도 chat이 아니라 app 라우터.
- 강제 온보딩 챗 — `feature:onboarding` 소유다. chat에는 온보딩 진입·상태·계측이 없다.
- 알림 예약 — `feature:notification`이 `TaskDao.observeRemindable()`을 구독해 `remind_at`이 바뀌면 스스로 재동기화한다.
- Retrofit/OkHttp raw 타입·DTO·`TaskEntity`를 `data/` 밖으로 누설(ACL은 `data/repository/`에서 종료).

## 의존성
- convention 주입: `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`. 도메인 타입은 값 enum까지 전부 이 피처 `domain/` 소유이고, core:common에서 가져다 쓰는 것은 도메인을 모르는 유틸뿐이다.
- 명시 선언: `core:database`(할 일 SSOT — `TaskDao` 직접 소비) · `core:network`(+`retrofit-core`·`kotlinx-serialization-json`) · `core:datastore`(`ChatHistoryWipe`의 세션 관찰 — 읽기 전용).
- `core:analytics`의 **`CrashReporter` non-fatal seam**은 원격 호출의 **예상 못한 종단 실패**(오프라인 `IOException`·구조화 `HttpResponseException` 제외 = 역직렬화·null body 등 residual)만 보고한다. fatal(uncaught)은 app 빌드 배선이 자동 캡처한다.

## 관례
- ViewModel은 `core:common`의 `BaseViewModel`. chat은 leaf라 **dismiss를 발화하지 않는다**(저장 = 대화 지속, 닫기 = 시트의 스와이프/스크림/백프레스). `SideEffect`는 `ReportDone`·`ShowMessage` 둘이고 둘 다 시트를 유지한다.
- `ChatSheet`가 `Enter`와 `EnterSplitTarget`을 **둘로 나눠** 보내고, `onEnterSplitTarget`은 `entryRestoreJob?.join()`으로 **진입 준비(포인터가 서고 그 대화의 첫 창이 State에 착지)를 기다린 뒤** 턴을 얹는다 — 그 전엔 발화를 쓸 대화가 없다.
- 사용자향 카피는 `res/values/strings.xml`. 단, 히스토리에 직렬화되는 문구는 위 "대화 기록 보관"대로 코드 상수다.
- **날짜 축**: chat이 만드는 모든 행은 **논리적 오늘**(`logicalTodayKey()`, 04:00 경계)에 배정된다 — "지금 하려고 만든 일"이라는 뜻이고 홈의 오늘 필터가 그 축을 읽는다.
- 유닛 테스트는 data 계층(`ChatRepositoryImplTest`·`ReportRepositoryImplTest`·`ChatConversationDaoTest`)과 `ChatHistoryWipeTest`뿐이다 — presentation 테스트는 두지 않는다.

## 관련 모듈
`:core:database`(할 일 SSOT) · `:core:network`(대화·신고) · `:core:datastore`(세션 관찰 → 기록 wipe) · `:core:navigation`(`ChatRoute(itemId)` 오버레이 키) · `:app`(`ChatSheet`를 `ModalBottomSheet` content로 조립, entry 아님).
