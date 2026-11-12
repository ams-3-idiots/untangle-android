# :feature:chat — AI 대화 탭 vertical slice

## 역할
AI와 주고받으며 v4 제안 카드로 할 일을 만들고 고치는 대화 화면. 대화·신고 = 실 백엔드, 저장 = 실 Room.

- 채팅은 하단 바 오른쪽 끝의 **탭 목적지**다(`backToOriginKeys`라 루트에서 뒤로 가면 출발한 탭으로 돌아간다, `core/navigation/CLAUDE.md`). `ChatRoute`가 ViewModel·권한·계측·스낵바를 배선한다. api는 탭 키 `ChatNavKey(request: ChatRequest?)`를 둔다.
- **빈 대화는 저장 행이 하나도 없는 대화 하나뿐이다** — 그때만 화면 가운데 인사와 입력바 위 네모 칩 3개를 그린다. 새 대화는 행 0개로 시작하고, 칩은 정해진 질문(`chipQuestionText`)을 첫 턴으로 보낸다(답을 기다리는 동안 다시 누른 칩은 전송 가드가 버린다). 그리지 않는 옛 행(`greeting` Ai·`System`)만 있는 대화는 열 때 새 대화로 옮긴다. `SplitTask`(수정 시트 [쪼개기])는 진입을 바꾸지 않고 턴 하나를 얹을 뿐이다. `AttachTasks`(할 일 탭 선택 모드)는 대화·입력 중인 글·세션을 두고 턴 없이 `State.taskChipIds`를 그 목록으로 바꾼다 — 앞 칩에 더하지 않는다.
- **열림은 채팅 탭이 맨 위인 구간이다** — `NavDisplay`는 맨 위 entry만 그리므로 `ChatRoute`가 컴포지션에 들어오면 `onShown(request)`, 떠나면(회전 제외) `onHidden()`이다. VM은 탭 스택 entry 스코프라 탭 전환을 넘어 살고, `onShown`이 매번 대화 구독을 확인한다. 요청은 `SavedStateHandle`의 마지막 요청 id로 한 번만 처리한다(근거는 `core/navigation/CLAUDE.md`).

## 대화 한 턴
- **입력 진입점은 `Intent.SendTurn` 하나**다(입력바·칩·[쪼개기]). 예외는 질문 묶음 완료 `Intent.SubmitBundle`뿐이고 — 서버 계약이 평문 `message`를 금지한다 — 둘 다 `onSendTurn` 한 흐름을 탄다.
- **입력바 칩은 `SendTurn`의 `taskIds`로만 실린다**. 보내는 문자열은 `{{task:<id>}}` 토큰을 칩 순서대로 글 앞에 이은 것이고 **서버와 Room 사용자 행이 같은 문자열**이라 형식이 저장 계약이다 — 만드는 곳은 `domain/model/TaskToken.kt`, 말풍선을 글자와 칩으로 가르는 곳은 `presentation/util/TaskTokenSegments.kt`뿐이다. 칩과 말풍선의 토큰은 `observeTaskTitles` 한 조회로 지금 제목을 읽는다. 제목이 없는(지워진) id는 입력바에서는 칩도 토큰도 되지 않고, 말풍선에서는 "지워진 할 일" 칩이다.
- **서버 v3 응답은 `chat`·`question`·`proposal`뿐이다** — 응답만으로는 할 일을 바꾸지 않는다. 제안 카드(`ProposalCard`)는 AI 행 뒤에 카드마다 한 행(AI 행과 한 트랜잭션)이다. 추가 카드(before 없음)만 받는 즉시 `applyProposal`로 저장해 결정이 든 채 착지하고(AI 행·카드 행(`APPLIED`)을 먼저 쓰고 반영하며 실패하면 `FAILED`로 고친다 — 두 DB라 순서가 고아 할 일을 막는다), 변경·삭제·이동 카드는 수락할 때만 반영한다.
- 변경 카드는 카드에서 빠진 하위 작업도 제안을 받은 뒤 사용자가 제목을 고쳤으면 지우지 않는다. 결정 전 변경 카드만 연필이 `ProposalEditSheet`를 열고(`Intent.EditProposal`은 카드의 제안 값만 바꾼다), 시트에서 체크한 단계는 수락이 반영 뒤 완료로 돌려 실제로 돌린 id를 `completedIds`에 남긴다.
- **되돌리기(`undoProposal`)** 는 반영한 카드 모두에 있다. 추가는 만든 항목을 소프트 삭제하고, 삭제는 그 삭제가 찍은 `deleted_at`의 행만 되살린다. 변경은 카드가 지운 하위 작업을 스탬프(`deletedAt`)로 되살린 뒤, 반영이 실제로 남긴 값(`asApplied`)을 기준선으로 원래 값을 다시 반영하므로 반영 뒤 사용자가 고친 축은 남는다. 그 전에 `completedIds` 중 아직 완료인 행만 다시 연다. 원래 값의 소요 시간 없음은 60분 기본값 없이 되돌린다. 스탬프 없는 옛 변경 카드는 되돌리기를 열지 않는다(`canUndo`).
- 거절·되돌리기는 같은 `proposalId`에 `rejected`를 덮어쓴다(카드는 `REJECTED`/`UNDONE`). 결과는 카드를 받은 서버 세션의 다음 채팅 요청에만 싣고(다른 세션 결과는 지운다) 성공하면 **보낸 값 그대로인 행만** 지운다 — 대기 중 덮어쓴 되돌리기가 다음 요청에 실려야 한다. 거절한 카드만 [다시 보기]로 결정 전 상태로 돌아간다. 저장 키는 `proposalType`이다 — `type`은 payload 클래스 판별자와 부딪힌다.
- 결정·되돌리기·편집은 `launchWrite`(한 번에 하나, 근거는 `writeInFlight` 주석)를 거친다.
- **턴 요청 직전에 미전송 할 일을 올린다**(`ChatRepositoryImpl.chat`의 `TaskFlusher`, 예산 2초). 결과는 `X-Task-Flush` 헤더로만 알리고 전송을 막지 않는다.
- **턴 요청은 v3(`X-Ai-Chat-Version: 3`) + `X-Time-Zone`(기기 IANA) + `X-App-Language`(화면 표시 언어 BCP 47, `Context.appLocale` — 앱별 언어 설정 우선)이다** — 한 턴이 최대 100초라 `ChatSessionService`만 read 110초·call 115초 파생 클라이언트를 쓴다. **앱은 재시도하지 않는다** — 503·타임아웃도 첫 실패를 그대로 던진다.
- **요청은 일반 발화(`message`)와 묶음 제출(`questionSetId`·`answers`) 중 한 형태만 채운다**(섞으면 422). 묶음 턴은 최상위 `options`를 버리고, 도입 문장이 비어도 묶음으로 받아 패널만 그린다. 질문 하나라도 id·문구가 없으면 묶음 전체를 버린다.
- **버블·카드 id는 턴 스코프**(`turn#{n}` · `proposal#{id}`)다 — 고정 id면 새 턴이 직전 턴의 👍를 물려받는다. `turnSeq`는 포인터 컬럼에 살아 프로세스 데스 뒤에도 이어진다.

## 일정 카드
- **`update_event`·`delete_event` 제안은 할 일 카드와 다른 `EventProposalCard`다** — 연결한 기기 캘린더의 회차 하나를 가리키고(`eventId`·`originalStartMillis`), 카드마다 [적용]·[건너뛰기]만 받는다. 되돌리기·다시 보기·연필이 없고, 받는 즉시 반영하는 일정 카드도 없다.
- **[적용]마다 기기에서 그 회차를 다시 읽는다**(`ApplyEventProposalUseCase`). 지금 값이 카드가 본 값(`seen`)과 다르면 쓰지 않고 차이를 보인 "그래도 적용할까요?"로 묻고, 취소하면 카드는 결정 전 상태로 남는다. 지우기는 비교하지 않는다. 일정을 찾지 못하면 새로 만들지 않고 실패다.
- 연결한 캘린더가 `isWritable = false`면 받을 때와 적용할 때 모두 읽기 전용 안내만 보인다.
- 성공만 `ProposalResult.EventApplied`(고친 회차의 `appliedEventId`·`appliedOriginalStart`, 반복 회차를 처음 고치면 새 예외 회차 키)로 다음 요청에 싣고, 건너뛰기는 `rejected`다. 실패는 보고하지 않는다.
- 실패 이유는 권한·캘린더 없음·일정 없음·동기화 꺼짐·그 밖이다. **쓰는 중으로 저장됐는데 이 VM이 쓰고 있지 않은 카드(`applyingEventCardId`가 다름)는 쓰기 도중 앱이 닫힌 결과 모름**이고, 다시 시도할 수 있다.
- 기기 캘린더 접근은 `data/repository/CalendarEventRepositoryImpl`에서만 한다. 연결한 캘린더는 `core:database` `EventDao`에서 읽고, `core:calendar` 예외를 `EventApplyException` 이유로 번역한다(`SecurityException`은 그대로 올린다).

## 음성 입력
- 인식기는 `core:stt` `SpeechRecognizer`다. 권한·설정 열기·스낵바는 `ChatRoute`, 판정·계측은 VM이다. 거부 스낵바의 "설정"은 앱 정보 화면을 연다(`ACTION_MANAGE_APP_PERMISSION`은 시스템 전용).
- 마이크는 빈 입력바의 전송 자리(`emptyAction`)에 있고 AI 답 대기 중엔 비활성이다 — 그동안 `SendTurn`은 무시돼 말한 내용을 잃는다.
- **`ChatRequest.StartMic`(`untangle://chat/voice`, 해석은 `ChatEntryLinks`)은 마이크 버튼과 같은 판정으로 `TapMic` 경로를 탄다.** 처리 기록을 먼저 남겨 복원 뒤 다시 듣지 않는다. 쓰던 글은 입력 스트립만 알아 `TakeVoiceRequest`로 돌려주고, 마이크 버튼이 막히는 조건이나 쓰던 글이 있으면 권한도 묻지 않고 버린다.
- **듣는 동안 입력바 대신 녹음 바(`State.voiceBar`)를 그리고, 인식한 글은 입력창을 거치지 않고 바로 보낸다.** 바는 보내기·휴지통·`CancelVoice`(`LifecycleStartEffect`의 stop·dispose)로만 닫힌다. 듣는 중 보내기는 `stop()` 뒤 최종 결과를 보내고, `VOICE_MAX_MILLIS`가 지나면 보내기로 다룬다.

## 대화 기록 보관
- 정본은 **피처 소유 Room**(`ChatDatabase`, `untangle_chat.db`)이다. 화면은 `observeConversation(limit)` 창만 읽고 VM은 쓰기만 한다.
- **메시지는 로컬 `conversation_id`로 묶이고 서버 세션 id는 포인터가 가진다.** 수신 버블·카드는 당시 `sessionId`·`turnIndex`를 payload에 둔다. 서버 404는 `server_session_id`만 비우고 같은 대화에 잇는다. 늦게 온 답은 **전송 시점의 대화 id**로 쓰고, 포인터 갱신은 포인터가 그 대화를 가리킬 때만 적용된다.
- **전사에 보이는 것은 전부 저장한다**(live 마커 `Typing`·`activeSegment`만 예외). payload는 `MessageUiState` JSON이고 **각 서브타입의 `@SerialName`이 저장 계약**이다. 모르는 종류의 행은 `toUiState()`가 null로 건너뛴다. 옛 `greeting`·`System` 행은 읽되 그리지 않으므로 두 하위 타입을 지우지 않는다. **기록에 실리는 카피는 리소스가 아니라 코드 상수**(`PresetMessages.kt`)이고, 더 보내지 않는 키도 남은 행을 그리도록 표시는 유지한다.
- **새 대화를 시작하면(`ChatDao.start`) 어느 포인터도 가리키지 않는 대화의 행을 같은 트랜잭션에서 지운다**. 되돌리기 확인도 새 `conversation_id`로 포인터를 옮기고, `turn#n`이 겹치므로 👍·신고 표시를 함께 비운다.
- `chat_pointer.kind`는 PK이고 chat은 `1`만 읽고 쓴다 — 다른 값의 행은 읽지도 지우지도 않는다.
- **세션이 사라지면 이 DB를 비운다** — `ChatHistoryCleaner`를 `core:cache` `CacheCleaner`로 등록하고, 시점은 `core:auth`가 정한다. 이 피처는 인증 상태를 관찰하지 않는다.
- **구독 중인 대화의 포인터가 사라지면 VM은 구독을 놓고 State를 새로 만든다**(`Event.ConversationCleared`) — 옛 `conversationId`를 쥐면 발화가 포인터 없는 행에 쌓여 화면에 뜨지 않는다.
- 이 DB는 chat만 쓰고 `tasks`와 조인하지 않는다. 스키마는 `feature/chat/impl/schemas/`로 export하고 `core:database`와 같은 마이그레이션 정책을 따른다.

## 화면 규약
- **`LazyColumn(reverseLayout = true)`** — 항목을 역순으로 공급하고 자동 스크롤 목표는 `scrollToItem(0)`이다(트리거는 `tailKey` 주석).
- 서버 선택지(`State.options`)는 바닥 **고정 패널**이고, 빈 대화의 네모 칩은 입력바 바로 위 고정 영역이다.
- **활성 질문 묶음(`State.activeBundle`)은 기록에서 매번 파생한다** — 마지막 발화가 묶음을 가진 AI 메시지일 때만 있다. 묶음 제출이 409·422로 거절되면 한 트랜잭션(`closeBundle`)으로 `Ai.bundleClosed`로 닫고 거절된 답 행을 지운다 — 영구 닫힘은 이 서버 거절뿐이다. 받은 지 24시간(`Ai.receivedAt`)이 지난 묶음은 저장하지 않고 VM이 착지·재열기·제출 때 시계로 읽어 `State.bundleExpired`로 읽기 전용만 만든다(`receivedAt` 없는 옛 행은 제외).
- **질문 묶음 패널은 오버레이가 아니라 입력바 슬롯의 분기**다(녹음 바 → 묶음 패널 → 입력바). 진행 상태는 VM 메모리 `bundleProgress`이고 키는 (conversationId, 묶음 AI id)다 — `turn#n`이 새 대화에서 겹친다. ✕로 닫은 묶음은 꼬리 item "다시 보기"로 연다.
- **키보드**: 여백은 `ChatScreen`의 `imePadding()`이 처리하고 키보드는 app의 하단 바를 덮는다(`app/CLAUDE.md`). 내리는 순서는 `core/ui/CLAUDE.md` 함정 절이다.
- **AI 고지**는 빈 대화가 아닐 때만 대화 위 floating 라벨로 뜨고 화면을 처음 만지면 프로세스 수명 동안 사라진다. 그 터치는 소비하지 않는다.
- **피드백 행(👍·신고)은 지금 어느 메시지에도 붙지 않는다**(`FeedbackRow`는 호출자 0). 👎는 **서버가 접수한 신고**만 `reportedIds`에 마킹된다. 신고 payload의 `sessionId`는 **서버 AI 세션 id**(턴 전이면 null), `sessionText`는 대상 내용이다(`ReportTargetUiState`). 신고와 👍 계측은 대상의 `sessionId`·`turnIndex`를 쓰고 현재 포인터로 보충하지 않는다. **`ReportType`은 선언 순서가 계약**이다.

## 계측
- 이벤트·파라미터·wire 값의 정본은 `ChatAnalytics.kt`다.
- `turn_index`는 **로컬 대화의 전송 시도 번호(1부터)**다 — 재열기·세션 교체에 이어지고 되돌리기에서 초기화된다. `session_id`는 받은 응답과 피드백에만 싣는다.
- `chat_opened`·`chat_closed`는 채팅 탭이 맨 위인 구간마다 한 번씩이고 `chat_closed`는 파라미터가 없다. `chat_opened`의 `source`는 요청의 값이고 요청 없는 하단 바 진입은 `fab`이다. `StartMic`은 위젯이면 `widget`이고 `widget_opened(target=chat)`도 요청마다 한 번 남긴다(버린 요청 포함), 출처를 모르는 링크면 `link`다.
- `task_created`는 반영이 돌려준 `CreatedTask`마다 한 번이고 값은 삽입한 행에서 읽는다. 새 하위 단계가 체크돼 있으면 `markDone`의 실제 전이와 교집합으로 `task_status_changed`를 남긴다. `chat_report_submitted`는 서버 접수 성공에만 남긴다.
- 음성: `voice_input_completed`, `voice_input_failed`. 수명 사건으로 인한 취소는 남기지 않는다. 질문 묶음: `question_bundle_shown`은 묶음당 한 번(다시 보기 제외), `_sent`는 `SubmitBundle` 때, `_closed`는 ✕마다다.
- `task_created`는 `feature:todo`와, `task_created`·`chat_ai_thumbs_up`·`chat_chip_tapped`는 iOS와 **이름·파라미터를 공유한다**.
- TTI trace `chat:turn`은 이 슬라이스 소유다 — 개폐는 VM, 단계는 `ChatRepositoryImpl`이 **이름 없는 `stage` 오버로드**로 찍는다.

## 여기 두는 것
- **public은 피처 루트의 `chatEntry`·`ChatRoute`뿐**이다. `TaskStatus`는 todo enum과 브리지 없이 **저장 표현**(`data/mapper/TaskMapper.kt`)만 맞춘다.
- `data/repository/` — `ChatRepositoryImpl`이 `TaskDao`(할 일 SSOT)·`ChatDao`·`ChatRemoteDataSource`를 조합하고, **시각 스탬프·ACL이 여기서 끝난다**. 실패는 던지고 잔여 실패 보고만 `callAi`가 한다. 신고는 `ReportRepositoryImpl`.
  - 제안 반영은 한 트랜잭션이고 실제로 삽입한 행만 반환한다(신규 = `insertIfAbsent` 성공). 하위 작업 순서는 반영 뒤 `TaskDao.reorder`로 카드의 단계 순서에 맞춘다. **제안의 `before`가 기준선**이다 — 대기 중 지운 항목은 되살리지 않고 받은 뒤 고친 값이 이긴다(축별 근거는 그 자리 주석).
- `data/mapper/` — Entity·DTO와 domain 사이의 변환은 전부 여기 둔다(repository에 private 확장을 두지 않는다).
- `data/remote/` — 대화 엔드포인트 둘과 신고 하나. 서버는 새 항목을 `id = null`로 보내므로 **`data/mapper/ChatDtoMappers.kt`가 받는 순간 UUID를 발급**해 카드마다 따로 둔 변경 맵에 CREATED로 넣는다. 읽을 수 없는 카드는 그 카드만 버린다. `briefing`은 턴 종류와 무관한 `ChatResponse.briefing`이고 AI 행(`Ai.briefing`)에 저장해 보이기만 한다.

## 여기 두지 않는 것
- 탭을 바꿀지·쌓을지의 판정 — `Navigator`. 이 피처는 다른 탭으로 이동하지 않는다.
- 알림 예약 — `feature:notification`이 `TaskDao.observeRemindable()`을 구독해 스스로 재동기화한다.

## 관례
- `onShown`은 대화 진입(`entryRestoreJob`)을 먼저 띄우고, 쪼개기 턴·듣기 요청은 그 Job을 기다린다.
- **날짜 축**: AI는 `plannedFor` null을 **투두리스트 항목**, 날짜 있음(오늘 포함)을 **일정**으로 읽는다. 날짜 없는 새 큰 할 일은 `planned_for` NULL, 하위 단계의 새 행은 오늘이고, `plannedTime`은 날짜가 있을 때만 쓴다. 기존 ACTIVE 큰 할 일은 날짜 있는 카드면 두 값을 한 쌍으로 덮고, `before`에 날짜가 있던 행을 날짜 없는 카드로 반영하면 날짜와 알림을 지운다. `before`의 날짜·시각이 대기 중 바뀌었으면 쌍도, 따라간 알림도 쓰지 않는다. 날짜가 있고 소요 시간이 없는 카드는 60분이다.
