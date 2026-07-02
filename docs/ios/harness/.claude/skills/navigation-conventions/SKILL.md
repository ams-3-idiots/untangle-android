---
name: navigation-conventions
description: "Untangle iOS 런타임 네비게이션(TCA stack-based)의 정본 — one-tab 단일 루트 + Chat 오버레이(@Presents 시트) 모델의 불변식 enforcement layer. 화면/라우트(AppRoute) 추가, AppFeature 라우팅 로직 수정, 오버레이(@Presents chat) 동작 변경, 백스택(StackState/NavigationStack) 조작(push/pop/중복), delegate→AppFeature 라우팅, 딥링크·Universal Links 도입, 프로세스 데스 복원(State Restoration) 작업 시 반드시 먼저 Read. 후속 요청(네비게이션 수정·보완·재검토·회귀·버그·'다시'·이전 결과 개선)에도 반드시 다시 사용. 경계: 피처 모듈/View/Reducer 진입점 '스캐폴딩' 절차는 feature-module-scaffold 소관 — 이 스킬은 런타임 모델·불변식·딥링크 설계의 정본이다."
---

# Navigation Conventions — Untangle iOS 런타임 네비게이션 정본

Android `navigation-conventions`의 iOS 대응. 이식 가이드 §5(네비게이션: Nav3 → TCA stack-based) + §11(의존성 계약 — feature↛feature 강제)이 상위 근거다.

TCA에는 `NavController`도, Nav3의 `NavBackStack`도 없다 — 네비게이션 상태·오버레이·딥링크는 전부 **App의 `AppFeature` 리듀서가 소유**하며, 그 규칙의 단일 출처가 이 스킬이다. 라우팅을 고치거나 화면·라우트를 추가하기 전에 반드시 아래 실코드를 Read하라:

- `core/Navigation/Sources/Navigation/Navigation.swift` — `AppRoute` 값 enum(중립 지대, Nav3 `NavKey` 대응)
- `App/Sources/App/AppFeature.swift` — **라우팅 결정의 유일한 지점**(Android `Navigator` 대응)
- `App/Sources/App/AppView.swift` — 렌더만(Android `NavDisplay`/`UntangleApp()` 조립 대응)
- 발신 지점: `feature/Todo/Sources/Todo/Presentation/TodoFeature.swift`, `feature/Chat/Sources/Chat/Presentation/ChatFeature.swift`의 `delegate(.navigate(...))`

스캐폴딩(피처 View/Reducer 진입점·`Delegate` action·TCA 사중주 배선 절차)은 `feature-module-scaffold` 소관이다. 모듈 의존 규칙(피처 간 이동은 `Navigation`의 `AppRoute` 값으로만)은 `module-dependency-contract`(가이드 §11)가 정본이다. 여기서는 **런타임 모델과 불변식**만 다룬다.

## A. 네비게이션 모델 정본 (실코드 기반)

### one-tab 위상
Nav3의 타입드 `NavKey` 백스택을 **TCA stack-based로 이식**하되, 앱이 단일 탭 위상이라 더 단순하다(가이드 §5). 현재 상태 모델 전체:

- **루트(시작 화면) = Todo**: `AppFeature.State.todo: TodoFeature.State` — `Scope`로 합성. Android의 `startKey = TodoRoute` 대응. push되는 목적지가 아니라 `NavigationStack`의 뿌리다.
- **오버레이 정확히 1개 = Chat**: `@Presents var chat: ChatFeature.State?` 단일 optional presentation 상태. 백스택 목적지가 아니라 `AppView`가 `.sheet(item:)`로 렌더한다. Android의 `chatOverlay: ChatRoute?` 단일 nullable 값 대응.
- **백스택 push 목적지 = 현재 없음**: Todo(루트)·Chat(오버레이)뿐이라 push되는 피처 목적지가 아직 없다. Android가 "빈 백스택을 보존"한 것과 달리 iOS는 `StackState`/`@Reducer enum Path` 기계 자체를 **보류(deferred)** 했다 — 첫 pushed 목적지가 생길 때 도입한다(§A "shape 1"). 그때까지 `AppView`는 `NavigationStack { TodoView(...) }`를 path 바인딩 없이 쓴다.
- `AppRoute` 정의(`Navigation.swift`, 값 타입 `Equatable, Hashable, Sendable`):
  ```swift
  public enum AppRoute: Equatable, Hashable, Sendable {
    case chat(itemId: String?)   // 오버레이(시트)
    case todo                    // 시작/루트
  }
  ```

### AppFeature 라우팅 = 유일한 변이 지점
피처·View 어디서도 네비게이션 상태를 직접 바꾸지 않는다. 변이는 전부 `AppFeature` 리듀서의 delegate 라우팅 `switch`를 경유한다(Android `Navigator`가 유일한 변이 지점이던 것의 대응). 실제 정책(`AppFeature.swift`에서 검증):

- 피처가 이동을 원하면 **값만 실어 부모로 방출**: `.send(.delegate(.navigate(route)))`. 대상 피처를 import하지 않는다.
- `AppFeature`가 자식 delegate를 듣고 `AppRoute`를 `switch`해 실제 상태를 바꾼다:
  - `.chat(itemId)` → `state.chat = ChatFeature.State(itemId: itemId)` (**오버레이 표시** — 백스택에 절대 push하지 않음)
  - `.todo` → `state.chat = nil` (시작 화면 복귀 = 오버레이 닫기; 향후 백스택 도입 시 `state.path.removeAll()` 동반 = clear-to-root)
- 시트 dismiss(스와이프/프로그램)는 `.ifLet(\.$chat, action: \.chat)`가 `PresentationAction.dismiss`를 받아 **`state.chat`을 자동으로 nil로** 만든다 — 수동으로 nil을 대입해 `@Presents`와 싸우지 말 것.

피처에는 중립 값 `AppRoute`만 흐른다. push/present/dismiss 판단은 전부 `AppFeature` 소관이다.

### 불변식 (위반 = 회귀)

1. **오버레이 상태는 `@Presents var chat: ChatFeature.State?` 단일 optional이다. Boolean+id 분리 금지.** `@Presents`는 "표시 여부 + 표시 데이터"를 하나의 optional로 묶는다. `var isChatShown: Bool` + `var chatItemId: String?` 같은 낱개 필드를 병행 두지 말 것 — "닫혔는데 itemId 잔존"이라는 illegal state가 표현 가능해진다(Android TEA-244가 접어낸 그 상태). **null의 두 층위를 혼동하지 말 것**: 바깥 nil(`chat == nil`) = 닫힘, 안쪽 nil(`chat?.itemId == nil`) = **빈 대화로 열림**(FAB 진입, `TodoFeature`가 `.chat(itemId: nil)`로 방출).
2. **표시 여부는 파생값만.** 가시성은 `state.chat != nil`에서, 시트 바인딩은 `.sheet(item: $store.scope(state:\.chat, action:\.chat))`에서 파생된다. 별도 `Bool` 플래그를 저장 필드로 승격하지 말 것(단일 optional과 어긋나는 순간 1번이 무너진다).
3. **프로세스 데스 생존 — 상태는 값·Codable로.** iOS는 `rememberSaveable`/`Saver`가 없다. 대신 `AppFeature.State`가 값 타입 그래프면 State Restoration(persisted App State 복원 / scene 복원)으로 살릴 수 있다 — 이것이 Android 커스텀 Saver의 대응이다. 함정 미러: `AppRoute`와 route가 실어 나르는 payload에 **참조 타입·non-`Sendable`·비직렬화 값을 넣지 말 것**. `AppRoute`는 `Equatable, Hashable, Sendable` 값 타입으로 유지하고 식별자는 `String?`처럼 원시 값으로 전달한다(도메인 타입 주입 금지 — `Navigation`은 도메인을 모른다). 이 규율을 지키면 복원은 "State를 직렬화/복원"으로 끝난다. **복원은 opt-in**(TCA가 자동 복원하지 않음)이며, 도입 시 `@Presents`/`StackState`가 그대로 복원 대상이 된다.
4. **route 값은 `Navigation` 소유, 피처 간 이동은 `AppRoute` 값으로만.** `AppRoute`는 중립 지대(`core/Navigation`)에 있으므로 다른 피처의 목적지를 참조해도 피처 간 의존이 아니다. 피처가 다른 피처를 import하면 즉시 위반(가이드 §11.2 — SwiftLint `feature_no_cross_feature_import` 룰이 잡음). 새 목적지는 반드시 `AppRoute`에 값 케이스로 추가하고 값 타입(Equatable/Hashable/Sendable)을 유지한다(3번 전제).
5. **App은 렌더만.** `AppView`는 `NavigationStack { TodoView(...) }` + `.sheet(item: $store.scope(state:\.chat, action:\.chat)) { ChatView(store: $0) }` — 상태를 **읽어서 그리기만** 한다. "AppRoute.chat은 오버레이다" 같은 분기·정책은 전부 `AppFeature` 리듀서 소관. `AppView` body에 `if …` 라우팅 판단이 생기면 위반(라우팅은 리듀서에서 → `TestStore`로 검증 가능해야 한다).

### 새 화면 추가 — shape 2가지

**판단 기준**: 그 화면이 *목적지*(뒤로가기로 떠나는, 화면 전체를 차지하는 스택 항목)인가, *일시적 레이어*(현재 화면 위에 얹히고 dismiss로 사라지는 시트/알럿)인가. 전자 = 백스택(`StackState`), 후자 = 오버레이(`@Presents`). **주 흐름은 stack-based, 모달/알럿은 tree-based `@Presents`** — 이 규칙을 피처마다 즉흥적으로 섞지 말고 못박는다(가이드 §5 결정). 애매하면 백스택이 기본(오버레이는 State 필드·바인딩·렌더 지점이 각각 늘어나는 비싼 선택이다).

**shape 1 — 백스택 목적지** (예: 설정, 상세 화면 — 현재 없음, 첫 도입 시 `StackState`/`Path` 기계를 함께 살린다):
1. `Navigation.swift`의 `AppRoute`에 값 케이스 추가(args는 associated value로 — typed).
2. `AppFeature`에 `@Reducer enum Path { case detail(DetailFeature) }` + `var path = StackState<Path.State>()` + `case path(StackActionOf<Path>)` 추가, body에 `.forEach(\.path, action: \.path)` 배선.
3. delegate 라우팅 `switch`에 `case let .detail(id): state.path.append(.detail(DetailFeature.State(id: id)))` 추가.
4. `AppView`를 `NavigationStack(path: $store.scope(state:\.path, action:\.path)) { TodoView(...) } destination: { store in switch store.case { case let .detail(store): DetailView(store: store) } }`로 확장.
5. 피처 진입점(`DetailView`+`DetailFeature`)은 `feature-module-scaffold` 절차대로.

**shape 2 — 오버레이** (예: Chat과 동급의 시트/알럿):
1. `AppRoute` 값 케이스 추가는 동일.
2. `AppFeature.State`에 `@Presents var xxx: XxxFeature.State?` + `case xxx(PresentationAction<XxxFeature.Action>)` 추가, body에 `.ifLet(\.$xxx, action: \.xxx) { XxxFeature() }` 배선.
3. delegate 라우팅 `switch`에 `case let .xxx(args): state.xxx = XxxFeature.State(...)` + (필요 시) 다른 케이스에서 `state.xxx = nil`(clear) 추가. dismiss는 `.ifLet`가 자동 처리.
4. `AppView`에 `.sheet(item: $store.scope(state:\.xxx, action:\.xxx)) { … }`(또는 `.alert`/`.fullScreenCover`)로 렌더. 피처는 시트 leaf View(`ChatView` 동형)를 public으로 노출.
5. **오버레이가 2개 이상 동시에 열리는 설계는 금지** — 겹침 순서·dismiss 우선순위가 모호해진다(Android 동일 불변식). 필요해지면 이 스킬을 먼저 개정하라.

### 중복 목적지/백스택 주의
Nav3는 같은 `contentKey`가 스택에 2번이면 크래시한다 — Android는 `Navigator`가 remove-후-add(bring-to-front)로 방어했다. **TCA `StackState`는 다르다**: 각 push마다 고유 `StackElementID`를 부여하므로 **같은 값 상태가 공존해도 크래시하지 않는다**(중복이 설계상 허용). 따라서 크래시 회피용 dedup은 불필요하다.
- **단, 제품이 "동일 상세는 하나만"(bring-to-front)을 원하면** `AppFeature` 라우팅에서 명시적으로 구현하라 — append 전에 `state.path`에 같은 값이 있는지 검사(TCA는 값 dedup을 자동으로 하지 않는다).
- **오버레이(`@Presents`)는 단일**: `state.chat != nil`인데 다시 `.chat(...)`을 라우팅하면 상태가 교체된다. 교체할지, 무시할지(`guard state.chat == nil`)를 라우팅에서 의식적으로 결정하라.

## B. 딥링크 도입 플레이북 (현재 미구현 — 도입 시 이 설계를 따른다)

현재 딥링크는 미구현이다(Universal Links entitlement·AASA 파일 없음). 도입 시 Android의 수제 딥링크 설계를 Untangle iOS의 typed-`AppRoute` 모델로 번안한 아래 구조를 따르라. **iOS 진입점**: SwiftUI `.onOpenURL { url in }`(커스텀 스킴) / `onContinueUserActivity(NSUserActivityTypeBrowsingWeb)`(Universal Links) / scene delegate.

**전제**: TCA에는 내장 딥링크 파서가 없다 → URL 매칭·상태 구성·수신 처리를 전부 앱 코드로 소유한다. **iOS는 콜드/웜을 구분하지 않는다** — `.onOpenURL`/user-activity 콜백 하나가 두 경우를 모두 전달한다(Android의 `launchMode="singleTop"`+`onNewIntent` 분기가 불필요). 그래서 딥링크는 **단일 Action → 단일 매처 → 상태 세팅**으로 단순화된다.

### 1. 순수 매칭 로직 — SwiftUI/UIKit 비의존 Swift
- `RoutePattern`(`"todo/{param}"` 템플릿) + `matchRoute(segments:query:patterns:)` — **exact literal 우선, 그다음 템플릿 매칭**, 미매칭 → nil.
- **SwiftUI/UIKit import 금지**: `URL` 파싱(`URLComponents`)은 호출부(App)에서 하고 매처에는 path segments·query만 넘긴다 — 순수 로직이어야 유닛테스트 대상이 된다. 매칭 로직은 반드시 유닛테스트를 동반하라.
- **배치**: `core/Navigation` 내 순수 Swift 파일 권장(예: `DeepLinkPatterns.swift`). 근거 — `AppRoute`와 같은 중립 지대라 "패턴 → typed `AppRoute`" 변환이 정의 옆에 살고, `Navigation`은 내부 의존 0이라 테스트가 가볍다. URL을 실제로 수신·파싱하는 코드는 App 소유(entitlement·AASA가 App 소유이므로).

### 2. 매칭 결과 → typed AppRoute 변환
- 변환 지점은 매칭 직후 한 곳으로 고정: 문자열 args 맵 → `AppRoute` associated value(예: `args["itemId"] → .chat(itemId: …)`).
- **함정**: 템플릿 파라미터명과 args 키는 **문자 단위로 일치**해야 한다(`{itemId}` vs `args["itemID"]` → 컴파일은 되고 값만 조용히 유실). 변환 함수 유닛테스트에서 실제 URL 문자열로 왕복 검증하라(Android와 동일 함정).

### 3. 수신 → 상태 구성 (단일 Action)
- App이 URL을 파싱해 `store.send(.deepLinkOpened(url))` 하나로 `AppFeature`에 전달. 리듀서가 매칭 → typed `AppRoute` → 상태를 구성한다.
- **부모 체인 포함 전체 스택을 단일 지점에서 구성**(예: 상세 딥링크 → `state.path = StackState([.detail(id)])`). 미매칭 → no-op(루트 유지). 스택 구성 로직이 두 군데 이상 생기면 위반.
- **Untangle 특유의 번안**: Chat 딥링크는 스택에 넣지 않는다 — 결과는 백스택은 그대로 + `state.chat = ChatFeature.State(itemId:)`다(불변식: Chat은 오버레이, 백스택에 절대 없음). 즉 매칭 결과는 "초기 스택 + 초기 오버레이" 쌍으로 모델링하라. (콜드 스타트도 `.onOpenURL`이 뷰 등장 후 같은 Action으로 전달하므로 별도 초기값 주입 경로가 필요 없다.)

### 4. 재진입(웜)·루트 딥링크
- iOS는 웜 진입도 같은 `.deepLinkOpened(url)` Action으로 처리 — 별도 코드 불필요.
- **bring-to-front는 선택**: `StackState`는 중복을 허용하므로(§A) 동일 상세 중복을 피하려면 append 전에 `state.path` 검사(§A 중복 목적지). 강제 아님.
- **루트(홈) 딥링크**: clear-to-root 정책 — `state.chat = nil` + `state.path.removeAll()`. `.todo` 라우팅과 동일 정책을 재사용하라(별도 코드 신설 금지).

### 5. entitlement·검증
- **Universal Links**: Associated Domains entitlement(`applinks:<도메인>`) + 서버의 `apple-app-site-association`(AASA) 파일. **커스텀 스킴**(`untangle://…`)은 Info.plist `CFBundleURLTypes`. 둘 다 App 타깃 소유(피처에 두지 않는다). 도메인/스킴은 제품 미확정이므로 도입 시 확정해 기입.
- 시뮬레이터 스모크 테스트:
  ```bash
  # 커스텀 스킴(entitlement 불필요)
  xcrun simctl openurl booted "untangle://todo/abc123"
  # Universal Link(Associated Domains + AASA 필요; 시뮬레이터는 도메인 검증 제약 있음 → 실기기 권장)
  xcrun simctl openurl booted "https://<도메인>/todo/abc123"
  ```
  콜드/웜 각각 검증: 앱 종료 후 실행(콜드 → 스택/오버레이 구성 확인), 실행 중 재호출(웜 → 정책 확인), 이후 back으로 부모 체인 순서 확인. 라우팅은 `TestStore`로도 검증하라(`.deepLinkOpened` → 기대 State).

## C. Android와의 설계 차이 (혼동 방지)

| 축 | Untangle iOS (이 저장소) | Untangle Android (정본) |
|---|---|---|
| 백스택 | `StackState<Path.State>` + `NavigationStack(path:)` (현재 보류·비어 있음) | `NavBackStack<NavKey>` + `NavDisplay` |
| 오버레이 | `@Presents var chat` + `.sheet(item:)`(tree-based) | `chatOverlay: ChatRoute?` + `ModalBottomSheet` |
| 라우트 타입 | 목적지별 typed `AppRoute` enum(associated value) | 목적지별 typed `NavKey`(`@Serializable`) |
| 라우팅 결정 지점 | **`AppFeature` 리듀서**의 delegate `switch`(테스트 가능) | **`Navigator`** 파사드의 타입 분기 |
| 네비게이트 발신 | 피처 `.send(.delegate(.navigate(AppRoute)))` | 피처 `onNavigate(NavKey)` 콜백 |
| 중복 목적지 | `StackElementID`로 공존 허용(크래시 없음, dedup은 opt-in) | Nav3 contentKey 중복 크래시 → bring-to-front로 방어 |
| 프로세스 데스 복원 | State Restoration(값·Codable State, opt-in) | 커스텀 `Saver`+`rememberSaveable` |
| 콜드/웜 딥링크 | 단일 `.onOpenURL` Action(구분 없음) | `launchMode=singleTop`+`onNewIntent` 분기 |

**iOS는 별도 `Navigator`/`NavigationState` 홀더를 두지 않는다** — 라우팅은 리듀서의 관심사이므로 `AppFeature`가 곧 Navigator다(Android의 Compose-scoped 상태 홀더 대신 TCA State/reducer). 이유: `TestStore`로 라우팅을 결정론적으로 검증할 수 있고, 상태·정책이 한곳에 모인다. **ViewModel발(리듀서 밖) 네비게이션이 필요해지면** 그때 별도 검토 항목으로 올린다(현재는 delegate → `AppFeature` 라우팅으로 충분).

## 마치고 — 체크리스트
- [ ] 네비게이션 상태 변이가 `AppFeature` 라우팅 밖(피처/View)에 생기지 않았는가 (불변식 5)
- [ ] 새 `AppRoute` 케이스가 값 타입(Equatable/Hashable/Sendable)이고 payload가 원시 값인가; 복원 가능한가 (불변식 3·4)
- [ ] 오버레이 상태가 단일 `@Presents` optional인가 — Bool/id 분리 금지, dismiss는 `.ifLet` 자동 (불변식 1·2)
- [ ] 주 흐름=stack-based, 모달=`@Presents` 규칙을 지켰는가; 오버레이는 동시 1개인가 (§A shape)
- [ ] 딥링크 작업이면: 매처 순수 Swift + 유닛테스트, 스택 구성 단일 지점, Chat은 오버레이로, 단일 `.onOpenURL` Action (§B)
- [ ] 피처가 다른 피처를 import하지 않는가 — 이동은 `AppRoute` delegate 값으로만 (불변식 4, 가이드 §11)
- [ ] 구조가 바뀌었으면(오버레이 추가·라우팅 정책 변경·StackState 도입 등) 이 스킬 + 이식 가이드 §5, 그리고 Android parity(루트 `CLAUDE.md` 변경 이력·Android `navigation-conventions`)를 갱신했는가
