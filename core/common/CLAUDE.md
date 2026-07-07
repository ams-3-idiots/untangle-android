# :core:common — 경량 MVI base + 공유 유틸 (UI·데이터 없음)

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 피처 ViewModel이 상속하는 **자체 MVI base**(DPlay-Android 패턴 이식, 외부 MVI 라이브러리 없음)를 제공한다.
- Result 래퍼·Dispatcher 제공자·공용 확장 등 UI/데이터에 독립적인 경량 유틸의 자리.
- 피처가 상속하는 **공개 시그니처이므로 안정성 최우선** — 시그니처 변경은 신중히.

## 여기 두는 것
- `base/BaseContract`(sealed interface): 마커 `State` / `Intent` / `ReducerEvent` / `SideEffect`. 피처가 이 넷을 화면당 단일 `XxxContract`(파일 1개, nested `State`/`Intent`/`Event`/`SideEffect`)로 통합해 구현. (TEA-246, `ReducerEvent`는 #71 도입)
- `base/BaseViewModel<STATE, INTENT, EVENT, SIDE_EFFECT>(initialState)`:
  - 노출: `uiState: StateFlow<STATE>`, `sideEffect: Flow<SIDE_EFFECT>`(receiveAsFlow, 정확히 1회 소비).
  - 추상: `handleIntent(intent)` — 화면의 단일 진입점(인텐트를 `dispatch`/`setSideEffect`로 라우팅); `reduce(state, event): STATE` — **상태 전이의 유일한 선언 장소**(순수 함수, 부수효과 금지).
  - protected: `currentState`, `dispatch(event)`(상태 변이의 **유일한 경로** = `_uiState.update { reduce(it, event) }`), `setSideEffect(effect)`.
  - **`updateState` 삭제(#71)** — collector·코루틴 곳곳에서 `uiState`를 직접 update 하지 않고, 전이를 유발하는 사실(`Event`)을 `dispatch` 한다. 상태 전이는 `reduce` 한 곳에 모인다.
  - base엔 `@Inject`/`@HiltViewModel` 없음 → 피처가 서브클래스에 직접 단다.

## 여기 두지 않는 것
- Compose/테마/컴포넌트 → `core:designsystem`·`core:ui`.
- 데이터 접근·DB·네트워크 → 피처 `data`(Repository)/`core:database`/`core:network`.
- 특정 화면 전용 상태/인텐트 → 그 피처의 `presentation/` 패키지.

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: **없음** — 내부 core 의존 0, 이제 leaf 모듈이다(#23, `core:model` 제거). 그 외 core 의존 금지.
- 외부: `kotlinx.coroutines.android`, `androidx.lifecycle.viewmodel`(ViewModel + viewModelScope).
- 금지: `:core:designsystem`/`:core:ui`/`:core:navigation`/data 계층, 모든 `:feature:*`·`:app`.

## 관례
- 플러그인: `untangle.android.library` (namespace `com.untangle.core.common`).
- MVI base는 공개 API — 하위 호환 유지. 유틸은 필요 최소로, 표면적 작게.

## 관련 모듈
- 내부 의존 없음(leaf) — 도메인 타입은 각 피처 `domain/`이 소유(#23, `core:model` 제거).
- `:feature:todo/chat` — BaseViewModel/BaseContract를 상속·구현하는 소비자.
