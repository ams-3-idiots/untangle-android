---
name: core-module-scaffold
description: "Untangle iOS의 core 모듈(Common, DesignSystem, UI, Navigation, AnalyticsKit, Preferences, Database, Networking)을 스캐폴딩/구현하는 절차. Module.core 팩토리 적용, Sources/Tests 패키지 구조, 접근제어(public 진입점만·나머지 internal/package), 그리고 모듈별 패턴(GRDB Database record 클라이언트, @Shared Preferences, Networking 전송 요소 제공자(주입 가능한 throwing transport @Dependency[HTTPClient] + checkResponse 언랩 + HttpResponseError/HttpErrorType/TokenProvider seam), AnalyticsClient 인터페이스+Firebase 구현, AppRoute Navigation)을 담는다. **공유 도메인 모델 모듈(Model)은 제거됨(#23) — 도메인은 피처 Domain/ 소유.** iOS core 모듈을 만들거나 데이터/네트워크/저장소 계층을 구현할 때 사용."
---

# Core Module Scaffold — iOS core 모듈 구현 절차

Android `core-module-scaffold`의 iOS 대응. 시작 전 iOS 이식 가이드 §11(계약)과 `_workspace/contracts/tuist-contracts.md`를 Read한다. **DI는 Hilt가 아니라 swift-dependencies**(런타임 DI — "missing binding" 컴파일 에러가 없음, `testValue` 미구현이 안전망).

## 확정 범위 (중요)
**확정된 것은 모듈 구조·의존성 규칙·기술 스택뿐.** 도메인 데이터 모델(Note 필드, enum 값)과 클라이언트 API의 *구체*는 미확정이다. 아래 모듈별 지침의 타입/메서드는 전부 **컴파일 가능한 최소 placeholder 예시**일 뿐 확정이 아니다. 구조(GRDB/URLSession/@Shared 배선, `@DependencyClient` liveValue/testValue 패턴, ACL)는 세우되, 도메인 형태는 최소 골격으로 두고 제품 스펙 확정 시 채운다.

## 공통 절차 (모든 core 모듈)
1. 디렉토리: `core/{Name}/Sources/{Name}/` (+ `Tests/`)
2. `core/{Name}/Project.swift` — 팩토리 한 줄 + §contract가 허용한 의존만:
   ```swift
   import ProjectDescription
   import ProjectDescriptionHelpers
   let project = Module.core(name: "{Name}", dependencies: [.target(name: "Common")]) // 허용된 것만
   ```
3. 패키지 루트: `core/{Name}/Sources/{Name}/`
4. **공개 표면을 최소화**한다 — 외부(App/feature)가 쓸 진입점 타입만 `public`, 나머지는 `internal`(또는 더 엄격히 `package`, Swift 5.9+ "같은 패키지 공유·밖에선 은닉").
5. 클라이언트는 **struct-of-closures + `@DependencyClient`**를 기본으로(protocol보다 관용적 — 부분 의존·엔드포인트별 테스트 오버라이드 가능, 미구현 `testValue` 자동 생성).

## 모듈별 구현 지침

### 도메인 모델 (공유 `Model` 모듈 없음 — #23)
- **공유 도메인 타입 모듈(`Model`)은 제거됐다.** 도메인/모델의 공통화가 결합도를 키우므로 폐기(강한 디커플링·피처 소유 도메인·얇은 공유 인프라). 도메인 타입(예: `Todo`, `Priority`, `Note`)은 각 피처가 자기 `Sources/<Feature>/Domain/`에 `internal` Swift 값 타입(`struct`/`enum`, `Sendable`, `Equatable`)으로 소유한다(피처끼리 강제 공유하지 않음, 계약 §1.5). **core 모듈은 도메인 타입 버킷을 만들지 않는다.**
- 정말 여러 피처가 공유해야 하는 도메인(예: 크로스피처 `User`)만 스코프 `<Feature>Common` 모듈/타깃으로(제한적 접근, 일반 버킷 아님·미리 만들지 않음). 시간은 `Date`, 직렬화 필요 시 `Codable`. 배치 규칙은 `feature-module-scaffold` 스킬 참조.

### core:Common (`Module.core(name: "Common")`)
- **Android의 MVI base(`BaseContract`/`BaseViewModel`)는 TCA가 대체하므로 여기서 소멸.** 남는 것은 순수 유틸(공용 확장, `Result` 헬퍼, 포맷터 등)뿐 — 얇게 유지하거나 필요 없으면 만들지 않는다(가이드 D11).
- ViewModel base·Dispatcher는 이식하지 않는다(TCA `Reduce`/`Effect.run`/controlled clock이 대응).

### core:DesignSystem (`Module.core(name: "DesignSystem")`)
- 다른 core에 의존하지 않는다(순수 디자인). `UntangleTheme` → SwiftUI 테마 토큰(Color/Font/spacing) + atom 컴포넌트(Button/Card/TextField/Chip). 미니멀·저인지부하 기조.

### core:UI (`Module.core(name: "UI")`)
- DesignSystem+Common 의존(공유 도메인 모델 없음, #23). 여러 피처가 공유하는 stateful SwiftUI 컴포넌트(ItemRow, EmptyState) + 성능 확장(`.trackScroll`) + 화면추적 modifier(`.trackScreen`, §Analytics). 한 피처 전용이면 여기 두지 말 것.

### core:Navigation (`Module.core(name: "Navigation")` — 내부 의존 0)
- 내부 의존 0(공유 도메인 모델 없음, #23). 피처 간 이동 목적지를 **값 타입 enum** `AppRoute`로 정의(`NavKey` 대응):
  ```swift
  public enum AppRoute: Equatable, Hashable, Sendable {
      case chat(itemId: String?)
      case todo
  }
  ```
- 실제 화면 등록/조립은 App의 `AppFeature`가 한다(§feature-scaffold). 여기엔 route 값 정의만. 피처는 이 값으로만 이동(feature↛feature 유지).

### core:Analytics (인터페이스 타깃 + Firebase 구현 타깃)
- **인터페이스 모듈(Firebase import 없음)**: `AnalyticsEvent`(Sendable) + `logXxx` 확장 + `@DependencyClient struct AnalyticsClient`:
  ```swift
  public struct AnalyticsEvent: Equatable, Sendable { public var name: String; public var parameters: [String: String] }
  extension AnalyticsEvent {
      public static func screenView(_ name: String, class c: String = "View") -> Self {
          .init(name: "screen_view", parameters: ["screen_name": name, "screen_class": c]) }
  }
  @DependencyClient public struct AnalyticsClient: Sendable {
      public var logEvent: @Sendable (_ e: AnalyticsEvent) -> Void
      public var setUserId: @Sendable (_ id: String?) -> Void
  }
  extension AnalyticsClient: TestDependencyKey {
      public static let testValue = Self()   // 미구현 → 예기치 못한 호출 시 실패(안전망)
      public static let previewValue = Self(logEvent: { print("[Analytics] \($0.name)") }, setUserId: { _ in })
  }
  ```
- **구현 타깃(유일하게 Firebase import — Gradle `implementation` 캡슐화 대응)**:
  ```swift
  import FirebaseAnalytics
  extension AnalyticsClient: DependencyKey {   // release @Binds → Firebase 대응
      public static let liveValue = Self(
          logEvent:  { Analytics.logEvent($0.name, parameters: $0.parameters) },
          setUserId: { Analytics.setUserID($0) })
  }
  ```
- **debug=Stub 의도 재현**: `#if DEBUG`로 `liveValue`에서 `previewValue`를 반환하거나, App 진입점 `prepareDependencies`로 오버라이드(빌드타입 @Binds 스왑의 대응 — 가이드 §4.1). SwiftUI 화면은 Firebase 자동수집 안 됨 → `.trackScreen` 수동 로깅.

### core:Preferences (`Module.core(name: "Preferences", dependencies: [.target(name: "Common")])`)
- **DataStore → `@Shared`**. 키 정의 + 전략만(값은 피처 State에서 `@Shared`로 선언):
  ```swift
  // .appStorage(UserDefaults) ≈ Preference DataStore, .fileStorage(Codable→파일) ≈ Proto DataStore
  @Shared(.appStorage("soundsOn")) var soundsOn = true
  @Shared(.appStorage("theme"))    var theme: AppTheme = .system       // RawRepresentable enum
  @Shared(.fileStorage(.settingsURL)) var advanced: AdvancedSettings = .init()
  ```
- imperative 접근만 필요하면 `UserDefaultsClient` `@Dependency` 별도. **민감정보/토큰은 `@Shared` 대상 아님** → Keychain 커스텀 `SharedKey`. 구체 키는 미확정 → 최소 골격만.

### core:Database (`Module.core(name: "Database", dependencies: [.target(name: "Common")])` + GRDB)
- **Room → GRDB**(SwiftData 아님 — `@Model` non-Sendable/`@Query` 뷰 우회가 TCA·Swift6와 충돌). record + `AppDatabase` + `DatabaseMigrator` + `NoteDatabase` `@DependencyClient`:
  ```swift
  struct Note: Codable, FetchableRecord, MutablePersistableRecord, Identifiable, Sendable {
      var id: Int64?; var content: String; var updatedAt: Date          // ← NoteEntity
  }
  @DependencyClient struct NoteDatabase: Sendable {                      // ← NoteDao(+데이터소스)
      var observeAll: @Sendable () -> AsyncStream<[Note]> = { .finished } // Flow<List<Note>> 대응
      var upsert:     @Sendable (_ note: Note) async throws -> Void
      var delete:     @Sendable (_ id: Int64) async throws -> Void
  }
  extension NoteDatabase: DependencyKey {
      static func make(_ writer: any DatabaseWriter) -> NoteDatabase {
          NoteDatabase(
              observeAll: { AsyncStream(ValueObservation
                  .tracking { try Note.order(Column("updatedAt").desc).fetchAll($0) }
                  .values(in: writer)) },                                 // 스트림당 구독자 1개
              upsert: { note in var n = note; try await writer.write { try n.save($0) } },
              delete: { id in _ = try await writer.write { try Note.deleteOne($0, key: id) } })
      }
      static var liveValue: NoteDatabase { make(try! AppDatabase.makeShared()) }
      static var testValue: NoteDatabase {                               // 인메모리·마이그레이션·디스크 무접촉
          let q = try! DatabaseQueue(); try! AppDatabase.migrator.migrate(q); return make(q) }
  }
  ```
- 마이그레이션은 `AppDatabase.migrator`(GRDB `DatabaseMigrator`, Room 마이그레이션 대응). Writer는 `DatabaseQueue`(직렬·인메모리 가능, "모르겠으면 이것") vs `DatabasePool`(WAL 동시읽기, 인메모리 불가). **record 소유·ACL은 피처 Data/**(#23): `Database`는 자기 GRDB **record** struct(영속 타입, 자기 관심사)를 소유하고 공유 Model에 의존하지 않는다 — record↔도메인 매핑(ACL)은 이 모듈이 아니라 소비 피처의 `Data/`가 자기 `Domain/` 타입으로 수행한다. record/migrator는 `internal`, 클라이언트만 `@Dependency`로 노출.

### core:Network (target/import는 `Networking` — 시스템 `Network` 충돌 회피. 의존: `Common` + 외부 `Dependencies`/`DependenciesMacros`)
- **전송 요소 제공자(#25·TEA-250)** — 서버와 직접 대화하지 않고 datasource도 없다. **Retrofit → URLSession + async/await**(Alamofire 아님 — 경계 뒤 나중 스왑 가능). 공개 API는 전송 요소만:
  ```swift
  // 구성된 공유 전송 — baseURL+공통 헤더+auth+logging 은닉. throws — 결과 래퍼(ApiResult) 없음(TEA-250).
  @DependencyClient public struct HTTPClient: Sendable {
      // 비2xx를 실패로 매핑하지 않는다(상태 판정은 피처의 checkResponse). URLError(오프라인/전송)는 무매핑 그대로 throw.
      public var send: @Sendable (_ path: String, _ method: String, _ body: Data?) async throws -> (Data, URLResponse)
  }
  // 언랩 헬퍼 — Android checkResponse 미러: 2xx→body 반환 / 비2xx→HttpResponseError throw (+변환 오버로드)
  public func checkResponse(_ data: Data, _ response: URLResponse) throws -> Data
  public func checkResponse<T>(_ data: Data, _ response: URLResponse, transform: (Data) throws -> T) throws -> T

  public struct HttpResponseError: Error, Sendable {        // ← Android HttpResponseException 미러
      public let status: HttpResponseStatus                  // coarse enum(미모델 코드는 .unknown 폴백)
      public let rawCode: Int; public let url: String?
      public let errorBody: String?                          // 서버 에러 본문 — HttpErrorType 매칭 대상
  }
  public protocol HttpErrorType: Sendable {                  // 피처 소유 에러 enum seam(공유 에러 enum 없음)
      var type: String { get }                               // 키 관례 "api.<feature>.<reason>"
      var errorMsg: String { get }
      var isHandledOnDomain: Bool { get }
  }  // + HttpResponseError.matchErrorTypeOrNil<E>() 매칭 · isCommonErrorHandling(401/404/5xx 공통 정책)
  public protocol TokenProvider: Sendable { func currentToken() async -> String? }  // 기본 NoOpTokenProvider
  ```
- **소유 경계**: 엔드포인트 서비스·Codable DTO·DTO→도메인 ACL·**3계열(HttpResponseError/URLError/기타)→도메인 에러 번역**은 전부 **피처 `Data/` 소유** — 이 모듈에 두지 않는다(공유 성공 래퍼 `NetworkResponse`·공유 DTO 없음). `ConfiguredTransport`는 `internal`. `testValue`/`previewValue`는 `@DependencyClient` 미구현(throwing 클로저라 기본값 불요 — 호출 시 issue+throw). **Firebase/Firestore 백엔드**는 같은 전송 `@Dependency` 뒤에 숨긴다 — `liveValue`만 URLSession↔Firestore로 바뀌고 test/preview는 여전히 가짜 주입. Firestore 타입을 절대 State에 누설 금지(DTO는 피처 edge에만). 구체 엔드포인트는 백엔드 계약 확정 시 피처가 소유.

## 마치고
- 구현한 공개 API를 contracts 파일에 기록:
  - foundation(Common/DesignSystem/UI/Navigation) → `_workspace/contracts/core-foundation-api.md`(AppRoute, DesignSystem 진입점)
  - data(Database/Network/Preferences) → `_workspace/contracts/core-data-api.md`(`@DependencyClient`·transport 시그니처, `checkResponse`/`HttpResponseError`/`TokenProvider`, GRDB record)
- 해당 모듈 `tuist generate` 후 빌드/`swift build` 통과 확인(가능 시). 팩토리/카탈로그 문제는 `gradle-architect`(iOS: tuist 담당)에 요청.

## 함정
- **피처가 쓸 것을 과하게 `internal`로 막지 말 것** — `@DependencyClient`/`AppRoute`/`AnalyticsEvent`/`HTTPClient`/`checkResponse`/`HttpResponseError`/`HttpErrorType`/`TokenProvider`는 `public`. 반대로 구현 디테일(record, transport 래퍼, migrator)은 `internal`/`package`로 가둘 것. DTO는 core가 아니라 **피처 `Data/`** 소유.
- 피처 `Domain/` 도메인 타입에 Firebase/GRDB/Foundation-heavy 의존을 들이지 말 것(순수 값 타입 유지, `Sendable`). 공유 `Model` 모듈은 제거됨(#23) — core에 도메인 버킷을 다시 만들지 말 것.
- `previewValue`/`testValue`는 Xcode 프리뷰/테스트용이지 debug 디바이스 빌드용이 아니다 — 빌드타입 스왑은 `#if DEBUG` 또는 `prepareDependencies`로.
- `FirebaseFirestore`/`FirebaseAnalytics`를 **테스트 타깃에도 링크**해야 "Missing FirebaseCore" 회피.
- struct-of-closures가 기본. protocol을 쓰면 부분 의존·엔드포인트별 오버라이드를 잃는다.
