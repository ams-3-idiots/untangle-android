---
name: tuist-convention-setup
description: "Untangle iOS의 Tuist 빌드 토대(ProjectDescriptionHelpers Module 팩토리, Tuist/Package.swift 외부 버전 단일 출처, Modules enum, 얇은 per-module Project.swift, mise.toml 툴체인 핀, Workspace.swift)를 구축/확장하는 절차. Gradle convention plugin의 iOS 대응물로, 모든 모듈이 한 줄 팩토리 호출 + 공통 빌드설정으로 동작하게 하는 토대. Tuist, Module 팩토리, 외부 의존성 버전 핀, 모듈 등록, 빌드 토대 작업 시 사용."
---

# Tuist Convention Setup — iOS 빌드 토대 구축 절차

Android `gradle-convention-setup`의 iOS 대응. 목표: 11개 모듈(core 8 + feature 2 + App)이 `Project.swift`에서 `Module.feature/core` 한 줄 + 공통 빌드설정만으로 동작하게 하는 토대. **Gradle의 build-logic convention plugin → Tuist의 `ProjectDescriptionHelpers`**가 진짜 대응물(팩토리가 컴파일되어 모든 `Project.swift`에 import된다).

## 핵심 원칙
- **버전을 추측하지 않는다.** 정본은 `Tuist/Package.swift`(외부 핀)와 `Package.resolved`(잠금)다. 버전은 iOS 이식 가이드 §16의 검증된 핀을 쓴다: TCA 1.26.0, swift-dependencies 1.14.1, GRDB 7.11.1, firebase-ios-sdk 12.15.0.
- 팩토리가 AGP처럼 API가 안 맞으면 **반드시 `tuist generate`로 검증**하고 에러에 맞춰 고친다. 한 번에 안 되면 팩토리를 최소 형태로 축소.
- 최소·견고. `libs.versions.toml`처럼 버전은 **오직 한 파일**(`Tuist/Package.swift`)에서 핀한다.
- **왜 Tuist인가:** SPM 단독은 app 타깃을 못 빌드하고 convention 로직 공유 수단이 없다(모듈마다 설정 복붙). Tuist는 그래프를 생성 시점에 검증(사이클/불법 엣지 거부)하고 `tuist graph`로 시각화한다.

## 1. 레포 토대 디렉토리 생성

```
UntangleiOS/
├─ Tuist/
│  ├─ Package.swift                      # 외부 버전 단일 출처
│  └─ ProjectDescriptionHelpers/
│     ├─ Module.swift                    # convention plugin 대응(팩토리)
│     └─ Modules.swift                   # Core/Feature enum(계약 소스)
├─ mise.toml                             # Tuist/Swift 툴체인 핀
├─ .swiftlint.yml                        # 계약 강제
├─ Workspace.swift                       # 전체 워크스페이스 조립
├─ App/           Sources/App/           # composition root
├─ core/{Common,DesignSystem,UI,Navigation,AnalyticsKit,Preferences,Database,Networking}/  # 공유 Model 없음(#23); rename: Network→Networking·Analytics→AnalyticsKit
└─ feature/{Chat,Todo}/                  # Sources/<Feature>/{Presentation,Domain,Data} — 도메인은 피처 Domain/ 소유
```
`.xcodeproj`/`.xcworkspace`는 **커밋하지 않는다**(`tuist generate`로 생성).

## 2. convention plugin 대응물 — `Module` 팩토리

`Tuist/ProjectDescriptionHelpers/Module.swift`. `AndroidFeature`/`AndroidLibrary` convention plugin에 대응. `deploymentTargets`(=minSdk), Swift 버전, 피처 공통 core 의존, 테스트 타깃을 **한 곳에서** 주입:

```swift
// Tuist/ProjectDescriptionHelpers/Module.swift  ← convention plugin 대응
import ProjectDescription

public enum Module {
    /// == untangle.android.feature ==  (feature가 공통으로 받는 core 의존 자동 주입)
    public static func feature(name: String, coreDeps: [TargetDependency] = []) -> Project {
        base(name: name, product: .staticFramework,
             dependencies: coreDeps + [
                .external(name: "ComposableArchitecture"),
                Core.designSystem.dependency,
                Core.ui.dependency,
                Core.navigation.dependency,
                Core.analytics.dependency,   // targetName="AnalyticsKit"(이슈 #3 rename), case 는 .analytics 유지
             ])                              // Model 자동 주입 없음(#23) — 도메인은 피처 Domain/ 소유
    }
    /// == untangle.android.library ==
    public static func core(name: String, dependencies: [TargetDependency] = []) -> Project {
        base(name: name, product: .staticFramework, dependencies: dependencies)
    }
    private static func base(name: String, product: Product, dependencies: [TargetDependency]) -> Project {
        Project(
            name: name,
            settings: .settings(base: ["SWIFT_VERSION": "6.0"]),   // 공통 빌드설정 한 곳
            targets: [
                // 번들 ID(#87): App 은 정확히 `untangle.ai.kr`, 그 외는 `untangle.ai.kr.<name소문자>`
                // (Apple App ID 전역 유일 — `com.untangle.app` 타 팀 선점으로 전환. 테스트는 `…Tests` 접미).
                .target(name: name, destinations: .iOS, product: product,
                        bundleId: name == "App" ? "untangle.ai.kr" : "untangle.ai.kr.\(name.lowercased())",
                        deploymentTargets: .iOS("17.0"),            // minSdk 28 대응(단일 출처)
                        sources: ["Sources/**"], dependencies: dependencies),
                .target(name: "\(name)Tests", destinations: .iOS, product: .unitTests,
                        bundleId: "untangle.ai.kr.\(name.lowercased())Tests",
                        deploymentTargets: .iOS("17.0"),
                        sources: ["Tests/**"], dependencies: [.target(name: name)]),
            ])
    }
}
```

> `Module.feature`는 `coreDeps`만 받고 `feature` 파라미터가 없다 → 불법 엣지(feature↛feature)가 **표현 불가**. 이게 계약의 1차 예방선(§module-dependency-contract 대응). 데이터 계층(Database/Preferences/Network)은 피처가 자기 `coreDeps`로 명시 추가한다(공유 Repository 없음). 모듈 간 의존은 cross-project라 `.target(name:)`이 아니라 `Core.<모듈>.dependency`(=`.project(target:path:)`, §5)로 선언한다.

## 3. 팩토리 id 목록 (제공할 것)

| 팩토리 호출 | 적용 대상 | 내용 |
|---|---|---|
| `Module.core(name:)` | 모든 core 모듈 | staticFramework, iOS 17, Swift 6, 테스트 타깃, 명시 의존만 |
| `Module.feature(name:coreDeps:)` | feature:* | 위 + TCA + DesignSystem/UI/Navigation/AnalyticsKit **자동 주입** |
| `Module.core(name: "AnalyticsKit")` + 별도 Firebase 타깃 | AnalyticsKit | 인터페이스 타깃(Firebase import 없음) + `FirebaseAnalytics` 링크 구현 타깃 분리 |
| App `Project`(수동) | App | .app product, 모든 feature import, `FirebaseApp.configure()`, Info.plist |

> Gradle `untangle.android.feature`가 얇은 build.gradle.kts를 만든 것처럼, `Module.feature`가 공통 의존을 주입하므로 피처 `Project.swift`는 한 줄이 된다. §contract 허용 범위만 주입(피처 간 의존 금지 유지).

## 4. 버전 카탈로그 대응물 — 단일 `Tuist/Package.swift`

외부 버전은 **오직 이 파일**에서 핀(`libs.versions.toml` 대응). 생성되는 `Package.resolved`가 잠금파일:

```swift
// Tuist/Package.swift  ← 외부 의존 버전의 유일한 출처
// swift-tools-version: 6.0
import PackageDescription
#if TUIST
import ProjectDescription
let packageSettings = PackageSettings(productTypes: ["ComposableArchitecture": .framework])
#endif
let package = Package(name: "Untangle", dependencies: [
    .package(url: "https://github.com/pointfreeco/swift-composable-architecture", from: "1.26.0"),
    .package(url: "https://github.com/pointfreeco/swift-dependencies", from: "1.14.1"),
    .package(url: "https://github.com/groue/GRDB.swift", from: "7.11.1"),
    // 선택: .package(url: "https://github.com/pointfreeco/sqlite-data", from: "1.0.0"),
    .package(url: "https://github.com/firebase/firebase-ios-sdk", from: "12.15.0"),
])
```

핀 표(가이드 §16, 2026-07 검증): TCA **1.26.0**(2.0은 beta preview만), swift-dependencies **1.14.1**(TCA 번들·재노출), swift-sharing **2.9.0**, GRDB.swift **7.11.1**(Swift 6.1+/Xcode 16.3+), firebase-ios-sdk **12.15.0**(SPM `-ObjC`). 버전 충돌 시 `tuist install`/`resolve`가 알려주는 호환 버전으로 조정.

## 5. 내부 모듈 식별자 — `Modules.swift`

어떤 모듈이 존재하는가를 타입드 상수로(계약의 소스이기도 함). **enum case 는 개념명을 유지**하되 두 모듈만 target/디렉토리/import 이름을 rename한다 — `.network → "Networking"`(Apple 시스템 `Network` 충돌 회피), `.analytics → "AnalyticsKit"`(Firebase `Analytics` 클래스 충돌 회피, 이슈 #3):

```swift
// Tuist/ProjectDescriptionHelpers/Modules.swift  ← 존재 모듈의 계약 소스(§module-dependency-contract §2 매트릭스와 1:1)
import ProjectDescription

public enum Core: String, CaseIterable {
    // core:model 폐기(#23) — 공유 도메인 버킷 없음. 도메인은 피처 Sources/<Feature>/Domain/ 이 internal 로 소유.
    case common, designSystem, ui, navigation, analytics, preferences, database, network

    public var path: String { "core/\(targetName)" }

    /// target/디렉토리/import 이름(PascalCase). enum case 는 유지, 두 모듈만 rename.
    public var targetName: String {
        switch self {
        case .common:       return "Common"
        case .designSystem: return "DesignSystem"
        case .ui:           return "UI"
        case .navigation:   return "Navigation"
        case .analytics:    return "AnalyticsKit"   // case 는 .analytics 유지, 이름만 rename(Firebase 충돌 회피)
        case .preferences:  return "Preferences"
        case .database:     return "Database"
        case .network:      return "Networking"     // case 는 .network 유지, 이름만 rename(시스템 Network 충돌 회피)
        }
    }

    /// 모듈 간 의존은 cross-project 라 `.project(target:path:)`(root 기준 절대경로)로 선언한다.
    /// (멀티프로젝트 워크스페이스에서 `.target(name:)`은 같은 Project 내부 타깃만 참조 → `.project` 필수.)
    public var dependency: TargetDependency { .project(target: targetName, path: .relativeToRoot(path)) }
}

public enum Feature: String, CaseIterable {   // inbox 제거(TEA-245) — MVP 는 Chat·Todo 2종
    case chat, todo

    public var path: String { "feature/\(targetName)" }
    public var targetName: String {
        switch self {
        case .chat: return "Chat"
        case .todo: return "Todo"
        }
    }
    /// App 만이 feature 를 의존(feature↛feature 는 `Module.feature`에 feature 파라미터가 없어 표현 불가).
    public var dependency: TargetDependency { .project(target: targetName, path: .relativeToRoot(path)) }
}
```

## 6. 얇은 per-module `Project.swift`

각 모듈 `Project.swift`는 팩토리 한 줄(Gradle feature 모듈이 plugin id 한 줄인 것과 동일). 의존은 §5의 `Core.<모듈>.dependency` 타입드 헬퍼로 선언한다(cross-project):

```swift
// feature/Todo/Project.swift
import ProjectDescription
import ProjectDescriptionHelpers
// .network 케이스 → 타깃/디렉토리 "Networking"(rename). coreDeps 는 미사용 의존 미선언 원칙.
let project = Module.feature(name: "Todo", coreDeps: [Core.database.dependency, Core.network.dependency])
```
```swift
// core/Navigation/Project.swift  ← 내부 의존 0
import ProjectDescription
import ProjectDescriptionHelpers
let project = Module.core(name: "Navigation")
```

## 7. `Workspace.swift` + 툴체인 핀

전체 모듈을 워크스페이스로 모아 병렬 작업 블로킹을 없앤다(Gradle `settings.gradle.kts` include 선제 등록 대응):

```swift
// Workspace.swift
import ProjectDescription
let workspace = Workspace(name: "Untangle", projects: ["App", "core/**", "feature/**"])
```

`mise.toml`로 Tuist·Swift 툴체인을 핀(Android JDK toolchain 규율과 동일):

```toml
# mise.toml
[tools]
tuist = "4.40.0"   # 안정 최신으로. 팀 재현성 위해 핀
swift = "6.0"
```

`Package.resolved` 커밋 → 재현 가능한 CI. `.tuist-version`으로 별도 핀도 가능.

## 8. 검증 후 contracts 기록

토대 완성 후 `tuist install` → `tuist generate` → `tuist graph`로 정상 확인. 그 다음 `_workspace/contracts/tuist-contracts.md`에:
- 사용 가능한 팩토리 시그니처(`Module.feature`/`Module.core`)와 자동 주입 의존 목록
- `Tuist/Package.swift`의 외부 핀 버전
- `Modules.swift`의 Core/Feature enum(등록된 모듈 목록)
을 기록하여 엔지니어들이 Read하게 한다.

## 흔한 함정
- Tuist 4.x는 `deploymentTargets`/`destinations` DSL이 3.x와 다르다. 추측 말고 `tuist generate` 에러를 따른다.
- 외부 패키지 product type(`ComposableArchitecture`를 framework로)은 `PackageSettings`에서 지정해야 링크 문제를 피한다.
- Firebase는 SPM 통합 시 `-ObjC` 링커 플래그와 테스트 타깃에도 `FirebaseCore` 링크가 필요("Missing FirebaseCore" 회피).
- `.xcodeproj`를 커밋하면 생성물과 충돌 — `.gitignore`에 `*.xcodeproj`/`*.xcworkspace`/`Derived/` 추가.
- 팩토리를 고칠 때 `ProjectDescriptionHelpers`는 별도 컴파일 유닛이다 — 문법 에러 시 모든 `Project.swift`가 로드 실패하므로 최소 변경 후 즉시 generate로 검증.
