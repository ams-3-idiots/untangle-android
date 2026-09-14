# :feature:chat — AI 대화 bottom sheet vertical slice (대화·신고 = 실 백엔드, 저장 = 실 Room)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- AI와 주고받으며 오늘 할 일을 만들고(쏟아내기) 쪼개는 **대화 화면**을 담는 세로 슬라이스. 온보딩 첫 대화도 **같은 화면·같은 턴 경로**를 탄다(아래 "온보딩").
- 진입점 `ChatSheet(itemId, onboarding = false, onDismiss)` — 다른 피처와 달리 **백스택 목적지가 아니라 네비게이션 leaf**다. app 소유 `ModalBottomSheet`의 *content*로만 렌더하므로 `EntryProviderScope` helper가 없고 `ChatRoute`는 백스택에 add되지 않는다. `itemId` = 홈 카드 [쪼개기]가 넘기는 대상 id(없으면 일반 진입), `onboarding` = app 게이트가 강제로 여는 1회 세션.
- **인자 없이 열면 언제나 인사 한 줄 + 진입 칩 2개**([쏟아내기]·[쪼개기])다. 오늘 할 일 상태로 대화를 자동으로 고르는 진입 판정은 없고, 재방문(회고)의 [오늘 시작하기]도 `ChatRoute()`로 똑같이 연다 — 무엇을 할지는 사용자가 칩에서 고른다.
- **오픈당 1회 리셋을 만드는 것은 VM 필드가 아니라 `ChatSheet`의 `rememberSaveable initialized` 가드**다. 오버레이 VM은 Activity 스코프라 시트 open/close를 넘어 살아남는다.

## 대화 한 턴
- **입력 진입점은 `Intent.SendTurn(text)` 하나**다. 입력바·진입 칩 뒤의 자유 입력·쪼개기 후보 pill·서버 선택지 pill·홈 카드 [쪼개기]·카드 저장 뒤의 보고 턴이 전부 이 인텐트로 모인다. **예외 없음** — 새 표면을 붙일 때도 다른 전송 경로를 만들지 않는다.
- 파이프라인: `onSendTurn` → 세션이 없을 때만 `createSession()` → **전송 순간에** `sessionTasks()` 스냅샷(미리 떠 두면 대기 중 사용자가 바꾼 내용을 못 싣는다) → `chat(sessionId, text, sent)` → `Event.TurnReceived`.
- 서버 턴은 셋이다: `ChatTurn.Chat`(말풍선 + 선택지) · `ChatTurn.Tasks`(`outcome` = `DUMPED`/`SPLIT`) · `ChatTurn.Unknown`(그릴 수 없는 턴 — 목록을 건드리지 않고 업데이트 안내 문구만 남긴다).
- **카드 2종은 저장 전 초안이다**(`MessageUiState.DumpCard`·`SplitCard`). `appliedTasks()`가 DUMPED에선 `EDITED`만, SPLIT에선 빈 목록을 주므로 **서버 응답만으로는 기기에 아무것도 쓰이지 않는다**. 사용자가 CTA를 눌러야 반영된다.
  - `DumpCard` = 이 턴이 **새로 만든**(`CREATED`) 항목만, 전부 체크된 채로(사용자는 빼는 쪽으로 고른다). 저장은 체크한 것만 `applyTurn`으로 반영하고 `{제목들} 저장했어` 턴을 이어 보낸다.
  - `SplitCard` = 부모 + 하위 단계. id는 **부모 + 턴 스코프**(`split#{parentId}#{turnSeq}`)다. 교체는 **저장 전 카드만** 한다: [더 쪼개기]로 다시 쪼갠 답은 **누른 카드 자리**에, 버튼 없이 같은 부모를 다시 쪼갠 답은 **같은 부모 id의 초안 자리**에 들어간다. 새 부모 초안은 저장 전이라 스냅샷에 실리지 않아, 다시 쪼개면 서버가 또 id 없이 보내고 새 id가 발급되므로 부모 id만으로는 찾을 수 없다. 이미 저장된 카드는 남는다. 저장은 두 단계다: `applyTurn`(제목·메모·소요 시간·알림) → `markDone`(체크된 하위 단계 — 반영이 만든 행은 전부 `active`라 반영 뒤에야 완료로 돌릴 수 있다).
  - **카드가 저장에 쓰는 세션은 카드 자신의 `sessionId`**다(카드를 만든 턴의 서버 세션) — 대화의 `aiSessionId`가 그 사이 만료돼도 복원된 초안은 이 값으로 저장된다. `SplitCard.baseline`은 이미 할 일 목록에 있던 부모를 이 턴에 **보낸(sent)** 값으로 들고, 저장이 이것을 `applyTurn`의 `sent`로 넘긴다 — 네 축 모두 D8 병합이라 초안 뒤 할 일 화면에서 고친 값은 지키고 시트나 AI가 바꾼 값은 쓴다.
  - **저장하면 카드가 잠긴다**(`saved = true`). 이미 반영된 목록을 다시 고르게 두면 무엇을 저장했는지가 스크롤백에서 사라진다.
- 카드 초안 편집은 **「할 일 수정」 시트**(`ChatTaskEditSheet`, Figma `798:14393`)가 맡는다. **순수 UI**라 Room·서버에 닿지 않고 ✓만이 `Intent.EditSplitCard`로 초안을 되민다. `feature:todo`의 같은 화면과 형상이 같지만 `feature ↛ feature`라 코드를 공유하지 않는다(휠 팝업 2종도 여기 복제돼 있고, 세 번째 소비처가 생기면 `core:ui` 승격 후보다). 쏟아내기 카드는 수정 표면이 없다.
- **write는 한 번에 하나**(`writeInFlight` + `launchWrite`). 저장 CTA에 디바운스가 없고 상태는 write가 반환된 뒤에야 서므로 더블탭이 같은 항목을 두 벌 쓴다. 해제는 `finally`라 취소·예외에도 잠기지 않는다.
- **결과 버블 id는 턴 스코프**(`turn#{turnSeq}`)다. 고정 id면 새 턴이 직전 턴의 👍를 물려받고, 프로세스 데스 뒤 카운터가 0부터 다시 세면 신고가 두 줄을 지목한다 — `turnSeq`는 **포인터 컬럼**(`chat_pointer.turn_seq`)에 살아, 대화를 이어 열면 그 값을 그대로 이어 쓴다(`SavedStateHandle` 카운터 없음).

## 온보딩
온보딩은 **일반 대화와 같은 경로**를 탄다. 다른 것은 시드·재시도·완주 처리뿐이다.

| 단계 | 동작 |
|---|---|
| 진입 | `enterOnboarding()`이 온보딩 대화(`ConversationKind.ONBOARDING`)를 열며 인사(`OnboardingGreeting`)와 첫 질문(`OnboardingAsk` = "시작하기 막막한 일 한 가지를 골라주세요.")을 그 대화의 **시작 시드**로 심는다(`OnboardingGreetingHistory` → `startConversation`). 프로세스 데스 복원은 같은 대화를 다시 구독할 뿐 시드를 다시 심지 않는다. 첫 질문 아래 고정 선택지 3개(`OnboardingPicks` = 방 청소하기·밀린 메일 답장하기·여행 계획 세우기)는 입력바 위 고정 패널(`SplitOptionsPanel`, 서버 선택지와 같은 자리)에 뜬다. 노출은 파생값 `onboardingPicksVisible`(응답 대기 중이 아니고, 사용자 발화가 없고, 전사에 첫 질문 버블 `OnboardingAsk.id`가 있을 때)이 결정한다 — 전사에서 파생하므로 프로세스 데스 뒤에도 복원된다. 진입 칩도 진입 판정도 없다. |
| 입력 | 일반 대화와 같은 `Intent.SendTurn` 하나. 선택지를 고르면 기존 쪼개기 후보 pill과 같은 방식으로 `Intent.SendTurn(splitRequestText(pick))`가 `{선택} 쪼개줘` 턴을 보낸다. 입력바는 선택지가 떠 있는 동안에도 열려 있어 직접 적어도 된다. |
| 전송 | `onSendTurn`이 온보딩일 때만 1회 재시도(`ONBOARDING_TURN_RETRIES`). trace와 `chat_ai_failed`는 재시도를 통틀어 **최종 1회**다: 뜻이 "요청 1건"이 아니라 "이 턴이 실패했다"라, 중간까지 세면 온보딩 실패율이 일반 챗과 비교 불가해진다. |
| 응답·저장 | 일반 대화와 동일 — `DumpCard`/`SplitCard`를 받아 `SaveDumpCard`/`SaveSplitCard`가 `applyTurn`으로 반영한다. 온보딩 `SplitCard`는 `onRegenerate`를 넘기지 않아 [더 쪼개기]가 없다 — 한 번 쪼개 저장하고 [홈으로 가기]로 끝나는 흐름이다. |
| 완주 | 카드 저장(`lockCard`)이 완주 버블(`OnboardingDone`)을 대화에 append한다 — `onboardingDone`은 그 버블이 전사에 있는가로 **파생**해 프로세스 데스 복원 뒤에도 유지된다(별도 플래그 없음). **저장 후 AI 턴을 더 보내지 않는다** — 작별 인사 뒤에 답이 붙으면 완주 문구가 파묻힌다. |
| 실패 | `TurnFailed`가 `onboardingStuck = true`. **턴 스코프**라 다음 `TurnSent`가 끈다(계속 켜져 있으면 나가는 문이 대화 중간에 남는다). |
| CTA·입력 잠금 | 파생값 **둘**: `homeCtaVisible = onboardingDone \|\| onboardingStuck`, `inputEnabled = !onboardingDone`. |

**불리언을 하나로 합치지 않는다.** 합치면 AI 실패가 입력까지 잠가, 아직 아무것도 저장하지 못한 사용자가 빈손으로 홈에 밀려난다. 실패했을 때는 나가는 문만 열고 입력은 살려 둔다 — 다시 적어 보는 것이 그 상황의 유일한 회복 수단이다.

- 완료 플래그 `setOnboardingChatDone()`은 **완주가 아니라 진입 시점**에 fire-and-forget으로 쏜다(prefs 기록 실패가 대화를 막아선 안 되고, 최악의 결과는 다음 실행에 한 번 더 강제되는 것뿐이다). 완료를 AI 호출 성공에 걸면 호출이 계속 실패할 때 dismiss 불가 시트를 빠져나갈 방법이 없다. 플래그의 뜻은 "온보딩 챗을 한 번 열었다"이고, 저장 계약은 `core:datastore/CLAUDE.md`·게이트 소비는 app이다.
- 완주 CTA [홈으로 가기]는 `SideEffect.NavigateHome` → `ChatSheet`가 `onDismiss()` — **"chat은 dismiss를 발화하지 않는다" 계약의 유일한 명시적 예외**다.
- `SavedStateHandle[KEY_ONBOARDING]`은 **3상태**다: `null` = 미진입(곧 `Enter`가 온다) · `true` = 온보딩 · `false` = 일반 진입 완료. `true`가 필요한 이유는 완료 플래그 write가 착지하기 전 프로세스가 죽으면 게이트는 여전히 시트를 강제하는데 `ChatSheet`의 `initialized` 가드도 복원돼 `Enter`가 오지 않아, **온보딩 시드가 없는 dismiss 불가 시트**만 남기 때문이다.

## 대화 기록 보관
- 정본은 **Room**이다(`ChatDatabase`, `untangle_chat.db`, `data/local/`, version 2). 화면은 ViewModel 메모리가 아니라 `ChatRepository.observeConversation(kind, limit)`로 **현재 대화의 최근 `limit`행을 구독**한다 — ViewModel은 전사를 직접 고치지 않고 저장소에 쓰기만 하며, `history`·`historySeqs`·`hasMore`·`conversationId`·`aiSessionId`·`turnSeq`는 그 구독이 준 창(`Event.ConversationLoaded`)만 채운다. `chat_pointer`(종류별 포인터: `kind` PK — CHAT/ONBOARDING 명시 매핑 · `conversation_id` · `server_session_id?` · `turn_seq`) + `chat_messages`(`conversation_id`·`seq` 복합 PK · `message_id` · `payload`, `(conversation_id, message_id)` 비고유 인덱스 — 사용자 발화 행은 `message_id`가 빈 문자열이라 한 대화에 여럿이다). v1은 출시 전이라 destructive fallback, v2부터는 Migration 필수.
- **메시지는 로컬 `conversation_id`로 묶이고, 서버 세션 id는 포인터에만 산다.** 서버가 404(세션 만료)를 주면 포인터의 `server_session_id`만 비우고 메시지는 같은 대화에 이어 쓴다 — 만료마다 기록 전체가 새 서버 세션 아래로 복사돼 중복이 쌓이던 문제가 구조적으로 없다.
- **전사에 보이는 것은 전부 저장한다**: 인사·진입 안내·사용자 발화·AI 답변·카드(체크·편집·저장 상태 포함)·시스템 라인·온보딩 완주 문구. 실시간 마커(`Typing`·`HomeCta`, `activeSegment`)만 저장하지 않는다. payload는 `MessageUiState`의 JSON이고, 각 서브타입의 `@SerialName`이 저장 계약이다(기본 판별자는 클래스 전체 이름이라 리네임이 저장 행을 깨뜨린다). 디코딩은 모르는 키를 무시하고 없는 필드는 기본값이며, 읽을 수 없는 행은 건너뛴다.
- **쓰기**: 행이 생기면 append(`seq = 최대 + 1`), 카드가 바뀌면 그 행 update, 쪼개기 초안 교체와 진입 칩의 인사→안내 교체는 같은 자리 replace. 새 대화(되돌리기 확인)는 새 `conversation_id`를 만들어 포인터를 옮기고 옛 대화 행은 남긴다. 늦게 온 답은 **전송 시점의 대화 id**로 쓰고, 포인터 갱신(`setServerSession`·`setTurnSeq`)은 포인터가 그 대화를 가리킬 때만 적용된다.
- **온보딩도 별도 대화**(`ConversationKind.ONBOARDING`)로 저장한다 — 일반 챗은 CHAT 포인터만 본다.
- **세션 소실(계정 삭제·강제 로그아웃 모두)이 이 DB를 비우는 신호이고, 판정은 이 피처 자신이 한다.** `ChatHistoryWipe.start()`가 `UserPreferencesDataSource.session`을 관찰하다 세션이 null이면 `ChatDatabase.clearAllTables()`를 호출한다 — 전이가 아니라 **상태** 판정이라 비우기 전에 프로세스가 죽어도 다음 콜드 스타트가 마저 비운다. 멱등 가드가 있고 실패는 `Log.w`로만 남긴다(던지면 로그아웃 상태 콜드 스타트마다 크래시 루프). 시작점은 app(`UntangleApplication.onCreate`)이 부르는 `start()`뿐이고, 언제 비울지는 이 피처가 정한다. `tasks`(할 일)는 강제 로그아웃에서 남으므로 대화 기록만 이 경로로 사라진다.

## 화면 규약
- **아래 고정 리스트**(`LazyColumn(reverseLayout = true)`) — 대화의 끝이 뷰포트 바닥에 못 박혀 키보드가 오르내려도 마지막 메시지가 가려지지 않는다. 대신 **항목을 역순으로 공급**해야 시간 순서가 위→아래로 읽히고, 자동 스크롤 목표는 `scrollToItem(0)`이다. 트리거(`tailKey`)는 **꼬리 항목의 key가 바뀔 때**만이다 — 개수(`messages.size`)로 보면 위로 더 불러온 행에도 끌려 내려가고, 타이핑→결과처럼 개수가 같은 교체를 놓친다(그 턴은 선택지가 함께 떠 리스트 영역이 줄어드는데 방금 온 응답이 잘린 채 남는다).
- **리스트 key**(`messageKey`)는 저장 행이면 `seq`(`State.historySeqs`), live 마커는 고정 문자열이다 — 새 행이 붙거나 더 불러와도 보던 항목이 밀리지 않는다. **더 불러오기**는 처음 30행(`TRANSCRIPT_PAGE_SIZE`, 대화 약 15번)으로 열고, 리스트가 위쪽 끝 근처(5항목 이내, `LOAD_MORE_THRESHOLD`)에 들어설 때 `Intent.LoadMore` 한 번, `hasMore`일 때만 30행씩 늘린다.
- **꼬리 액션 표면**(진입 칩·쪼개기 후보 pill)은 `MessageUiState`가 아니라 State를 읽어 리스트 **꼬리 item**으로 그린다. 서버 선택지(`State.options`)만 예외로 **입력바 위 고정 패널**(`SplitOptionsPanel`)이다 — 액션 표면이라 스크롤백을 따라 흘러가면 답할 자리를 잃는다.
- **말풍선 묶음** — 연속 AI 발화는 아바타 하나 아래로 묶인다(`AiRow(showAvatar = false)`는 40dp 자리를 남겨 좌측 정렬을 지킨다). 리스트 간격은 8dp 균일이고 **턴이 바뀌는 항목만** 위 패딩 16dp를 더해 24dp가 된다(판정 = `MessageUiState.startsTurnGroup`).
- **플레이스홀더 4분기**(`placeholderFor`): 쪼개기 후보 또는 온보딩 선택지(`onboardingPicksVisible`) 노출 중(같은 `chat_input_placeholder_split_pick`) / [쏟아내기] 안내 직후(히스토리 꼬리가 `DUMP_INTRO_ID` 버블인가) / `resumed`(보관 기록으로 이어 연 세션) / 기본. `resumed`가 파생값이 될 수 없는 이유는 "이 프로세스에서 한 번이라도 보내면 꺼져야 한다"인데, 히스토리만으로는 복원된 발화와 방금 보낸 발화가 구분되지 않기 때문이다.
- **AI 고지**("Untangle은 AI이며 실수할 수 있습니다")는 **프로세스 수명 동안 첫 상호작용 전까지만** 보인다. Play·App Store 생성형 AI 정책(C3) 대응 항목이라 예외 근거를 남긴다: 고지는 대화를 시작하기 전에 읽는 문장이고, 시작된 뒤에도 남으면 그 자리를 계속 뺏는다. 판정은 화면 top-level `aiDisclosureConsumed`(ViewModel은 시트 오픈을 넘어 살아 "이번 실행에 보여줬는가"를 못 든다)와 시트 루트 `pointerInput`이 함께 하며, `PointerEventPass.Initial`에서 **소비하지 않고 관찰만** 하므로 탭·스크롤·드래그·입력 무엇이든 그대로 통과하면서 고지가 사라진다.
- **되돌리기는 확인을 거친다.** 전사 위에 떠 있는 좌상단 아이콘(`ic_chat_undo`)이 `RequestRestart` → `UntangleDialog` → `ConfirmRestart`로 이어진다. 노출 조건은 `State.undoVisible`(이번 세션에 되돌릴 사용자 발화가 있을 때)이고 `thinking` 중에는 비활성, 온보딩은 미노출이다. 확인 뒤 `System` 중앙 라인이 히스토리 맨 앞에 남는다.
- **시트 높이는 열릴 때 한 번 잰 값으로 동결**한다(`resolveSheetBaseHeight` — 순수 함수, `ChatScreen.kt`). live fraction이면 키보드 애니메이션마다 드래그 앵커가 재산정돼 시트가 Hidden으로 미끄러진다. 얼리는 값은 **키보드가 실제로 뺏은 만큼만** 되돌린 높이다: 콘텐츠 인셋 `safeDrawing`이 `union(systemBars, ime, displayCutout)`의 `maxOf`라 키보드는 하단 인셋에 더해지지 않고 내비게이션 바 자리를 **대체**하므로, IME 전체를 되더하면 내비 바 높이만큼 과대평가된다. IME 애니메이션 중간 프레임은 측정과 인셋이 같은 순간을 가리키지 않아 **단조 증가 최대값**으로 수렴시킨다.
- **IME 인셋 소유는 콘텐츠 `Column` 한 곳**이고, 포커스·키보드 핸들은 **시트 콘텐츠 안에서** 읽는다 — 챗은 자체 window라 바깥에서 읽은 핸들은 메인 window를 가리켜 IME를 내리지 못한다. 순서도 `hide()` → `clearFocus(force = true)`다.
- **`rememberTranscriptDragGuard`**(nested scroll) — **제스처 시작 시점**에 리스트가 더 스크롤될 수 있었으면 그 제스처 동안 잔여 delta·속도를 전부 소비하고, **최상단에서 새로 시작한 드래그만** 시트로 넘긴다. 리스트 드래그가 시트를 끌어내려 닫아버리던 문제와 리스트 끝 떨림을 함께 잡는다.
- **스낵바는 시트가 직접 호스팅한다.** 챗은 자체 window(`ModalBottomSheet`)라 app Scaffold의 `SnackbarHost`가 시트 **뒤에** 그려져 보이지 않는다. `ChatSheet`가 자기 `SnackbarHostState`를 `remember`로 소유하고 `SideEffect.ReportDone`·`ShowMessage`를 직접 소비한다 — **문서화된 예외**다(다른 피처는 여전히 app `onShowSnackbar` hoist).
- **피드백 행은 카드와 결과 버블에만** 붙는다(고정 프레이밍 문구는 클라이언트 카피지 AI 답변이 아니다). 👍/👎 모두 활성 = 검정 bold 글리프이고, 👎는 **서버가 접수한 신고**만 `State.reportedIds`에 마킹된다(실패 시 마킹 없음 = 재신고 허용). 신고 payload의 `sessionId`는 **서버 AI 세션 id**여야 한다 — 다른 값이면 백엔드가 `404 ai session not found`로 거절한다(AI 턴 전이면 null, 서버 수용). `sessionText`는 대화 전체가 아니라 **신고 버튼이 붙은 카드 내용**이다 — 카드가 `Intent.ReportMessage(id, target)`로 자기 자신을 넘기므로 ViewModel은 전사를 다시 뒤지지 않는다. `content`는 신고 시트 세부 입력이다 — 비어 있으면 유형 wire 코드로 채운다(서버가 빈 `content`를 거절한다). 신고 유형 `ReportType`은 **선언 순서가 계약**이다: 신고 시트 라벨 리스트와 인덱스 정렬이라 순서를 바꾸면 다른 카테고리로 전송된다(wire 코드 4종은 settings와 같은 서버 계약이지만 enum은 각자 소유).

## 계측
- 이벤트 여덟: `onboarding_chat_entered`(진입) · `onboarding_completed`(완주만, `saved_count`·`elapsed_ms`) · `chat_ai_failed`(`onboarding`·`status`·`http_code`) · `chat_ai_thumbs_up` · `chat_turn_sent`(`onboarding`·`turn_index`·`text_length`) · `chat_card_saved`(`onboarding`·`card_type`·`offered_count`·`saved_count`) · `task_created`(`onboarding`·`task_id`·`source`·`size_at_creation`·`title_length`·`parent_id`) · `task_split_saved`(`onboarding`·`task_id`·`subtask_count`·`regenerated`). 이름·파라미터 키·wire 값의 단일 출처는 `presentation/ChatAnalytics.kt`이고, 도메인 값을 `.name`으로 싣지 않고 선언된 값만 싣는다(심볼 리네임이 리포트 값을 조용히 바꾸지 않게) — `chat_ai_failed.status`는 `HttpResponseStatus.msg`(응답 없음=`offline`, 할당량 소진 429=`quota_exceeded`), `card_type`·`source`는 `dump`·`split` 상수다. iOS와 공유하는 계약이라 이름·파라미터가 갈리면 BigQuery에서 두 플랫폼이 합쳐지지 않는다.
- **두 축을 센다.** ① *대화를 얼마나 하는가* — `chat_turn_sent`는 응답이 아니라 **전송**에서 찍어 실패한 턴도 분모에 남긴다(`chat_ai_failed`와 짝지어 성공률). 세션당 대화 수는 `turn_index`의 세션별 max로 집계하며 별도 이벤트를 두지 않는다. ② *챗이 만든 할 일* — `chat_card_saved`가 카드 한 장(제안 대 저장), `task_created`가 기기에 **새로 생긴 행마다** 1회, `task_split_saved`가 쪼갠 부모 1회다.
- `task_created`는 **`feature:todo`와 공유하는 이름·파라미터**다. `source`는 만든 경로(`dump`·`split` / todo는 `manual`·`subtask`)다 — 챗이 새로 만드는 행은 쏟아내기 항목(부모 없음)과 쪼개기 하위 단계(부모 있음)뿐이라 `parent_id` 유무가 값을 정하고, 쪼개기 하위 단계도 `subtask`가 아니라 `split`이다(AI가 낸 단계와 사람이 손으로 더한 단계가 한 값에 섞이면 안 된다). **쪼개기 부모는 `task_created`를 쏘지 않는다** — 쪼갤 대상은 이미 기기에 있던 행일 수 있고 `applyTurn`은 생성과 갱신을 가르지 않는다. 부모는 `task_split_saved.task_id`가 가리킨다.
- TTI trace는 **`chat:turn` 하나**다(이름은 이 슬라이스 소유 — core:analytics에 중앙 enum이 없다). 구간은 입력이 턴을 시작한 순간 → 결과가 상태로 반영돼 다시 입력 가능해진 순간(픽셀 draw가 아니라 **ViewModel 상태 방출** 기준)이라 온보딩 재시도도 그 안에 포함된다. 개폐는 `ChatViewModel`, 단계(`SESSION_READY`·`RESPONSE`·`RETRY{n}`)는 `ChatRepositoryImpl`이 **이름 없는 `stage` 오버로드**로 찍는다(그 계층은 trace 이름을 모른다). `onEnter`의 `tti.cancelAll()`은 결과를 못 보고 나간 턴을 회수한다 — 오버레이 VM은 시트 close를 넘어 살아남아 다음 오픈의 턴 시간에 섞인다.
- `SplitCard.regenerated` = 이 카드가 저장 전 초안을 갈아 끼웠는가. [더 쪼개기]는 저장 전 카드에만 뜨므로 교체 사실이 곧 그 흔적이고, `task_split_saved.regenerated`가 "AI가 한 번에 쓸 만한 결과를 냈나"를 가른다. 시간 축(`elapsed_ms`)은 싣지 않는다 — 새 경로엔 쪼개기 시작 시각을 붙잡는 자리가 없다.

## 여기 두는 것
- `ChatSheet.kt` — 화면 진입점. 시트 state는 app이 소유하고 chat은 content만 제공한다. 화면 조회 계측(`chat`·`chat_onboarding`)도 여기서 심는다(NavDisplay entry가 아니라 백스택 기반 조회가 닿지 않는다).
- `ChatHistoryWipe.kt` — **public** 진입점 둘째. `start()` 하나만 노출하고, app이 `UntangleApplication.onCreate`에서 부른다(위 "대화 기록 보관" 참조).
- `presentation/` — `ChatScreen`·`ChatViewModel`·`ChatContract`(State/Intent/Event/SideEffect 한 파일) · `contract/state/`(`MessageUiState`·`TaskUiState`·`SubtaskUiState` + 도메인·저장 매퍼 · 카드 생성 `dumpCard`/`splitCard` · 턴 결과 id `resultId`) · `contract/constants/`(`PresetMessages.kt` 고정 발화 — id·문구 묶음 값, 판정은 id 비교 — 와 사용자 전송 문구) · 신고 본문 텍스트 `toReportText`는 유일한 호출처 `ChatViewModel`의 private · 이벤트 계약 `ChatAnalytics.kt` · **`component/`**(화면 전용 컴포저블). `ChatScreen.kt`엔 화면 조립·AI 고지·드래그 가드·되돌리기 확인 다이얼로그·신고 시트·수정 시트 렌더 + **시트 높이 순수 함수**만 남는다.
  - `component/` **4파일**: `ChatTranscript.kt`(전사 디스패치·말풍선·아바타·타이핑·피드백 행·진입 칩 `ChatEntryChips`·선택 pill `ChoicePillList`·시스템 라인) · `ChatConfirmation.kt`(`DumpCardView`·`SplitCardView`·`HomeCtaButton`·카드 CTA) · `ChatBottomBar.kt`(입력 스트립 + 플레이스홀더 + `SplitOptionsPanel`) · `ChatTaskEditSheet.kt`(「할 일 수정」 시트 + 휠 팝업 2종).
  - `MessageUiState`는 **7종**이다: `Ai`·`User`·`Typing`·`HomeCta`·`DumpCard`·`SplitCard`·`System`. `@Serializable`이라 저장 행의 payload로 얼려지고, 각 서브타입의 **`@SerialName`이 저장 계약**이다(기본 판별자는 클래스 전체 이름이라 리네임이 저장된 행을 깨뜨린다). 그래서 **히스토리에 실리는 카피는 리소스가 아니라 코드 상수**다.
  - `activeSegment(state)`는 얼려지지 않는 **live 마커 둘**(`Typing`·`HomeCta`)만 붙이는 순수 함수다. 리듀서는 fresh-State 재구성 대신 `copy`로 잇는다(재구성 분기는 온보딩 시드와 풀 리셋 둘뿐이다).
- `domain/` — `model/`(**전부 피처 고유**: `ChatTurn`/`TurnOutcome`/`ChangeType`·`Task`/`Subtask`·`ChatOutcome`·`HomeSnapshot`·`SavedTodo`·`ReportType` + 저장 표현 매핑용 `Importance`·`TaskStatus` + 대화 보관 계약 `ConversationKind`·`ConversationWindow`·`StoredMessage`·`StoredRow`) · `repository/`(인터페이스 `ChatRepository`·`ReportRepository`). `usecase/`는 비어 있다 — ViewModel이 Repository를 직접 주입받는 얇은 조작이다.
  - **중요도·상태 enum도 이 피처 소유**다. todo가 같은 뜻의 enum을 따로 갖는 것은 **의도**(계약 §1.5 — 도메인은 피처 소유)이고 변환 브리지는 없다. 맞춰야 하는 것은 enum이 아니라 **저장 표현**이다: 정수 코드 1|2|3·소문자 `'active'|'done'|'archived'`로 ACL explicit `when` 매핑.
  - `HomeSnapshot`은 오늘 홈의 **1회성 스냅샷**(관찰이 아니다 — 대화 도중 개수가 흔들려 화면이 재구성되면 안 된다). 지금 소비처는 [쪼개기] 칩의 후보 목록(`pickTargets` → `splitChipVisible`)이다.
- `data/repository/` — 구현 `ChatRepositoryImpl`이 core:database `TaskDao`(local SSOT, 주입) · 피처 소유 `ChatConversationDao` · `data/remote/datasource`의 `ChatRemoteDataSource` · core:datastore `UserPreferencesDataSource`를 조합한다. **시각 스탬프·ACL·에러 번역이 이 경계에서 종료**된다. 새 항목의 id는 여기가 아니라 응답 매퍼가 받는 순간 발급한다(아래 `data/remote/`). 신고는 형제 `ReportRepositoryImpl`.
  - `applyTurn`은 한 트랜잭션이고 **`sent`가 기준선**이다: 응답에 없는 항목은 손대지 않고(서버는 빼는 방식으로 삭제를 표현하지 않는다), 대기 중 사용자가 지운 항목은 되살리지 않으며, 완료·보관된 항목은 상태도 내용도 지키고, 보낸 뒤 사용자가 고친 값이 서버 스냅샷을 이긴다.
  - 그 병합(D8)은 제목·메모·소요 시간·알림 **네 축에 축별로** 같다: 보낸 값 == 지금 값일 때만 받은 값으로 갱신하고, 새 행엔 받은 값을 그대로 싣는다. 소요 시간·알림은 값 자체가 null일 수 있어 "보냈는가"를 값이 아니라 항목이 `sent`에 있었는가로 가른다. 시간을 저장하는 별도 호출 경로는 두지 않는다 — 반영 경로 하나(`TaskDao.updateSnapshot`)가 네 축을 함께 쓴다.
  - **하위 단계엔 소요 시간·알림 축이 없다**(서버 `SubtaskDto`·도메인 `Subtask` = `id`·`title`). 새 하위 행은 두 값을 비워 두고, 기존 하위 행의 값은 null로 덮지 않는다 — 모르는 것과 비우는 것은 다르다.
  - 알림 예약은 여기서 배선하지 않는다 — `feature:notification`이 `observeRemindable()`을 구독해 `remind_at`이 바뀌면 스스로 재동기화한다.
  - 시각 스탬프(core:common `utcNowIsoMillis`)와 배정일(`logicalTodayKey()`, 04:00 경계)은 **턴당 1회** 계산한다 — 항목마다 부르면 경계를 걸친 반영에서 형제가 다른 날로 갈린다.
  - 취소는 도메인 실패가 아니다 — 원격 호출은 core:common `runCatchingCancellable`을 쓴다(접으면 화면을 떠난 사실이 가짜 non-fatal 리포트와 `TtiOutcome.FAILURE`로 남는다).
- `data/local/` — **피처 소유 Room DB**(`untangle.android.room` 플러그인): `ChatDatabase`(version 2, `exportSchema = true` → `feature/chat/schemas/`. v1은 출시 전이라 destructive fallback) · `ChatPointerEntity`(종류별 포인터: `kind` PK · `conversation_id` · `server_session_id?` · `turn_seq`) · `ChatMessageEntity`(PK `(conversation_id, seq)` · `message_id` · `payload`) · `ChatConversationDao`. 이 DB는 chat만 읽고 쓰며 `tasks`와 조인하지 않는다 — 다른 피처가 이 테이블을 필요로 하는 순간 `core:database`로 올린다(계약 §3-A). 스키마 변경은 `core:database`와 같은 마이그레이션 정책을 따른다.
- `data/mapper/` — `TaskMapper.kt`: 정수 importance·소문자 status ↔ 이 피처 enum ACL. 명시 `when`(never `.name`/`.ordinal`)이라 enum 추가·재배열이 조용한 오매핑 대신 컴파일 에러가 된다. todo의 같은 매퍼와 **같은 저장 표현**을 가리켜야 맞으므로 폴백이 갈리는 지점은 `DIVERGENCE` 주석과 테스트로 고정한다.
- `data/remote/` — 서버 엔드포인트는 **둘**이다: `POST ai-sessions`(세션 생성)·`POST ai-sessions/{id}/chat`(대화 턴). `service/`(`ChatSessionService`·`ReportService`, `@POST …: Response<Dto>`) · `dto/`(`@Serializable` 요청/응답 DTO + `ChatDtoMappers`) · `datasource/`(service 호출 + `checkResponse` 언랩). 형제 `data/di/`의 `ChatServiceModule`이 core:network의 공유 `Retrofit`로 service를 만든다. `Idempotency-Key`는 논리 요청당 새 UUID이고 재시도에는 재사용한다(서버 dedup). 서버는 새로 만든 항목(부모·하위 단계·dumped 새 항목)을 `id = null`로 보낸다 — `ChatDtoMappers`가 **받는 순간 UUID를 발급**하고 그 항목을 서버 `changeType`과 무관하게 CREATED로 변경 맵에 넣는다. 발급한 id가 곧 맵 키이고(카드가 그 맵으로 새 항목을 고른다), 제목 없는 항목만 버린다.
- `data/di/` — `ChatRepositoryModule`(`@Binds`) · `ChatDatabaseModule`(DB 싱글톤 + DAO) · `ChatServiceModule`(Retrofit service).

## 여기 두지 않는 것
- **AI/원격 접근을 특별대우하지 않는다.** 원격은 이 피처 `data/repository/` 구현이 `data/remote/datasource`의 RemoteDataSource(자기 Retrofit service 호출 + `checkResponse` 언랩)를 통해 DTO를 받고, DTO↔domain 매핑·예외→도메인 에러 번역(`runCatching` 단일 지점)을 `data/repository/`에서 끝낸다. core:network는 전송 요소(구성된 `Retrofit`·인터셉터·`checkResponse`·`error/` 타입·`TokenProvider` seam)만 제공한다 — CallAdapter·결과 래퍼·공유 network datasource는 없다. Retrofit/OkHttp raw 타입·DTO·전송 예외는 `data/remote/`·`data/repository/` 밖으로 누설 금지.
- 다른 피처 import 금지. 시트 개폐 결정(오버레이 라우팅)은 chat이 아니라 app 라우터.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- feature convention이 주입: `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics`. 도메인 타입은 값 enum까지 전부 이 피처 `domain/` 소유이고, core:common에서 가져다 쓰는 것은 도메인을 모르는 유틸뿐이다(`utcNowIsoMillis`·`logicalTodayKey`·`UiText`·`runCatchingCancellable`·MVI base).
  - `core:analytics`의 **`CrashReporter` non-fatal seam**은 원격 호출의 **예상 못한 종단 실패**(오프라인 `IOException`·구조화 서버 에러 `HttpResponseException` 제외 = 역직렬화·null body 등 residual)만 보고한다. fatal(uncaught)은 app 빌드 배선이 자동 캡처한다. 같은 모듈의 **`TtiTracker` seam**도 여기서 주입받는다(convention 주입이라 build 변경 없음).
- 명시 선언: **`core:database`**(할 일 SSOT — `TaskDao` 직접 소비, 계약 허용 셀) · **`core:network`**(대화·신고 — 자기 Retrofit service 소유, `retrofit-core`·`kotlinx-serialization-json` 직접 선언) · **`core:datastore`**(공유 `UserPreferencesDataSource`의 `onboardingChatDone` **쓰기 전용** 소비 — 읽는 쪽은 app 게이트다).
- 금지: 다른 `feature:*`·`app` 의존(계약 §1.1/§1.4). Entity/DTO를 presentation/domain으로 누설 금지(ACL은 `data/repository/`에서 종료).

## 관례
- **Sheet만 public, 나머지 전부 `internal`**(계약 §4). `presentation/` 전부 internal 유지.
- ViewModel은 `core:common`의 `BaseViewModel` 상속. chat은 네비게이션 leaf라 **dismiss를 발화하지 않는다**(저장 = 대화 지속, 닫기 = app 시트의 스와이프/스크림/백프레스). `SideEffect`는 셋이다: `ReportDone`·`ShowMessage`(둘 다 시트를 유지)·`NavigateHome`(온보딩 전용 예외).
- `itemId: String?` = 할 일 id 문자열(홈 카드 [쪼개기] 진입, null = 일반 진입). `ChatSheet`가 `Enter`와 `EnterSplitTarget` **둘로 나눠** 보내고, `onEnterSplitTarget`은 `entryRestoreJob?.join()`으로 **진입 준비(포인터가 서고 그 대화의 첫 창이 State에 착지)를 기다린 뒤** `{제목} 쪼개줘` 턴을 얹는다 — 포인터와 첫 창이 서기 전엔 발화를 쓸 대화가 없다.
- **사용자향 카피는 `src/main/res/values/strings.xml`**. 단, `MessageUiState`에 실려 히스토리에 **직렬화**되는 문구는 코드 상수다(옮기려면 payload가 문구 대신 키를 싣도록 모델을 바꿔야 한다). 그래서 **카피를 은퇴시킬 때는 리터럴이 아니라 키를 지운다** — 위생 테스트(`app` `StringResourceHygieneTest`)는 모듈 내 동일 **값** 중복만 보고 미사용 키는 보지 않으므로 남겨도 아무것도 깨지지 않는다.
- **날짜 축**: chat이 만드는 모든 행은 **논리적 오늘**(`logicalTodayKey()`, 04:00 경계)에 배정된다 — "지금 하려고 만든 일"이라는 뜻이고 홈의 오늘 필터가 그 축을 읽는다.

## 내부 패키지 (vertical slice — 모듈 아님, 패키지)
- `presentation/` — Screen · ViewModel · Contract(MVI, core:common Base) · transcript 모델 · 이벤트 계약 · `component/`(화면 전용 컴포저블, `internal` sibling 파일). 공유 stateful은 core:ui, 아톰은 core:designsystem.
- `domain/` — `model/`(전부 피처 고유) · `repository/`(인터페이스). `usecase/`는 비어 있음. UI 없이 테스트 가능.
- `data/` — `repository/`(구현) · `local/`(피처 소유 Room) · `mapper/`(ACL) · `remote/`{`service`·`dto`·`datasource`} · `di/`(Hilt `@Module` — `remote/`·`repository/`의 형제).
- **진입점 Sheet만 public, 나머지 전부 internal.**

## 데이터 흐름
**대화 턴** — 입력바·칩·pill·홈 카드 [쪼개기] → `Intent.SendTurn(text)` → `onSendTurn`(세션 없으면 `createSession()`, 전송 순간 `sessionTasks()` 스냅샷 동봉) → `ChatRepository.chat` → `Event.TurnReceived` → `outcome`별 분기:
- **dumped** = `CREATED` 항목만 `DumpCard`로 히스토리에 얹고 기기 미반영(`EDITED`만 조용히 반영). 체크한 것만 `SaveDumpCard` → `applyTurn` → `{제목들} 저장했어` 턴.
- **splited** = 기기 미반영(`appliedTasks()`가 빈 목록) + `SplitCard`를 부모 + 턴 스코프 id로 얹는다. 초안 편집은 「할 일 수정」 시트가 `EditSplitCard`로 되밀고, `SaveSplitCard`가 `applyTurn` → `markDone`으로 반영한 뒤 `{제목} 저장했어` 턴.
- **chat** = 말풍선 + `State.options` pill.

**저장 경로** — `applyTurn`이 `Task`→`TaskEntity` ACL(+ 시각 스탬프·`planned_for` 배정일·`sort_order`)을 끝내고 Room(SSOT)에 쓴다. presentation/domain엔 **피처 domain 타입만** 건너온다 — `TaskEntity`는 `data/repository/` 안에 갇힌다. 저장은 대화를 이어 가므로 SideEffect를 방출하지 않고, 신고 결과·AI 실패만 시트 내부 `SnackbarHost`로 표시한다.

## 관련 모듈
- `:core:database`(할 일 SSOT, 실사용으로 선언) · `:core:network`(대화·신고, 실사용으로 선언) · `:core:datastore`(공유 user prefs — 온보딩 챗 진입 플래그 쓰기) · `:core:navigation`(`ChatRoute(itemId)` 오버레이 키) · `:app`(`ChatSheet`를 `ModalBottomSheet` content로 조립, entry 아님).
