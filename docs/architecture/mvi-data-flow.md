# MVI 데이터 흐름 (Untangle)

Untangle은 외부 MVI 라이브러리(Orbit 등) 없이 **자체 소유하는 경량 MVI base**로 화면을 구현한다.
base 계약은 DPlay-Android의 `BaseContract`/`BaseViewModel` 패턴을 이식한 것으로, `core:common`에 있다. (TEA-234)

- 계약: [`core/common/.../base/BaseContract.kt`](../../core/common/src/main/kotlin/com/untangle/core/common/base/BaseContract.kt)
- base VM: [`core/common/.../base/BaseViewModel.kt`](../../core/common/src/main/kotlin/com/untangle/core/common/base/BaseViewModel.kt)

---

## 1. 3요소 — State · Intent · SideEffect

`sealed interface BaseContract`의 세 마커를 피처가 자기 화면 타입으로 구현하되, **화면당 단일 `XxxContract` 인터페이스**(파일 1개, 예: `TodoContract.kt`)에 nested 타입으로 묶는다 — `XxxContract.State`(data class)·`XxxContract.Intent`(sealed)·`XxxContract.SideEffect`(sealed). 개별 `XxxState`/`XxxIntent`/`XxxSideEffect` 파일은 두지 않는다. ViewModel은 `BaseViewModel<XxxContract.State, XxxContract.Intent, XxxContract.SideEffect>`를 상속한다. (TEA-246)

| 요소 | 계약 | 성격 | 스트림 | 예 |
|------|------|------|--------|-----|
| **State** | `BaseContract.State` | 화면을 그리는 **immutable 스냅샷** (보통 `data class`) | `StateFlow` — 항상 최신값 보유, 재구독 시 즉시 재방출 | `TodoContract.State(isLoading = false)` |
| **Intent** | `BaseContract.Intent` | 사용자/시스템이 유발하는 **단발 입력** (보통 `sealed interface`) | (스트림 아님) `handleIntent`로 진입 | `TodoContract.Intent.NavigateToChat` |
| **SideEffect** | `BaseContract.SideEffect` | **정확히 한 번** 소비되는 일회성 효과 (보통 `sealed interface`) | `Channel` → `receiveAsFlow()` — 단일 수신자에게 1회 | `TodoContract.SideEffect.NavigateToChat(source)` |

> **State vs SideEffect 판단 기준** — 화면을 다시 그리면 반영돼야 하는가? → **State**.
> 네비게이션·토스트·햅틱·다이얼로그 dismiss처럼 *한 번만* 일어나고 재구성 시 재실행되면 안 되는가? → **SideEffect**.
> (`StateFlow`는 최신값을 재방출하므로 일회성 효과를 여기 담으면 회전 등 구성 변경 때 **중복 실행**된다. 그래서 효과는 `Channel`로 분리한다.)

---

## 2. 단방향 데이터 흐름

```mermaid
flowchart LR
    User([사용자]) -->|탭/입력| Screen["Screen<br/>(stateless @Composable)"]
    Screen -->|"onIntent(Intent)"| VM

    subgraph VM["ViewModel : BaseViewModel"]
        HI["handleIntent(intent)"]
        HI -->|"updateState { reduce }"| SF[("_uiState<br/>MutableStateFlow")]
        HI -->|"setSideEffect(effect)"| CH[("_sideEffect<br/>Channel")]
    end

    SF -->|uiState : StateFlow| Collect["collectAsStateWithLifecycle()"]
    Collect -->|state 재구성| Screen

    CH -->|"sideEffect : Flow (1회)"| LE["LaunchedEffect { collect }"]
    LE -->|"콜백(onNavigateToChat 등)"| Entry["entry 함수<br/>(Navigator 확장 함수)"]
```

**핵심 루프:** `사용자 → Intent → handleIntent → (reduce)updateState → uiState → 재구성`.
상태는 순환(단방향)하고, 효과는 루프 밖으로 **한 번** 빠져나간다. 이동 효과는 키가 아니라 의도이고, Route 콜백을 거쳐 feature impl의 entry 함수가 `Navigator`로 옮긴다.

---

## 3. 시퀀스 (Todo 화면 예시)

```mermaid
sequenceDiagram
    autonumber
    participant U as 사용자
    participant S as TodoScreen (stateless)
    participant R as TodoRoute (stateful)
    participant VM as TodoViewModel
    participant E as todoEntry (Navigator)

    Note over R,VM: R이 uiState 구독 · sideEffect collect
    U->>S: "채팅 열기" 클릭
    S->>VM: handleIntent(NavigateToChat)
    VM->>VM: setSideEffect(NavigateToChat(source))
    VM-->>R: sideEffect 방출 (1회)
    R->>E: onNavigateToChat(source, null, false)
    E->>E: navigator.navigateToChat(source, null, false)

    U->>S: 새로고침
    S->>VM: handleIntent(Refresh)
    VM->>VM: updateState { copy(isLoading = false) }
    VM-->>R: uiState 갱신
    R-->>S: state 재구성
```

---

## 4. base API 요약

```kotlin
abstract class BaseViewModel<STATE : BaseContract.State,
                             INTENT : BaseContract.Intent,
                             SIDE_EFFECT : BaseContract.SideEffect>(
    initialState: STATE,
) : ViewModel() {

    val uiState: StateFlow<STATE>          // 화면 구독 (collectAsStateWithLifecycle)
    val sideEffect: Flow<SIDE_EFFECT>      // 일회성 효과 (LaunchedEffect에서 collect)
    protected val currentState: STATE      // reduce 안에서 직전 상태 스냅샷

    abstract fun handleIntent(intent: INTENT)                 // 인텐트 단일 진입점 (피처 구현)
    protected fun updateState(reducer: STATE.() -> STATE)     // 원자적 상태 갱신 (update{})
    protected fun setSideEffect(effect: SIDE_EFFECT)          // 채널로 효과 방출
}
```

| 멤버 | 방향 | 누가 호출/구독 | 비고 |
|------|------|----------------|------|
| `handleIntent` | UI → VM | Screen이 `onIntent`으로 위임 | 공개 abstract. 인텐트별 분기 |
| `updateState` | VM 내부 | `handleIntent` 안에서 | `MutableStateFlow.update {}` — 원자적 reduce |
| `setSideEffect` | VM → UI | `handleIntent` 안에서 | `viewModelScope`에서 `Channel.send` |
| `uiState` | VM → UI | Route/Sheet | `StateFlow`, 최신값 replay |
| `sideEffect` | VM → UI | Route/Sheet | `receiveAsFlow()`, 1회 소비 |
| `currentState` | VM 내부 | reduce 전 참조 | `_uiState.value` 위임 |

---

## 5. UI 계층 배치 — Route(stateful) / Screen(stateless)

피처는 **stateful 진입점 1개**(`Route` 또는 `Sheet`)와 **stateless `Screen`**으로 나뉜다.
진입점만 `public`, 나머지 `presentation/`은 `internal` (vertical slice 규칙).

```
Route/Sheet (public, stateful)          Screen (internal, stateless)
├─ hiltViewModel()                      ├─ 입력: state: State
├─ uiState → collectAsStateWithLifecycle│         onIntent: (Intent) -> Unit
├─ sideEffect → LaunchedEffect{ collect }└─ 순수 렌더 + onIntent 호출만
└─ Screen(state, onIntent = vm::handleIntent)
```

**구독 규칙 (반드시 지킬 것):**
- `uiState` → `collectAsStateWithLifecycle()` — 라이프사이클 인지 구독.
- `sideEffect` → `LaunchedEffect(viewModel) { viewModel.sideEffect.collect { … } }` — 일회성.
- Screen에는 `viewModel`을 넘기지 않는다. `state`와 `onIntent = viewModel::handleIntent`만 넘긴다.

실제 코드 (Todo):

```kotlin
// TodoRoute.kt — stateful 진입점
@Composable
fun TodoRoute(onNavigateToChat: (source: String, itemId: String?, splitIntro: Boolean) -> Unit) {
    val viewModel: TodoViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is TodoContract.SideEffect.NavigateToChat -> onNavigateToChat(effect.source, effect.itemId, effect.splitIntro)
            }
        }
    }
    TodoScreen(state = state, onIntent = viewModel::handleIntent)
}
```

```kotlin
// TodoEntry.kt — Navigator는 feature impl의 entry까지만 내려온다
fun EntryProviderScope<NavKey>.todoEntry(navigator: Navigator) {
    entry<TodoNavKey> { TodoRoute(onNavigateToChat = navigator::navigateToChat) }
}
```

```kotlin
// TodoContract.kt — State/Intent/SideEffect를 단일 interface로 통합 (파일 1개, 개별 파일 없음)
internal interface TodoContract {
    data class State(val isLoading: Boolean = false) : BaseContract.State
    sealed interface Intent : BaseContract.Intent {
        data object Refresh : Intent
        data object NavigateToChat : Intent
    }
    sealed interface SideEffect : BaseContract.SideEffect {
        data class NavigateToChat(val source: String, val itemId: String? = null, val splitIntro: Boolean = false) : SideEffect   // 키가 아니라 의도
    }
}
```

```kotlin
// TodoViewModel.kt — reduce / effect
@HiltViewModel
internal class TodoViewModel @Inject constructor() :
    BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.SideEffect>(TodoContract.State()) {

    override fun handleIntent(intent: TodoContract.Intent) = when (intent) {
        TodoContract.Intent.Refresh         -> updateState { copy(isLoading = false) }
        TodoContract.Intent.NavigateToChat -> setSideEffect(TodoContract.SideEffect.NavigateToChat(source = "home"))
    }
}
```

---

## 6. 네비게이션은 의도 효과 — Navigator는 entry까지만 내려간다

ViewModel과 순수 화면 Composable은 NavKey와 `Navigator`를 import하지 않는다. ViewModel은 키 대신 **의도**(채팅 열기·설정 열기)를 SideEffect로 내고,
Route가 그것을 콜백으로 올린다. 콜백을 `Navigator` 이동에 잇는 일은 그 feature impl의 entry 파일(`<피처>Entry.kt`)이 파일 아래 private 확장 함수로 한다.
오버레이(Chat)는 피처 루트의 공개 `ChatRoute(navigator)`가 진입·이동을 배선하고, 내부 `ChatBottomSheet`가 시트 표시·닫힘을 맡는다. `ChatRoute`는 시트가 제공하는 `hideThen`으로 닫힘이 끝난 뒤 이동을 부른다.

- `feature/todo` → `NavigateToChat`·`NavigateToSettings` 같은 의도 방출 → `TodoRoute` 콜백 → `todoEntry`가 `navigateToChat`·`navigateToSettings`.
- `feature/chat` → 저장 안내 칩이 `NavigateToPlanDay`·`NavigateToTodo` 방출 → `ChatRoute`가 `ChatBottomSheet`의 `hideThen`으로 시트를 내린 뒤 `navigateToPlanDay`·`navigateToTodo`.

> vertical slice 불변: feature impl ↛ 다른 feature impl. 다른 feature로 가는 이동은 entry 파일 아래 private 확장 함수가 목적지 api의 키로만 한다. (계약: `module-dependency-contract`, 규약: `navigation-conventions`)

---

## 7. 데이터 계층과의 연결 (예정 seam)

현재 base 루프는 배선만 되어 있고 동작은 placeholder다. 실제 로직은 피처 `domain/` usecase가
`core:data` Repository(오프라인 우선, Room = 단일 진실 공급원)를 호출하는 형태로 들어온다.

```mermaid
flowchart LR
    subgraph feature["feature (vertical slice)"]
        VM["ViewModel<br/>handleIntent"] --> UC["domain<br/>UseCase"]
    end
    UC --> Repo["core:data<br/>Repository"]
    Repo --> Room[("core:database<br/>Room = SSOT")]
    Repo -.동기화.-> Net["core:network<br/>DataSource"]
    Repo -->|"Flow<도메인모델>"| VM
    VM -->|"updateState { … }"| UiState[("uiState")]
```

`Repository`가 돌려주는 `Flow<도메인모델>`을 ViewModel이 수집해 `updateState`로 reduce → `uiState`로 화면에 반영.
네트워크는 `core:data`가 소비하며 피처는 `core:network`를 직접 참조하지 않는다.

---

## 8. 불변식 (체크리스트)

- [ ] State/Intent/SideEffect는 화면당 단일 `XxxContract` 인터페이스에 nested로 묶는다 (개별 파일 분리 금지).
- [ ] State는 immutable `data class`, 갱신은 `updateState { copy(...) }`만.
- [ ] 일회성 동작(네비/토스트/dismiss)은 State가 아니라 **SideEffect**로.
- [ ] `uiState`는 `collectAsStateWithLifecycle`, `sideEffect`는 `LaunchedEffect`로 구독.
- [ ] Screen은 stateless — `state` + `onIntent`만 받고 `viewModel`/`ViewModel` 타입을 모른다.
- [ ] SideEffect는 NavKey가 아니라 의도다. ViewModel·화면은 NavKey·`Navigator`를 import하지 않고, 이동은 entry 함수에서만 한다.
- [ ] 진입점(`Route`/`Sheet`)만 `public`, `presentation/` 나머지는 `internal`.

---

_관련 문서: [`module-dependencies`](./module-dependencies.html) · 의존성 계약은 `module-dependency-contract` 스킬이 정본._
