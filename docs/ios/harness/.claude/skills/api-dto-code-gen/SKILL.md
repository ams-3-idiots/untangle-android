---
name: api-dto-code-gen
description: "예시 JSON 응답 → 피처 데이터 레이어(iOS) 생성 절차의 정본. 방어적 DTO(Codable, decode-tolerant·전 필드 Optional, Data/Remote/DTO) · 피처 소유 엔드포인트 서비스(Data/Remote/Service, 주입된 HTTPClient로 throwing 호출) · RemoteDataSource(Data/Remote/DataSource: send+checkResponse 언랩→DTO 반환) · DTO→도메인 ACL 매핑(init(dto:), Data/Remote/DTO) · offline-first Repository 구현(Data/Repository/, do-catch 단일 에러 번역 지점·impl factory) · @Dependency 배선(Data/DI/: DependencyKey.liveValue 바인딩·DependencyValues 등록) · 피처별 ErrorType enum(HttpErrorType, Domain/Model)까지 한 번에 만든다[TEA-258]. '이 JSON으로 DTO 만들어줘', '이 API 배선해줘', '네트워크 연동 붙여줘', '원격 datasource 추가', 'API 연동/엔드포인트 추가' 요청 시 반드시 사용. 후속 작업 — 생성물 수정/보완/재실행, 다른 피처에 API 추가, DTO 필드 변경, 에러 처리 조정 — 에도 반드시 이 스킬을 사용. 단, 피처 모듈 자체의 스캐폴딩(Presentation/Domain/Data(Remote·Repository) 골격·View·Reducer·TCA 사중주·Navigation)은 feature-module-scaffold 소관 — 이 스킬은 'JSON→데이터 레이어' 절차만 담당한다."
---

# API DTO Code Gen (iOS) — 예시 JSON → 피처 데이터 레이어 절차

Android `api-dto-code-gen`의 iOS 대응. Retrofit `Response<Dto>`/`@GET` → 피처 소유 URLSession 엔드포인트 서비스(`Data/Remote/Service`, throwing) + RemoteDataSource(`Data/Remote/DataSource`, send+checkResponse 언랩), kotlinx `@Serializable` all-nullable DTO → Swift `Codable` decode-tolerant DTO(`Data/Remote/DTO`), DTO→도메인 ACL → `init(dto:)`(`Data/Remote/DTO`), Repository `runCatching` 3분기 → 피처 `Data/Repository/`(구현)의 `catch HttpResponseError`/`catch URLError`/`catch` 단일 번역 지점, Hilt 배선(ServiceModule/RepositoryModule) → `Data/DI/`의 `DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩으로 옮긴다(offline-first Repository 구현(impl factory)은 `Data/Repository/`). 원격 3계층(`Data/Remote/`)+`Data/Repository/`+`Domain/{Model,Repository,UseCase}` 폴더 재편은 TEA-258 — 모듈 경계·의존성 매트릭스·`checkResponse` 에러 계약(TEA-250)은 불변.

> **상위 정본: `module-dependency-contract` 스킬(iOS)** (§1.6 피처의 하위 요소 직접 조합, §3 "어디에 두는가", §4 vertical slice 가시성). 이 스킬과 충돌하면 계약이 우선. 시작 전 반드시 Read.
> **정본 예제: `docs/ios/iOS-Porting-Guide.md` §8(네트워크)** — `HTTPClient`/`checkResponse`/`HttpResponseError`/`HttpErrorType`/`TokenProvider`와 피처 원격 소스 패턴의 Swift 예시가 여기 있다. 시작 전 §8을 Read하라.
> **골든 슬라이스: `feature/Todo/Sources/Todo/{Domain/{Model,Repository,UseCase},Data/{DI,Repository}}/`** — Repository/UseCase/DI/도메인·`Data/{DI,Repository}` 구조 스타일은 이 슬라이스를 따른다[TEA-258]. **단 Todo 는 offline-only(#41 — Android #92/PR #93)라 `Data/Remote/` 계층이 없다** — 아래 remote(service·dto·datasource·`checkResponse`·에러 번역) 코드는 **레이아웃 템플릿**이며, 이를 실제로 소비하는 첫 피처는 백엔드 확정 시 chat(AI)이 된다. 골격 스캐폴딩은 `feature-module-scaffold` 참조. Chat 도 현재 `Domain/`+`Data/Repository/`만·`Data/Remote/` 유보.

## 0. 시작 게이트 — 추론 금지, 질문 후 대기

아래가 하나라도 불명확하면 **임의로 지어내지 말고 질문하고 답을 기다린다**:
- **대상 피처** — Todo인가 Chat인가, 새 피처인가? (새 피처면 먼저 `feature-module-scaffold`로 골격을 세운 뒤 이 스킬로 복귀)
- **엔드포인트 경로 + HTTP 메서드** (GET/POST/PUT/DELETE/PATCH)
- **예시 JSON 응답** (없으면 요청) + 요청 본문(Encodable) 필요 여부
- **단건/리스트/페이징** 형태
- **GRDB 캐싱 대상인지** — offline-first sync 대상이면 `core:Database`의 `NoteDatabase` 클라이언트 연동까지, 아니면 원격 조회만

인증 헤더 필요 여부는 **묻지 않는다** — auth는 `Networking`의 `TokenProvider` seam이 전송에서 부착한다(§함정 참조).

⚠️ **현재 원격 서버·제품 동작은 미확정이다**(자체 서버리스 예정, baseURL은 `https://api.untangle.app` placeholder — `core/Networking/Sources/Networking/ConfiguredTransport.swift` 참조). **실 서버 스펙 확정 전에는 service·DTO·Repository까지 만들되, 실제 호출 배선(어느 화면이 언제 sync를 트리거하는가)은 사용 피처의 제품 결정에 따른다.** 임의로 화면 동작(Reducer 흐름)을 확정하지 말 것.

> ⚠️ **코드 마이그레이션 진행 중:** 현재 `core/Networking`의 `HTTPClient.swift`는 아직 **구(舊) `ApiResult<Data>` 비-throwing 모델**을 노출한다(`ApiResult.swift` 잔존). 이 스킬이 서술하는 것은 **TEA-250 throwing 계약**(가이드 §8·계약 §1.6의 확정 목표)이다 — 피처를 배선할 때 이 throwing 계약을 기준으로 작성하고, `Networking`이 아직 마이그레이션되지 않았다면 `Networking` 담당(오케스트레이터 경유)에게 전환을 요청한다. 피처 쪽에 `ApiResult` 분기를 새로 만들지 말 것.

## 1. 전제 — Networking이 주는 것 / 피처가 소유하는 것

`Networking`(target/import 이름 — 시스템 `Network` 충돌 회피)은 **전송 요소만** 제공한다 (가이드 §8·계약 §1.6):

- **주입 가능한 구성된 `HTTPClient` `@Dependency`(`\.httpClient`)** — 구성된 `Retrofit` 싱글톤의 iOS 대응: baseURL + 공통 헤더(`Accept: application/json`) + auth(`TokenProvider`가 토큰을 주면 `Authorization: Bearer <token>`) + 로깅을 URLSession 위에 은닉. **throwing**:
  ```swift
  var send: @Sendable (_ path: String, _ method: String, _ body: Data?) async throws -> (Data, URLResponse)
  ```
  - `path`는 구성된 baseURL에 상대(`"/todos"`). 반환은 **raw `(Data, URLResponse)`** — Retrofit `Response<Dto>` 반환 대응. **비2xx를 실패로 매핑하지 않는다**(상태 판정은 피처의 `checkResponse`). **`URLError`(오프라인/전송, Android `IOException` 대응)는 매핑 없이 그대로 throw.**
- **`checkResponse`** (public, top-level) — `(Data, URLResponse)` 언랩 헬퍼. Android `checkResponse` 미러:
  ```swift
  func checkResponse(_ data: Data, _ response: URLResponse) throws -> Data                    // 2xx → data, 아니면 throw
  func checkResponse<T>(_ data: Data, _ response: URLResponse, transform: (Data) throws -> T) throws -> T  // 언랩+디코딩 한 번에
  ```
  - 2xx → body(`Data`) 반환
  - 비2xx → **`HttpResponseError`** throw: `status: HttpResponseStatus`(주요 코드 enum + `.unknown` 폴백)·`rawCode: Int`(정확한 코드)·`url: String?`·`errorBody: String?`(서버 에러 본문 — Android `cause?.message` 대응, `HttpErrorType` 매칭 대상)
  - **오프라인/전송 실패(`URLError`)는 여기 오기 전에 `send`에서 이미 전파** — 어디서도 매핑하지 않는다. 구분은 피처 `Data/Repository/`(구현)의 do/catch 한 곳에서(§7).
- **에러 타입** (public) — `HttpResponseError`, `HttpResponseStatus`, `HttpErrorType`(피처 소유 에러 enum이 구현하는 seam: `type`·`errorMsg`·`isHandledOnDomain`), `HttpResponseError.matchErrorTypeOrNil<E>()`(에러 본문↔피처 enum 매칭), `HttpResponseError.isCommonErrorHandling`(401/404/5xx 공통 정책 신호).
- **`TokenProvider`** (public protocol, `func currentToken() async -> String?`) — auth seam. 기본 `NoOpTokenProvider`(`nil`=미인증). 피처가 건드릴 일 없음.

**공통 성공 래퍼(`NetworkResponse`)·공유 DTO·network datasource·결과 래퍼(`ApiResult` 류)는 없다(#25·TEA-250).** 백엔드가 `data` envelope로 감싸면 **그 피처 DTO에 명시적으로 모델링**한다 — 공통 언랩을 발명하지 말 것.

> **디코딩 경계 차이(Android와 다름):** Retrofit은 kotlinx `Converter`가 **core:network 전송 계층**에서 역직렬화하지만, iOS 전송은 raw `Data`만 돌려준다 — **JSON 디코딩(`JSONDecoder`)은 피처 `Data/Remote/DataSource`의 몫**(ACL의 일부)이다. 따라서 피처가 자기 `JSONDecoder`를 쓰는 것은 정상이다(Android의 "Json 인스턴스 새로 만들지 말라"는 iOS엔 적용 안 됨). 전송 요소(baseURL·헤더·auth)만 `Networking` 소유.

**피처가 소유하는 것** (전부 그 피처 안, `internal`)[TEA-258]: Codable DTO(`Data/Remote/DTO`) · 엔드포인트 서비스(`Data/Remote/Service`) · RemoteDataSource seam(`Data/Remote/DataSource`) · DTO→도메인 매퍼(`Data/Remote/DTO`) · 도메인↔record 매퍼(`Data/Repository/`) · 예외→도메인 에러 번역(`Data/Repository/`) · Repository 구현(`Data/Repository/`) · 피처별 ErrorType enum(`HttpErrorType` 구현, `Domain/Model`) · 도메인 값 타입(`Domain/Model`) · Repository 계약(`Domain/Repository`) · UseCase(`Domain/UseCase`) · `@Dependency` 등록(`Data/DI/`의 `DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩). 도메인 타입은 공유 `Model` 모듈로 올리지 않는다(계약 §1.5 — `Model` 폐기, 도메인은 피처 `Domain/Model` 소유).

## 2. 빌드 배선 — 피처 `Project.swift`

`Module.feature` 팩토리는 TCA + DesignSystem/UI/Navigation/AnalyticsKit만 자동 주입한다. 원격 배선에는 `Networking`(+ 캐싱 대상이면 `Database`)을 `coreDeps`로 명시 선언한다(미선언 상태면 추가). *(주의: `feature/Todo` 는 #41에서 offline-only 로 전환돼 `Networking` 을 더 이상 사용하지 않는다 — 아래는 원격을 실제로 붙일 때의 배선 예시다.)* 예:

```swift
import ProjectDescription
import ProjectDescriptionHelpers

let project = Module.feature(name: "Chat", coreDeps: [
    Core.database.dependency,     // offline-first 캐싱(GRDB=SSOT) 대상일 때만
    Core.network.dependency,      // 구성된 HTTPClient + checkResponse + 에러 타입 (target/import = Networking)
])
```

- `Codable`/`URLSession`/`JSONDecoder`는 표준 라이브러리·Foundation — 별도 패키지 핀 불필요(kotlinx serialization 플러그인 추가에 대응하는 작업이 iOS엔 없다).
- **미사용 의존은 선언 금지**(계약) — 원격만 붙이고 GRDB 캐싱이 없으면 `Core.database`를 추가하지 않는다. 반대로 캐싱하면 반드시 추가.
- `enum Core`의 case는 `.network`/`.analytics`(개념명)지만 target/import 이름은 `Networking`/`AnalyticsKit`(계약 §2 rename 주석).

## 3. DTO — 방어적 규칙 (`Data/`)

**응답 DTO는 전 필드 Optional.** 서버 스펙이 미확정/유동적이므로 필드 누락·명시적 null 어느 쪽에도 크래시하지 않아야 한다.

> **Swift Codable 특성:** ① **모르는 키는 기본으로 무시**된다(kotlinx `ignoreUnknownKeys=true`가 필요 없음 — 자동). ② **빠진 키/null 값** 방어는 필드를 `Optional`로 선언하면 합성 `init(from:)`이 `decodeIfPresent`로 처리해 nil이 된다. 따라서 방어의 핵심은 **전 필드 Optional + 기본값은 `init(dto:)`에서 일괄 적용**(§5).

```swift
// Data/Remote/DTO/<Feature>Dto.swift
import Foundation

/// 서버 응답 형태 그대로. 전 필드 Optional — 방어는 init(dto:)에서 일괄 수행한다.
struct <Feature>Dto: Decodable, Sendable {
    var id: Int64?
    var title: String?
    var done: Bool?
    var priority: String?        // enum 문자열 → 도메인 enum + fallback
    var createdAt: String?       // ISO-8601 → 도메인 Date

    enum CodingKeys: String, CodingKey {   // @SerialName 대응 — 항상 명시(스네이크↔카멜 + 리네임 안전)
        case id, title, done, priority
        case createdAt = "created_at"
    }
}
```

- `CodingKeys`는 **항상 명시**한다(스네이크케이스 ↔ 카멜케이스 매핑 + 리네임 안전). `.keyDecodingStrategy = .convertFromSnakeCase`로 대체 가능하나, 명시 CodingKeys가 리네임에 안전 — 명시를 기본으로.
- **요청(Encodable) DTO는 예외** — 우리가 생성하므로 필수 필드는 non-optional로 선언한다: `struct Create<Feature>Request: Encodable, Sendable { let title: String }`.

### JSON → 타입 매핑 표

| JSON 예시 | DTO 필드 | 도메인 필드 | nil 방어 (`init(dto:)`) |
|---|---|---|---|
| `"id": 42` (식별자) | `Int64?` | `Int64` | 필수 식별자면 `guard let id else { return nil }`(그 **항목만** 폐기), 카운트면 `?? 0` |
| `"title": "..."` | `String?` | `String` | `?? ""` |
| `"done": true` | `Bool?` | `Bool` | `?? false` |
| `"price": "12500.50"` (금액) | `String?` (**Double 금지**) | `Decimal` | `.flatMap { Decimal(string: $0) } ?? 0` |
| `"created_at": "2026-07-02T09:00:00Z"` | `String?` | `Date` | `.flatMap { ISO8601DateFormatter().date(from: $0) } ?? Date(timeIntervalSince1970: 0)` |
| `"priority": "P1"` (enum 문자열) | `String?` | 피처 enum | `raw.flatMap(Priority.init(caseInsensitive:)) ?? .default` |
| 중첩 객체 | `AuthorDto?` | 도메인 VO | `.flatMap(Author.init(dto:)) ?? .default` 또는 항목 폐기 |
| 배열 | `[<Feature>Dto]?` | `[...]` | `(dto.items ?? []).compactMap(X.init(dto:))` |

## 4. 엔드포인트 서비스 + RemoteDataSource — 피처 소유 (`Data/Remote/`)

원격 계층은 **두 조각**으로 나뉜다[TEA-258] — Android `data/remote/service` + `data/remote/datasource` 미러:

- **엔드포인트 서비스 (`Data/Remote/Service`)** — 주입된 `HTTPClient`로 각 엔드포인트의 `send`만 실행하고 **raw `(Data, URLResponse)`를 반환**한다(Android Retrofit service `@GET ...: Response<Dto>` 반환 대응). 상태 판정·디코딩·번역을 하지 않는다.
- **RemoteDataSource (`Data/Remote/DataSource`)** — 서비스를 호출한 결과를 `checkResponse`로 **언랩 + 디코딩**해 **DTO를 돌려주는 얇은 seam**(Android RemoteDataSource 대응). **do/catch 번역은 여기 두지 않는다** — 예외는 그대로 전파하고 `Data/Repository/` 한 곳에서 번역(§6·§7).

메서드명은 **`{동사}{리소스}`**(동사=HTTP 메서드와 일치: get/post/put/delete/patch). 둘 다 **throwing**.

```swift
// Data/Remote/Service/<Feature>Service.swift — 엔드포인트 정의(주입 transport로 send, raw 반환)
import Foundation
import Dependencies
import Networking

/// 피처 소유 엔드포인트 서비스. Networking이 준 구성된 HTTPClient로 각 엔드포인트의 send만 실행(§8).
/// Android Retrofit service 대응 — 상태 판정/디코딩 없이 raw (Data, URLResponse) 반환.
struct <Feature>Service: Sendable {
    @Dependency(\.httpClient) var http           // 구성된 전송 주입(baseURL·헤더·auth 내장)

    /// throws — URLError(오프라인/전송)는 그대로 전파. 비2xx도 여기선 실패로 보지 않음(판정은 checkResponse).
    func get<Feature>s() async throws -> (Data, URLResponse) {
        try await http.send("/<feature>s", "GET", nil)
    }
    func get<Feature>(id: Int64) async throws -> (Data, URLResponse) {
        try await http.send("/<feature>s/\(id)", "GET", nil)
    }
    func post<Feature>(_ body: Create<Feature>Request) async throws -> (Data, URLResponse) {
        try await http.send("/<feature>s", "POST", JSONEncoder().encode(body))
    }
}
```

```swift
// Data/Remote/DataSource/<Feature>RemoteDataSource.swift — 얇은 seam: send(서비스) + checkResponse 언랩 → DTO
import Foundation
import Networking

/// RemoteDataSource — 서비스 결과를 checkResponse로 언랩·디코딩해 DTO만 돌려준다. 번역은 여기 없음(§6·§7).
struct <Feature>RemoteDataSource: Sendable {
    private let service = <Feature>Service()      // 내부에서 \.httpClient 주입
    private let decoder = JSONDecoder()           // 디코딩은 피처 몫(§1 경계 차이)

    /// throws — Android Response<Dto> + checkResponse 언랩 대응. URLError는 매핑 없이 그대로 전파.
    func get<Feature>s() async throws -> [<Feature>Dto] {
        let (data, response) = try await service.get<Feature>s()
        return try checkResponse(data, response) { try decoder.decode([<Feature>Dto].self, from: $0) }
    }
    func get<Feature>(id: Int64) async throws -> <Feature>Dto {
        let (data, response) = try await service.get<Feature>(id: id)
        return try checkResponse(data, response) { try decoder.decode(<Feature>Dto.self, from: $0) }
    }
    func post<Feature>(_ body: Create<Feature>Request) async throws -> <Feature>Dto {
        let (data, response) = try await service.post<Feature>(body)
        return try checkResponse(data, response) { try decoder.decode(<Feature>Dto.self, from: $0) }
    }
}
```

**`Authorization`/`Accept` 헤더를 `send` 호출에 직접 붙이지 말 것** — auth는 `TokenProvider`+전송, `Accept`는 전송의 공통 헤더 소관(`Networking`). 피처 코드에 `Bearer`/헤더 조립이 보이면 위반.

## 5. 도메인 값 타입 + ACL 매핑

도메인 값 타입은 피처 `Domain/`에 `internal`, **non-optional + 의미 있는 기본값**, `Sendable`+`Equatable`(+필요 시 `Identifiable`). **DTO/Codable 누출 금지** — 도메인 타입은 절대 `Codable`을 채택하지 않는다(ACL이 깨진다).

```swift
// Domain/Model/<Feature>.swift — 피처 소유(공유 Model 모듈 없음, #23)
struct <Feature>: Equatable, Sendable, Identifiable {
    let id: Int64
    let title: String
    let done: Bool
    let priority: Priority
    let createdAt: Date
}
enum Priority: String, CaseIterable, Sendable {
    case p1, p2, p3, p4
    init?(caseInsensitive raw: String) {
        self.init(rawValue: raw.lowercased())
    }
}
```

매핑은 **`Data/Remote/DTO`에만** 둔다(실패 가능 `init?(dto:)` — 필수 식별자 없으면 nil로 그 **항목만** 폐기, Android `toDomain(): <Feature>?` 미러). 도메인이 DTO를 아는 순간 ACL이 깨진다.

```swift
// Data/Remote/DTO/<Feature>Dto+Domain.swift — DTO→도메인 ACL은 Data/Remote/DTO 전용
import Foundation

extension <Feature> {
    init?(dto: <Feature>Dto) {
        guard let id = dto.id else { return nil }        // 필수 식별자 없으면 그 항목만 버린다 — 전체 실패 금지
        self.init(
            id: id,
            title: dto.title ?? "",
            done: dto.done ?? false,
            priority: dto.priority.flatMap(Priority.init(caseInsensitive:)) ?? .p4,
            createdAt: dto.createdAt.flatMap { ISO8601DateFormatter().date(from: $0) }
                ?? Date(timeIntervalSince1970: 0)
        )
    }
}
```

GRDB 캐싱 대상이면 도메인↔record 매퍼(`init(record:)` / `var record`)는 **`Data/Repository/`(구현, local+remote 조합·ACL/merge 지점)** 에 둔다(DTO→도메인은 `Data/Remote/DTO`, record↔도메인은 `Data/Repository/`). record 타입은 `core:Database` 소유(§6은 `NoteDatabase` 클라이언트로 소비 — 필요 메서드가 없으면 `core-data-engineer`(iOS: Database 담당)에 요청).

## 6. Repository — 계약=`Domain/Repository` / 구현=`Data/Repository/` (계약 §4-B 미러)

에러 분류도 피처 소유다(공통 에러 버킷 금지). `Domain/Model`에 함께 선언한다:

```swift
// Domain/Model/<Feature>SyncError.swift — 피처 도메인 관점의 원격 실패 분류
enum SyncError: Equatable, Sendable { case unauthorized, temporary, offline, duplicate, unknown }
```

```swift
// Domain/Repository/<Feature>Repository.swift — 계약(struct-of-closures = Android interface 대응)
import Dependencies
import DependenciesMacros

@DependencyClient
struct <Feature>Repository: Sendable {
    /// GRDB=SSOT. 화면은 항상 이 스트림만 본다 — 원격 성공/실패와 무관하게 캐시가 화면을 지탱한다.
    var observe<Feature>s: @Sendable () -> AsyncStream<[<Feature>]> = { .finished }
    /// 원격 → GRDB 동기화. nil=성공, non-nil=부가 신호(알럿 등) — 화면 데이터는 여전히 스트림이 공급.
    var refresh: @Sendable () async -> SyncError?
}
```

```swift
// Data/Repository/<Feature>RepositoryLive.swift — 구현 impl factory(Android impl=data/repository/ 대응). DependencyKey 선언 없음 — 바인딩은 Data/DI/.
import Foundation
import Dependencies
import Networking

enum <Feature>RepositoryLive {
    static func make() -> <Feature>Repository {
        <Feature>Repository(
            observe<Feature>s: {
                @Dependency(\.noteDatabase) var db
                // GRDB observeAll AsyncStream 을 record→도메인(ACL)으로 매핑. 화면은 이 스트림만 본다.
                return db.observeAll().map { records in records.compactMap(<Feature>.init(record:)) }.eraseToStream()
            },
            refresh: {
                @Dependency(\.noteDatabase) var db
                let remote = <Feature>RemoteDataSource()      // Data/Remote/DataSource — 내부에서 \.httpClient 주입
                do {
                    let items = try await remote.get<Feature>s().compactMap(<Feature>.init(dto:))
                    try await db.upsert(items.map(\.record))   // GRDB 커밋 → observe 스트림 재방출 → 화면 갱신
                    return nil                                 // 원격 응답을 화면에 직접 흘리지 않는다
                } catch let e as HttpResponseError {           // ① 서버 거절: status·rawCode·errorBody
                    return e.toSyncError()
                } catch is URLError {                          // ② 오프라인/전송(IOException 대응) — 무매핑 전파분
                    return .offline
                } catch {                                      // ③ 기타(디코딩 실패·기타)
                    return .unknown
                }
            }
        )
    }
}

// Data/DI/<Feature>Dependency.swift — DI 배선(Android ServiceModule/RepositoryModule 대응): DependencyKey.liveValue 바인딩 + DependencyValues 등록
extension <Feature>Repository: DependencyKey {
    static let liveValue = <Feature>RepositoryLive.make()   // 바인딩만 — 구현(impl factory)은 Data/Repository/
}

extension DependencyValues {
    var <feature>Repository: <Feature>Repository {
        get { self[<Feature>Repository.self] }
        set { self[<Feature>Repository.self] = newValue }
    }
}

/// HttpResponseError → 피처 도메인 에러 번역. 이 함수 밖에서 서버 거절을 분기하지 않는다.
private extension HttpResponseError {
    func toSyncError() -> SyncError {
        if let known: <Feature>ErrorType = matchErrorTypeOrNil(), known == .duplicate { return .duplicate }
        if rawCode == 401 { return .unauthorized }
        if rawCode >= 500 { return .temporary }
        return .unknown
    }
}
```

UseCase는 골든 스타일(thin pass-through). **TCA에서는 UseCase를 생략하고 Reducer가 `@Dependency(\.<feature>Repository)`를 직접 호출하는 것도 관용**이다 — 얇은 래퍼가 값을 더하지 않으면 만들지 않는다:

```swift
// Domain/UseCase/Refresh<Feature>sUseCase.swift — (선택) thin pass-through
struct Refresh<Feature>sUseCase: Sendable {
    @Dependency(\.<feature>Repository) var repository
    func callAsFunction() async -> SyncError? { await repository.refresh() }
}
```

GRDB 캐싱 비대상(단순 조회 API)이면 `refresh() -> SyncError?` 대신 `func fetch<Feature>s() async -> Result<[<Feature>], SyncError>` 형태의 피처 소유 결과 타입을 써도 된다 — 단 전송 예외/DTO를 `Domain` 위로 올리지 않는 원칙은 동일(전송 예외는 `Data/Remote/`·`Data/Repository/` 밖으로 새 나가지 않는다).

## 7. 에러 처리 규약 (전용)

**계층별 단일 책임 — 이 구조를 벗어나지 마라:**

1. **전송 (`Networking`)**: `send`는 `URLError`(오프라인/전송)만 throw하고 **비2xx를 실패로 매핑하지 않는다**. 피처가 손대지 않는다.
2. **엔드포인트 서비스 (`Data/`)**: `send` → `checkResponse` → 디코딩. 여기서 던져지는 예외 3계열: **`HttpResponseError`**(비2xx — `rawCode`/`status`/`errorBody`), **`URLError`**(오프라인/전송 — 매핑 없이 전파), **기타**(`DecodingError`·기타). do/catch **번역은 여기 두지 않는다** — 그대로 전파.
3. **Repository (`Data/`)**: `do/catch`로 예외 3계열을 도메인 에러(`SyncError`)로 번역하는 **유일한 지점**(위 `toSyncError()`). `catch HttpResponseError` / `catch URLError` / `catch` 3분기는 여기 한 곳에만 존재한다. UseCase/Reducer/View에 `HttpResponseError`/`URLError`가 보이면 위반. 분류 도우미: `isCommonErrorHandling`(401/404/5xx이면 공통 정책)을 써도 되고, `rawCode`를 직접 분기해도 된다 — 피처가 선택하되 한 곳에서만.
4. **피처별 ErrorType enum (선택)**: 서버가 에러 본문에 **에러 키**를 내려주고 피처가 특정 키에 도메인 반응을 해야 하면, 피처가 `HttpErrorType` 구현 enum을 선언하고(`type` 키 관례: **`api.<feature>.<reason>`**) `matchErrorTypeOrNil<E>()`로 매칭한다. 매칭도 Repository 번역 지점 안에서:
   ```swift
   // Data/ 또는 Domain/ — 피처 소유
   enum <Feature>ErrorType: String, HttpErrorType, CaseIterable {
       case duplicate
       var type: String { "api.<feature>.duplicate" }     // 키 관례 api.<feature>.<reason>
       var errorMsg: String { "이미 존재하는 항목" }        // 개발자용 — 유저 카피는 Presentation
       var isHandledOnDomain: Bool { true }
   }
   // toSyncError() 안에서: matchErrorTypeOrNil() → 피처 도메인 에러로 승격
   ```
   공유 에러 enum은 없다 — `HttpErrorType` seam만 `Networking` 소유, enum은 피처 소유.
5. **offline-first**: 원격 실패는 **부가 신호**다. 화면 데이터는 GRDB(SSOT) `AsyncStream`이 계속 지탱하므로 실패해도 빈 화면/크래시가 아니라 "캐시 + 안내"가 된다.
6. **Reducer (Presentation)**: 도메인 에러를 **TCA로** 노출한다 — 일회성 안내는 `@Presents var alert: AlertState<...>?`(상태화) 또는 부모가 듣는 `delegate` action, fire-and-forget이 아닌 사용자 대면 에러는 상태로. **`Data/`에서 UI를 만지지 않는다.** Android의 MVI `SideEffect`(스낵바) → iOS는 `@Presents`/`delegate`.

```swift
// Presentation — Reducer body 안(refresh 결과 소비)
case .refreshTapped:
    state.isSyncing = true
    return .run { send in await send(.refreshResponse(refresh<Feature>s())) }   // @Dependency UseCase/Repository
case let .refreshResponse(error):
    state.isSyncing = false
    if let error { state.alert = .syncFailure(error) }    // @Presents 알럿(일회성 안내)
    return .none
```

### 에러 분류 정책 시트 — **권장 기본값** (제품 동작 미확정, 확정 시 갱신)

| 분류 | 원인 | 권장 기본 처리 |
|---|---|---|
| `HttpResponseError(rawCode=401)` → `.unauthorized` | 인증 만료/부재 | 현재 `TokenProvider`는 no-op(비인증) — 세션/재인증 흐름 미확정. 일반 오류 안내 + `// TODO: 세션 처리(TokenProvider 구현 시)` 주석 |
| `HttpResponseError(rawCode=5xx)` → `.temporary` | 일시 서버 오류 | "잠시 후 다시 시도" 안내(`@Presents` 알럿), 캐시 유지. 재시도 버튼은 제품 결정 대기 |
| `HttpResponseError(rawCode=4xx 기타)` → `.unknown` | 요청 오류 | 재시도 무의미 — 일반 오류 안내, `errorBody`·`url` 로그 |
| `URLError` → `.offline` | 연결 없음/타임아웃 | 오프라인 안내 + GRDB 캐시 그대로 표시(offline-first가 본체) |
| 기타(`DecodingError` 등) → `.unknown` | 디코딩 실패·기타 | 일반 오류 안내, error 로그(방어적 DTO가 대부분 예방) |

> 401/404/5xx는 `isCommonErrorHandling`가 true — 피처별 특수 처리 대상이 아니라 공통 정책 후보다. 피처 고유 반응이 필요한 에러만 `HttpErrorType` enum으로 승격한다.

## 8. `@Dependency` 배선 (`Data/`) — Hilt `@Module` 대응

Hilt `@Module`/`@Binds`가 하던 배선을 iOS는 `@Dependency`로 한다:

- **RemoteSource**: 별도 등록 불필요 — 내부에서 `@Dependency(\.httpClient)`만 쓰는 순수 struct(§4). `Networking`이 `httpClient`를 이미 등록.
- **Repository**: 구현(impl factory)은 `Data/Repository/`의 `<Feature>RepositoryLive.make()` — `NoteDatabase`(local)와 `<Feature>RemoteSource`(remote, 내부에서 `httpClient` 주입)를 **조합**(Android `@Inject constructor(dao, service)` 대응·런타임 조합). `DependencyKey`(`liveValue`) 바인딩 + `DependencyValues` 확장 등록은 `Data/DI/`(§6).
- **테스트/프리뷰 오버라이드**: swift-dependencies는 **런타임 DI**라 "missing binding" 컴파일 에러가 없다. 대신 `withDependencies { $0.<feature>Repository = .init(observe<Feature>s: {...}, refresh: {...}) }`로 헤르메틱하게 주입(TestStore 검증). `@DependencyClient` 미구현 기본값(`testValue`)이 미주입 안전망 — 예기치 못한 호출 시 issue 보고.

```swift
// 테스트에서 원격 성공/실패 시뮬레이션 예
await withDependencies {
    $0.<feature>Repository.refresh = { .offline }        // 오프라인 경로 검증
} operation: {
    // TestStore로 Reducer 검증
}
```

## 9. 작업 후 검증

```bash
tuist generate                 # 프로젝트 재생성(의존 그래프 반영)
# 이후 Xcode 빌드 또는:
xcodebuild -scheme Todo build  # 피처 단독 컴파일 (스킴명은 대상 피처)
xcodebuild -scheme App build   # App 조립 포함 전체(가능 시)
```

체크리스트:
- [ ] 피처 `Project.swift` `coreDeps`에 `Core.network.dependency`(+캐싱 시 `Core.database.dependency`)가 있는가 (§2 — 팩토리가 안 준다)
- [ ] 진입점(`View`+`Reducer`) 외 전부 `internal`인가 (DTO·RemoteSource·Repository·매퍼·ErrorType enum 포함)
- [ ] `Data/` 밖에서 `Dto`/`import Networking`/`checkResponse`/`HttpResponseError` 참조가 없는가 — `grep -rn "Dto\|import Networking\|checkResponse\|HttpResponseError" feature/<Feature>/Sources` 로 `Data/` 외 히트 0 확인
- [ ] 모든 `send` 호출이 `checkResponse`를 통과하는가 (raw `Data` 직접 디코딩 0)
- [ ] 예외→도메인 에러 번역(`catch HttpResponseError`/`catch URLError`/`catch`)이 Repository 한 곳뿐인가
- [ ] `send` 호출에 수동 `Authorization`/`Bearer`/`Accept` 조립이 없는가
- [ ] 도메인 값 타입이 `Codable`을 채택하지 **않는가** (채택 시 ACL 위반)
- [ ] 의존성 선언이 계약 §2 매트릭스 안인가 (의심되면 `integration-qa`로 검증)

## 함정 (반복 위반 지점)

- **결과 래퍼(`ApiResult`)를 발명·부활시키지 마라** — TEA-250으로 throwing 계약이 정본. 실패는 예외(`HttpResponseError`/`URLError`)로 전파되고 Repository의 `do/catch` 한 곳에서 번역한다. (현 `Networking` 코드에 `ApiResult.swift`가 남아 있어도 피처 쪽에 `ApiResult` 분기를 새로 만들지 말고, 전송 마이그레이션을 `Networking` 담당에 요청 — §0 경고.)
- **`checkResponse` 없이 raw `Data`를 바로 디코딩하지 마라** — 비2xx가 성공 경로로 새거나 에러 규격이 갈라진다. 언랩은 반드시 헬퍼로.
- **`do/catch` 번역을 Repository 밖(UseCase·Reducer·View)에 두지 마라** — 전송 예외가 `Domain` 위로 새 나가면 위반. 번역 지점은 한 곳.
- **`URLError`를 `Networking`에서 매핑해달라고 요청하지 마라** — 오프라인은 표준 예외 전파가 계약이다(가이드 §8). Repository가 `catch is URLError`로 구분한다.
- **공통 성공 래퍼/`.data` 언랩을 발명하지 마라** — envelope는 그 피처 DTO에 명시적으로 모델링(#25).
- **공유 에러 enum을 만들지 마라** — `HttpErrorType`은 seam(protocol)만 공유, enum은 피처 소유(`api.<feature>.<reason>` 키).
- **DTO→도메인 매핑을 `Domain`/`Presentation`에 두지 마라** — ACL은 `Data/` 전용. **도메인 값 타입에 `Codable`이 붙는 순간 위반.**
- **금액을 `Double`로 받지 마라** — `String?` → `Decimal` (§3 표).
- **피처에서 baseURL/URLSession/`TokenProvider`를 새로 만들지 마라** — 전송 요소는 `Networking` 소유. 필요한 설정 변경(타임아웃 등)은 `Networking` 담당 소관. (단 `JSONDecoder`는 피처 소유 — §1 디코딩 경계.)
- **미사용 의존 선언 금지** — RemoteSource만 만들고 GRDB 캐싱이 없으면 `Core.database`를 추가하지 않는다.
- **DTO 전 필드 Optional을 지켜라** — 서버가 항상 키를 준다고 가정하지 말 것(모르는 키는 Swift가 자동 무시하지만, 빠진 키/null은 Optional로만 방어된다).
- **런타임 DI 주의** — swift-dependencies는 "미주입" 컴파일 에러가 없다. `testValue`/미구현 클로저가 안전망이니 테스트로 경로를 검증하라.
- 후속 요청("필드 추가해줘", "다른 피처에도 붙여줘")도 이 절차의 해당 §만 다시 밟는다 — 임의 스타일로 덧대지 말 것.
