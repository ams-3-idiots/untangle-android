# :core:common — 경량 MVI base + 최소 공유 도메인 enum + 공유 유틸 (UI·데이터 없음)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 피처 ViewModel이 상속하는 **자체 MVI base**(DPlay-Android 패턴 이식, 외부 MVI 라이브러리 없음)를 제공한다.
- **최소 공유 도메인 enum**(`model/Importance`·`model/TaskStatus`, compose-free) — 2피처(todo·chat) + core:ui(배지/색)에 걸쳐 쓰이는 순수 값 enum의 자리(#110, §"공유 도메인 enum" 참조).
- **공유 시각 유틸**(`time/`) — DB `tasks` 시각 컬럼용 표준 UTC ISO-8601 포맷 유틸(`utcNowIsoMillis`, #108) + 앱의 하루 경계(새벽 4시) 정의(`LogicalDay`, #141).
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
- `model/Importance`(`@StringRes val labelRes: Int` — 라벨은 `res/values/strings.xml`의 `common_importance_*`)·`model/TaskStatus`(ACTIVE/DONE/ARCHIVED): **피처 공유 도메인 enum**(#110). compose-free(Color 의존 없음) — 색 매핑은 도메인을 볼 수 있는 `core:ui`의 `UntangleColors.priority(Importance)` 확장이, DB 정수/문자열 ↔ enum 변환(ACL)은 각 피처 `data/mapper`가 소유한다(enum 자체는 색·저장 표현을 모른다).
- `time/utcNowIsoMillis()`(+private `TIMESTAMP_FORMAT`): DB `tasks` 시각 컬럼용 표준 UTC ISO-8601 밀리초 포맷(`yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`, 사전순=시간순, 스키마 v5 시각 포맷 핀). todo·chat Repository·seed 콜백이 이 함수 하나를 공유한다(#108).
- `time/LogicalDay.kt`: **하루 경계 = 새벽 4시**(#141). `DAY_START_HOUR`(=4) · `logicalToday(clock = Clock.systemDefaultZone()): LocalDate`(04:00 이전이면 전날) · `logicalTodayKey(clock = …): String`(`'YYYY-MM-DD'`, `ISO_LOCAL_DATE`). `utcNowIsoMillis`(UTC 스탬프)와 달리 **로컬 벽시계** 축 — DB `tasks`의 `planned_for`/`due_date`와 같은 축이다. `Clock` 기본 인자는 유닛 테스트가 03:59/04:00 경계를 고정하기 위한 seam(`Clock.fixed`). 소비: feature:todo(홈 "오늘 배정분" 필터·Revisit 판정·되돌리기 재배정)·feature:chat(담기 `planned_for` 스탬프·AI 컨텍스트 오늘 축), 배정 값 세팅은 각 피처 Repository.

- `legal/LegalLinks.kt`: `TERMS_OF_SERVICE_URL`·`PRIVACY_POLICY_URL`·`CONTACT_URL`(카카오톡 오픈채팅). 소비 표면이 둘(feature:login 동의 고지 · feature:settings 문서 행)이라 한쪽만 교체되는 사고를 막으려고 여기 모았다(#170). **값은 양 플랫폼 공용**이고 스토어 콘솔(Play "개인정보처리방침" / ASC "Privacy Policy URL")에도 같은 URL이 들어가므로, 교체 시 두 저장소 + 두 콘솔을 함께 맞춘다. Notion 워크스페이스 링크가 아니라 공개 사이트 도메인(`*.notion.site`)을 쓰는 근거는 파일 KDoc에.

## 여기 두지 않는 것
- Compose/테마/컴포넌트 → `core:designsystem`·`core:ui`. **공유 enum도 compose 의존을 두지 않는다** — 색 매핑은 `core:ui`.
- 데이터 접근·DB·네트워크 → 피처 `data`(Repository)/`core:database`/`core:network`.
- **임의 도메인 타입은 여전히 피처 소유**(#23·#92) — core:common의 공유 도메인은 순수하고 안정적인 값 enum(`Importance`/`TaskStatus`)에 한정된 **좁은 예외**다. 나머지 도메인 값 타입은 각 피처 `domain/model/`에.
- 특정 화면 전용 상태/인텐트 → 그 피처의 `presentation/` 패키지.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음** — 내부 core 의존 0, 이제 leaf 모듈이다(#23, `core:model` 제거). 그 외 core 의존 금지.
- 외부: `kotlinx.coroutines.android`, `androidx.lifecycle.viewmodel`(ViewModel + viewModelScope), `androidx.annotation`(`@StringRes`).
- 금지: `:core:designsystem`/`:core:ui`/`:core:navigation`/data 계층, 모든 `:feature:*`·`:app`.

## 관례
- 플러그인: `untangle.android.library` (namespace `com.untangle.core.common`).
- MVI base·공유 enum·시각 유틸은 공개 API — 하위 호환 유지. 유틸은 필요 최소로, 표면적 작게.
- 공유 enum은 **compose-free**(색·저장 표현 미포함) + **순수 값**만 — 로직·의존이 붙으면 승격 재검토.
- 이 모듈의 문구 리소스 키는 `common_` 접두사(#229) — 리소스는 모듈 경계 없이 하나로 병합되므로 접두사가 충돌 방지선이다.

## 역할 확장 근거 (#110/#108)
- **#23/#92 개정:** "공통 도메인 버킷 없음 / 도메인=피처 소유"가 원칙이되(§module-dependency-contract §1.5), 순수하고 안정적인 값 enum(`Importance`/`TaskStatus`)이 todo·chat + core:ui에 걸쳐 쓰여 각 피처가 중복 정의 + `ImportanceBridge`로 서로 변환하던 것을 폐기하고 core:common 단일 타입으로 합쳤다. core:common 역할이 **"순수 인프라"→"인프라 + 최소 공유 도메인 enum"**으로 확장. `:feature:<name>:common:domain` 스코프 서브모듈보다 가벼운 형태(이미 전 모듈이 의존하는 leaf에 얹음).
- **#92의 피처-소유 timestamp 개정:** todo·chat Repository와 seed 콜백이 각자 복사하던 `utcNowIsoMillis` 구현을 core:common `time/`으로 합쳤다.
- **매트릭스·방향 불변** — core:common은 이미 전 모듈이 의존하는 leaf라 새 화살표가 없다(§rule revision only).

## 관련 모듈
- 내부 의존 없음(leaf) — 임의 도메인 타입은 각 피처 `domain/`이 소유(#23, `core:model` 제거). 공유 enum은 좁은 예외(#110).
- `:core:ui` — `UntangleColors.priority(Importance)` 확장으로 공유 enum ↔ 색을 매핑(compose 의존은 여기).
- `:feature:todo/chat` — BaseViewModel/BaseContract 상속 + `Importance`/`TaskStatus`/`utcNowIsoMillis` 소비자.
