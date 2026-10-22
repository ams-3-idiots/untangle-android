---
name: navigation-conventions
description: "Untangle 런타임 네비게이션(Navigation 3)의 정본 — 탭별 스택 + 출발 탭으로 돌아가는 탭(`backToOriginKeys`) 모델의 불변식 enforcement layer. 화면/라우트/NavKey·탭 추가, Navigator·NavigationState 수정, 탭 전환·뒤로 가기 동작 변경, 백스택 조작(push/pop/bring-to-front/중복 키), 딥링크·App Links 도입, 프로세스 데스 복원(Saver/rememberSaveable) 작업 시 반드시 먼저 Read. 후속 요청(네비게이션 수정·보완·재검토·회귀·버그·'다시'·이전 결과 개선)에도 반드시 다시 사용. 경계: 피처 모듈/Route 파일/entry 헬퍼 '스캐폴딩' 절차는 feature-module-scaffold 소관 — 이 스킬은 런타임 모델·불변식·딥링크 설계의 정본이다."
---

# Navigation Conventions — Untangle 런타임 네비게이션 정본

Navigation 3에는 NavController가 없다 — 백스택·딥링크는 전부 **앱 코드가 소유**하며, 그 규칙의 단일 출처가 이 스킬이다. Navigator/NavigationState를 고치거나 화면·라우트를 추가하기 전에 반드시 아래 실코드를 Read하라. 이 스킬은 규칙·근거만 담고 코드의 현재 모양은 담지 않는다 — 모양의 정본은 아래 파일, `core/navigation/CLAUDE.md`, 테스트다:

- `core/navigation/src/main/kotlin/com/untangle/core/navigation/Navigator.kt`
- `core/navigation/src/main/kotlin/com/untangle/core/navigation/NavigationState.kt`
- 키 정의: 그 화면을 가진 feature의 api 모듈(`git grep -n -E ': (NavKey|RequestKey)' -- 'feature/*/api/*'`)
- `core/navigation/src/main/kotlin/com/untangle/core/navigation/request/NavRequest.kt`
- 소비 지점: `app/src/main/java/com/untangle/app/MainActivity.kt`의 `UntangleApp()`

스캐폴딩(Route 파일·`EntryProviderScope` entry 헬퍼·MVI 배선 절차)은 `feature-module-scaffold` 스킬 소관이다. 모듈 의존 규칙(피처 간 이동은 목적지 api의 키로만)은 `module-dependency-contract`가 정본이다. 여기서는 **런타임 모델과 불변식**만 다룬다.

## A. 네비게이션 모델 정본 (실코드 기반)

### 탭 위상
최상위 루트(탭)마다 스택이 있고, 그리는 탭의 순서는 `topLevelStack`이 정한다. 스택·`topLevelStack`의 모양은 `core/navigation/CLAUDE.md`가 정본이다. 지킬 규칙:

- **탭별 스택**: 탭마다 자기 스택을 갖고, 탭을 바꿔도 다른 탭의 스택과 entry(ViewModel·저장 상태)는 남는다. 시작 전 화면(로그인)은 탭 스택 밖의 시작 전 스택에 있다. fresh 상태는 인증 판정 뒤 초기 목적지를 받아 만든다.
- **오버레이는 없다**: 모든 목적지는 탭 스택의 entry다. 화면 위에 얹히는 시트·다이얼로그는 그 화면을 가진 피처의 상태이고 `NavigationState`·`Navigator`는 그것을 모른다(불변식 1).
- **출발 탭으로 돌아가는 탭**: app이 넘긴 `backToOriginKeys`의 탭(채팅)은 루트에서 뒤로 가면 들어오기 직전의 탭으로 돌아간다. 다른 탭은 뒤로 가면 시작 탭으로 돌아간다(불변식 2).
- **외부 진입 요청**: 알림·위젯이 탭 안의 상세·오늘 같은 상태를 여는 요청은 `NavigationState`의 별도 값이 아니라 탭 키의 직렬화 가능한 인자다(불변식 9).
- NavKey는 전부 kotlinx `@Serializable`이다. 탭 키는 `Navigator`가 클래스로 같은 목적지를 판정한다.

### Navigator = 유일한 변이 지점
화면·피처·app 셸 어디서도 `backStack`을 직접 조작하지 않는다. 변이는 전부 `Navigator`를 경유한다. 정책의 정본은 `Navigator.kt`와 `NavigatorTest`이고, 어기면 깨지는 정책은 다음과 같다:

- **탭 키는 클래스로 탭을 고르고 지금 탭만 바꾼다.** 키에 인자(요청)가 생겨도 같은 탭이다.
- **요청 없는 탭 키(하단 바 이동)로 이미 쌓인 탭에 가면 쌓인 스택을 그대로 둔다** — 새 키로 갈아 끼우면 아직 처리하지 않은 요청이 사라진다. 요청이 있는 탭 키는 그 탭의 스택을 그 키 하나로 바꾼다.
- **같은 목적지는 이어 그린 목록에 한 번만 존재한다**(아래 "중복 키/백스택 주의"). 탭이 아닌 키는 지금 탭 스택에 쌓고 다른 탭 스택에 있던 같은 키는 뺀다.
- **외부 진입(알림·위젯)도 `navigate`로 이동한다.** 목적지 탭의 스택만 바뀌고 다른 탭의 스택은 유지하는 일반 이동 규칙을 그대로 쓴다.
- **`goBack`은 탭 스택에 루트 위가 있으면 pop하고, 시작 탭이 아닌 탭의 루트면 그 앞의 탭(`backToOriginKeys` 탭이면 출발 탭)으로 돌아가며, 시작 탭의 루트뿐이면 throw하지 않고 no-op으로 시스템 back에 양보한다.**

**`Navigator`는 feature impl의 entry 함수까지만 내려간다.** entry가 화면 콜백을 파일 아래 private `Navigator` 확장 함수에 잇고, 화면 Composable과 ViewModel은 NavKey와 `Navigator`를 import하지 않는다. ViewModel은 키 대신 의도 효과(예: 설정 열기)를 내고, 그 테스트는 의도를 검증한다. 이동 대상이 바뀌어도 화면 코드와 테스트가 흔들리지 않고, 피처 간 엣지가 entry 파일에서만 보인다.

### 불변식 (위반 = 회귀)

1. **화면 위의 일시 레이어(시트·다이얼로그)는 `NavigationState`·`Navigator`에 두지 않는다.** 그 화면을 가진 피처가 자기 상태로 연다. `Navigator`가 시트를 알면 상태 필드·Saver·back 우선순위·app의 렌더 지점이 함께 늘고, 다른 곳으로 이동하는 쪽마다 시트를 먼저 내려야 한다. 대화처럼 탭 사이를 오가며 유지돼야 하는 표면은 탭 목적지로 만든다.
2. **출발 탭은 별도 필드가 아니라 `topLevelStack` 끝에 덧붙인 루트로 표현한다.** `backToOriginKeys` 탭으로 갈 때 `topLevelStack`을 비우지 않고 루트를 덧붙여, 저장값 하나로 회전과 프로세스 복원을 함께 견딘다. "출발 탭" 필드를 따로 두면 스택과 어긋난 상태가 표현 가능해진다. 출발 탭을 되살릴 수 없으면(이전 버전의 저장 상태 등) 시작 탭으로 돌아간다. 정본은 `NavigatorTest`·`NavigationStateTest`다.
3. **프로세스 데스 생존 — Saver 함정.** NavKey는 kotlinx `@Serializable`이지 `Parcelable`/`java.io.Serializable`이 아니므로 **`rememberSaveable`의 기본 autoSaver가 Bundle에 저장하지 못한다**. 그래서 `NavigationState`는 시작 전 스택·탭 스택들·`topLevelStack`을 JSON 문자열 **하나**로 저장·복원한다(`NavigationState.kt`의 `navigationStateSaver`). 쪼개 따로 저장하지 않는다 — 하나만 읽지 못했을 때 나머지와 어긋난 상태가 남는다. **하나라도 읽지 못하면**(키를 옮기거나 이름을 바꿔 클래스 이름을 찾지 못함, 탭 수가 다름 등) 저장 상태를 전부 버리고 처음 키부터 시작한다. 그래서 키에 `@SerialName`을 고정하거나 복원 호환용 키를 남기지 않는다. **새 보존 상태는 이 저장값에 넣는다** — `@Serializable` 타입을 `rememberSaveable`에 따로 넣으면 같은 함정에 걸린다.
4. **Route는 피처의 public 진입점, NavKey 정의는 그 화면을 가진 feature의 api 모듈, 피처 간 이동은 목적지 api의 키로만.** 다른 feature의 api 키는 참조해도 되지만, 다른 feature의 impl을 import하면 즉시 위반(`module-dependency-contract` §1.1). 새 NavKey는 반드시 `@Serializable`로 선언(3번 및 백스택 저장 전제).
5. **app은 렌더만.** `UntangleApp()`은 `navigator.state`를 **읽어서 그리기만** 한다 — 백스택은 `NavDisplay`로 그린다. `entryProvider`는 feature impl의 entry 함수 호출만 갖고, app은 키 역할 집합(최상위 루트·`backToOriginKeys`·시작 전 키)을 넘길 뿐이다. 탭을 바꿀지·쌓을지·어느 탭으로 돌아갈지 같은 판단은 전부 Navigator 소관. app에 `if (…) backStack.add(…)` 류 분기가 생기면 위반.
6. **시스템 back도 Navigator를 지난다 — `NavDisplay`에 `onBack = navigator::goBack`.** `NavDisplay`의 기본 `onBack`은 백스택을 직접 pop해 규칙 5의 "변이는 전부 Navigator 경유"를 우회한다. 스택이 1이면 `goBack`은 no-op이고 `NavDisplay`도 그때 핸들러를 끄므로 루트 동작은 같다.
7. **엔트리 스코프 ViewModel — `entryDecorators`에는 `rememberSaveableStateHolderNavEntryDecorator`(navigation3-runtime)와 `rememberViewModelStoreNavEntryDecorator`(lifecycle-viewmodel-navigation3)를 함께 넘긴다.** 후자가 없으면 엔트리 안의 `hiltViewModel()`이 **Activity 스코프**로 해석돼 목적지를 떠나도 그 화면의 상태(열린 시트 플래그 등)가 살아남는다. 전자를 전제하므로 둘을 함께 넘겨야 하고, 명시하는 순간 기본값(전자 하나)이 사라진다. 탭 루트는 pop되지 않고 `rememberStackEntries`가 그리지 않는 탭 스택까지 꾸미므로 탭 루트의 ViewModel은 앱 수명 내내 산다 — **엔트리 스코프는 "떠나면 정리"를 보장할 뿐 "탭을 바꾸면 상태가 리셋된다"를 뜻하지 않는다**(탭 화면 상태의 수명은 그 피처가 따로 책임진다).
8. **화면 전환은 `NavDisplay` 한 곳에서 정한다.** `transitionSpec`·`popTransitionSpec`·`predictivePopTransitionSpec` 세 개를 **모두** 넘긴다(`core:navigation`의 `util/ScreenTransitions.kt`가 기본 전환을 내놓는다). 시스템 스플래시는 백스택 목적지가 아니므로 전환·여백 예외를 두지 않는다. entry별 콘텐츠 wrapper와 데코레이터 순서는 유지한다. 지정하지 않으면 Nav3 기본값이 push·pop과 스와이프 back을 서로 다른 모양으로 그려 **같은 뒤로가기가 버튼과 제스처에서 다르게** 보인다. predictive는 스와이프 edge를 받더라도 쓰지 않고 pop과 같은 결과를 내야 한다. `entry<X>(metadata = NavDisplay.transitionSpec { … })` 목적지별 오버라이드는 **쓰지 않는다** — 열면 화면마다 다시 갈라진다.
9. **외부 진입 요청은 탭 키의 직렬화 가능한 인자(`RequestKey.request`)로 싣고, 받는 ViewModel이 요청 `id`로 한 번만 처리한다.** 요청은 원시 값과 진입마다 `newRequestId()`로 새로 만든 `id`만 갖는다. 키는 처리 뒤에도 백스택에 남으므로 받는 ViewModel이 처리한 마지막 `id`를 `SavedStateHandle`에 기록해 같은 `id`를 거른다(재구성·회전·프로세스 종료 뒤 복원). `Navigator`는 요청의 종류를 모르고 `request == null` 여부만 읽는다. 상세 전용 NavKey는 두지 않는다 — 상세는 화면이 아니라 탭 안의 시트라 탭의 시트 상태와 이중 관리가 된다.
10. **초기 목적지와 제품 홈을 혼동하지 않는다.** app의 시작 조립은 기존 Activity ViewModel의 인증 상태를 입력받고, `Loading` 동안 네비게이션을 만들지 않는다. fresh 초기 목적지는 인증이면 홈, 미인증이면 로그인이다. 회전·프로세스 복원은 기존 Saver 형식과 제품 탭·상세를 보존하되, 미인증 제품 스택은 콘텐츠 생성 전에 로그인으로 바꾼다. 저장값을 읽지 못하면 인증 판정에 따른 초기 목적지로 시작한다(불변식 3). 시작 전용 ViewModel이나 ViewModel의 목적지 키를 두지 않는다. 시스템 스플래시는 최초 목적지 레이아웃까지 유지한다. 초기화·복원의 정본은 `NavigationState.kt`·`NavigationStateTest`·app의 `UntangleAppStateTest`·`UntangleAppStartupTest`, 시작 조립은 app의 `UntangleApp.kt`다.

### 새 화면 추가 — shape 2가지

**판단 기준**: 그 화면이 *목적지*(뒤로가기로 떠나는, 화면 전체를 차지하는 스택 항목)인가, *일시적 레이어*(현재 화면 위에 얹히고 dismiss로 사라지는 시트/다이얼로그)인가. 후자는 NavKey를 만들지 않고 그 화면 피처의 시트 상태로 둔다(불변식 1). 목적지는 하단 바에 놓이면 탭 목적지, 아니면 백스택 라우트다.

**shape 1 — 백스택 라우트** (예: 설정, 상세 화면):
1. 그 화면을 가진 feature의 api 모듈에 `@Serializable` NavKey 추가 (args는 프로퍼티로 — typed). `Navigator` 이동 확장 함수(`navigateTo…`)는 api에 두지 않고, 그 이동을 부르는 entry 파일 맨 아래에 `private`으로 둔다. 목적지 api는 키·키 인자 타입만 내놓으며, impl끼리 의존할 수 없어 같은 목적지로 가는 함수가 파일마다 중복되는 것은 의도다.
2. `Navigator.navigate`는 기본적으로 손대지 않는다 — 신규 키는 자동으로 "같은 목적지는 한 번만" 정책을 탄다. 특수 정책이 필요할 때만 분기를 더한다.
3. app `entryProvider`에 피처의 entry 함수(`Navigator`를 받는다) 등록 — 누락은 컴파일이 못 잡고 그 목적지로 이동할 때 런타임에 크래시한다.
4. 피처 public Route 컴포저블 + entry 헬퍼는 `feature-module-scaffold` 절차대로.

**shape 2 — 탭 목적지** (예: 할 일·계획·채팅):
1. `@Serializable` NavKey 추가는 동일. 다른 화면이 요청을 실어 그 탭을 열어야 하면 `RequestKey`로 선언한다(불변식 9).
2. app의 최상위 루트 목록(`navigation/TopLevelNavItem`)에 등록한다 — 목록 순서가 하단 바 순서다. 루트에서 뒤로 가면 출발한 탭으로 돌아가야 하면 `backToOriginKeys`에도 넣는다(불변식 2).
3. 탭 entry는 `entry<…>(clazzContentKey = …)`로 contentKey를 클래스 이름에 고정한다(아래 "중복 키/백스택 주의").
4. 탭 수가 바뀌면 이전 버전의 저장 상태를 읽지 못해 처음 키부터 시작한다(불변식 3) — 의도이며 호환 코드를 두지 않는다.

### 중복 키/백스택 주의
Nav3 `NavDisplay`는 contentKey가 중복되면(같은 NavKey 인스턴스가 스택에 2번) 크래시한다. **같은 목적지는 백스택에 최대 1번만 존재해야 한다** — `Navigator.navigate`가 이를 지키므로 그 분기를 제거·우회하지 말 것. 정본은 `Navigator.kt`와 `NavigatorTest`다. 탭 키(탭 루트와 클래스가 같은 키)는 클래스로 같은 목적지를 찾으므로 키에 인자가 생겨도 같은 탭은 하나만 쌓이고, 탭 entry는 `entry<…>(clazzContentKey = …)`로 contentKey를 클래스 이름에 고정해 인자가 바뀌어도 화면 상태와 ViewModel이 유지된다. 탭이 아닌 `data class` NavKey는 args가 같으면 동일 키임에 주의 — args가 다르면(`XxxRoute("a")` vs `XxxRoute("b")`) 서로 다른 키로 취급돼 공존 가능하다. 이것이 문제가 되는 화면(동일 상세의 다중 인스턴스 등)은 키 설계 단계에서 판단하라.

## B. 외부 진입 링크 — 알림·위젯 링크(구현됨)와 일반 딥링크(미구현)

### 1. 현재 구조 — 목적지 피처가 해석하고, app은 핸들러 집합만 쓴다
- **계약은 `core:deeplink`, 구현은 목적지 피처다.** 출처(알림·위젯)는 링크 인터페이스에 출처와 진입 값을 넘겨 링크를 만들고, 목적지 피처가 `EntryLinkHandler`로 링크를 탭 키로 해석한다. 정본: `core/deeplink/CLAUDE.md`·`core/deeplink/src/main/kotlin/com/untangle/core/deeplink/EntryLinks.kt`, 계획 탭의 구현은 `feature/plan/CLAUDE.md`·`feature/plan/impl/src/main/kotlin/com/untangle/feature/plan/PlanEntryLinks.kt`.
- **흐름**: 출처가 링크를 만들어 인텐트에 싣는다 → app이 핸들러 집합으로 판별해 보관한다 → 인증된 제품 스택에서만 핸들러가 탭 키로 해석하고 `Navigator.navigate`로 넘겨 소비한다. 시작 시 알려진 보류 링크는 콘텐츠 생성 전에 적용·소비하고, 세션이 없으면 보류한다. 웜 진입은 기존 entry 스코프를 유지한다. app은 링크 형식·출처 이름·요청 타입을 모른다(§B.2 불변식 1·2). app 쪽 단계의 정본은 `app/CLAUDE.md`.
- **패턴은 Navigation 3 1.2.0 `UriDeepLinkMatcher`로 맞춘다.** 패턴 변수는 `@Serializable` 링크 타입이 받는다 — 경로 변수는 `{이름}`, 파라미터는 `이름={이름}`으로 쓰고 변수 이름은 링크 타입의 필드 이름과 같아야 한다. `DeepLinkUri`가 `android.net.Uri`라 해석 테스트는 Robolectric이다(`PlanEntryLinksTest`가 선례).
- **목적지 피처에 진입을 더하는 절차**: 그 피처의 `EntryLinkHandler` 구현(계획 탭은 `PlanEntryLinks`)에 패턴·링크 타입·분기를 더한다. `core:navigation`과 app은 고치지 않는다. 출처가 새 링크를 만들어야 하면 목적지 피처의 링크 인터페이스(계획 탭은 `core:deeplink`의 `PlanLinks`)에 만드는 함수를 더한다.
- **링크 형식**: `untangle://{route}/{경로}?source={출처}&…`. scheme은 `untangle` 하나, host(route)는 목적지 피처, 출처는 `source` 파라미터다. `source`는 패턴에 적지 않아 목적지를 고르는 데 쓰이지 않는다. 만드는 모든 링크에 `source`를 붙이고(빠지면 계측에서 조용히 빠지므로 테스트로 확인) 맨 앞에 두며, 나머지는 키 이름순이고 값이 없는 파라미터는 쓰지 않는다. 옛 scheme은 만들지 않고 받기만 한다(§B.2 불변식 9).
- **경로 규칙**: route 아래는 서버 API처럼 복수형 자원 이름과 ID로 짓는다 — 할 일은 어느 목적지에서나 `tasks/{taskId}`, 여러 단어 자원 이름은 소문자와 하이픈. ID는 경로에, 부가 정보와 진입 값은 파라미터에 둔다(ID가 파라미터에 있으면 목적지가 경로만 보고 자원을 고르지 못한다). 자원에 대한 화면 동작은 그 경로 아래 고정 이름으로 둔다(추가 시트는 `tasks/add`). 고정 이름은 그 패턴에 경로 변수가 없을 때만 ID 변수와 같은 자리에 둔다 — `tasks/{taskId}/subtasks/add`처럼 경로 변수가 있으면 같은 자리에 변수가 있는 패턴(`tasks/{taskId}/subtasks/{subtaskId}`)과 마디 수를 다르게 짓는다. 마디 수가 같으면 아래 대조 기준의 마지막 항목에 따라 고정 이름이 ID로 해석된다.
- **Navigation 3 1.2.0 matcher의 대조 기준**(navigation3-runtime 1.2.0 소스로 확인 — 라이브러리를 올리면 다시 확인한다):
  - scheme·host·고정 경로 마디는 대소문자를 구분하지 않고 비교하며 모두 같아야 맞는다. 경로 마디의 개수와 끝의 `/` 여부도 같아야 맞는다.
  - `{이름}` 마디의 값은 디코딩해 같은 이름의 필드로 넘긴다. 빈 마디도 맞고 값은 빈 문자열이 된다.
  - 패턴에 적은 파라미터가 URI에 있으면 추출하고, 없으면 필드의 기본값을 쓰며, 기본값도 없으면 맞지 않는다. 패턴에 적지 않은 파라미터는 무시한다.
  - 여러 패턴이 맞으면 변수가 없는 경로, 경로 변수가 많은 패턴, 추출한 값이 있는 패턴, 추출한 값이 많은 패턴 순으로 우선한다.

### 2. 불변식 (위반 = 회귀)
정본의 잠금: 목적지 피처의 `EntryLinkHandler` 테스트(계획 탭은 `PlanEntryLinksTest`)와 app의 `EntryLinkHandlersTest`.

1. **링크의 패턴과 해석은 목적지 피처가 갖고, 다른 모듈은 `core:deeplink`의 인터페이스로만 다룬다.** 목적지 피처 밖에서는 링크 문자열을 잇거나 쪼개지 않는다 — 출처는 링크 인터페이스에 출처와 진입 값을 넘겨 링크를 만들고, app은 받은 링크를 핸들러 집합에 넘겨 탭 키를 얻는다. 문자열을 따로 이어 붙이면 해석하는 패턴과 형식이 어긋나도 드러나지 않는다.
2. **출처 피처는 목적지의 키·요청 타입·링크 타입을 모른다.** 키를 만들려면 `core:navigation`과 목적지 api에 의존해야 하는데 `module-dependency-contract` §2의 규칙이 금지한다.
3. **핸들러끼리 패턴의 scheme과 host가 겹치지 않는다.** Hilt 집합은 순서가 없어 두 핸들러가 같은 링크에 맞으면 어느 탭으로 갈지 정해지지 않는다. app의 `EntryLinkHandlersTest`가 잠근다.
4. **어느 핸들러에도 맞지 않거나 할 일 ID가 빈 링크는 보관하지 않는다.** 이동할 목적지가 없다.
5. **PendingIntent의 동일성을 가르는 값(할 일 ID)은 URI 경로에 둔다.** extra로 옮기면 다른 할 일의 PendingIntent가 서로를 덮어쓴다.
6. **한 피처 안에서 여러 패턴이 맞으면 Navigation 3 결과 순서에서 가장 앞선 것을 고르고, 순위가 같으면 목록 앞의 것을 고른다.** 발행 링크 하나에 변수가 있는 경로가 둘 이상 맞으면 테스트가 실패해야 한다 — Navigation 3는 변수가 있는 경로끼리 고정 마디의 개수가 아니라 경로 변수와 추출한 값의 개수로 순서를 정하므로 그런 링크는 의도와 다른 타입으로 해석될 수 있다.
7. **받지 않는 값(빈 할 일 ID)은 맞춘 결과에서 걸러 맞지 않은 것으로 본다. 링크 타입의 생성자에서 검사하지 않는다.** Navigation 3 matcher는 `DeepLinkDecoderException`만 잡으므로 생성자가 던진 예외는 앱을 죽인다.
8. **패턴에 적은 파라미터는 링크 타입에서 기본값을 가진다**(nullable만으로는 선택 인자가 아니다). 기본값이 없으면 그 파라미터가 빠진 링크는 맞지 않는다. 빠질 수 있는 진입 값은 패턴에 적지 않고 URI 원문에서 읽는다.
9. **패턴은 지금과 이전 버전의 발행 코드가 만든 링크를 모두 받아야 한다.** 받지 못하면 이미 게시된 알림과 그려진 위젯의 링크가 열리지 않는다. 발행 코드가 만들지 않는 링크는 받지 않아도 된다.
10. **`source`와 진입 값 파라미터 이름은 서로, 그리고 패턴에 파라미터로 적은 변수 이름과 겹치지 않게 짓는다.** 겹치면 한 링크에 같은 키가 두 번 들어가, URI 원문에서는 앞의 값만 읽히고 matcher는 두 값을 한 변수로 함께 꺼낸다.
11. **출처는 새 링크면 `source` 값, 옛 링크면 scheme으로 판정하고, 그 출처가 만드는 링크에만 그 출처의 진입 값을 싣는다.** `source`가 없거나 모르는 값이거나 그 출처가 만들지 않는 링크는 진입 값 없이 목적지로 간다 — MainActivity는 런처라 다른 앱도 임의의 `source`를 붙여 보낼 수 있고, 그 링크를 기록하면 그 출처의 집계가 틀어진다. 생성 실수로 링크가 열리지 않는 것이 계측 하나가 빠지는 것보다 나쁘므로 진입 값이 없어도 목적지로는 보낸다.

### 3. 미구현 — 일반 딥링크(App Links)와 synthetic 백스택
위 §B.1의 알림·위젯 링크는 기존 제품 백스택에 탭 키를 일반 이동하는 `navigate`로 끝난다. 아래는 부모 체인이 있는 목적지나 https 딥링크를 도입할 때 따를 설계이며 **아직 구현되지 않았다.** 링크 → 탭 키 해석은 도입 시에도 §B.1의 `EntryLinkHandler`로 한다.

**콜드 스타트 — synthetic backstack**
- `intent.data`를 매칭 → **부모 체인을 포함한 전체 스택을 단일 소스 함수에서 구성**(예: 상세 딥링크 → `[TodoNavKey, DetailNavKey(id)]`). 미매칭·null → `[TodoNavKey]` fallback. 스택 구성 로직이 두 군데 이상 생기면 위반.
- 콜드 스타트도 app 시작 조립의 인증 판정을 우회하지 않는다. synthetic 스택의 적용 시점과 API는 도입할 때 별도로 정하되, 인증 판정 전에 제품 백스택을 만들면 안 된다.
- **탭 목적지는 synthetic 부모 체인을 만들지 않는다**: 링크를 요청이 실린 탭 키(예: `ChatNavKey(request)`)로 해석해 `navigate`로 넘긴다. 탭 스택의 바닥은 언제나 그 탭 루트다.

**웜 스타트 — singleTop + onNewIntent**
- `MainActivity`의 `singleTop`·`onNewIntent`가 외부 진입의 콜드·웜 단일 접점이다(정본: `app/CLAUDE.md`). 부모 체인을 포함한 재구성은 미구현이다.
- **leaf 딥링크**: 기존 스택 보존 + bring-to-front. `Navigator.navigate`가 이미 이를 구현하므로(§A 중복 키) **웜 스타트 leaf는 `navigator.navigate(matchedKey)` 호출로 충분**하다 — Nav3 contentKey 중복 크래시도 같은 정책이 막고, 알림·위젯 외부 진입도 이 경로를 쓴다.
- **탭 루트 딥링크**: 요청 없는 탭 키는 그 탭의 쌓인 스택을 유지한다(§A). 루트만 보여야 하는 링크가 생기면 별도 코드를 만들지 말고 Navigator 정책을 먼저 정하라.

**매니페스트·검증**
- App Links intent-filter(`android.intent.action.VIEW` + `autoVerify`)는 **app 매니페스트 소유**(피처에 두지 않는다)이고 도메인은 제품 미확정이므로 도입 시 확정해 기입.
- 에뮬레이터에서 VIEW 암시 인텐트는 verified 도메인이 없으면 앱으로 라우팅되지 않는다 — **explicit component `-n` 지정이 필요**하다.
- 스모크 테스트 템플릿(`<applicationId>`는 `app/build.gradle.kts`의 applicationId에 개발 빌드면 dev flavor의 `applicationIdSuffix`를 붙인 값, `<MainActivity FQCN>`은 `com.untangle.app.MainActivity` — namespace와 소스 패키지가 달라 축약형 `.MainActivity`는 쓸 수 없다):
  ```bash
  adb shell am start -W -a android.intent.action.VIEW \
    -d "https://<도메인>/todo/abc123" \
    -n <applicationId>/<MainActivity FQCN>
  ```
  콜드/웜 각각 검증: 앱 종료 후 실행(콜드 → synthetic 스택 확인), 홈 화면 띄운 채 재실행(웜 → 스택 보존+bring-to-front 확인), 이후 back 눌러 부모 체인 순서 확인.

## C. AndroidArchi와의 설계 차이 (혼동 방지)

| 축 | Untangle (이 저장소) | AndroidArchi (레퍼런스) |
|---|---|---|
| 라우트 타입 | 목적지별 **typed NavKey**(`@Serializable` data class/object, args=프로퍼티) | 단일 `GenericNavKey` + path 문자열 dispatch |
| 라우팅 결정 | `Navigator`가 키 타입으로 분기 | 중앙 레지스트리(path → 화면) |
| 상태 홀더 | `Navigator`/`NavigationState` — **Compose 스코프**(`rememberNavigator`) | 채널 기반 **Singleton** `NavigationHelper`(ViewModel/UseCase에서 네비게이트 가능) |
| 네비게이트 발신 | feature impl의 entry 파일 아래 private `Navigator` 확장 함수가 목적지 api의 키로만(화면·ViewModel은 의도 콜백·효과) | 어느 계층에서든 helper 호출 |

**Untangle은 typed 방식을 유지한다.** 이유: 컴파일 타임 안전(args 오타가 타입 에러로 잡히고 문자열 키 유실 함정이 원천 차단됨) + 피처 소유 원칙(중앙 레지스트리는 공통 버킷화된다). AndroidArchi 패턴을 "참고"하더라도 GenericNavKey·Singleton helper를 들여오지 말 것. **ViewModel발 네비게이션이 필요해지면** 그때 별도 검토 항목으로 올린다(지금은 의도 SideEffect → Route 콜백 → entry의 `Navigator` 확장 함수로 충분).

## 마치고 — 체크리스트
- [ ] 백스택 변이가 Navigator 밖에 생기지 않았는가 (불변식 5)
- [ ] 화면 Composable·ViewModel이 NavKey·`Navigator`를 import하지 않고, 이동은 entry 함수에서만 하는가
- [ ] 새 NavKey가 `@Serializable`이고 그 feature의 api에 있는가; 새 보존 상태를 `navigationStateSaver`의 저장값에 넣었는가 (불변식 3)
- [ ] 화면 위 시트·다이얼로그를 `NavigationState`·`Navigator`에 넣지 않았는가 (불변식 1)
- [ ] 출발 탭으로 돌아가는 탭을 별도 필드 없이 `backToOriginKeys`로 표현했는가 (불변식 2)
- [ ] `navigate`의 "같은 목적지는 한 번만"·요청 없는 탭 키의 스택 유지 정책을 우회하지 않았는가 (§A 중복 키)
- [ ] fresh/복원 경로가 인증 판정을 기다리고 미인증 제품 콘텐츠를 생성하지 않으며, 복원 상태와 보류 링크 처리 순서를 지키는가 (불변식 10·§B.1)
- [ ] 외부 진입 요청이면: 탭 키의 `request`(원시 값 + 진입마다 새로 만든 `id`)로 싣고 받는 ViewModel이 `SavedStateHandle`의 마지막 처리 `id`로 한 번만 처리하는가 — 상세 전용 NavKey 금지, `Navigator`는 요청의 종류를 모른다 (§A 불변식 9)
- [ ] 외부 진입 링크 작업이면: 패턴·해석은 목적지 피처의 `EntryLinkHandler`(Nav3 `UriDeepLinkMatcher`)와 Robolectric 테스트에 두고, 다른 모듈은 `core:deeplink`로만 다루며, `core:navigation`·app은 고치지 않았는가 (§B.1·§B.2)
- [ ] 일반 딥링크(미구현 설계) 도입이면: synthetic 스택 단일 소스, 탭 목적지는 요청이 실린 탭 키로 (§B.3)
- [ ] 불변식·절차 자체가 바뀌었으면 이 스킬을 고쳤는가 — 코드 구조만 바뀌었으면 해당 모듈 `CLAUDE.md`와 변경 이력(`docs/decisions/changelog.md`)에 반영했는가, iOS parity issue(`cross-repo-parity`)를 만들었는가
