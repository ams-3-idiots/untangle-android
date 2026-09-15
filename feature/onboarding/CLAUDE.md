# :feature:onboarding — 첫 실행 강제 온보딩 챗 vertical slice

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 첫 실행 강제 온보딩 시트의 **content**. public은 `OnboardingSheet(onDismiss)` 하나뿐이다.
- 시트 껍데기(게이트 판정·Hidden 재표시 래치·제스처 차단)는 이 모듈이 아니라 **`app`(`MainActivity`) 소유**다 — 이 모듈은 안의 대화만 그린다.

## 흐름

| 단계 | 동작 |
|---|---|
| 시작 | `OnboardingViewModel.init`이 시드(인사+첫 질문, `GreetingHistory`)를 State에 얹고, `onboarding_chat_entered` 계측과 `setOnboardingChatDone()`을 **fire-and-forget**으로 쏜다. 완주가 아니라 **진입 시점**에 쓰는 이유: prefs 기록 실패가 대화를 막아선 안 되고, 완료를 AI 성공에 걸면 호출이 계속 실패할 때 dismiss 불가 시트를 빠져나갈 길이 없다. |
| 선택지 3개 | 첫 질문 아래 고정 패널(`SplitOptionsPanel`, `ONBOARDING_PICKS` = 방 청소하기·밀린 메일 답장하기·여행 계획 세우기)이 뜬다. 노출 조건 `picksVisible`(응답 대기 아님 ∧ 사용자 발화 없음)은 State에서 파생돼 프로세스 데스 복원 뒤에도 유지된다. 고르면 일반 입력과 같은 경로(`splitRequestText(pick)`)로 전송된다. |
| AI 고지 | 선택지가 떠 있는 동안은 숨긴다(같은 자리를 다툰다). 선택지가 사라진 뒤(고르거나 직접 보낸 뒤) 뜨고, **뜬 뒤의 첫 입력**에 사라진다 — 고른 탭이 막 뜬 고지를 지우지 않게 관찰을 고지가 보일 때만 켠다. 프로세스 수명당 1회(`aiDisclosureConsumed`). 서버 선택지 패널이 함께 뜨면 패널이 고지 한 줄을 비켜 준다. |
| 전송 | `onSendTurn`이 `send()`를 부르고, 실패하면 **1회 재시도**(`ONBOARDING_TURN_RETRIES`)한다. trace(`chat:turn`)와 `chat_ai_failed`는 재시도를 통틀어 **최종 1회**다 — 뜻이 "요청 1건"이 아니라 "이 턴이 실패했다"이기 때문. 요청에 할 일 목록은 싣지 않는다(`tasks`는 빈 목록) — 첫 실행이라 오늘 할 일이 없고, 시트가 홈을 덮어 응답 대기 중 사용자가 할 일을 고칠 수도 없다. |
| 턴 표시 | 서버 턴 3종(`ChatTurn.Chat`/`Tasks`/`Unknown`)을 결과 버블로 얹는다. `Tasks`는 `DUMPED`면 `DumpCard`, `SPLIT`이면 `SplitCard`를 함께 얹는다. |
| 카드 저장 | 체크·저장만 있다 — **수정 시트도 [더 쪼개기]도 없다**(온보딩 매트릭스에서 제외된 표면). `SaveDumpCard`/`SaveSplitCard`가 카드 자신의 `sessionId`(카드를 만든 턴의 서버 세션)로 `applyTurn`을 부른다 — 그 뒤 세션이 만료돼도 저장은 이 값을 쓴다. |
| 완주 | 카드 저장이 완주 버블(`Done`)을 history에 append한다. `done`은 그 버블의 **id**가 history에 있는가로 **파생**(별도 플래그 없음, 값 전체를 비교하지 않는다). 저장 후 AI 턴을 더 보내지 않는다 — 작별 인사 뒤에 답이 붙으면 완주 문구가 파묻힌다. |
| 실패/CTA | `stuck`은 턴 스코프(다음 `TurnSent`가 끈다). `homeCtaVisible = done \|\| stuck`, `inputEnabled = !done` — **둘을 하나로 합치지 않는다**: 합치면 AI 실패가 입력까지 잠가 아직 아무것도 저장 못 한 사용자가 빈손으로 밀려난다. 실패했을 땐 나가는 문만 열고 입력은 살려 둔다. |
| 신고 | 👍/👎 행은 카드 아래에만 붙고, 키는 바로 앞 결과 버블의 턴 id다. 👎가 `ReportTargetUiState(turnId, 카드)`로 시트를 열고, 제출하면 그 카드 내용만(`reportText()`, `OnboardingViewModel` private) `sessionText`로 싣는다 — 대화 전체는 보내지 않는다(chat과 같다). |

- `OnboardingSheet`가 `viewModelKey`를 **`rememberSaveable { UUID.randomUUID() }`로 발급**한다(기본 owner/기본 키가 아니라). 기본 키를 쓰면 같은 Activity에서 게이트가 온보딩을 다시 띄울 때 끝난 대화의 ViewModel이 재사용돼 `init`(시드·진입 계측·완료 플래그)이 다시 돌지 않는다 — 표시마다 새 키, 구성 변경(회전 등)에는 `rememberSaveable`이 같은 키를 지킨다.

## 서버 세션
- `OnboardingRepositoryImpl`이 세션 id를 **메모리 필드**(`currentSessionId`, `@Singleton`)로 소유한다. 없으면 `createSession()`으로 연다.
- **404**(세션 만료)면 세션을 버리고(`currentSessionId = null`) 새 세션을 열어 **같은 요청을 1회 재전송**한다(`sendInSession(recoverExpiry = false)`) — 두 번째 404는 복구하지 않고 그대로 반환한다.
- 이 복구는 `OnboardingViewModel`의 **재시도 1회 예산과 별개**다(서로 다른 계층, 각자 최대 1회). 복구에 성공한 턴은 `chat_ai_failed`를 남기지 않는다 — 실패로 관측되는 지점(`callAi`의 잔여 실패 분기·ViewModel의 `ChatOutcome.Failure` 분기) 자체를 타지 않기 때문이다.

## 보관하지 않는 것
- 전사는 `OnboardingViewModel` **메모리**(`State.history`)뿐이다 — Room도 `SavedStateHandle`도 없다(Room의 시트 재복원 가치가 낮고 온보딩 시트가 dismiss 불가라 프로세스 데스 자체가 드물다는 판단, 이관 스펙 결정 3). 그래서:
  - **고정 표시 문구**(인사·질문·완주·모름 안내)는 리소스(`R.string.*`, `uiText`)로 남겨도 안전하다 — 직렬화되지 않으므로.
  - **서버로 보내는 문자열**(`ONBOARDING_PICKS`·`splitRequestText()`의 접미)만 `contract/constants/PresetMessages.kt`의 코드 상수다 — 화면 라벨이 곧 페이로드라 리소스면 기기 언어가 요청 문구를 바꾼다.

## chat과의 관계
**`feature ↛ feature`라 턴·신고 service/DTO/매퍼·`applyTurn` 반영 로직을 `feature:chat`에서 복제해 이 모듈이 전부 소유한다.** import 관계는 없다. 단 `applyTurn`에는 보낸 목록 기준선이 없다 — 받은 값을 그대로 쓰고 활성이 아닌 기존 행(과 그 하위)만 건너뛴다.

> ⚠️ **서버 계약(DTO 필드·wire 키·에러 분류)이 바뀌면 `feature:chat`과 이 모듈을 함께 고쳐야 한다.** 자동으로 맞춰주는 공유 코드가 없다.

`data/remote/` 파일명·클래스명(`ChatSessionService`·`ReportService`·`ChatTurnRequest`/`ChatTurnResponse`·`CreateSessionResponse`·`TaskDto`/`SubtaskDto`·`ChatDtoMappers.kt`)을 chat과 **글자 단위로 같게** 둔 이유는 두 구현이 같은 wire 계약의 복제본임을 diff 한 번으로 대조 가능하게 하기 위해서다.

## 계측
- 이벤트 이름·파라미터 키·wire 값이 `feature:chat`의 `ChatAnalytics.kt`와 **글자 단위로 같아야** 하는 공유 계약이다(iOS·BigQuery가 두 소스를 하나로 합친다). 이 모듈의 모든 이벤트는 `onboarding = true`를 싣는다(chat은 같은 키에 `false`).
- 화면 조회명은 `chat_onboarding`(`OnboardingSheet`의 `TrackScreenViewEvent`), TTI trace는 `chat:turn`(`TTI_TURN`) — 둘 다 chat과 같은 이름을 그대로 쓴다.
- 단일 출처는 `presentation/OnboardingAnalytics.kt` — 도메인 값은 `.name`이 아니라 선언된 값만 싣는다(심볼 리네임이 리포트 값을 조용히 바꾸지 않게). `chat_ai_failed.status`는 `HttpResponseStatus.msg`(응답 없음=`offline`, 할당량 소진 429=`quota_exceeded`), `card_type`·`source`는 둘 다 `CardType.wire`(`dump`·`split` 상수)로 `feature:chat`과 같다.

## 여기 두는 것
- `OnboardingSheet.kt` — public 진입점. 시트 자체 `SnackbarHostState` 소유(chat과 같은 이유 — 시트가 자체 window라 app Scaffold의 스낵바가 뒤에 그려진다).
- `presentation/` — `OnboardingViewModel` · `OnboardingScreen`(AI 고지·시트 높이 동결·리스트 조립) · `contract/OnboardingContract`(State/Intent/Event/SideEffect) · `contract/state/`(`MessageUiState` + 턴 결과 버블 `resultBubble`·카드 생성 `dumpCard`/`splitCard` · `ReportTargetUiState`) · `contract/constants/PresetMessages.kt`(고정 발화 `Greeting`·`Ask`·`Done` — id·리소스 문구 묶음 값 — 와 서버 전송 문구) · `OnboardingAnalytics.kt` · `component/`(`OnboardingTranscript`·`OnboardingCards`·`OnboardingBottomBar`). 카드는 저장되지 않아 chat의 `TaskUiState` 같은 사본 타입 없이 도메인 `Task`를 그대로 든다.
- `domain/` — `model/`(`ChatTurn`·`Task`·`Subtask`·`ChatOutcome`·`ReportType`·`TaskStatus`·`SessionTurn` 등, 전부 이 피처 소유 복제본) · `repository/`(인터페이스 `OnboardingRepository`·`ReportRepository`).
- `data/repository/` — `OnboardingRepositoryImpl`(세션 메모리 소유·404 복구·`applyTurn`) · `ReportRepositoryImpl`.
- `data/remote/` — `service/`(`ChatSessionService`·`ReportService`) · `dto/`(요청/응답 DTO + `ChatDtoMappers`) · `datasource/`(`ChatRemoteDataSource`·`ReportRemoteDataSource`, service 호출 + `checkResponse` 언랩).
- `data/mapper/TaskMapper.kt` — `TaskStatus` ↔ 소문자 저장 표현 ACL(명시 `when`).
- `data/di/` — `OnboardingServiceModule`(공유 `Retrofit`로 service 생성) · `OnboardingRepositoryModule`(`@Binds`).
- `src/main/res/values/strings.xml` — `onboarding_` 접두 키만.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- feature convention이 주입: `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` + Hilt.
- 명시 선언: **`core:database`**(`TaskDao` 직접 소비 — `applyTurn` 반영) · **`core:network`**(`retrofit-core`·`kotlinx-serialization-json` 직접 선언, 자기 Retrofit service 소유) · **`core:datastore`**(`UserPreferencesDataSource.setOnboardingChatDone()` **쓰기 전용** — 그 값을 읽어 게이트를 판정하는 쪽은 `app`이다).
- 금지: 다른 `feature:*` 의존(`feature:chat` import 0건). `app`에 의존하지 않는다.
- 소비처: `:app`의 `MainActivity`가 강제 온보딩 시트의 `sheetState`·재표시 래치·제스처 차단을 조립하고 그 content로 `OnboardingSheet(onDismiss)`를 호출한다.

## 테스트
- **`data/repository/` 테스트만 있다** — `presentation/`(ViewModel·Screen) 테스트와 매퍼(`ChatDtoMappers`·`TaskMapper`) 테스트는 두지 않는다(chat과 같은 사용자 결정).
- `OnboardingRepositoryImplTest` — `callAi` 재시도/잔여 실패 분류, 429 quota 판정, **404 세션 복구**(첫 404는 새 세션으로 같은 턴 재전송, 두 번째 404는 그대로 반환, 복구 실패 시 그 실패 반환), 요청의 빈 `tasks`, `applyTurn` 반영(새 행 필드·활성 아닌 행과 그 하위 건너뜀·기존 활성 행 덮어쓰기·하위 단계 sort order와 기존 소요 시간/알림 유지)을 덮는다.
- `ReportRepositoryImplTest` — 신고 payload 길이 제한, `ReportType` wire 매핑, 성공/실패/취소 분기.

## 관련 모듈
- `:core:database` — `TaskDao`(오늘 활성 할 일 SSOT). `:core:network` — 공유 `Retrofit`·`checkResponse`·에러 타입. `:core:datastore` — `onboardingChatDone` 쓰기 대상(`UserPreferencesDataSource`). `:feature:chat` — 코드 공유 없음, wire 계약만 공유(위 "chat과의 관계" 경고 참조). `:app` — 강제 시트 껍데기 소유자이자 유일한 호출자.
