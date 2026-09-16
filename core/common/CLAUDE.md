# :core:common — 경량 MVI base + 공유 유틸 (UI·데이터·도메인 없음)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 피처 ViewModel이 상속하는 **자체 MVI base**(DPlay-Android 패턴 이식, 외부 MVI 라이브러리 없음)를 제공한다.
- **순수 인프라 leaf** — 도메인 타입은 하나도 두지 않는다(§"여기 두지 않는 것").
- **공유 시각 유틸**(`time/`) — DB `tasks` 시각 컬럼용 표준 UTC ISO-8601 포맷 유틸(`utcNowIsoMillis`·`Instant.toUtcIsoMillis`, #108·#312) + 앱의 하루 경계(새벽 4시) 정의(`LogicalDay`, #141) + 누적 집중 초의 표시 단위 환산(`FocusedTime`, #408).
- **앱 밖 링크 상수**(`legal/LegalLinks`, #170) — 이용약관·개인정보 처리방침·문의 채널 URL의 단일 출처.
- **문구 seam**(`ui/UiText`, #229) — ViewModel·Repository가 사용자향 문구를 `String`으로 완성하지 않고 리소스 참조로 실어 보내는 자리. 해석(`getString`)은 core:ui.
- Result 래퍼·Dispatcher 제공자·공용 확장 등 UI/데이터에 독립적인 경량 유틸의 자리.
- 피처가 상속·import하는 **공개 시그니처이므로 안정성 최우선** — 시그니처 변경은 신중히.

## 여기 두는 것
- `base/BaseContract`(sealed interface): 마커 `State` / `Intent` / `ReducerEvent` / `SideEffect`. 피처가 이 넷을 화면당 단일 `XxxContract`(파일 1개, nested `State`/`Intent`/`Event`/`SideEffect`)로 통합해 구현. (TEA-246, `ReducerEvent`는 #71 도입)
- `base/BaseViewModel<STATE, INTENT, EVENT, SIDE_EFFECT>(initialState)`:
  - 노출: `uiState: StateFlow<STATE>`, `sideEffect: Flow<SIDE_EFFECT>`(receiveAsFlow, 정확히 1회 소비).
  - 추상: `handleIntent(intent)` — 화면의 단일 진입점(인텐트를 `dispatch`/`setSideEffect`로 라우팅); `reduce(state, event): STATE` — **상태 전이의 유일한 선언 장소**(순수 함수, 부수효과 금지).
  - protected: `currentState`, `dispatch(event)`(상태 변이의 **유일한 경로** = `_uiState.update { reduce(it, event) }`), `setSideEffect(effect)`.
  - **`updateState` 삭제(#71)** — collector·코루틴 곳곳에서 `uiState`를 직접 update 하지 않고, 전이를 유발하는 사실(`Event`)을 `dispatch` 한다. 상태 전이는 `reduce` 한 곳에 모인다.
  - base엔 `@Inject`/`@HiltViewModel` 없음 → 피처가 서브클래스에 직접 단다.
- `ui/UiText.kt`: 사용자향 문구를 **해석하지 않은 채** 화면까지 실어 나르는 seam(#229) — `Res(@StringRes id, args: List<Any>)` / `Raw(value)` + `uiText(id, vararg args)` 팩토리. 이 모듈은 compose-free라 `getString`을 하지 않는다: 해석은 core:ui `UiText.asString()`. 인자를 배열이 아닌 `List`로 담는 이유는 **동등성**(피처 테스트가 `ShowMessage(uiText(id, arg))` 비교로 문구를 못박는다). `Raw`는 서버가 내려준 문장(RFC7807 `detail`)처럼 리소스가 없는 값 전용. ⚠️ 라이브러리 모듈의 JVM 유닛 테스트는 **값이 비어 있는 스텁 `R.jar`**를 타서 모든 `R.string.*`이 `0`이다 — 서로 다른 문구가 동등해 보이므로, 유닛 테스트에서 "어떤 문구인지"를 리소스 id로 구분하는 단언은 vacuous하다.
- `result/runCatchingCancellable(block)`(#215): suspend 호출을 감쌀 때 표준 `runCatching` 대신 쓴다. `runCatching`은 `CancellationException`까지 `Result.failure`로 접어, 취소된 스코프에서 실패 경로가 계속 돌아 화면을 떠난 사실이 크래시 리포트·실패 지표로 기록되는 회귀(35곳/17파일)를 낳았다. non-suspend 호출(JSON 파싱 등)·`NonCancellable` 블록 안은 삼킬 취소가 없어 대상이 아니다.
- `time/utcNowIsoMillis()`·`time/Instant.toUtcIsoMillis()`(+private `TIMESTAMP_FORMAT`): DB `tasks` 시각 컬럼용 표준 UTC ISO-8601 밀리초 포맷(`yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`, 사전순=시간순, 스키마 v5 시각 포맷 핀). todo·chat Repository·seed 콜백이 이 함수 하나를 공유한다(#108). 이미 손에 든 `Instant`를 찍을 때는 확장 쪽을 쓴다(`utcNowIsoMillis()`가 그 위에 선다) — feature:todo의 알림 시각 쓰기가 그 경로다(#312).
- `time/LogicalDay.kt`: **하루 경계 = 새벽 4시**(#141). `DAY_START_HOUR`(=4) · `logicalToday(clock = Clock.systemDefaultZone()): LocalDate`(04:00 이전이면 전날) · `logicalTodayKey(clock = …): String`(`'YYYY-MM-DD'`, `ISO_LOCAL_DATE`) · `LocalTime.atLogicalToday(clock = …): Instant`(벽시계 알림 시각에 논리적 오늘 날짜를 붙인다 — 04:00 이전 시각은 달력상 다음 날) · `Instant.toWallClockTime(zone = ZoneId.systemDefault()): LocalTime`(역변환). `utcNowIsoMillis`(UTC 스탬프)와 달리 **로컬 벽시계** 축 — DB `tasks`의 `planned_for`/`due_date`와 같은 축이다. `Clock` 기본 인자는 유닛 테스트가 03:59/04:00 경계를 고정하기 위한 seam(`Clock.fixed`). 소비: feature:todo `data/repository/`(홈 "오늘 배정분" 필터·Revisit 판정·되돌리기 재배정·알림 시각 저장)·feature:todo `presentation/`(알림 칩·수정 시트의 알림 시각 표기)·feature:chat `data/repository/`(담기 `planned_for` 스탬프·AI 컨텍스트 오늘 축)·feature:chat `presentation/`(할 일 편집 시트의 알림 시각 파싱·저장)·feature:notification(알림 본문의 시각 표기) — **피처 `domain/`은 이 유틸을 의존하지 않는다**(module-dependency-contract §1.7), 배정 값 세팅은 각 피처 Repository.

- `time/FocusedTime.kt`: 누적 집중 초(`tasks.focused_seconds`)를 표시 단위로 쪼개는 `focusedTimeOrNull(seconds): FocusedTime?`(+ `FocusedTime(hours, minutes)`). 나머지 초는 버리고 1분을 못 채운 누적은 `null`이다 — 아직 채우지 않은 1분을 채웠다고 말하지 않고, `null`인 자리에는 배지를 그리지 않는다(#408). 문구 조립은 여기 두지 않는다 — 배지 문구는 소비 모듈의 `strings.xml`이 소유한다(`todo_focus_*`).

- `legal/LegalLinks.kt`: `TERMS_OF_SERVICE_URL`·`PRIVACY_POLICY_URL`·`CONTACT_URL`(카카오톡 오픈채팅). 소비 표면이 둘(feature:login 동의 고지 · feature:settings 문서 행)이라 한쪽만 교체되는 사고를 막으려고 여기 모았다(#170). **값은 양 플랫폼 공용**이고 스토어 콘솔(Play "개인정보처리방침" / ASC "Privacy Policy URL")에도 같은 URL이 들어가므로, 교체 시 두 저장소 + 두 콘솔을 함께 맞춘다. Notion 워크스페이스 링크가 아니라 공개 사이트 도메인(`*.notion.site`)을 쓰는 근거는 파일 KDoc에.

- `device/DEVICE_INFO`(public `val`) — 서버가 세션에 붙이는 기기 설명(`Android <release> / <model>`). 실 로그인과 debug `test-login`이 **같은 문자열**을 보내야 서버 세션 목록에서 한 기기로 읽힌다(두 벌로 두면 포맷이 갈릴 때 같은 기기가 둘로 보인다). `Build` 값이 런타임에 정해져 `const`가 아니다.

## 여기 두지 않는 것
- Compose/테마/컴포넌트 → `core:designsystem`·`core:ui`.
- 데이터 접근·DB·네트워크 → 피처 `data`(Repository)/`core:database`/`core:network`.
- **도메인 타입은 예외 없이 피처 소유**(#23·#92, 계약 §1.5) — 값 enum도 마찬가지다. 여러 피처가 같은 뜻의 enum을 쓰더라도 각자 자기 `domain/model/`에 `internal`로 정의한다(중복이 결합보다 싸다는 판단). 정말 공유해야 하는 도메인은 `core`/`common`이 아니라 `:feature:<name>:common:domain` 스코프 서브모듈로.
- 특정 화면 전용 상태/인텐트 → 그 피처의 `presentation/` 패키지.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음** — 내부 core 의존 0, 이제 leaf 모듈이다(#23, `core:model` 제거). 그 외 core 의존 금지.
- 외부: `kotlinx.coroutines.android`, `androidx.lifecycle.viewmodel`(ViewModel + viewModelScope), `androidx.annotation`(`@StringRes`).
- 금지: `:core:designsystem`/`:core:ui`/`:core:navigation`/data 계층, 모든 `:feature:*`·`:app`.

## 관례
- 플러그인: `untangle.android.library` (namespace `com.untangle.core.common`).
- MVI base·시각 유틸·`UiText`는 공개 API — 하위 호환 유지. 유틸은 필요 최소로, 표면적 작게.
- **이 모듈은 자기 `res/`를 갖지 않는다** — `UiText.Res`가 나르는 id는 전부 **소유 모듈**(피처·core:ui/designsystem)의 것이고, 이 모듈은 그 id를 해석하지도(compose-free) 정의하지도 않는다.

## 무엇이 여기 올라올 수 있는가 (근거)
- 기준은 **"도메인을 모르는가"** 하나다. 여러 모듈이 쓴다는 사실만으로는 부족하다 — 도메인 타입을 여기 얹으면 전 모듈이 의존하는 leaf가 곧 공통 도메인 버킷이 되어 결합도가 급격히 커지고(§1.5의 원래 우려) "쉬운 선택"을 유도한다. 그래서 값 enum이라도 도메인 어휘를 담으면 피처가 각자 소유하고, 그 중복은 **의도된 비용**이다.
- 올라온 것들의 공통점: `utcNowIsoMillis`/`LogicalDay`(시각 표현·하루 경계 — 저장 포맷과 경계 정의는 어느 피처의 어휘도 아니다) · `LegalLinks`(앱 밖 URL) · `UiText`(문구를 **해석하지 않고** 나르는 seam) · `runCatchingCancellable`(취소를 실패와 구분하는 규율) · `BaseViewModel`/`BaseContract`(MVI 기계). 전부 "무엇에 관한 값"이 아니라 "어떻게 표현·전달하는가"다.
- **매트릭스·방향은 이 모듈에서 바뀌지 않는다** — 이미 전 모듈이 의존하는 leaf라 무엇을 넣고 빼도 새 화살표가 생기지 않는다. 그래서 판단 근거가 그래프가 아니라 위 기준이어야 한다.

## 관련 모듈
- 내부 의존 없음(leaf) — 도메인 타입은 전부 각 피처 `domain/`이 소유(#23, `core:model` 제거).
- `:feature:*` — BaseViewModel/BaseContract 상속 + `utcNowIsoMillis`/`LogicalDay`/`UiText`/`runCatchingCancellable` 소비자. **시각 유틸(`utcNowIsoMillis`/`LogicalDay`)의 소비처는 피처 `data/repository/`(+ presentation의 화면 입력·표시용 변환 `atLogicalToday`/`toWallClockTime`)다 — `domain/`은 소비처가 아니다**(module-dependency-contract §1.7).
- `:core:ui` — `UiText` 해석(`asString()`/`resolve(context)`)이 있는 곳. compose 의존은 전부 그쪽.
