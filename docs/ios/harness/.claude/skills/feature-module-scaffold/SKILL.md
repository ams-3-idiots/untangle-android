---
name: feature-module-scaffold
description: "Untangle iOS의 vertical slice TCA 피처 모듈(Chat, Todo 등)과 App 조립을 스캐폴딩하는 절차. Module.feature 팩토리, Sources/<Feature>/{Presentation, Domain(Model·UseCase·Repository 인터페이스), Data(Remote(DTO·Service·DataSource), DI, Repository(구현))} 폴더 self-contained 구조[TEA-258], TCA 사중주(@Reducer + @ObservableState State + Action(+Delegate) + Reduce body + SwiftUI View), 진입점만 public(View+Reducer)·나머지 internal, Navigation AppRoute 값으로 delegate 라우팅(feature↛feature), 피처 Domain/ 소유 도메인 + Data/Remote/ 소유 엔드포인트 서비스·RemoteDataSource·DTO·ACL(주입 transport로 throwing 호출 + checkResponse 언랩) + Data/Repository/ offline-first 구현(local+remote 조합·단일 do-catch 에러 번역, impl factory) + Data/DI/ DI 배선(DependencyKey.liveValue 바인딩·DependencyValues 등록), App의 Scope+NavigationStack+@Presents(Chat 시트) 합성을 담는다. iOS 피처 모듈/화면/Reducer를 만들거나 네비게이션을 배선할 때 사용."
---

# Feature Module Scaffold — iOS Vertical Slice TCA 피처 절차

Android `feature-module-scaffold`의 iOS 대응. 시작 전 iOS 이식 가이드 §11(계약) + contracts 2종을 Read한다. **자체 MVI → TCA `@Reducer`**, **Hilt → swift-dependencies**, **Nav3 NavKey → `AppRoute` 값 + TCA stack-based**.

## 확정 범위 (중요)
**확정된 것은 모듈 구조·의존성 규칙·기술 스택뿐.** 각 피처의 *동작*은 미확정이다. 이 절차의 목표는 **구조와 배선**: `public` 진입점(View+Reducer), `Presentation/`·`Domain/{Model,UseCase,Repository}`·`Data/{Remote/{DTO,Service,DataSource}, DI, Repository}` 폴더[TEA-258], TCA 사중주 골격, App 합성. 화면 본문과 도메인 로직은 컴파일 가능한 **placeholder**(빈 View + 빈 Reduce)로 둔다. 제품 스펙 확정 시 채운다.

## Vertical Slice 불변 규칙
- 피처 내부는 **폴더**로 self-contained: `Sources/<Feature>/{Presentation, Domain/{Model,UseCase,Repository}, Data/{Remote/{DTO,Service,DataSource}, DI, Repository}}`[TEA-258]. (모듈로 쪼개지 않음, Kotlin 패키지 레이아웃 동일. 폴더는 경계 아님 — 내부 `internal` 상호참조 자유. iOS도 `Data/DI/` 폴더(형제)를 둔다 — Hilt ServiceModule/RepositoryModule = `Data/DI/`의 `DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩, Repository 구현(impl factory)은 `Data/Repository/`.)
- **진입점(`public struct <Feature>View` + `@Reducer public struct <Feature>Feature`)만 `public`. 나머지(하위 View·자식 Reducer·클라이언트 호출)는 전부 `internal`.** (Route 진입점만 public이던 규칙의 대응.)
- **피처는 다른 피처를 import하지 않는다.** 이동은 `Navigation`의 `AppRoute` **값**을 delegate action으로 방출 → App이 라우팅.
- 영속화·원격 접근은 피처 `Data/Repository/`(구현)가 **소유·조합**한다[TEA-258]: 로컬 datasource는 `@Dependency`로 `Database`의 `NoteDatabase` 클라이언트 직접 주입(core 소유 — 피처 폴더 아님), 원격은 `Data/Remote/`가 `Network` 주입 transport(`HTTPClient`, throwing)로 own 엔드포인트 서비스(`Data/Remote/Service`) + `RemoteDataSource`(`Data/Remote/DataSource` — 얇은 seam: `send`+`checkResponse` 언랩→DTO) + `Codable` DTO·DTO→Domain ACL(`Data/Remote/DTO`)을 정의(실패 시 `HttpResponseError` throw; 공유 NetworkDataSource·`NetworkResponse` 엔벨로프·결과 래퍼 `ApiResult` 없음, #25·TEA-250). `Data/Repository/` 구현(impl factory)이 local+remote를 조합하고 예외→도메인 에러 번역의 **단일 do-catch 지점** + record↔domain ACL을 소유(`DependencyKey.liveValue` 바인딩·`DependencyValues` 등록은 `Data/DI/`), Repository 인터페이스는 `Domain/Repository`. 공유 Repository 모듈 없음(가이드 §1.2). `core:Database`/`core:Network`를 `coreDeps`로 명시 추가.

## 피처 모듈 구조
```
feature/{Name}/
├── Project.swift             # Module.feature(name: "{Name}", coreDeps: [Core.database.dependency, Core.network.dependency])
└── Sources/{Name}/
    ├── {Name}Feature.swift   # public @Reducer(진입점) — State/Action/Delegate/body
    ├── {Name}View.swift      # public struct {Name}View: View (진입점) — store 소비
    ├── Presentation/         # internal 하위 View·컴포넌트 (UNCHANGED — TCA View/Reducer 세부)
    │   └── Component/         #   화면 전용 subview sibling 파일(internal) — 진입 View엔 화면 조립만, View가 커질 때 분리(#30)
    ├── Domain/               # internal 피처 전용 도메인 (공유 Model 없음, #23)
    │   ├── Model/            #   도메인 값 타입(Todo/Priority 등) + 피처 에러 타입(SyncError·ErrorType; struct/enum, Sendable, Equatable; Codable 금지)
    │   ├── UseCase/          #   thin UseCase(struct) — TCA는 Reducer가 Repository @Dependency 직접 호출도 관용(값 없으면 생략)
    │   └── Repository/       #   Repository 인터페이스(protocol 또는 @DependencyClient struct-of-closures)
    └── Data/                 # internal 데이터 레이어 — Remote + DI + Repository 구현을 nest (Chat은 Remote 유보)
        ├── Remote/           # internal 원격 계층 (Chat은 백엔드 미정으로 유보)
        │   ├── DTO/          #   Codable DTO(decode-tolerant·전 필드 Optional) + DTO→도메인 매퍼(ACL)
        │   ├── Service/      #   피처 소유 엔드포인트 서비스(주입 transport HTTPClient, throwing)
        │   └── DataSource/   #   RemoteDataSource — 얇은 seam: send + checkResponse 언랩 → DTO 반환
        ├── DI/               # internal DependencyValues 등록 + DependencyKey.liveValue 바인딩(= Hilt ServiceModule/RepositoryModule 대응) — 형제 폴더
        └── Repository/       # internal Repository 구현(impl factory) — offline-first, local+remote 조합, record↔domain ACL/merge, 단일 do-catch 에러 번역
    # local datasource = Database의 GRDB NoteDatabase 클라이언트(@Dependency 주입) — 피처 폴더 아님(core 소유)
    # iOS도 Data/DI/ 폴더(형제)를 둔다 — DependencyValues 등록 + DependencyKey.liveValue 바인딩이 Hilt ServiceModule/RepositoryModule 대응, Repository 구현(impl factory)은 Data/Repository/
```
`Module.feature`가 TCA + DesignSystem/UI/Navigation/AnalyticsKit을 자동 주입하므로 `Project.swift`는 얇다. **Database/Networking만 `coreDeps`로 명시 추가**(피처가 자기 `Data/Repository/`·`Data/Remote/`에서 직접 소비 — 공유 Model 없음, 도메인은 이 피처 `Domain/Model` 소유, #23). 이는 순수 내부 폴더 재편[TEA-258]으로 **모듈 경계·의존성 매트릭스·`App→Feature→Core` 방향·`checkResponse` 에러 계약(TEA-250)은 전부 불변**이다.

### 피처가 원격을 하는 법 (#25·TEA-250·TEA-258)
- `Network`는 **전송 요소만** 제공한다: 주입 가능한 구성된 transport(`\.httpClient`, **throwing** — raw `(Data, URLResponse)` 반환) + 공개 `checkResponse` 언랩 헬퍼(2xx→body / 비2xx→`HttpResponseError` throw) + `HttpResponseError`/`HttpResponseStatus`/`HttpErrorType` seam + `TokenProvider` seam. **공유 `*NetworkDataSource`·성공 래퍼(`NetworkResponse`)·결과 래퍼(`ApiResult`)·공유 DTO는 없다(TEA-250).**
- 피처는 `Network`를 `coreDeps`에 추가하고 → 원격 3계층을 `Data/Remote/`에 둔다[TEA-258]: **엔드포인트 서비스**(`Data/Remote/Service`) = 주입 transport로 send를 실행하고 raw `(Data, URLResponse)`(Android `Response<Dto>` 대응)를 반환하는 throwing struct → **RemoteDataSource**(`Data/Remote/DataSource`) = 서비스를 호출해 `try checkResponse(...) { decode }`로 언랩·디코딩만 하는 얇은 seam(DTO 반환, 여기서 번역하지 않음) → **DTO·ACL**(`Data/Remote/DTO`) = `Codable` DTO + `init?(dto:)` DTO→도메인 매퍼. 전부 피처 `Data/Remote/` 소유.
- 성공 본문은 **피처 자신의 DTO**(공통 envelope 없음, `.data` 언랩 없음). 실패는 예외로 전파된다: 비2xx는 `checkResponse`가 던지는 `HttpResponseError`, 오프라인/전송은 무매핑 전파되는 `URLError`. 피처 **`Data/Repository/`(구현, impl factory)** 가 `do-catch` 3계열(HTTP/오프라인/기타)로 도메인 에러를 번역하는 **단일 지점** → RemoteDataSource의 DTO를 도메인 타입으로 ACL 매핑 → GRDB(SSOT)에 커밋. `DependencyKey.liveValue` 바인딩은 `Data/DI/`에서(구현을 참조). transport/DTO/예외는 `Data/Remote/`·`Data/Repository/` 밖으로 누설 금지(상세 절차는 `api-dto-code-gen`).
- 교차/공통 sync는 예정된 **`Sync`** 모듈(App → Sync → Network + Database)이 소유하고 GRDB를 갱신하며, 피처는 `AsyncStream`만 관찰한다(후속, 미구축).

## TCA 사중주 골격 (placeholder)
```swift
import ComposableArchitecture
import SwiftUI
import Navigation

@Reducer
public struct TodoFeature {                     // ← TodoContract + ViewModel 대응(진입점 public)
    @ObservableState
    public struct State: Equatable {            // ← TodoState : BaseContract.State
        var isLoading = false
        public init() {}
    }
    public enum Action {                        // ← TodoIntent + 효과결과 + delegate 상위집합
        case refreshTapped
        case openChatTapped
        case delegate(Delegate)                 // ← SideEffect.Navigate 대응(부모가 듣는다)
        public enum Delegate: Equatable { case navigate(AppRoute) }
    }
    @Dependency(\.todoRepository) var todos     // ← @Inject constructor 대응(Data/Repository/ 구현이 local+remote 조합)
    @Dependency(\.analytics) var analytics
    public init() {}

    public var body: some ReducerOf<Self> {     // ← handleIntent(intent) when 블록 대응
        Reduce { state, action in
            switch action {
            case .refreshTapped:
                state.isLoading = false         // ← updateState { copy(...) } → 직접 inout 변이
                return .none
            case .openChatTapped:
                return .send(.delegate(.navigate(.chat(itemId: nil))))  // ← setSideEffect(Navigate(...))
            case .delegate:
                return .none                    // 부모가 처리, 자식은 무시
            }
        }
    }
}
```
```swift
public struct TodoView: View {                  // ← TodoScreen(stateless) 대응(진입점 public)
    let store: StoreOf<TodoFeature>             // ViewStore 불필요(iOS 17 Observation)
    public init(store: StoreOf<TodoFeature>) { self.store = store }
    public var body: some View {
        VStack {
            if store.isLoading { ProgressView() }
            Button("Chat") { store.send(.openChatTapped) }  // ← onIntent(OpenChatClicked)
        }
        .trackScreen("todo")                    // Analytics 화면추적(수동)
    }
}
```
- **일회성 SideEffect(네비게이션)** → `delegate` action(부모가 `.child(.delegate(.navigate(...)))`를 듣는다). 알럿/시트는 상태화(`@Presents`). fire-and-forget(분석·햅틱)은 `.run { _ in await client.log(...) }`.
- 상태는 `store.field` 직접 읽기(Observation 자동, `collectAsStateWithLifecycle` 불필요).
- 폼은 필드마다 Action 만들지 말고 `BindableAction`+`BindingReducer()`+`@Bindable var store` → `$store.query`.

## Navigation (AppRoute) 패턴
- 피처는 `Navigation`의 `AppRoute`(`.chat(itemId:)`/`.todo`) **값만** 안다. 대상 피처를 import하지 않는다.
- 이동 = `.send(.delegate(.navigate(route)))`. App의 `AppFeature`가 자식 delegate를 듣고 실제 push/present.
- `AppRoute` enum은 `Navigation` 소유(중립 지대)이므로 다른 피처의 route 값을 참조해도 피처 간 의존이 아니다.

## 피처별 (지금은 구조만)
| 모듈 | 진입점 | 표시 방식 | 비고 |
|---|---|---|---|
| feature:Todo | `TodoFeature`+`TodoView` | 루트(홈/시작) | **offline-only(#41 — Android #92/PR #93 미러)**: `Data/Remote/` 없음, `Data/Repository/LocalTaskItemRepository` 가 로컬 SSOT(core Database)만 조합. `Domain/{Model/Todo/,UseCase,Repository}`+`Data/{DI,Repository}` 구조의 골든 예제 |
| feature:Chat | `ChatFeature`+`ChatView` | **`@Presents` 시트**(백스택 아님) | `Domain/`+`Data/{DI,Repository}` 적용(#39 담기 실저장), **`Data/Remote/`는 유보**(백엔드 미정, TEA-258). 위 원격 3계층 서술(§트리·§Network 소비)은 **레이아웃 템플릿** — 백엔드 확정 시 chat 이 첫 소비 사례(절차는 `api-dto-code-gen`) |

> **[TEA-245] feature:Inbox 제거됨.** 현재 피처는 chat·todo 2개다. 지금 스택에 push되는 피처 목적지는 **없다**(Todo=루트, Chat=시트) — `StackState`/`Path` 기계는 향후 pushed 피처용으로 준비만 해 둔다.

> 화면 본문·도메인 로직·클라이언트 호출은 제품 스펙 확정 시 채운다. 지금은 빈 골격이 컴파일되고 delegate 라우팅으로 서로 오갈 수 있으면 충분하다.

## App 조립 (모든 피처 후)
`App`이 유일하게 모든 feature를 import. `AppFeature`가 리듀서를 합성하고 `NavigationStack`+`.sheet`로 표시(Android `NavDisplay` 조립 대응). 현재 위상은 **Todo(루트) + Chat(오버레이 `@Presents` 시트)** — 지금 스택에 push되는 피처 목적지는 **없다**. stack-based `Path`/`StackState` 기계는 향후 pushed 피처용으로 **준비만** 하고 비워 둔다:

```swift
@Reducer
struct AppFeature {                             // ← :app NavDisplay 조립 대응
    @Reducer enum Path {                        // 백스택 push 가능한 목적지(=NavKey)
        // 현재 pushed 피처 dest 없음(Todo=루트, Chat=시트). 향후 스택 피처가 생기면 여기에:
        // case detail(DetailFeature)           // 예) 가상의 향후 피처 — Inbox 재도입 아님
    }
    @ObservableState struct State: Equatable {
        var todo = TodoFeature.State()          // 루트(시작=TodoRoute)
        var path = StackState<Path.State>()     // 향후 pushed 피처용(현재 빈 스택)
        @Presents var chat: ChatFeature.State?  // ← ChatRoute 오버레이(시트)
    }
    enum Action {
        case todo(TodoFeature.Action)
        case path(StackActionOf<Path>)
        case chat(PresentationAction<ChatFeature.Action>)
    }
    var body: some ReducerOf<Self> {
        Scope(state: \.todo, action: \.todo) { TodoFeature() }
        Reduce { state, action in
            switch action {                     // 자식 delegate 듣고 라우팅(feature↛feature 유지)
            case let .todo(.delegate(.navigate(route))):
                switch route {
                case let .chat(itemId): state.chat = ChatFeature.State(itemId: itemId)  // 오버레이
                case .todo: state.path.removeAll()   // 시작키로 → 루트 pop
                }
                return .none
            default: return .none
            }
        }
        .forEach(\.path, action: \.path)        // 향후 pushed 피처가 생기면 그대로 동작
        .ifLet(\.$chat, action: \.chat) { ChatFeature() }
    }
}
```
```swift
struct AppView: View {                          // NavDisplay + ModalBottomSheet 조립 대응
    @Bindable var store: StoreOf<AppFeature>
    var body: some View {
        NavigationStack(path: $store.scope(state: \.path, action: \.path)) {
            TodoView(store: store.scope(state: \.todo, action: \.todo))
        } destination: { store in
            switch store.case { }               // 현재 pushed dest 없음(향후 피처 생기면 case 추가)
        }
        .sheet(item: $store.scope(state: \.chat, action: \.chat)) { store in
            ChatView(store: store)              // ← ChatSheet 오버레이 leaf
        }
    }
}
```
- App 진입점(`@main struct UntangleApp: App`)에서 `FirebaseApp.configure()`(AppDelegate) + MetricKit 구독 + `prepareDependencies`로 라이브값 등록.
- App은 `feature:Chat/Todo` + `core:Navigation/DesignSystem/UI/Analytics`만 의존(§contract — 데이터 계층은 feature 통해 전이만).

## 피처 이식 레시피 (Kotlin feature 1개 → Swift)
| Kotlin | Swift |
|--------|-------|
| `TodoContract`(State/Intent/SideEffect) | `@ObservableState struct State` + `enum Action`(+`Delegate`) |
| `TodoViewModel.handleIntent` when | `@Reducer var body { Reduce { state, action in switch … } }` |
| `updateState { copy(...) }` | `state.field = ...` (직접 `inout` 변이) |
| `setSideEffect(Navigate(key))` | `.send(.delegate(.navigate(route)))` |
| `TodoScreen(state, onIntent)` | `struct TodoView { let store; store.send(...) }` |
| `hiltViewModel()` in `TodoRoute` | 부모 `AppFeature`가 `store.scope`로 주입 |
| `data/`(`@Inject`) | `Data/{Remote/{DTO,Service,DataSource}, DI, Repository}`(Repository=구현·impl factory, DI=DependencyValues 등록 + DependencyKey.liveValue 바인딩)가 `@Dependency` 클라이언트(DB/Network) 조합 |
| `domain/` | `Domain/{Model,UseCase,Repository 인터페이스}` |
| `internal` 나머지 / `public` Route | `internal` 나머지 / `public` View+Reducer |

## 마치고
- AppRoute 정의/소비 현황과 `AppFeature` 합성(Scope/forEach/ifLet)을 `_workspace/contracts/feature-nav.md`에 기록.
- 피처/App `tuist generate` 후 빌드 확인(가능 시). `@Dependency` 클라이언트 시그니처 불일치는 해당 core 엔지니어에게 정정 요청. TCA는 런타임 DI라 "missing binding" 컴파일 에러가 없음 — `testValue` 미구현이 안전망(TestStore로 검증).

## 함정
- 우회로 계약 불일치를 덮지 말 것. 클라이언트 시그니처가 다르면 core 엔지니어에게 정정 요청(임의 캐스팅 금지).
- **진입점 외 전부 `internal` 확인** — TCA 특성상 App이 합성하려면 `State`/`Action`은 `public`이어야 하나 State **필드**는 최대한 `internal`/`package`로.
- 피처에서 `import Chat`/`import Todo`(다른 피처)가 보이면 즉시 위반(.swiftlint 커스텀 룰이 잡음).
- 미확정 동작을 임의로 채워 넣지 말 것 — placeholder로 두고 제품 결정을 기다린다.
- Effect는 `viewModelScope`처럼 자동취소되지 않음 — 취소 필요 시 `.cancellable(id:)`/`.cancel(id:)`, 디바운스는 `cancelInFlight: true`.
