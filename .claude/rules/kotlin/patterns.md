---
paths:
  - "**/*.kt"
---

**DI:** Hilt 생성자 주입만(`@Inject constructor`, ViewModel은 `@HiltViewModel`) — Koin 없음.

**MVI:** 화면당 `XxxContract` 파일 1개에 nested `State`/`Intent`/`Event`/`SideEffect`(`core:common`의 `BaseContract` 구현). ViewModel은 `BaseViewModel`을 상속하고 `reduce` 한 곳만 상태를 변이한다(`dispatch(event)` 경로 하나 — `updateState` 류 헬퍼를 새로 만들지 않는다). `sideEffect`는 `Channel.receiveAsFlow()`라 정확히 1회 소비된다.

**에러 처리:** Repository·RemoteDataSource는 실패(`HttpResponseException`/`IOException`)를 잡거나 번역하지 않고 그대로 던진다 — `Result<T>` 반환형·`Boolean`/null 실패 신호·실패 래퍼 타입·CallAdapter를 만들지 않는다(TEA-250, #826). ViewModel(보내기 전 정책이 있으면 UseCase가 피처 예외를 던진다)이 `core:common`의 `runCatchingCancellable`로 잡아 예외 타입과 `HttpResponseException.status`로 `UiText` 문구와 계측 값을 고른다. 에러 본문은 파싱하지 않는다. 예외: 사용자에게 알리지 않는 실패(값 하나의 파싱 허용, 본 작업을 막지 않는 부수 작업의 최선 시도)는 그 자리에서 잡는다.

**코루틴·Flow:** 부수효과는 `viewModelScope.launch`. Repository의 `Flow`는 `init`에서 구독한다:
```kotlin
todoRepository.observeInboxTasks(logicalToday())
    .map(TodoContract.Event::InboxLoaded)
    .onEach(::dispatch)
    .launchIn(viewModelScope)
```
`BaseViewModel` 화면에서는 `stateIn`으로 별도 `StateFlow`를 만들지 않는다 — 화면 상태는 `MutableStateFlow`+`reduce` 하나뿐이다(MVI 밖인 `MainActivityViewModel`은 `stateIn`을 쓴다).

**표시용 분할·계측:** 화면용 분할·정렬·개수(active/done 등)는 domain이 아니라 presentation `UiState`에서 만든다. analytics는 ViewModel이 intent를 처리하며 usecase를 호출하는 시점에 찍는다 — 하위 층의 쓰기 성공 시점이 아니다.

<!-- learn-eval 2026-10-06 -->
**시트 초안과 프로세스 데스:** 시트의 열림을 ViewModel 메모리 State가 쥐고(SavedStateHandle 아님) 초안을 시트 안 `rememberSaveable`이 쥐면, 프로세스 데스 뒤 State는 닫힌 채 시작하지만 저장된 초안은 남아 있다가 다음에 시트를 열 때 그 자리에 되살아난다. 시트를 `key(state.<프로세스마다 다른 값>)`로 감싸 저장 키를 가른다. State 기본값을 `System.nanoTime()`으로 두면 구성 변경 때는 같은 ViewModel이 남아 값이 유지되고, 프로세스가 바뀌면 달라진다(#537 `PlanContract.State.addSheetKey`).

**레이어 위치:** Repository(인터페이스=`domain/repository`, 구현=`data/repository/`) · UseCase(`domain/usecase`, 조합·규칙이 있을 때만 — Repository를 그대로 위임하는 UseCase는 두지 않고 ViewModel이 Repository를 직접 주입한다) · RemoteDataSource(`data/remote/datasource`, service 호출+`checkResponse` 언랩만) — "어디에 두는가"는 `module-dependency-contract`·`api-dto-code-gen` 스킬이 정본이다.

출처: affaan-m/ECC@e482e579 rules/kotlin/patterns.md 형식 (MIT, 고지는 .claude/hooks/LICENSE-ECC)
