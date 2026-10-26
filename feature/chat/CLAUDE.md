# :feature:chat — AI 대화 탭 vertical slice

## 역할
AI와 주고받으며 할 일을 만들고(쏟아내기) 쪼개는 대화 화면. 대화·신고 = 실 백엔드, 저장 = 실 Room.

- 채팅은 하단 바 오른쪽 끝의 **탭 목적지**다(`backToOriginKeys`라 루트에서 뒤로 가면 출발한 탭으로 돌아간다, `core/navigation/CLAUDE.md`). `chatEntry`가 이동 콜백을 `PlanNavKey`·`TodoNavKey`로 바꾸고, `ChatRoute`가 ViewModel·권한·계측·스낵바를 배선한다. api는 탭 키 `ChatNavKey(request: ChatRequest?)`를 둔다.
- **빈 대화는 저장 행이 하나도 없는 대화 하나뿐이다** — 그때만 화면 가운데 인사와 입력바 위 네모 칩 3개(머릿속 할 일 정리·밀린 할 일 정리·쪼개기)를 그린다. 새 대화는 행 0개로 시작하고, 칩은 정해진 질문(`chipQuestionText`)을 첫 턴으로 보낸다(답을 기다리는 동안 다시 누른 칩은 전송 가드가 버린다). 그리지 않는 옛 행(`greeting` Ai·`System`)만 있는 대화는 열 때 새 대화로 옮긴다(옛 행은 둔다). 오늘 할 일 상태로 대화를 고르는 진입 판정은 없다. 요청 `ChatRequest`는 용도별 하위 타입이다. `Open`(할 일 탭 빈 상태의 버튼)은 출처만 남긴다. `SplitTask`(수정 시트 [쪼개기])는 진입을 바꾸지 않고 턴 하나를 얹을 뿐이다. `SplitIntro`(샘플의 대상 없는 쪼개기)는 `SampleSplitIntro`(`SplitIntro` 메시지와 같은 id)를 대화에 덧붙인다. `AttachTasks`(할 일 탭 선택 모드의 채팅)는 대화·입력 중인 글·세션을 두고 턴 없이 `State.taskChipIds`를 그 목록으로 바꾼다 — 앞 칩에 더하지 않는다.
- **열림은 채팅 탭이 맨 위인 구간이다** — `NavDisplay`는 맨 위 entry만 그리므로 `ChatRoute`가 컴포지션에 들어오면 `onShown(request)`, 떠나면(회전 제외) `onHidden()`이다. VM은 탭 스택 entry 스코프라 탭 전환을 넘어 살고, `onShown`이 매번 대화 구독을 확인하고 쪼개기 후보를 다시 읽는다. 요청은 `SavedStateHandle`의 마지막 요청 id로 한 번만 처리한다 — 키는 처리 뒤에도 탭 스택에 남아 재생성·탭 복귀 때 다시 들어온다.

## 대화 한 턴
- **입력 진입점은 `Intent.SendTurn(text)` 하나**다 — 입력바·칩·pill·수정 시트 [쪼개기]·카드 저장 뒤 보고 턴이 전부 여기로 모인다. 새 표면도 다른 전송 경로를 만들지 않는다. 예외는 질문 묶음 완료(`Intent.SubmitBundle`)뿐이다 — 서버 계약이 평문 `message`를 금지한다. 두 intent 모두 `onSendTurn` 한 흐름을 탄다.
- **입력바 칩은 `SendTurn`의 `taskIds`로만 실린다**(다른 표면의 턴은 칩을 싣지도 지우지도 않는다). 보내는 문자열은 `{{task:<id>}}` 토큰을 칩 순서대로 글 앞에 이은 것이고 **서버와 Room 사용자 행이 같은 문자열**이라 형식이 저장 계약이다 — 만들고 읽는 곳은 `domain/model/TaskToken.kt`뿐이다. 입력바 칩과 보낸 말풍선의 토큰은 `observeTaskTitles` 한 조회로 지금 제목을 읽는다. 제목이 없는(지워진) id는 입력바에서는 칩도 토큰도 되지 않고, 말풍선에서는 "지워진 할 일" 칩이다.
- **`DumpCard`·`SplitCard`는 저장 전 초안이다** — `appliedTasks()`가 DUMPED·UPDATED에선 `CHANGED`만, SPLIT에선 빈 목록을 주므로 새로 제안한 항목은 CTA를 눌러야 기기에 쓰인다(UPDATED는 카드 없이 고친 것만 반영한다). 저장하면 카드가 잠긴다(`saved`) — 무엇을 저장했는지가 스크롤백에 남아야 한다.
- **쏟아내기 카드 행과 쪼개기 카드 부모 행의 날짜 줄(`CardDateLine`)은 그릴 때 응답 값에서 만든다** — `TaskUiState`는 표기한 글자가 아니라 `plannedFor`(`YYYY-MM-DD`)·`plannedTime`(`HH:mm`)을 응답 그대로 가져 줄과 저장이 같은 값을 읽는다. 쪼개기 카드의 null은 "날짜 없음" 하나다 — 응답이 기존 부모의 날짜를 돌려주지 않아 `splitCard()`가 보낸 날짜·시각을 채운다(`scheduleCleared` 응답은 채우지 않는다).
- 쪼개기 카드 저장은 카드를 잠근 뒤 부모 행을 다시 읽어(`getPlacement`) `SaveNotice`를 붙이고 저장 보고 턴을 보낸다. 반영이 실패했거나 부모가 지워졌거나 active가 아니면 안내가 없다.
- 카드 저장은 대화의 `serverSessionId`가 아니라 **카드 자신의 `sessionId`**로 한다(그 사이 만료돼도 복원된 초안이 저장된다). `SplitCard.baseline`·`baselineSubtasks`(이 턴에 **보낸** 부모와 하위 단계)가 `applySplit`의 기준선이다. `baselineSubtasks`가 null이면 지울 것이 없다.
- **[더 쪼개기]는 카드를 교체하지 않는다** — 답은 새 카드로 뒤에 붙고, 누르는 순간 그 카드가 `superseded`로 잠긴다. AI 응답 중이면 전송이 무시되므로 잠그지도 않는다.
- **턴 요청은 v3(`X-Ai-Chat-Version: 3`)이고 `X-Time-Zone`에 기기 IANA 시간대를 싣는다** — 한 턴이 최대 100초라 `ChatSessionService`만 공유 클라이언트에서 파생한 read 110초·call 115초 클라이언트를 쓴다(call 타임아웃은 `callAi`가 재시도하지 않는다).
- **턴 요청은 일반 발화(`message`)와 묶음 제출(`questionSetId`·`answers`) 중 한 형태만 채운다** — 섞으면 422라 쓰지 않는 필드는 `null` 기본값으로 본문에서 뺀다. 묶음이 온 턴은 최상위 `options`를 버리고(매퍼), AI 메시지 글은 도입 문장, 질문(id 포함)과 `questionSetId`는 `Ai`에만 둔다. 질문 하나라도 id·문구가 없으면 묶음 전체를 버린다(하나라도 빼고 제출하면 전체가 422). 완료는 질문마다 답 하나(`choice`·`text`·`skip`)를 보내고, 말풍선은 로컬에서 만든 묶음 답 문자열로 평문 `User`에 저장한다.
- 할 일을 쓰는 write는 전부 `launchWrite`를 거친다(한 번에 하나 — 근거는 `writeInFlight` 주석).
- **버블·카드 id는 턴 스코프**(`turn#{n}` · `dump#{n}` · `split#{parentId}#{n}`)다 — 고정 id면 새 턴이 직전 턴의 👍를 물려받는다. `turnSeq`는 포인터 컬럼에 살아 프로세스 데스 뒤에도 0부터 다시 세지 않는다.
- 카드 초안 편집은 `core:ui` `EditSheet`를 `component/SplitCardEditSheet.kt`가 감싼다. 초안은 이 래퍼의 로컬 상태라 Room·서버에 닿지 않고 ✓만이 `Intent.EditSplitCard`로 초안을 되민다. 완료 체크·삭제 버튼·작업 시작·집중 시간·쪼개기 버튼은 넘기지 않는다(저장 전 제안이라 id·누적이 없다). 쏟아내기 카드는 수정 표면이 없다.
- 일정 규칙은 `core:ui`의 `ScheduleDraft`이고 `util/ChatEditDraft.kt`는 그 어댑터다. 알림은 "시작 N분 전"이다.

## 음성 입력
- 인식기는 `core:stt`의 `SpeechRecognizer`를 주입받고, 권한 요청·설정 열기·스낵바는 `ChatRoute`, 요청 판정·계측은 `ChatViewModel`이 맡는다. 권한은 마이크를 누를 때만 묻는다. 거부 스낵바의 "설정"은 앱 정보 화면을 연다 — 마이크 권한 화면으로 바로 가는 인텐트(`ACTION_MANAGE_APP_PERMISSION`)는 시스템 전용이다.
- 마이크는 입력바가 비었을 때 전송 버튼 자리(`ChatInputBar.emptyAction`)에 있고, AI 답을 기다리는 동안은 비활성이다(그동안 `SendTurn`은 무시돼 말한 내용을 잃는다).
- **듣는 동안 입력바 대신 녹음 바(`State.voiceBar`)를 그리고, 인식한 글은 입력창을 거치지 않고 `onSendTurn`으로 바로 보낸다.** 녹음 바는 보내기·휴지통·`CancelVoice`(`LifecycleStartEffect`의 stop·dispose: 탭 떠남·백그라운드·회전)로만 닫힌다. 듣는 동안 모은 글(`onText`)을 막대 아래에 보이고, 듣는 중의 보내기는 `stop()` 뒤 최종 결과를 보낸다. 인식기가 먼저 끝나면(12 이하의 무음) 최종 글을 둔 채 보내기를 기다리고, 실패하면 바를 닫고 안내한다. `VOICE_MAX_MILLIS`가 지나면 보내기를 누른 것으로 다룬다.
- 계측: 보낸 글은 `voice_input_completed`, 실패는 `voice_input_failed`의 네 `reason`, 휴지통은 같은 이벤트의 `cancelled`다. 수명 사건으로 인한 취소는 남기지 않는다.

## 대화 기록 보관
- 정본은 **피처 소유 Room**(`ChatDatabase`, `untangle_chat.db`). 화면은 `observeConversation(limit)` 구독이 준 창(`SessionHistoryUiState`)만 읽고, ViewModel은 저장소에 쓰기만 한다.
- **메시지는 로컬 `conversation_id`로 묶이고 현재 서버 세션 id는 포인터가 가진다.** 수신 버블·카드는 당시 `sessionId`·`turnIndex`를 payload에 따로 보관한다. 서버 404(세션 만료)는 `server_session_id`만 비우고 같은 대화에 이어 쓴다. 늦게 온 답은 **전송 시점의 대화 id**로 쓰고, 포인터 갱신은 포인터가 그 대화를 가리킬 때만 적용된다.
- **전사에 보이는 것은 전부 저장한다**(카드의 체크/편집/저장 상태 포함). 옛 `greeting`·`System` 행은 읽되 그리지 않고 두 하위 타입을 지우지 않는다. 저장하지 않는 것은 live 마커(`Typing`, `activeSegment`)뿐이다. payload는 `MessageUiState`의 JSON이고 **각 서브타입의 `@SerialName`이 저장 계약**이다(그 자리 KDoc). **히스토리에 실리는 카피는 리소스가 아니라 코드 상수**(`contract/constants/PresetMessages.kt`)이고(`SaveNotice`는 자리 값만 저장하고 문구는 그릴 때 리소스로 만든다), 은퇴시킬 때는 리터럴이 아니라 strings.xml 키를 지운다.
- 되돌리기 확인은 새 `conversation_id`를 만들어 포인터를 옮기고 옛 대화 행은 남긴다 — 새 대화의 `turn#n`이 옛 id와 겹치므로 👍·신고 표시를 함께 비운다.
- `chat_pointer.kind`는 PK이고 chat이 읽고 쓰는 값은 `1` 하나다 — 다른 값의 행은 읽지도 지우지도 않는다.
- **세션이 사라지면(계정 삭제·강제 로그아웃) 이 DB를 비운다.** `ChatHistoryCleaner`를 `core:cache`의 `CacheCleaner`로 등록하고, 언제 부를지는 `core:auth`가 정한다. 이 피처는 인증 상태를 관찰하지 않는다.
- **구독 중인 대화의 포인터가 사라지면 VM은 구독을 놓고 State를 새로 만든다**(`Event.ConversationCleared`) — wipe를 넘어 산 VM이 옛 `conversationId`를 쥐면 다음 진입이 대화를 다시 열지 않고 발화가 포인터 없는 행에 쌓여 화면에 뜨지 않는다.
- 이 DB는 chat만 읽고 쓰며 `tasks`와 조인하지 않는다 — 다른 피처가 필요로 하는 순간 `core:database`로 올린다. 스키마는 `feature/chat/impl/schemas/`로 export하고 `core:database`와 같은 마이그레이션 정책을 따른다.

## 화면 규약
- **아래 고정 리스트**(`LazyColumn(reverseLayout = true)`) — 키보드가 오르내려도 마지막 메시지가 가려지지 않는다. 대신 **항목을 역순으로 공급**하고 자동 스크롤 목표는 `scrollToItem(0)`이다(트리거 판정은 `tailKey` 주석).
- **꼬리 액션 표면**(쪼개기 후보 pill)은 `MessageUiState`가 아니라 State를 읽어 리스트 꼬리 item으로 그린다. 서버 선택지(`State.options`)는 대화 바닥의 **고정 패널**(`SplitOptionsPanel`)이고, 빈 대화의 네모 칩은 입력바 바로 위 고정 영역이다 — 스크롤백이나 목록 꼬리를 따라가면 답할 자리를 잃는다.
- **활성 질문 묶음(`State.activeBundle`)은 마지막 발화(AI·사용자)가 묶음을 가진 AI 메시지일 때만 있다** — 플래그로 저장하지 않고 기록에서 매번 파생한다. 사용자 메시지가 하나라도 뒤에 붙으면(직접 보낸 글·묶음 답·실패한 전송) 그 묶음은 끝난다. 예외는 묶음 제출이 409 `question_set_not_pending`(다른 요청이 이미 답함)이나 422(만료 포함, 같은 본문은 다시 보내도 같다)로 거절될 때뿐이다 — 한 트랜잭션(`closeBundle`)으로 묶음을 닫고(`Ai.bundleClosed`) 거절된 묶음 답 행을 지워 그 묶음이 읽기 전용으로 남는다.
- **닫힌 묶음(`bundleClosed`)은 읽기 전용이다** — 패널이 닫힌 채 시작하고(입력바를 가리지 않는다) 다시 보기로 열면 질문만 본다. 받은 지 24시간(`Ai.receivedAt`)이 지난 활성 묶음은 저장하지 않고 VM이 창이 착지할 때·다시 열 때·제출할 때 이 시계로 읽어 `State.bundleExpired`로 읽기 전용만 만든다 — 시계가 되돌아오면 다음 확인에서 풀린다(`receivedAt`이 없는 옛 행은 제외). 영구 닫힘은 서버 거절뿐이다.
- **질문 묶음 패널(`QuestionBundlePanel`)은 오버레이가 아니라 입력바 슬롯의 분기**다(녹음 바 → 묶음 패널 → 입력바). 지금 질문·고른 답·닫힘은 VM 메모리의 `bundleProgress`이고 키는 (conversationId, 묶음 AI id)다 — 결과 버블 id `turn#n`이 새 대화에서 다시 1부터 세어 겹친다. 프로세스가 끝나면 진행 상태는 사라진다. 접기는 두지 않고, 닫은(✕) 묶음은 꼬리 item "질문 N개 다시 보기"로 다시 연다.
- **보낸 묶음 답은 평문으로 저장하고, 그릴 때만 형식을 읽어 질문·답으로 나눈다**(`parseBundleAnswer`, 형식이 아니면 일반 사용자 말풍선). 형식(질문 줄 + `→ 답` 줄, 블록 사이 빈 줄)은 기록에 얼려지는 문구라 코드 상수다. 서버에는 이 글이 아니라 id로 제출한다.
- 빈 대화(`emptyConversation`)·쪼개기 후보 pill(`splitPickVisible`)·플레이스홀더(`placeholderFor`)의 판정 근거는 전부 **저장 행**이라 앱이 종료된 뒤에도 복원된다. 쪼개기 후보(`splitTargets`)는 오늘 일정과 투두리스트 항목만 읽는 `splitTargetTasks`가 채운다.
- 입력창은 대화 목록 아래의 별도 영역에 배치하므로 입력창 바깥 여백으로 대화가 비치지 않는다.
- **키보드**: 키보드 여백은 `ChatScreen`의 `imePadding()`이 처리하고, 키보드는 app의 하단 바를 덮는다(`app/CLAUDE.md`). 키보드를 내릴 때는 `hide()` → `clearFocus(force = true)` 순서다. 뒤로가기는 키보드가 먼저 소비한다.
- **AI 고지**는 빈 대화가 아닐 때만 입력바 밖, 대화 위에 floating 라벨로 뜨고 화면 어디든 처음 만지면 프로세스 수명 동안 사라진다. 그 터치는 소비하지 않아 원래 대상(스크롤·버튼)에 그대로 간다.
- **헤더**는 대화 목록 위에 겹쳐 대화가 그 뒤로 흐려지며 지나가므로, 버튼과 마스코트는 흰 바탕으로 덮는다.
- **마스코트**(`ChatMascot`, Figma Chat/Mascot의 받침 80을 52로 줄인 크기)의 눈은 화면 상태를 따라간다. `loading`이면 오른쪽 위를 보며 생각 구름을 띄우고, `loading`이 끝난 뒤 2.5초 동안은 왼쪽 아래, 키보드나 녹음 바가 떠 있으면 오른쪽 아래, 그 밖에는 위를 본다. 판정은 화면이 하며 ViewModel 상태를 더하지 않는다. "…" 말풍선(`Typing`)은 구름과 함께 둔다.
- **피드백 행은 카드와 결과 버블에만** 붙는다. 👎는 **서버가 접수한 신고**만 `reportedIds`에 마킹된다(실패 = 재신고 허용).
- 신고 payload: `sessionId`는 **서버 AI 세션 id**여야 한다(AI 턴 전이면 null). `sessionText`는 대화 전체가 아니라 **신고 버튼이 붙은 카드 내용**이고, 카드가 `ReportTargetUiState`로 자신을 넘기므로 ViewModel은 전사를 뒤지지 않는다. 신고와 👍·신고 계측은 대상의 `sessionId`·`turnIndex`를 쓰고 현재 포인터로 보충하지 않는다. **`ReportType`은 선언 순서가 계약**이다(그 자리 KDoc).

## 계측
- 이벤트 이름·파라미터 키·wire 값의 정본은 루트 `ChatAnalytics.kt`다. 응답 `type`은 `ChatResponseType`의 명시 wire 값이고, `question`은 표시 가능한 턴이 아니지만 서버가 보낸 유형은 보존한다.
- `turn_index`는 **로컬 대화의 전송 시도 번호(1부터)**다 — 재열기·서버 세션 교체에 이어지고 되돌리기에서 초기화된다. `session_id`는 받은 응답과 피드백에만 실제 요청의 서버 세션을 싣는다.
- `chat_opened`·`chat_closed`는 채팅 탭이 맨 위인 구간마다 한 번씩이다. `chat_opened`의 `source`는 요청의 값이고 요청 없는 하단 바 진입은 `fab`이다. `chat_closed`는 `cards_saved` 하나만 싣고, 이 값은 그 열림에서 시작해 닫히기 전 성공한 저장 수다. 열림마다 발화 수·머문 시간은 세지 않는다(발화는 `chat_turn_sent`, 머문 시간은 GA4 화면 체류 시간).
- `chat_card_edited`는 잠기지 않은 초안의 실제 변경 필드마다 하나이고 Room 갱신 행이 있을 때만 남긴다. `CardField`에는 날짜·시작 시각이 없어(iOS·GA4 공유 어휘라 넓히지 않는다) 그것만 바꾼 확정은 이벤트 없이 저장만 된다(따라 옮겨진 알림은 `reminder`로 남는다). `chat_report_submitted`는 서버 접수 성공에만 남긴다.
- `task_created`는 `applyTurn`·`applySplit`이 반환한 `CreatedTask`마다 한 번(카드 저장·자동 반영 공통, 새 쪼개기 부모 포함)이고 값은 삽입한 행에서 읽는다. outcome이 updated이거나 불명인 자동 반영은 `source`를 생략한다. 새 하위 단계가 체크돼 있으면 `markDone`의 실제 active→done 전이와 교집합을 내 `task_status_changed`를 남긴다.
- 질문 묶음: `question_bundle_shown`은 묶음당 한 번(진행 상태 키가 새로 생길 때, 다시 보기에서는 남기지 않음), `question_bundle_sent`는 완료(`SubmitBundle`)로 제출할 때 `question_count`·`answered_count`·`skipped_count`·`written_count`, `question_bundle_closed`는 ✕마다 남긴다. 키는 잠정이며 GA4·iOS 합의 전이다.
- `task_created`는 `feature:todo`와, `task_created`·`chat_ai_thumbs_up`·`chat_chip_tapped`는 iOS와 **이름·파라미터를 공유하는 계약**이다. `chip`은 `CardType`과 섞지 않는다.
- TTI trace `chat:turn`은 **이 슬라이스 소유**다. 개폐는 `ChatViewModel`, 단계는 `ChatRepositoryImpl`이 **이름 없는 `stage` 오버로드**로 찍는다.

## 여기 두는 것
- **public은 피처 루트의 `chatEntry`·`ChatRoute`뿐**이다. 나머지 전부 `internal`.
- `domain/` — `model/` · `repository/`(인터페이스). `usecase/`는 두지 않는다 — ViewModel이 Repository를 직접 주입받는다.
  - `TaskStatus`는 todo의 enum과 브리지 없이 따로 두고 **저장 표현**(소문자 `'active'|'done'|'archived'`, `data/mapper/TaskMapper.kt`)만 맞춘다.
- `data/repository/` — `ChatRepositoryImpl`이 core:database `TaskDao`(할 일 SSOT) · 피처 소유 `ChatConversationDao` · `ChatRemoteDataSource`를 조합한다. **시각 스탬프·ACL·에러 번역이 이 경계에서 종료**된다. 신고는 형제 `ReportRepositoryImpl`.
  - `applyTurn`·`applySplit`은 한 트랜잭션이고 실제로 새로 삽입한 행의 메타데이터를 반환한다(신규 판정은 `TaskDao.insertIfAbsent` 성공 — soft-delete 복구·중복은 신규가 아니다). **`sent`(`applySplit`은 baseline)가 기준선**이다 — 대기 중 사용자가 지운 항목은 되살리지 않고, 보낸 뒤 사용자가 고친 값이 서버 스냅샷을 이긴다(D8, 축별 근거는 그 자리 주석). **지우는 경로는 `applySplit` 하나**다 — 기준선 하위 작업 중 카드에 없는 것을 `TaskDao.softDeleteActiveSubtasks`로 지운다. `applyTurn`은 응답에 없는 항목에 손대지 않는다. **반영 경로는 `TaskDao.updateSnapshot` 하나**이고 시간만 따로 저장하는 경로는 두지 않는다(날짜·시각은 `setPlannedDateTime`, 아래 날짜 축). 기존 행의 `sort_order`는 쓰지 않고 새 행은 삽입마다 `nextSortOrder(parentId)`를 읽으며, 값이 그대로인 쓰기는 생략한다.
- `data/remote/` — 대화 엔드포인트 둘(`POST ai-sessions` · `POST ai-sessions/{id}/chat`)과 신고 하나. 서버는 새 항목(부모·하위 단계·dumped 새 항목)을 `id = null`로 보내므로 **`ChatDtoMappers.kt`가 받는 순간 UUID를 발급**하고, 서버 `changeType`과 무관하게 CREATED로 변경 맵에 넣는다 — 발급한 id가 맵 키이고(카드가 그 맵으로 새 항목을 고른다) 제목 없는 항목만 버린다. v4 제안 카드(`ChatTurn.Proposal`)는 카드마다 변경 맵을 따로 두고(같은 항목이 여러 카드에 온다), id·모르는 `proposalType`·`changeType`·종류에 맞는 `before`/`after`가 없는 카드는 그 카드만 버린다. `briefing`은 턴 종류와 무관하게 `ChatTurn.briefing`이고, 화면은 그 턴의 AI 행(`Ai.briefing`)에 완료 항목을 뺀 채 저장해 카드로 보이기만 한다 — 할 일을 바꾸지 않는다.

## 여기 두지 않는 것
- 탭을 바꿀지·쌓을지의 판정 — `Navigator`.
- 알림 예약 — `feature:notification`이 `TaskDao.observeRemindable()`을 구독해 `remind_at` 변경에 스스로 재동기화한다.

## 관례
- 저장과 스낵바 효과는 채팅 탭을 떠나지 않는다(저장 = 대화 지속). 저장 안내 칩의 `NavigateToPlanDay`·`NavigateToTodo` 효과만 entry가 그 탭으로 옮긴다.
- `onShown`은 대화 진입(`entryRestoreJob`)을 먼저 띄우고, 요청의 쪼개기 턴은 그 Job을 기다린 뒤 얹는다.
- **날짜 축**: AI는 `plannedFor` null을 **투두리스트 항목**(할 일 탭), 날짜 있음(오늘 포함)을 **일정**(계획 탭)으로 읽는다. 날짜 없는 새 큰 할 일은 `planned_for` NULL이고 하위 단계의 새 행은 오늘이며, `plannedTime`은 카드에 날짜가 있을 때만 쓴다. 기존 ACTIVE 큰 할 일은 날짜 있는 카드면 두 값을 한 쌍으로 덮는다(시각 없는 카드는 null). 날짜는 자동 반영이면 응답의 `scheduleCleared`로만 지우고(응답의 날짜 없음은 "그대로"다), 카드 저장(`applySplit`·`applyDump`)이면 보낸 날짜가 있던 행을 날짜 없는 카드로 저장할 때 지운다. 지울 때 알림도 함께 지운다. 보낸 행의 날짜·시각이 대기 중 바뀌었으면 쌍도, 그것을 따라간 응답의 알림도 쓰지 않는다 — 카드 저장의 날짜 없는 기준선은 일정 필드가 없던 옛 카드일 수 있어 이 판정에서 뺀다. 날짜가 있고 소요 시간이 없는 카드는 새 행과 카드 저장에서만 60분이다.
