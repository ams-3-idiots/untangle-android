# :feature:onboarding — 첫 실행 강제 온보딩 챗 vertical slice

> 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈 고유 제약이다.

## 역할과 표면 경계
- 첫 실행 강제 온보딩 시트의 **content**만 그린다. public은 `OnboardingSheet(onDismiss)` 하나뿐이다.
- 시트 껍데기(게이트 판정·Hidden 재표시 래치·제스처 차단)는 이 모듈이 아니라 **`app`(`MainActivity`) 소유**다.
- 카드는 체크·저장까지다 — **수정 시트도 [더 쪼개기]도 없다**(온보딩 매트릭스에서 제외된 표면).
- 화면 국소 제약(고지 노출 순서·시트 높이 동결·`viewModelKey` 발급·스크롤 앵커)의 근거는 그 자리 KDoc에 있다.

## 보관하지 않는다
- 전사는 `OnboardingViewModel` 메모리(`State.history`)뿐이다 — Room도 `SavedStateHandle`도 없다(시트가 dismiss 불가라 프로세스 데스가 드물고 재복원 가치가 낮다는 판단).
- 그래서 **고정 표시 문구는 리소스**(`R.string.*`)로 안전하다(직렬화되지 않으므로). **서버로 보내는 문자열**(`ONBOARDING_PICKS`·`splitRequestText()`)만 `contract/constants/PresetMessages.kt`의 코드 상수다 — 화면 라벨이 곧 페이로드라 리소스면 기기 언어가 요청 문구를 바꾼다.

## 재시도 예산은 두 개, 서로 별개다
- ViewModel — 턴 실패 시 1회 재시도(`ONBOARDING_TURN_RETRIES`).
- Repository — 404(세션 만료)면 세션(`currentSessionId`, `@Singleton` 메모리 필드)을 버리고 새로 열어 같은 요청을 1회 재전송한다(`sendInSession(recoverExpiry = false)`).
- **계층이 달라 각자 최대 1회**다. 404에서 복구한 턴은 실패 분기 자체를 타지 않으므로 `chat_ai_failed`를 남기지 않는다.
- 턴 요청에 할 일 목록을 싣지 않는다(`ChatTurnRequest(message, emptyList())`) — 첫 실행이라 오늘 할 일이 없고, 시트가 홈을 덮어 응답 대기 중 고칠 수도 없다.
- 신고는 **바로 그 카드 내용만**(`reportText()`) `sessionText`로 싣는다 — 대화 전체는 보내지 않는다(chat과 같다). 신고 요청과 피드백 계측은 대상의 수신 당시 `sessionId`·`turnIndex`를 사용한다. 404 복구 시 수신 메타데이터는 성공한 재요청의 세션을 사용한다.

## chat과의 관계 — 코드 공유 없는 복제본
**`feature ↛ feature`라 턴·신고 service/DTO/매퍼·`applyTurn` 반영 로직을 `feature:chat`에서 복제해 이 모듈이 전부 소유한다.** import 관계는 없다.

> ⚠️ **서버 계약(DTO 필드·wire 키·에러 분류)이 바뀌면 `feature:chat`과 이 모듈을 함께 고쳐야 한다.** 자동으로 맞춰 주는 공유 코드가 없다.

- `data/remote/`의 파일명·클래스명을 chat과 **글자 단위로 같게** 둔다 — 두 복제본을 diff 한 번으로 대조하기 위해서다.
- 단 이 모듈의 `applyTurn`에는 보낸 목록 기준선이 없다 — 받은 값을 그대로 쓰고 활성이 아닌 기존 행(과 그 하위)은 건너뛴다. 신규 쓰기는 `TaskDao.insertIfAbsent`의 성공으로 판정하고 soft-delete 충돌이면 부모와 하위 모두 건너뛴다. 반환은 해당 트랜잭션에서 실제로 삽입한 행의 메타데이터뿐이다.

## 계측
- 이벤트 이름·파라미터 키·wire 값이 chat의 `ChatAnalytics.kt`와 **글자 단위로 같아야** 하는 공유 계약이다(iOS·BigQuery가 두 소스를 하나로 합친다). 공유 챗 이벤트는 `onboarding = true`를 싣는다(chat은 같은 키에 `false`).
- 화면 조회명 `chat_onboarding`, TTI trace `chat:turn`(`TTI_TURN`) — 둘 다 chat과 같은 이름을 그대로 쓴다.
- 단일 출처는 `presentation/OnboardingAnalytics.kt` — 도메인 값은 `.name`이 아니라 선언된 wire 상수만 싣는다(심볼 리네임이 리포트 값을 조용히 바꾸지 않게). 응답 `type`은 `ChatResponseType`의 명시 wire 값이다. `question`은 미지원 화면 처리를 유지하면서 받은 유형만 보존하고, `task_count`는 매핑된 최상위 항목 수다.
- `turn_index`는 **온보딩 ViewModel 수명의 전송 시도 번호(1부터)**다. 최종 실패도 번호를 소비하고 내부 재시도·404 세션 복구는 같은 번호를 유지한다. 서버가 저장한 턴 ordinal이나 서버 세션별 순번으로 해석하지 않는다.
- `onboarding_pick`은 첫 유효 전송에 한 번 기록한다. `OnboardingPick`의 실제 탭이 `room`·`mail`·`trip`을 결정하며 직접 입력은 문구가 같아도 `custom`이다. `text_length`는 선택지 제목 또는 직접 입력의 길이이며 요청에 붙이는 접미사는 제외한다. 원문은 보내지 않는다.
- `chat_report_submitted`는 서버 접수 성공 후에만 기록한다. `task_created`는 카드 저장·턴 자동 반영의 `applyTurn`이 반환한 `CreatedTask`만 기록해 새 쪼개기 부모도 포함한다. `memo_length`·예상 시간·부모 id는 실제 삽입 값이며 원문은 보내지 않는다. 신규 하위 단계의 메모 null은 확인된 값이므로 길이는 0이다. 불명 outcome의 자동 반영은 `source`를 생략한다.
- 시트 드래그는 app의 `sheetGesturesEnabled = false`로 차단되므로 이 피처에는 `onboarding_sheet_dismiss_attempted`를 보낼 실제 감지 지점이 없다. 닫기 시도 분석은 Clarity 리플레이를 사용한다.

## 여기 두는 것

| 자리 | 내용 |
|---|---|
| `OnboardingSheet.kt` | public 진입점. 시트 자체 `SnackbarHostState`를 소유한다 — 시트가 자체 window라 app Scaffold의 스낵바는 뒤에 그려진다. |
| `presentation/` | ViewModel · Screen · `contract/`(State/Intent/Event/SideEffect · `state/` · `constants/PresetMessages.kt`) · `OnboardingAnalytics.kt` · `component/`. 카드가 저장되지 않으므로 chat의 `TaskUiState` 같은 사본 타입 없이 도메인 `Task`를 그대로 든다. |
| `domain/` | `model/` · `repository/` 인터페이스 — 전부 이 피처 소유 복제본. |
| `data/` | `repository/`(구현) · `remote/`{`service`·`dto`·`datasource`} · `mapper/TaskMapper.kt`(`TaskStatus` ↔ 소문자 저장 표현 ACL) · `di/`. |
| `src/main/res/values/strings.xml` | `onboarding_` 접두 키만. |

## 의존성

- feature convention이 주입: `core:common`·`core:designsystem`·`core:ui`·`core:navigation`·`core:analytics` + Hilt.
- 명시 선언: **`core:database`**(`TaskDao` 직접 소비 — `applyTurn` 반영) · **`core:network`**(+`retrofit-core`·`kotlinx-serialization-json`, 자기 Retrofit service 소유) · **`core:datastore`**(`setOnboardingChatDone()` **쓰기 전용** — 그 값을 읽어 게이트를 판정하는 쪽은 `app`이다).
- 금지: 다른 `feature:*` 의존(`feature:chat` import 0건). `app`에도 의존하지 않는다.
- 소비처: `:app`의 `MainActivity`가 강제 시트 껍데기를 조립하고 그 content로 `OnboardingSheet(onDismiss)`를 부르는 **유일한 호출자**다.

## 테스트
- **`data/repository/` 테스트만 둔다** — `presentation/`(ViewModel·Screen) 테스트와 매퍼(`ChatDtoMappers`·`TaskMapper`) 테스트는 두지 않는다(chat과 같은 사용자 결정).
- `OnboardingRepositoryImplTest`(404 세션 복구 · 재시도/실패 분류 · `applyTurn` 반영) · `ReportRepositoryImplTest`.
