---
name: module-dependency-contract
description: "Untangle iOS(SwiftUI+TCA+Tuist) 멀티모듈의 의존성 그래프와 모듈 경계 규칙의 정본(single source of truth). 어떤 모듈이 어떤 모듈에 의존해도 되는지, vertical slice + 공통 API는 core 원칙, 피처 간 격리 규칙을 정의한다. 모듈을 추가/수정하거나 Project.swift/Package.swift에 의존성을 선언하거나 의존성 위반을 검증할 때 반드시 이 계약을 따른다. '의존성', '모듈 경계', 'feature가 뭘 의존', 'core 규칙', 'Tuist target 의존' 관련 작업 시 사용."
---

# 모듈 의존성 계약 (Single Source of Truth · iOS)

Untangle iOS의 모든 모듈 의존성은 이 계약을 따른다. `tuist generate`가 통과해도 이 규칙을 어기면 아키텍처 위반이다. `tuist-architect`가 이 계약의 권위자이며, `integration-qa`가 강제한다. 스택 배경은 `docs/ios/iOS-Porting-Guide.md` §11(계약)·§1.2(모듈 인벤토리).

## 1. 불변 규칙 (절대 위반 금지)

```
의존 방향:  App  →  Feature/*  →  Core/*
```

1. **`Feature ↛ Feature`** — 어떤 피처도 다른 피처를 `import`하지 않는다. 피처 간 이동은 `Navigation`의 `AppRoute` **값(value enum)** + delegate action으로만.
2. **`Core ↛ Feature`, `Core ↛ App`** — core는 상위 계층을 절대 모른다.
3. **`Feature ↛ App`** — 피처는 App을 모른다.
4. **`App`만이 `Feature/*`를 의존한다.**
5. **공통 도메인 버킷 금지 — 도메인은 피처 소유.** 전 피처가 공유하는 순수 도메인 타입 모듈(`Model`)은 두지 않는다(2026-07-02 제거, #23). 도메인/모델의 공통 사용을 지양한다 — `Core`에 공통이 몰리면 결합도가 급격히 커진다. 각 피처는 자기 도메인 타입(`Todo`/`Priority`/`Note` 등)을 자기 `Sources/<Feature>/Domain/`에 `internal` Swift 값 타입(`struct`/`enum`, `Sendable`, `Equatable`)으로 정의·사용한다. 정말 여러 피처가 공유해야 하는 도메인(예: 크로스피처 `User`)이라면 `Core`가 아니라 스코프된 `<Feature>Common` 모듈로 두고 다른 피처가 **제한적으로** 접근한다(미리 만들지 않는 문서화 패턴). `Database`는 자기 GRDB record 타입을, `Network`는 `ApiResult`/`TokenProvider` 전송 타입만 소유 — 둘 다 공유 도메인 의존 없음.
6. **피처는 `Database`/`Preferences`/`Network`를 직접 의존할 수 있다** — 피처는 자기 `Data/` 폴더에서 `@Dependency`로 하위 클라이언트를 **직접 주입**받아 조합한다: local=`Database`의 `NoteDatabase` 클라이언트(GRDB `ValueObservation`→`AsyncStream`), remote=`Network`가 제공하는 **구성된 공유 전송**(`@Dependency`)을 써서 피처 `Data/`가 만든 **자기 엔드포인트 서비스**(`func getTodos() async -> ApiResult<[TodoDto]>` + 피처 소유 `Codable` DTO + DTO→도메인 ACL), prefs=`Preferences`의 `@Shared`/`UserDefaultsClient`. `Network`는 **전송 요소**(구성된 URLSession 전송 `@Dependency` + `ApiResult<T>` + `TokenProvider` auth seam)만 제공하고 **서버와 직접 대화하지 않는다** — 공유 network datasource·공통 성공 래퍼(`NetworkResponse<data>`)·공유 DTO는 없다(2026-07-02, #25 재설계; 성공 본문은 피처 자신의 DTO라 공통 envelope 없음, 실패는 전송이 만든 균일한 `ApiResult.failure`). 오프라인-우선(GRDB=SSOT)·ACL 매핑·동기화는 이 `Data/` 계층이 담당하고, 피처 `Domain/`(UseCase)·`Presentation/`(Reducer)이 이를 소비한다. **공유(core 레벨) Repository 모듈은 현재 없다**(Android `core:data` 제거를 그대로 미러링, YAGNI) — NIA `OfflineFirst*Repository` 패턴을 core가 아닌 각 피처 `Data/`에 둔 형태다. 여러 피처가 같은 데이터 접근을 중복하기 시작하면 그때 `Repository` core 모듈을 재도입한다. 단, **미사용 의존은 선언하지 않는다** — 실제로 클라이언트를 쓸 때 `Project.swift`에 target 의존을 추가한다.

> **유지되는 불변:** `App → Feature/* → Core/*` 방향, `Feature ↛ Feature`, `Core ↛ Feature/App`, vertical slice 가시성(진입점 `View`+`Reducer`만 `public`). Android 대비 바뀐 것은 데이터 접근 경로가 공유 Repository 경유가 아니라 **피처 `Data/`가 하위 클라이언트를 `@Dependency`로 직접 조합**하는 방식이라는 점뿐. **주의:** swift-dependencies는 **런타임 DI**라 "미주입" 컴파일 에러가 없다 — 방향 위반은 target 의존/`import`으로만 잡힌다(§5).

> **2026-07-02 (#23): `Model` 제거.** 전 피처 공유 순수 도메인 타입 버킷은 더 이상 없다 — 도메인/모델 공통화가 결합도를 키우므로 폐기(§1.5). `Todo`/`Priority`는 피처 `Domain/`으로 이관(`internal`). `enum Core`·매트릭스·팩토리 `coreDeps`·이식 플레이북에서 `Model`이 전부 제거됐다. 도메인은 이제 **피처 소유가 기본**이며, 진짜 공유가 필요한 도메인만 스코프 `<Feature>Common` 모듈로 제한적으로 제공한다.

> **2026-07-02 (#25): `Network` 재설계 — 전송 요소 제공자로.** `Network`는 이제 **서버와 대화하지 않고**, 피처에 주입되는 **공유 전송 요소를 선언·관리**한다: 구성된 공유 전송 `@Dependency`(URLSession 위에 baseURL + 공통 헤더 주입 + auth 토큰 부착 + 로깅 + JSON(Codable) 디코딩 + `ApiResult` 에러 매핑 = 구성된 `Retrofit`의 iOS 대응물), 공개 `ApiResult<T>`(`.success(T)` — 피처 DTO 직접 담음, 엔벨로프 없음 / `.failure(.http(code, body)·.offline·.unknown(Error))`, 절대 throw 안 함), 공개 `TokenProvider` auth seam(기본 no-op, `nil` 반환=미인증). **제거:** network datasource(`*NetworkDataSource`)·공통 성공 래퍼(`NetworkResponse<data>`)·공유 DTO — NIA식 "3중 datasource" 구조와 `.data` 언랩은 없다. **각 피처가 자기 서버 통신을 소유한다:** 공유 전송을 `@Dependency`로 주입 → 자기 `Data/`에 **자기 엔드포인트 서비스**(`func fetchTodos() async -> ApiResult<[TodoDto]>`)와 `Codable` DTO를 정의. **매트릭스 행/열은 불변**(`Network`는 여전히 `Common`만 의존, 피처는 여전히 `Network`를 의존 가능) — 바뀐 것은 *무엇을 제공하고 피처가 원격을 어떻게 얻는가*의 프로즈뿐(§1.6·§2·§3).

> **예정(후속 PR): `Sync` 모듈 — 아직 미구축.** 교차/공통 sync API는 별도 후속 PR의 `Sync` 모듈이 소유한다: `App → Sync → Network + Database`. sync 전용 API는 `Sync`만 알고, `Sync`가 GRDB(SSOT)를 갱신하며, 피처는 GRDB `AsyncStream`만 관찰하고 sync를 전혀 모른다. **지금은 만들지 않는다** — `Network` 재설계만 반영한 forward-reference다.

## 2. 모듈별 허용 의존성 매트릭스

`✓` = 의존 허용. 빈칸 = 금지. 가로(소비자)가 세로(생산자)를 의존. (iOS-Porting-Guide §11.1 재현)

| 소비 \ 생산 | Common | DesignSystem | UI | Navigation | Analytics | Preferences | Database | Network |
|---|---|---|---|---|---|---|---|---|
| **Common** | — | | | | | | | |
| **DesignSystem** | | — | | | | | | |
| **UI** | ✓ | ✓ | — | | | | | |
| **Navigation** | | | | — | | | | |
| **Analytics** | | | | | — | | | |
| **Preferences** | ✓ | | | | | — | | |
| **Database** | ✓ | | | | | | — | |
| **Network** | ✓ | | | | | | | — |
| **Chat** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| **Todo** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| **App** | ✓ | ✓ | ✓ | ✓ | ✓ | | | |

> **`Model` 열/행은 제거됐다(#23).** 공유 순수 도메인 타입 모듈이 없어졌다 — 도메인은 피처 `Domain/` 소유가 기본, 진짜 공유는 스코프 `<Feature>Common` 모듈로만(§1.5·§3). `UI`/`Navigation`/`Analytics`/`Preferences`는 더 이상 `Model`을 참조하지 않는다. 이 매트릭스의 core 토대 leaf는 이제 `Common`·`DesignSystem`이며, `Navigation`/`Analytics`는 내부 의존 0.

**피처는 필요 시 `Database`/`Preferences`/`Network`를 직접 의존한다.** AI 구체화/분해를 포함한 모든 영속화·원격 접근은 피처 자신의 `Data/` 폴더가 하위 클라이언트(local=`Database`의 `NoteDatabase` / remote=`Network`가 제공하는 **구성된 공유 전송**으로 피처가 만든 **자기 엔드포인트 서비스**(`ApiResult<FeatureDto>` 반환) / prefs=`Preferences`)를 `@Dependency`로 **조합**해 처리한다(오프라인-우선·DTO/record↔도메인 ACL·동기화는 이 `Data/`가 담당). **공유 Repository 모듈은 없다.** 두 피처의 허용 의존성은 동일하다. 단, **미사용 의존은 선언하지 않는다** — placeholder 단계에선 `Database`/`Preferences`/`Network` target 의존 미선언(매트릭스는 "허용"이지 "필수"가 아니다). 공통 core(`Common`/`DesignSystem`/`UI`/`Navigation`/`Analytics`)는 `Module.feature` 팩토리가 자동 주입(§4) — `Model`은 없다.

`App`은 위 core 외에 `Chat`/`Todo` 2개를 의존한다(유일한 피처 의존자). App은 **조립 전용**이라 데이터 계층(`Database`/`Preferences`/`Network`)을 직접 의존하지 않고 feature 통해 전이만 한다. (교차 sync가 필요해지면 예정된 `Sync` 모듈이 `App → Sync → Network + Database`로 소유 — §3, 미구축.)

## 3. "어디에 두는가" 결정 규칙

> **2개 이상의 피처가 읽거나 쓰면 → `core`. 한 피처만 쓰면 → 그 피처의 `Data`/`Domain` 폴더.**
> **전송 요소(구성된 URLSession 전송 `@Dependency`·`ApiResult`·`TokenProvider` seam·baseURL·Auth 부착)는 항상 `Network`. "무엇을 요청하는 엔드포인트 서비스·DTO·ACL"은 피처 `Data/` 소유.**
> **도메인 타입은 예외 — 공유돼도 `Core`로 올리지 않는다.** 기본은 각 피처 `Domain/`(그 피처 전용, `internal`). 정말 여러 피처가 공유하는 도메인만 스코프 `<Feature>Common` 모듈로 두고 제한적으로 접근한다.

| 무엇 | 위치 | 근거 |
|---|---|---|
| 피처 도메인 타입(`Note`/`Task`/`Priority`/enum 등) | 그 피처 `Sources/<Feature>/Domain/`(전용, `internal`) | 공통 도메인 버킷 폐기 — 도메인은 피처 소유(§1.5). 공유 `Model` 모듈 없음(#23). `Sendable, Equatable` 값 타입 |
| 여러 피처가 진짜 공유하는 도메인(예: User) | 스코프 `<Feature>Common` 모듈(제한적 접근) | `Core`가 아니라 스코프 모듈로. singleton 관리(예: User)가 아니면 공통 제공도 지양 |
| Note 저장·조회·동기화 | 피처 `Data/` 폴더 | 하위 클라이언트(`NoteDatabase`·**구성된 공유 전송으로 만든 자기 엔드포인트 서비스**·`Preferences`)를 `@Dependency`로 **조합**; 오프라인-우선·record/DTO↔도메인 ACL·sync 담당. 공유(core) Repository 없음 |
| GRDB record/`AppDatabase`/`NoteDatabase` 클라이언트 | `Database` | 공유 영속화(피처 `Data/`가 클라이언트로 소비) |
| 전송 요소(구성된 URLSession 전송 `@Dependency`·`ApiResult<T>`·`TokenProvider` seam·baseURL·Auth 부착) | `Network` | 공유 전송 요소만 제공; 실제 서버 통신(피처 소유 엔드포인트 서비스·DTO)은 피처 `Data/`가 소유(#25) |
| `AppRoute` 케이스·값 | `Navigation` | 피처 간 값 이동 매개(feature↛feature 유지) |
| 한 피처 전용 화면 로직 | `Chat/Presentation` 등 | 그 피처만 사용 |
| 한 피처 전용 도메인 로직 | `Todo/Domain` 등 | 그 피처만 사용 |
| 여러 피처가 쓰는 컴포넌트 | `UI` | 공유 SwiftUI 컴포넌트 |
| 한 피처 전용 컴포넌트 | 그 피처 `Presentation/` | 피처 소유 |

> **재도입 신호:** 같은 데이터 접근(Note 저장/조회 + ACL 매핑)이 2개 이상 피처 `Data/`에서 중복되면 → `Repository` core 모듈 재도입 신호. 지금은 중복이 없어 YAGNI. 재도입 시 피처는 `Database`/`Network` 직접 의존을 걷고 `Repository` 경유로 전환한다.

> **예정: `Sync` 모듈(교차 sync 소유) — 미구축.** 여러 피처에 걸친 sync는 예정된 `Sync` 모듈이 `App → Sync → Network + Database`로 소유한다: sync 전용 API는 `Sync`만 알고, `Sync`가 GRDB(SSOT)를 갱신하며, 피처는 GRDB `AsyncStream`만 관찰하고 sync를 모른다. 지금은 만들지 않는다(forward-reference).

## 4. Vertical Slice 내부 규칙 (피처 모듈)

- 피처 내부는 `Sources/{Feature}/{Presentation,Domain,Data}/` **폴더**(타깃 아님)로 self-contained. 폴더는 경계가 아니다 — 같은 타깃 내 `internal` 상호 참조 자유. (피처 내부 `Presentation/`은 공유 UI 모듈 `UI`와 별개.)
- **진입점만 `public`:** `public struct TodoView` + `@Reducer public struct TodoFeature`(App이 합성하려면 `State`/`Action`이 `public`). 나머지(하위 Reducer·UseCase·`Data/` 클라이언트 사용부·서브뷰)는 전부 `internal`.
- **Swift `package` 접근수준(5.9+):** 더 엄격히 가리려면 TMA 다중 타깃(`TodoInterface`/`Todo`/`TodoTesting`)에서 `package`("같은 Swift 패키지 내 공유, 밖에선 은닉")로 컴파일 격리까지 얻는다. 단 의식(ceremony) 증가 — 기본은 "1타깃+폴더 + `internal`", `State` **필드**는 최대한 `internal`/`package`로.
- 이유: 피처 내부 구현을 외부(App 포함)에 노출하지 않아야 변경이 모듈 안에 갇힌다. App은 진입점 `View`+`Reducer`만 알면 된다.

## 5. 위반 탐지 방법 / 3중 방어 (QA용)

계약은 **3중 방어**로 강제한다(guide §11.2):

1. **타입드 팩토리(예방):** `Tuist/ProjectDescriptionHelpers/Module.swift`의 `Module.feature(name:coreDeps:)`는 `coreDeps`만 받고 **`feature` 파라미터가 없음** → 피처→피처 엣지가 표현 불가. `Modules.swift`의 `enum Core`/`enum Feature`가 존재 모듈의 소스. `tuist generate`가 그래프를 검증(사이클/불법 엣지 거부).
2. **CI 게이트(탐지):** `tuist inspect dependencies --only implicit` — 선언 안 된 `import`가 있으면 non-zero exit. `tuist graph`로 시각화. 단 `#if` 뒤 조건부 import는 못 봄.
3. **SwiftLint 커스텀 룰(벨트+멜빵):** 경로별 금지 `import` 정규식(`severity: error`). Tuist 없이도 동작.

```yaml
# .swiftlint.yml
custom_rules:
  feature_no_cross_feature_import:
    regex: 'import\s+(Chat|Todo)'
    included: ["feature/.*/Sources/.*"]
    message: "Feature ↛ Feature (App→Feature→Core 만)"
    severity: error
  core_no_feature_import:
    regex: 'import\s+(Chat|Todo)'
    included: ["core/.*/Sources/.*"]
    message: "Core ↛ Feature"
    severity: error
```

수동 대조: 각 모듈 `Project.swift`의 `dependencies`에서 `.target(name:)`/`.project(...)` 선언을 수집해 §2 매트릭스와 대조. 매트릭스에 없는 화살표가 있으면 위반. 보강: `grep -rnE 'import\s+(Chat|Todo)' feature/*/Sources core/*/Sources`로 target 의존엔 없어도 소스에 있는 `import` 누설을 잡는다.

## 6. 새 모듈 추가 시 절차

1. 이 매트릭스에 새 행/열을 추가하고 허용 의존성을 정한다(§3 규칙으로 판단).
2. `tuist-architect`가 `Modules.swift`의 `enum Core`/`enum Feature`에 케이스 추가 + `Workspace.swift`/디렉토리 등록 + 필요 시 `Tuist/Package.swift`에 외부 버전 핀.
3. 담당 엔지니어가 모듈 디렉토리 + `Project.swift`(`Module.core`/`Module.feature` 한 줄 + 허용된 target 의존만) 작성.
4. `integration-qa`가 §5(3중 방어)로 검증.

> 이 파일이 iOS 의존성의 정본이다. 충돌하는 다른 문서가 있으면 이 파일이 우선한다(스택/매핑 배경은 `iOS-Porting-Guide.md`).
