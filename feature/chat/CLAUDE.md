# :feature:chat — AI 대화 탭 vertical slice

## 역할
AI와 주고받으며 할 일을 만들고(쏟아내기) 쪼개고, v4 제안 카드로 고치는 대화 화면. 대화·신고 = 실 백엔드, 저장 = 실 Room.

- 채팅은 하단 바 오른쪽 끝의 **탭 목적지**다(`backToOriginKeys`라 루트에서 뒤로 가면 출발한 탭으로 돌아간다, `core/navigation/CLAUDE.md`). `chatEntry`가 이동 콜백을 `PlanNavKey`·`TodoNavKey`로 바꾸고, `ChatRoute`가 ViewModel·권한·계측·스낵바를 배선한다. api는 탭 키 `ChatNavKey(request: ChatRequest?)`를 둔다.
- **빈 대화는 저장 행이 하나도 없는 대화 하나뿐이다** — 그때만 화면 가운데 인사와 입력바 위 네모 칩 3개(머릿속 할 일 정리·밀린 할 일 정리·쪼개기)를 그린다. 새 대화는 행 0개로 시작하고, 칩은 정해진 질문(`chipQuestionText`)을 첫 턴으로 보낸다(답을 기다리는 동안 다시 누른 칩은 전송 가드가 버린다). 그리지 않는 옛 행(`greeting` Ai·`System`)만 있는 대화는 열 때 새 대화로 옮긴다. 오늘 할 일 상태로 대화를 고르는 진입 판정은 없다. 요청 `ChatRequest`는 용도별 하위 타입이다. `Open`(할 일 탭 빈 상태의 버튼)은 출처만 남긴다. `SplitTask`(수정 시트 [쪼개기])는 진입을 바꾸지 않고 턴 하나를 얹을 뿐이다. `SplitIntro`(샘플의 대상 없는 쪼개기)는 `SampleSplitIntro`(`SplitIntro` 메시지와 같은 id)를 대화에 덧붙인다. `AttachTasks`(할 일 탭 선택 모드의 채팅)는 대화·입력 중인 글·세션을 두고 턴 없이 `State.taskChipIds`를 그 목록으로 바꾼다 — 앞 칩에 더하지 않는다.
- **열림은 채팅 탭이 맨 위인 구간이다** — `NavDisplay`는 맨 위 entry만 그리므로 `ChatRoute`가 컴포지션에 들어오면 `onShown(request)`, 떠나면(회전 제외) `onHidden()`이다. VM은 탭 스택 entry 스코프라 탭 전환을 넘어 살고, `onShown`이 매번 대화 구독을 확인하고 쪼개기 후보를 다시 읽는다. 요청은 `SavedStateHandle`의 마지막 요청 id로 한 번만 처리한다 — 키는 처리 뒤에도 탭 스택에 남아 재생성·탭 복귀 때 다시 들어온다.

## 대화 한 턴
- **입력 진입점은 `Intent.SendTurn` 하나**다(입력바·칩·pill·[쪼개기]·저장 뒤 보고 턴). 예외는 질문 묶음 완료 `Intent.SubmitBundle`뿐이고 — 서버 계약이 평문 `message`를 금지한다 — 둘 다 `onSendTurn` 한 흐름을 탄다.
- **입력바 칩은 `SendTurn`의 `taskIds`로만 실린다**(다른 표면의 턴은 칩을 싣지도 지우지도 않는다). 보내는 문자열은 `{{task:<id>}}` 토큰을 칩 순서대로 글 앞에 이은 것이고 **서버와 Room 사용자 행이 같은 문자열**이라 형식이 저장 계약이다 — 만들고 읽는 곳은 `domain/model/TaskToken.kt`뿐이다. 입력바 칩과 보낸 말풍선의 토큰은 `observeTaskTitles` 한 조회로 지금 제목을 읽는다. 제목이 없는(지워진) id는 입력바에서는 칩도 토큰도 되지 않고, 말풍선에서는 "지워진 할 일" 칩이다.
- **`DumpCard`·`SplitCard`는 저장 전 초안이다** — `appliedTasks()`가 DUMPED·UPDATED에선 `CHANGED`만, SPLIT에선 빈 목록을 주므로 새 항목은 CTA로만 기기에 쓰인다. 저장하면 `saved`로 잠긴다.
- **v4 제안 카드(`ProposalCard`)는 AI 행 뒤에 카드마다 한 행(AI 행과 한 트랜잭션)이고, 응답만으로는 할 일을 바꾸지 않는다** — 추가 카드(before 없음)만 받는 즉시 `applyProposal`로 저장해 결정이 든 채 착지한다. 변경·삭제·이동 카드는 수락할 때만 반영한다. 변경 카드는 `applySplit`과 같은 병합이되, 카드에서 빠진 하위 작업도 제안을 받은 뒤 사용자가 제목을 고쳤으면 지우지 않는다. 결정 전 변경 카드만 연필이 수정 시트를 열고(`Intent.EditProposal`은 카드의 제안 값만 바꾼다), 시트에서 체크한 단계는 수락이 반영 뒤 완료로 돌려 실제로 돌린 id를 카드 `completedIds`에 남긴다. 되돌리기(`undoProposal`)는 반영한 카드 모두에 있다: 추가는 만든 항목을 소프트 삭제하고, 삭제는 그 삭제가 찍은 `deleted_at`의 행만 되살린다. 변경은 카드가 지운 하위 작업을 반영 때의 스탬프(`deletedAt`)로 되살린 뒤 반영한 값을 기준선으로 원래 값을 다시 반영하므로, 반영 뒤 사용자가 고친 축은 남는다. 반영은 완료 행을 건너뛰므로 그 전에 `completedIds` 중 아직 완료인 행만 다시 연다(그 뒤 사용자가 다시 연 단계는 그대로다). 원래 값의 소요 시간 없음은 60분 기본값 없이 되돌린다. 그 기준선은 반영이 실제로 남긴 값(`asApplied`: 카드에서 빠진 원래 단계와 날짜 있는 카드의 60분 기본값)이라, 바꾸면 수락 전에 고친 단계를 덮거나 원래 소요 시간을 되돌리지 못한다. 스탬프 없이 반영된 옛 변경 카드는 지운 단계를 되살리지 못해 되돌리기를 열지 않는다(`ProposalCard.canUndo`). 셋 다 같은 `proposalId`에 `rejected`를 덮어쓴다(카드는 `UNDONE`). 결과는 카드를 받은 서버 세션의 다음 채팅 요청에만 싣고(다른 세션 결과는 지운다) 성공하면 **보낸 값 그대로인 행만** 지운다 — 대기 중 덮어쓴 되돌리기가 다음 요청에 실려야 한다. 결정한 카드는 다시 누를 수 없고, 예외로 거절한 카드만 [다시 보기]로 결정 전 상태로 돌아간다(할 일과 보관한 결과는 그대로이고 다시 결정하면 결과를 덮어쓴다). 저장 키는 `proposalType`이다 — `type`은 payload 클래스 판별자와 부딪힌다.
- 카드 날짜 줄(`CardDateLine`)은 그릴 때 `plannedFor`·`plannedTime` 응답 값에서 만든다(표기 글자를 저장하지 않는다). 쪼개기 카드의 null은 "날짜 없음" 하나다 — 응답이 기존 부모의 날짜를 돌려주지 않아 `splitCard()`가 보낸 값을 채운다(`scheduleCleared`는 제외).
- 카드 저장은 **카드 자신의 `sessionId`**로 한다(대화가 그 사이 만료돼도 저장된다). `SplitCard.baseline`·`baselineSubtasks`(이 턴에 보낸 값)가 `applySplit`의 기준선이고, `baselineSubtasks` null은 지울 것이 없다는 뜻이다. 저장 뒤 부모 행을 다시 읽어(`getPlacement`) active일 때만 `SaveNotice`를 붙이고 보고 턴을 보낸다.
- **[더 쪼개기]는 카드를 교체하지 않는다** — 답은 새 카드로 붙고 누른 카드는 `superseded`로 잠긴다. AI 응답 중이면 전송이 무시되므로 잠그지도 않는다.
- **턴 요청 직전에 미전송 할 일을 올린다**(`ChatRepositoryImpl.chat`의 `TaskFlusher`, 예산 2초). 결과는 `X-Task-Flush` 헤더로만 알리고 전송을 막지 않는다.
- **턴 요청은 v3(`X-Ai-Chat-Version: 3`) + `X-Time-Zone`(기기 IANA)이다** — 한 턴이 최대 100초라 `ChatSessionService`만 read 110초·call 115초 파생 클라이언트를 쓴다.
- **AI 요청은 앱이 재시도하지 않는다** — 503·타임아웃도 첫 실패를 그대로 던진다. 일시적인 AI 실패의 재시도는 서버 몫이다.
- **요청은 일반 발화(`message`)와 묶음 제출(`questionSetId`·`answers`) 중 한 형태만 채운다**(섞으면 422) — 안 쓰는 필드는 `null` 기본값으로 본문에서 빠진다. 묶음 턴은 최상위 `options`를 버리고, 도입 문장이 비어도 묶음으로 받아 말풍선 없이 패널만 그린다. 질문 하나라도 id·문구가 없으면 묶음 전체를 버린다. 완료는 질문마다 답 하나를 보낸다.
- 카드 저장·결정·되돌리기·편집은 `launchWrite`(한 번에 하나, 근거는 `writeInFlight` 주석)를 거친다. 응답의 자동 반영(`applyTurn`·추가 카드 저장)은 `onSendTurn` 안에서 한다 — 추가 카드는 AI 행·카드 행(`APPLIED`)을 먼저 쓰고 반영하며, 반영이 실패하면 카드를 `FAILED`로 고친다(두 DB라 순서가 고아 할 일을 막는다).
- **버블·카드 id는 턴 스코프**(`turn#{n}` · `dump#{n}` · `split#{parentId}#{n}` · `proposal#{id}`)다 — 고정 id면 새 턴이 직전 턴의 👍를 물려받는다. `turnSeq`는 포인터 컬럼에 살아 프로세스 데스 뒤에도 이어진다.
- 쪼개기 카드 편집은 `core:ui` `EditSheet`를 `component/SplitCardEditSheet.kt`가 감싸고, 초안은 래퍼 로컬 상태라 ✓(`Intent.EditSplitCard`)만 되민다. 완료 체크·삭제·작업 시작·집중 시간·쪼개기 버튼은 넘기지 않는다(저장 전이라 id·누적이 없다). 쏟아내기 카드는 수정 표면이 없다. 일정 규칙은 `core:ui` `ScheduleDraft`이고 `util/ChatEditDraft.kt`가 어댑터다.

## 음성 입력
- 인식기는 `core:stt` `SpeechRecognizer`다. 권한·설정 열기·스낵바는 `ChatRoute`, 판정·계측은 VM이다. 권한은 마이크를 누를 때만 묻고, 거부 스낵바의 "설정"은 앱 정보 화면을 연다(`ACTION_MANAGE_APP_PERMISSION`은 시스템 전용).
- 마이크는 빈 입력바의 전송 자리(`emptyAction`)에 있고 AI 답 대기 중엔 비활성이다 — 그동안 `SendTurn`은 무시돼 말한 내용을 잃는다.
- **듣는 동안 입력바 대신 녹음 바(`State.voiceBar`)를 그리고, 인식한 글은 입력창을 거치지 않고 바로 보낸다.** 바는 보내기·휴지통·`CancelVoice`(`LifecycleStartEffect`의 stop·dispose)로만 닫힌다. 듣는 중 보내기는 `stop()` 뒤 최종 결과를 보내고, 인식기가 먼저 끝나면 보내기를 기다리며, `VOICE_MAX_MILLIS`가 지나면 보내기로 다룬다.
- 계측은 `voice_input_completed`, `voice_input_failed`(네 `reason` + 휴지통 `cancelled`)다. 수명 사건으로 인한 취소는 남기지 않는다.

## 대화 기록 보관
- 정본은 **피처 소유 Room**(`ChatDatabase`, `untangle_chat.db`)이다. 화면은 `observeConversation(limit)` 창만 읽고 VM은 쓰기만 한다.
- **메시지는 로컬 `conversation_id`로 묶이고 서버 세션 id는 포인터가 가진다.** 수신 버블·카드는 당시 `sessionId`·`turnIndex`를 payload에 둔다. 서버 404는 `server_session_id`만 비우고 같은 대화에 잇는다. 늦게 온 답은 **전송 시점의 대화 id**로 쓰고, 포인터 갱신은 포인터가 그 대화를 가리킬 때만 적용된다.
- **전사에 보이는 것은 전부 저장한다**(live 마커 `Typing`·`activeSegment`만 예외). 옛 `greeting`·`System` 행은 읽되 그리지 않고 두 하위 타입을 지우지 않는다. payload는 `MessageUiState` JSON이고 **각 서브타입의 `@SerialName`이 저장 계약**이다. **기록에 실리는 카피는 리소스가 아니라 코드 상수**(`PresetMessages.kt`)다(`SaveNotice`는 자리 값만 저장). 은퇴시킬 때는 strings.xml 키를 지운다.
- **새 대화를 시작하면(`ChatDao.start`) 어느 포인터도 가리키지 않는 대화의 행을 같은 트랜잭션에서 지운다** — 포인터가 떠난 대화는 다시 읽는 경로가 없다. 되돌리기 확인도 새 `conversation_id`로 포인터를 옮기고, `turn#n`이 겹치므로 👍·신고 표시를 함께 비운다.
- `chat_pointer.kind`는 PK이고 chat은 `1`만 읽고 쓴다 — 다른 값의 행은 읽지도 지우지도 않는다.
- **세션이 사라지면 이 DB를 비운다** — `ChatHistoryCleaner`를 `core:cache` `CacheCleaner`로 등록하고, 시점은 `core:auth`가 정한다. 이 피처는 인증 상태를 관찰하지 않는다.
- **구독 중인 대화의 포인터가 사라지면 VM은 구독을 놓고 State를 새로 만든다**(`Event.ConversationCleared`) — 옛 `conversationId`를 쥐면 발화가 포인터 없는 행에 쌓여 화면에 뜨지 않는다.
- 이 DB는 chat만 쓰고 `tasks`와 조인하지 않는다. 스키마는 `feature/chat/impl/schemas/`로 export하고 `core:database`와 같은 마이그레이션 정책을 따른다.

## 화면 규약
- **`LazyColumn(reverseLayout = true)`** — 항목을 역순으로 공급하고 자동 스크롤 목표는 `scrollToItem(0)`이다(트리거는 `tailKey` 주석).
- 꼬리 액션(쪼개기 후보 pill)은 State를 읽어 꼬리 item으로 그린다. 서버 선택지(`State.options`)는 바닥 **고정 패널**(`SplitOptionsPanel`)이고, 빈 대화의 네모 칩은 입력바 바로 위 고정 영역이다 — 흘러가면 답할 자리를 잃는다.
- **활성 질문 묶음(`State.activeBundle`)은 기록에서 매번 파생한다** — 마지막 발화가 묶음을 가진 AI 메시지일 때만 있고, 사용자 메시지(실패한 전송 포함)가 뒤에 붙으면 끝난다. 묶음 제출이 409나 422(만료 포함)로 거절되면 한 트랜잭션(`closeBundle`)으로 `Ai.bundleClosed`로 닫고 거절된 묶음 답 행을 지운다 — 영구 닫힘은 이 서버 거절뿐이다. 받은 지 24시간(`Ai.receivedAt`)이 지난 활성 묶음은 저장하지 않고, VM이 창이 착지할 때·다시 열 때·제출할 때 이 시계로 읽어 `State.bundleExpired`로 읽기 전용만 만든다(시계가 되돌아오면 풀리고, `receivedAt` 없는 옛 행은 제외). 닫히거나 만료된 묶음은 읽기 전용이다.
- **질문 묶음 패널은 오버레이가 아니라 입력바 슬롯의 분기**다(녹음 바 → 묶음 패널 → 입력바). 진행 상태는 VM 메모리 `bundleProgress`이고 키는 (conversationId, 묶음 AI id)다 — `turn#n`이 새 대화에서 겹친다. ✕로 닫은 묶음은 꼬리 item "다시 보기"로 연다.
- **보낸 묶음 답은 평문으로 저장하고 그릴 때만 나눈다**(`parseBundleAnswer`). 형식은 기록에 얼려지는 문구라 코드 상수다.
- 빈 대화(`emptyConversation`)·pill(`splitPickVisible`)·플레이스홀더(`placeholderFor`)는 **저장 행**으로 판정해 앱 종료 뒤에도 복원된다. `splitTargets`는 오늘 일정과 투두리스트만 읽는 `splitTargetTasks`가 채운다.
- 입력창은 대화 목록 아래의 별도 영역에 배치하므로 입력창 바깥 여백으로 대화가 비치지 않는다.
- **키보드**: 키보드 여백은 `ChatScreen`의 `imePadding()`이 처리하고, 키보드는 app의 하단 바를 덮는다(`app/CLAUDE.md`). 키보드를 내릴 때는 `hide()` → `clearFocus(force = true)` 순서다. 뒤로가기는 키보드가 먼저 소비한다.
- **AI 고지**는 빈 대화가 아닐 때만 입력바 밖, 대화 위에 floating 라벨로 뜨고 화면 어디든 처음 만지면 프로세스 수명 동안 사라진다. 그 터치는 소비하지 않아 원래 대상(스크롤·버튼)에 그대로 간다.
- **헤더**는 대화 목록 위에 겹쳐 대화가 그 뒤로 흐려지며 지나가므로, 버튼과 마스코트는 흰 바탕으로 덮는다.
- **마스코트**(`ChatMascot`, Figma Chat/Mascot의 받침 80을 52로 줄인 크기)의 눈은 화면 상태를 따라간다. `loading`이면 오른쪽 위를 보며 생각 구름을 띄우고, `loading`이 끝난 뒤 2.5초 동안은 왼쪽 아래, 키보드나 녹음 바가 떠 있으면 오른쪽 아래, 그 밖에는 위를 본다. 판정은 화면이 하며 ViewModel 상태를 더하지 않는다. "…" 말풍선(`Typing`)은 구름과 함께 둔다.
- **피드백 행은 쏟아내기·쪼개기 카드와 결과 버블에만** 붙는다(제안 카드에는 없다). 👎는 **서버가 접수한 신고**만 `reportedIds`에 마킹된다.
- 신고 payload의 `sessionId`는 **서버 AI 세션 id**(턴 전이면 null), `sessionText`는 **신고 버튼이 붙은 카드 내용**이다(`ReportTargetUiState`). 신고와 👍 계측은 대상의 `sessionId`·`turnIndex`를 쓰고 현재 포인터로 보충하지 않는다. **`ReportType`은 선언 순서가 계약**이다.

## 계측
- 이벤트·파라미터·wire 값의 정본은 `ChatAnalytics.kt`다. 응답 `type`은 `ChatResponseType` wire 값이다.
- `turn_index`는 **로컬 대화의 전송 시도 번호(1부터)**다 — 재열기·세션 교체에 이어지고 되돌리기에서 초기화된다. `session_id`는 받은 응답과 피드백에만 싣는다.
- `chat_opened`·`chat_closed`는 채팅 탭이 맨 위인 구간마다 한 번씩이다. `chat_opened`의 `source`는 요청의 값이고 요청 없는 하단 바 진입은 `fab`이다. `chat_closed`는 `cards_saved` 하나만 싣고, 이 값은 그 열림에서 시작해 닫히기 전 성공한 저장 수다. 열림마다 발화 수·머문 시간은 세지 않는다(발화는 `chat_turn_sent`, 머문 시간은 GA4 화면 체류 시간).
- `chat_card_edited`는 잠기지 않은 초안의 실제 변경 필드마다, Room 갱신 행이 있을 때만 남긴다. `CardField`는 iOS·GA4 공유 어휘라 날짜·시작 시각을 넓히지 않는다. `chat_report_submitted`는 서버 접수 성공에만 남긴다.
- `task_created`는 반영이 돌려준 `CreatedTask`마다 한 번이고 값은 삽입한 행에서 읽는다. updated·불명 outcome의 자동 반영과 제안 카드는 `source`를 생략한다. 새 하위 단계가 체크돼 있으면 `markDone`의 실제 전이와 교집합으로 `task_status_changed`를 남긴다.
- 질문 묶음: `question_bundle_shown`은 묶음당 한 번(다시 보기 제외), `_sent`는 `SubmitBundle` 때, `_closed`는 ✕마다다. 키는 GA4·iOS 합의 전 잠정이다.
- `task_created`는 `feature:todo`와, `task_created`·`chat_ai_thumbs_up`·`chat_chip_tapped`는 iOS와 **이름·파라미터를 공유하는 계약**이다. `chip`은 `CardType`과 섞지 않는다.
- TTI trace `chat:turn`은 이 슬라이스 소유다 — 개폐는 VM, 단계는 `ChatRepositoryImpl`이 **이름 없는 `stage` 오버로드**로 찍는다.

## 여기 두는 것
- **public은 피처 루트의 `chatEntry`·`ChatRoute`뿐**이다. `domain/usecase/`는 `SendChatUseCase` 하나다 — 하위 단계가 15개를 넘는 할 일이 있으면 보내지 않고 `TooManySubtasksException`을 던진다(서버가 요청 전체를 422로 거절한다).
  - `TaskStatus`는 todo enum과 브리지 없이 **저장 표현**(`data/mapper/TaskMapper.kt`)만 맞춘다.
- `data/repository/` — `ChatRepositoryImpl`이 `TaskDao`(할 일 SSOT)·`ChatDao`·`ChatRemoteDataSource`를 조합하고, **시각 스탬프·ACL이 여기서 끝난다**. 실패는 번역하지 않고 던지며(잔여 실패 보고만 `callAi`가 한다), 문구·`chat_ai_failed` 값은 `ChatViewModel.failTurn`이 고른다. 신고는 `ReportRepositoryImpl`.
  - `applyTurn`·`applySplit`은 한 트랜잭션이고 실제로 삽입한 행만 반환한다(신규 = `insertIfAbsent` 성공). **`sent`(`applySplit`은 baseline)가 기준선**이다 — 대기 중 지운 항목은 되살리지 않고 보낸 뒤 고친 값이 이긴다(축별 근거는 그 자리 주석). `applyTurn`은 지우지 않고 응답에 없는 항목에 손대지 않는다. 반영 경로는 `updateSnapshot` 하나이고(날짜·시각은 `setPlannedDateTime`), 기존 행의 `sort_order`는 쓰지 않으며 값이 그대로인 쓰기는 생략한다.
- `data/remote/` — 대화 엔드포인트 둘과 신고 하나. 서버는 새 항목을 `id = null`로 보내므로 **`ChatDtoMappers.kt`가 받는 순간 UUID를 발급**해 CREATED로 변경 맵에 넣는다(카드가 그 맵으로 새 항목을 고른다). 제안 카드는 카드마다 변경 맵을 따로 두고, 읽을 수 없는 카드는 그 카드만 버린다. `briefing`은 턴 종류와 무관한 `ChatResponse.briefing`이고 AI 행(`Ai.briefing`)에 저장해 보이기만 한다.

## 여기 두지 않는 것
- 탭을 바꿀지·쌓을지의 판정 — `Navigator`.
- 알림 예약 — `feature:notification`이 `TaskDao.observeRemindable()`을 구독해 스스로 재동기화한다.

## 관례
- 저장과 스낵바 효과는 채팅 탭을 떠나지 않는다(저장 = 대화 지속). 저장 안내 칩의 `NavigateToPlanDay`·`NavigateToTodo` 효과만 entry가 그 탭으로 옮긴다.
- `onShown`은 대화 진입(`entryRestoreJob`)을 먼저 띄우고, 요청의 쪼개기 턴은 그 Job을 기다린 뒤 얹는다.
- **날짜 축**: AI는 `plannedFor` null을 **투두리스트 항목**, 날짜 있음(오늘 포함)을 **일정**으로 읽는다. 날짜 없는 새 큰 할 일은 `planned_for` NULL, 하위 단계의 새 행은 오늘이고, `plannedTime`은 날짜가 있을 때만 쓴다. 기존 ACTIVE 큰 할 일은 날짜 있는 카드면 두 값을 한 쌍으로 덮는다. 날짜를 지우는 것은 자동 반영이면 `scheduleCleared`뿐이고(응답의 날짜 없음은 "그대로"), 카드 저장이면 보낸 날짜가 있던 행을 날짜 없는 카드로 저장할 때다. 지울 때 알림도 지운다. 보낸 행의 날짜·시각이 대기 중 바뀌었으면 쌍도, 따라간 알림도 쓰지 않는다(카드 저장의 날짜 없는 기준선은 옛 카드일 수 있어 판정에서 뺀다. 제안 카드의 `before`는 일정을 채워 보내므로 날짜 없음도 판정에 든다). 날짜가 있고 소요 시간이 없는 카드는 새 행과 카드 저장에서만 60분이다.
