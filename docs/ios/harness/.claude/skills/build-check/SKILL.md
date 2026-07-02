---
name: build-check
description: "Untangle iOS 코드 수정 후의 경량 빌드 검증 절차 — .swift/Project.swift/Package.swift/Workspace.swift를 고친 뒤, 커밋/PR 전, 작업 완료 보고 전에는 반드시 이 절차로 컴파일/빌드를 확인하라. '빌드 확인', '컴파일 체크', 'tuist build 돌려', '되는지 확인', 코딩 완료 직후 + 후속(다시 빌드/재검증/에러 고친 뒤 재확인) 시 사용. 경계: 의존성 그래프·모듈 계약 정합성의 전체 QA는 module-integration-qa 소관 — 이 스킬은 '컴파일/빌드가 되는가'만 빠르게 답한다. Android gradle-build-check의 iOS 대응."
---

# Build Check — 경량 빌드 검증 (iOS)

Android `gradle-build-check`의 iOS 대응. 코드 수정 → 완료 보고 사이의 최소 관문. **프로젝트 불변: App scheme `tuist build`(및 전 스킴 빌드)는 항상 green** — Android의 `:app:assembleDebug` green 불변에 대응한다. 이걸 깨뜨린 채로 작업을 끝내지 마라.

## 0. 실행 환경 (그대로 믿어라 — 손대지 말 것)

- **Tuist 버전은 `mise.toml`로 핀**(현재 `tuist = "4.200.5"`)되어 있다. Android JDK toolchain 규율의 대응 — 버전을 임의로 바꾸지 마라. mise가 셸에 activate돼 있으면 `tuist …`, 아니면 `mise x -- tuist …`로 실행한다(README 기준).
- **`.xcodeproj`/`.xcworkspace`는 생성물**이다. 정본은 `Project.swift`(모듈별)·`Workspace.swift`·`Tuist/Package.swift`·`Tuist/ProjectDescriptionHelpers/*`. 빌드는 생성된 `Untangle.xcworkspace`를 대상으로 한다.
- **`SWIFT/CLANG_ENABLE_EXPLICIT_MODULES=NO`** 는 팩토리(`Module.base`)+`Package.swift`에 의도적으로 설정돼 있다(TCA 매크로 + explicit-module 캐시 충돌 회피, 2026-07-02 근본수정). **건드리지 마라** — 지우면 클린 빌드가 깨진다.
- 대상 명칭은 **스킴/타깃 이름**(콜론 없음)이다: App scheme = `App`, core = `Common`·`DesignSystem`·`UI`·`Navigation`·`AnalyticsKit`·`Preferences`·`Database`·`Networking`(8, **Model 없음**·#23), feature = `Chat`·`Todo`. Android의 `:core:analytics`는 iOS `AnalyticsKit`, `:core:network`는 `Networking`으로 rename됐다(Apple 시스템 프레임워크 충돌 회피).

## 1. 매니페스트를 바꿨으면 먼저 재생성

- **`Project.swift`/`Workspace.swift`/`ProjectDescriptionHelpers/*`(팩토리·`Modules`) 를 수정**했으면 빌드 전 `tuist generate`로 프로젝트를 재생성한다(그래프 검증 통과 = 사이클/불법 엣지 거부까지 포함).
- **외부 의존을 추가/변경**(`Tuist/Package.swift`)했으면 `tuist install`로 resolve(→ `Package.resolved` 갱신) 후 `tuist generate`.
- **`.swift` 소스만** 고쳤으면 재생성 없이 곧장 §2로(기존 워크스페이스 그대로 빌드 가능).

```bash
tuist install     # Package.swift(외부 의존) 바뀐 경우만
tuist generate    # Project.swift/Workspace.swift/헬퍼 바뀐 경우
```

> 팩토리(`ProjectDescriptionHelpers`)는 별도 컴파일 유닛 — 문법 에러 나면 **모든** `Project.swift` 로드 실패한다. 최소 변경 후 즉시 `tuist generate`로 검증.

## 2. 빠른 검증 (수정 모듈만)

수정한 모듈 스킴만 빌드 — 그 모듈의 의존까지 전이 컴파일된다:

```bash
tuist build Todo          # 예: feature Todo만 고쳤을 때
tuist build Navigation
```

- 단, 모듈 단독 빌드 성공 ≠ App 합성 성공(App의 `Scope`/`NavigationStack`/`.sheet` 조립은 별개). 소비자 쪽(App 또는 의존하는 상위)이 영향권이면 곧장 §3으로.
- `xcodebuild`를 직접 쓸 수도 있다: `xcodebuild -workspace Untangle.xcworkspace -scheme Todo -destination 'generic/platform=iOS Simulator' build`.

## 3. 기본 검증 (대부분의 경우 이걸로 충분)

```bash
tuist build App
```

- App scheme = composition root → 의존하는 전 product 모듈이 전이 컴파일 + App 합성까지 한 번에 검증(`:app:assembleDebug` 대응). **작업 완료 보고 전 최소 1회 필수.**
- 첫 빌드/콜드 캐시는 수 분 걸릴 수 있다 → `run_in_background`로 실행하고 다른 정리를 진행. 이후 증분은 빠르다.

## 4. 전체 검증 (PR 직전)

```bash
tuist build
```

- 인자 없는 `tuist build`는 **전 스킴**을 빌드한다 — 변경 이력의 "12 scheme GREEN" 불변에 대응. PR 직전 1회.
- 테스트는 이 스킬 범위 밖(경량 컴파일/빌드 관문)이지만, 실체화된 테스트를 돌릴 땐 `xcodebuild -workspace Untangle.xcworkspace -scheme <Module> -destination 'platform=iOS Simulator,name=<기기>' test`.

## 5. 결과 처리

- **성공 = 한 줄 보고**("App scheme `tuist build` green"). 로그를 길게 인용하지 마라.
- **실패 = 첫 에러에 집중.** Swift/xcodebuild도 첫 에러 뒤로 연쇄 에러를 쏟는다 — 출력에서 **첫 번째** `… error:` 줄의 `파일:라인:열`을 특정해 고치고 재실행. 뒤쪽 에러를 따라가며 헤매지 마라. (`tuist build`가 삼킨 로그가 부족하면 같은 스킴을 `xcodebuild … build 2>&1 | grep -n 'error:'`로 재확인.)

## 6. 흔한 함정 → 처방

| 증상 | 원인 | 처방 |
|---|---|---|
| `No such module 'Xxx'` | `Project.swift` `dependencies`에 미선언 or 의존 방향 위반 | **먼저 `module-dependency-contract` 스킬로 허용 여부 확인** 후에만 `.target(name:)`/`.external(name:)` 추가 + `tuist generate`. 금지 방향(feature↛feature, core↛feature/App)이면 설계를 고쳐라(의존을 추가하지 말 것) |
| `error: cannot find 'Foo' in scope`(타 모듈 타입) | 대상 심볼이 `internal`/`package`(가시성 누설 방지) | 진입점만 `public` 원칙 확인 — 소비가 정당하면 생산 모듈에서 `public` 승격, 아니면 소비 코드를 옳게 재배치 |
| `tuist generate` 실패(팩토리/매니페스트) | `ProjectDescriptionHelpers` 문법 오류로 전 `Project.swift` 로드 실패 | 최소 변경으로 되돌린 뒤 재생성. Tuist 4.x DSL은 추측 말고 에러 메시지를 따른다 |
| 외부 패키지 unresolved | `Package.swift` 변경 후 resolve 안 함 | `tuist install`(→`Package.resolved`) 후 `tuist generate` |
| `Missing required module 'FirebaseCore'` / `-ObjC` 링크 실패 | Firebase SPM 링크 규약 미충족 | `-ObjC` 링커 플래그 + 테스트 타깃에도 `FirebaseCore` 링크(설정 규약, tuist-convention-setup 참조) |
| 유령 같은 캐시성 실패(방금 지운 심볼 참조·explicit module 잔재) | 파생 캐시 오염 | **이때만** `tuist clean`(+필요 시 DerivedData 삭제) 후 재생성/재빌드 — 평소엔 증분을 신뢰하고 clean 남발 금지 |

## 7. 이 스킬이 하지 않는 것 (경계)

- **의존성 방향 위반·vertical slice 가시성 누설·모듈 간 계약(`@Dependency` 클라이언트 시그니처·`AppRoute`·TCA 합성) 불일치 → `module-integration-qa`.** 특히 iOS는 swift-dependencies가 **런타임 DI**라 "미주입"이 컴파일 에러로 안 잡힌다 — **빌드 green ≠ 계약 안전**. 그래프/계약 정합성 전체 QA(`tuist graph`·`tuist inspect implicit`·`swiftlint --strict`·양쪽 동시 읽기)는 module-integration-qa 소관이고, 이 스킬은 **"컴파일/빌드가 되는가"만** 빠르게 답한다.
- 시뮬레이터 실행·화면 시각 확인 → **verify-screen**.
- 성능 측정(MetricKit/Instruments) → 성능 플레이북/performance-engineer.
