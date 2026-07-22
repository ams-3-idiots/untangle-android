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
5. **공유 `Model` 모듈 없음(#23, 2026-07-02) — 단, `Common` 이 최소 공유 도메인 enum 을 보유(#110/#108, [#61])** — core:model(범용 도메인 버킷)은 여전히 폐기 상태다. **리치 도메인 타입**(`TaskItem`/`Subtask`/`TodoHome`/`SplitCandidate`/`Todo`/`Priority`/`Note`/`NoteStatus` 등)은 각 피처 `Sources/<Feature>/Domain/`에 `internal` 값 타입(`struct`/`enum`, `Sendable`, `Equatable`)으로 **소유**(비공유)한다. **다만 크로스피처로 진짜 공유되는 최소 도메인 enum** — `Importance`·`TaskStatus` — **와 공유 인프라 유틸** — 시각 포맷 `utcNowIsoMillis` — **는 `core/Common` 이 보유**한다(#110/#108 에서 피처별 중복 선언을 승격, [#61]). 이는 core:common 의 역할을 "인프라(얇은 순수 유틸)"에서 **"인프라 + 최소 공유 도메인 enum"**으로 확장하며, #23/#92 의 "도메인=피처 소유 only" 결정을 이 좁은 범위로 개정한다. 원칙은 유지: **범용 도메인 버킷은 두지 않고**, 리치 도메인은 피처 `Domain/` 소유, Common 으로 올리는 것은 tiny 크로스피처 enum + 인프라 유틸뿐이다. **의존 방향·매트릭스는 불변**(feature→Common·UI→Common 은 이미 ✓, Database→Common 도 ✓ — 이제 seed 가 이를 소비). Android PR #115(issues #61/#62) 미러.
6. **피처는 `Database`/`Preferences`/`Network`를 직접 의존할 수 있다** — 피처는 자기 `Data/` 폴더에서 `@Dependency`로 하위 요소를 **직접 주입**받아 조합한다: local=`Database`의 `NoteDatabase` 클라이언트(GRDB `ValueObservation`→`AsyncStream`), remote=`Network`의 **구성된 전송 요소**(`HTTPClient` `@Dependency`(**throws**, raw `(Data, URLResponse)` 반환) + `checkResponse` throws 언랩 헬퍼 + `HttpResponseError`/`HttpResponseStatus`/`HttpErrorType` seam + `TokenProvider` seam — #25·TEA-250), prefs=`Preferences`의 `@Shared`/`UserDefaultsClient`. 엔드포인트 서비스·Codable DTO·DTO→도메인 ACL 은 **피처 `Data/`가 소유**(`Network`는 전송 요소만 제공, datasource·성공 래퍼·**결과 래퍼(`ApiResult`)**·공유 DTO 없음 — TEA-250). **에러 계약(TEA-250):** 성공 본문은 피처 자신의 DTO(공통 envelope 없음), 실패는 `checkResponse`가 던지는 `HttpResponseError`(비2xx: status·rawCode·url·서버 에러 본문)와 **무매핑 전파**되는 `URLError`(오프라인/전송 — Android `IOException` 대응)로 돌아오며, **피처 `Data/`가 3계열(HTTP/오프라인/기타)→도메인 에러 번역의 단일 지점**이다(피처 에러 enum은 `HttpErrorType` seam 구현: `type` 키 관례 `api.<feature>.<reason>`, `matchErrorTypeOrNil` 매칭, 401/404/5xx 공통 정책은 `isCommonErrorHandling`). 오프라인-우선(GRDB=SSOT)·매핑은 이 `Data/` 계층이 담당하고, 피처 `Domain/`(UseCase)·`Presentation/`(Reducer)이 이를 소비한다. **공유(core 레벨) Repository 모듈은 현재 없다**(Android `core:data` 제거 미러, YAGNI). 교차 피처 동기화는 **예정된 `Sync` 모듈**(App → Sync → Network + Database, 미구축)이 소유한다(Android `:sync` 미러). 여러 피처가 같은 데이터 접근을 중복하면 그때 `Repository` core 모듈을 재도입한다. 단, **미사용 의존은 선언하지 않는다** — 실제로 클라이언트를 쓸 때 `Project.swift`에 target 의존을 추가한다.

> **유지되는 불변:** `App → Feature/* → Core/*` 방향, `Feature ↛ Feature`, `Core ↛ Feature/App`, vertical slice 가시성(진입점 `View`+`Reducer`만 `public`). Android 대비 바뀐 것은 (a) 공유 `Model` 모듈 폐기(도메인=피처 소유, #23), (b) `Network`가 datasource가 아니라 전송 요소 제공자로 재설계(#25), (c) 데이터 접근이 공유 Repository 경유가 아니라 **피처 `Data/`가 하위 요소를 `@Dependency`로 직접 조합**. **주의:** swift-dependencies는 **런타임 DI**라 "미주입" 컴파일 에러가 없다 — 방향 위반은 target 의존/`import`으로만 잡힌다(§5).

## 2. 모듈별 허용 의존성 매트릭스

`✓` = 의존 허용. 빈칸 = 금지. 가로(소비자)가 세로(생산자)를 의존. (iOS-Porting-Guide §11.1 재현 — 2026-07-02: core:model 폐기[#23]로 Model 행/열 제거, Inbox 는 MVP 제외. 2026-07-11: Settings 행 추가[#50] — 허용 셀은 Chat·Todo 와 동일. 2026-07-12: **Login 행 추가[#58]** — Google+Apple 로그인 필수 게이트, 실사용 의존 = Network[인증 서비스 전송]+Preferences[Keychain 세션], 허용 셀은 Chat·Todo 와 동일[Database 는 미사용 미선언]. **Settings→Preferences 실사용 추가**[#58 로그아웃 — 공유 세션 스토어 clear]. 모듈명은 Android 커밋 `3bb5398` 리네임 미러로 `feature:auth`→**`feature:login`**[transport seam(core:Networking)은 Auth-명 유지]. 2026-07-22: **Onboarding 행 추가[#81]** — 로그인 직후 프로필 셋업 vertical slice[Android #129/PR #130 feature:onboarding 분리 미러], 허용 셀은 다른 피처와 동일[실선언은 Preferences **하나뿐**].)

| 소비 \ 생산 | Common | DesignSystem | UI | Navigation | AnalyticsKit | Preferences | Database | Network |
|---|---|---|---|---|---|---|---|---|
| **Common** | — | | | | | | | |
| **DesignSystem** | | — | | | | | | |
| **UI** | ✓ | ✓ | — | | | | | |
| **Navigation** | | | | — | | | | |
| **AnalyticsKit** | | | | | — | | | |
| **Preferences** | ✓ | | | | | — | | |
| **Database** | ✓ | | | | | | — | |
| **Network** | ✓ | | | | | | | — |
| **Chat** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| **Todo** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| **Settings** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| **Login** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| **Onboarding** | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| **App** | ✓ | ✓ | ✓ | ✓ | ✓ | | | |

- **공유 `Model` 모듈 없음(#23):** 리치 도메인은 각 피처 `Domain/` 소유(범용 도메인 버킷 `Model` 폐기, 매트릭스에 Model 행/열 없음). 단 최소 공유 enum(`Importance`/`TaskStatus`)+시각 유틸(`utcNowIsoMillis`)은 `Common` 이 보유([#61]·§1-5) — 매트릭스 방향 불변(feature/UI/Database→Common 은 이미 ✓).
- **모듈명 rename 2건(개념명↔target/import 이름):** `Network` → target **`Networking`**(Apple 시스템 `Network` 모듈 충돌 회피) / `Analytics` → target **`AnalyticsKit`**(이슈 #3, 2026-07-02 — Firebase iOS SDK 의 `Analytics` 클래스와 충돌 예방; `Analytics.logEvent` 가 로컬 모듈명에 가로채짐). 둘 다 `Modules.swift` 의 enum case(`.network`/`.analytics`)는 유지 — targetName·디렉토리·`import` 이름만 변경(guide §11.1 은 개념명 Network/Analytics 표기).
- **`Network`/`Database`는 `Common`에만 의존**(전송 요소·영속 요소; 공유 도메인 없음). `Navigation`·`AnalyticsKit`는 내부 의존 0(외부 패키지만). 피처(Chat/Todo)가 `Database`/`Network`를 직접 주입받아 자기 `Data/`에서 조합.

**피처는 필요 시 `Database`/`Preferences`/`Network`를 직접 의존한다.** 모든 영속화·원격 접근은 피처 자신의 `Data/` 폴더가 하위 요소(local=`Database`의 `NoteDatabase` / remote=`Network`의 구성된 `HTTPClient`(throws)+`checkResponse`/`HttpResponseError`+`TokenProvider` / prefs=`Preferences`)를 `@Dependency`로 **조합**해 처리한다(오프라인-우선·record/DTO↔도메인 ACL·엔드포인트 서비스·예외→도메인 에러 번역은 이 `Data/`가 소유). **공유 Repository 모듈·공유 DTO·공유 성공 래퍼·결과 래퍼(`ApiResult`)는 없다(TEA-250).** 다섯 피처(Chat·Todo·Settings·Login·Onboarding)의 허용 의존성은 동일하다. 단, **미사용 의존은 선언하지 않는다**(매트릭스는 "허용"이지 "필수"가 아니다) — 현행: **Todo 는 `coreDeps` 로 `Database` 만 명시 선언**(자기 `Data/` 에서 `@Dependency(\.noteDatabase)` 조합) — offline-only(로컬 GRDB=SSOT), 원격 통신(AI)은 chat 만 담당해 `Networking` 은 실사용 중단→미선언(issue #41, Android #92 미러; **매트릭스 Todo→Networking 허용은 불변** — 규칙이 아니라 실사용만 바뀜). **Chat 은 `Database` + `Network`**(담기 실저장·쪼개기 후보[#39·#45] + 응답 신고 제출 `POST /reports` — chat 첫 원격 계층[#50]). **Settings 는 `Network` + `Preferences`**(피드백/신고 제출 remote-only fire-and-forget[#50] + **로그아웃 = 공유 `SessionStore.clear()`[#58]** — `Database` 는 의도적 미선언). **Login 은 `Network` + `Preferences`**(인증 서비스 전송 + Keychain 세션[#58]). **Onboarding 은 `Preferences` 하나뿐**(#81 — 공유 user prefs 저장소[이름 저장 `UserStore` = 온보딩 완료 판정 SSOT] + 뒤로가기 로그아웃 seam[공유 `SessionStore.clear()` — Settings 와 같은 허용 셀]; Android #129 가 `core:datastore` 하나만 명시 선언한 것의 1:1 미러. `Network`/`Database` 는 허용 셀이지만 현재 미사용 → **미선언**). `Preferences` 미사용 피처(Chat·Todo)는 계속 미선언. 공통 core(DesignSystem/UI/Navigation/AnalyticsKit **+ Common**)는 `Module.feature` 팩토리가 자동 주입(§4) — **`Common` 은 자동 주입 목록에 포함**된다([#61], #110 — 공유 도메인 enum `Importance`/`TaskStatus` + 시각 유틸 `utcNowIsoMillis` 를 전 피처가 `import Common` 하므로 팩토리 한 곳에서 주입, per-feature `Project.swift` 무편집; Android PR #115 가 android.feature 컨벤션 덕에 피처 빌드파일을 안 건드린 것의 1:1 미러). 범용 도메인 버킷 `Model` 은 폐기 상태 유지(자동 주입 대상 아님 — 리치 도메인은 피처 `Domain/` 소유, §1-5).

`App`은 위 core 외에 `Chat`/`Todo`/`Settings`/`Login`/`Onboarding` 5개를 의존한다(유일한 피처 의존자. `Onboarding` 은 Login 게이트의 온보딩 슬롯에 렌더될 이름 화면을 **App 이 조립·주입**하므로 의존[#81 — 게이트는 '언제'만 결정, '무엇'은 슬롯 → login↛onboarding, feature↛feature 유지]). App은 **조립 전용**이라 데이터 계층(`Database`/`Preferences`/`Network`)을 직접 의존하지 않고 feature 통해 전이만 한다. 교차 피처 동기화는 예정된 `Sync` 모듈(App → Sync → Network + Database, 미구축)이 소유.

**Login(#58) — 로그인 필수 게이트 + 인증 시임 주입(예외적 App-root 배선):** `Login`(Android 커밋 `3bb5398` 리네임 미러 — `feature:auth`→`feature:login`) 은 `Network`(자기 `Data/Remote` 의 `/api/v1/auth/*` 서비스가 주입 `HTTPClient` 소비 — login=`send`, refresh·logout=`sendSkippingAuth`) + `Preferences`(관찰 가능한 `SessionStore` = Keychain 영속 + in-memory 관찰 subject, refresh 180일 민감 — §7 편차) 를 실사용 의존한다(`Database` 미사용 미선언). `Login` 의 유일 public 진입은 **`LoginGate`**(자체 store 를 가진 제네릭 View — **nav 목적지 아님**, nav stack "위"에서 `content` 를 감쌈) + `LoginProvider`(public Action 연관값) + `LoginLive.install(_:)`. 전송 시임(`TokenProvider`/`TokenRefresher`/`AuthHeaders`)은 core:Networking 소유로 **Auth-명 유지**(transport 계층 — Android 동일). **인증 시임 주입은 App 조립 루트가 담당한다** — `Networking` 이 정의한 `\.tokenProvider`/`\.tokenRefresher`(기본 NoOp)를 `Login` 의 `SessionManager`(actor: 동기 토큰 스냅샷 + single-flight rotation + `SessionStore.sessions()` 관찰[콜드 하이드레이션 + 외부 clear 반응])로 바인딩하는 `LoginLive.install` 을 App 이 `prepareDependencies` 에서 호출한다. 이는 cross-module `liveValue` 오버라이드 불가를 회피하는 **의도적 App-root 배선**이며 **core↛feature 불변**(Login 이 Networking 을 의존하지 그 역이 아니다; Networking 은 자기 seam 키만 정의, 바인딩 주체는 App). Android Hilt `@Binds`(feature 가 바인딩) ↔ iOS App-root 설치의 플랫폼 편차.

**로그아웃 = 공유 세션 스토어 clear(reactive, feature↛feature 유지):** 로그아웃은 `feature:Settings` 가 `core:Preferences` 를 직접 의존(허용 셀)해 `@Dependency(\.sessionStore).clear()` 를 호출하는 것으로 이행한다(로그아웃 행 + 확인 다이얼로그). `Login.SessionManager` 가 `SessionStore.sessions()` 스트림을 관찰하므로 외부 clear 가 `LoginGate` 로 전파돼 로그인 화면으로 자동 복귀한다(재시작 불필요). **Settings 는 `Login` 을 import 하지 않는다** — 공유 SSOT(`core:Preferences`)를 매개로만 통신(Android 커밋 `3bb5398` 의 `AuthController` app-hoist seam 폐기 미러). 이로써 Settings 의 실사용 의존이 `Network`(신고/피드백) + **`Preferences`(로그아웃)** 로 확장된다.

**Onboarding(#81) — 로그인 직후 프로필 셋업 슬라이스(게이트 슬롯 렌더, nav 목적지 아님):** `Onboarding`(Android #129/PR #130 — 온보딩 이름 스텝을 `feature:login` 에서 신규 `feature:onboarding` 으로 분리한 구조 변경의 미러)은 이름 입력 스텝을 소유하는 vertical slice 로, **기존 셀만 사용**하며 명시 선언은 `Preferences` **하나뿐**이다 — 공유 user prefs 저장소(이름 저장 `UserStore` = 온보딩 완료 판정 SSOT) + 뒤로가기 로그아웃 seam(공유 `SessionStore.clear()` — Settings 로그아웃과 같은 §허용 셀; `Login.SessionManager` 가 store 를 관찰해 게이트가 로그인 화면으로 복귀하므로 **Onboarding 은 `Login` 을 import 하지 않는다**). `AppRoute` 케이스 없음 — `Login` 게이트가 '언제'(온보딩 분기)만 결정하고, '무엇'(온보딩 뷰)은 **App 조립 루트가 게이트의 온보딩 슬롯에 주입**한다(login↛onboarding·feature↛feature 유지 — Android `LoginGate(onboarding = { OnboardingNameRoute() })` 슬롯 주입의 iOS 번안, 슬롯 배선은 App 소관). `Network`/`Database` 는 허용 셀이지만 미사용 → 미선언(로컬 프로필 셋업 — 원격/영속 계층 없음, Android 동일). **매트릭스 규칙 자체는 불변**(행 추가만 — 기존 행·셀·방향 불변).

## 3. "어디에 두는가" 결정 규칙

> **2개 이상의 피처가 읽거나 쓰면 → `core`. 한 피처만 쓰면 → 그 피처의 `Data`/`Domain` 폴더.**
> **전송 계층(URLSession/Firestore·Auth·baseURL)은 항상 `Network`. "무엇을 요청·조합할지"는 피처.**

| 무엇 | 위치 | 근거 |
|---|---|---|
| `Todo`/`Priority`/`Note`/`NoteStatus` enum(값 타입) | 그 피처 `Domain/` | 도메인은 피처 소유(#23). 공유 `Model` 모듈 없음. 진짜 크로스피처만 `<Feature>Common` |
| Note 저장·조회·동기화 | 피처 `Data/` 폴더 | 하위 요소(`NoteDatabase`·`HTTPClient`·`Preferences`)를 `@Dependency`로 **조합**; 오프라인-우선·record/DTO↔도메인 ACL·매핑 담당. 공유(core) Repository 없음 |
| GRDB record/`AppDatabase`/`NoteDatabase` 클라이언트 | `Database` | 공유 영속화(피처 `Data/`가 클라이언트로 소비). 자기 record 소유, `Common` 만 의존 |
| 구성된 전송(`HTTPClient` `@Dependency`, throws)·`checkResponse` 언랩 헬퍼·`HttpResponseError`/`HttpResponseStatus`/`HttpErrorType` seam·`TokenProvider` Auth seam | `Network`(Networking) | 공유 **전송 요소**만(#25·TEA-250 — 결과 래퍼 `ApiResult` 폐기). 엔드포인트 서비스·DTO·ACL·예외→도메인 에러 번역은 피처 `Data/` 소유. `Common` 만 의존 |
| `AppRoute` 케이스·값 | `Navigation` | 피처 간 값 이동 매개(feature↛feature 유지) |
| 한 피처 전용 화면 로직 | `Chat/Presentation` 등 | 그 피처만 사용 |
| 한 피처 전용 도메인 로직 | `Todo/Domain` 등 | 그 피처만 사용 |
| 여러 피처가 쓰는 컴포넌트 | `UI` | 공유 SwiftUI 컴포넌트 |
| 한 피처 전용 컴포넌트 | 그 피처 `Presentation/` | 피처 소유 |

> **재도입 신호:** 같은 데이터 접근(Note 저장/조회 + ACL 매핑)이 2개 이상 피처 `Data/`에서 중복되면 → `Repository` core 모듈 재도입 신호. 지금은 중복이 없어 YAGNI. 재도입 시 피처는 `Database`/`Network` 직접 의존을 걷고 `Repository` 경유로 전환한다.

## 4. Vertical Slice 내부 규칙 (피처 모듈)

- 피처 내부는 `Sources/{Feature}/{Presentation,Domain,Data}/` **폴더**(타깃 아님)로 self-contained. 폴더는 경계가 아니다 — 같은 타깃 내 `internal` 상호 참조 자유. (피처 내부 `Presentation/`은 공유 UI 모듈 `UI`와 별개.)
- **진입점만 `public`:** `public struct InboxView` + `@Reducer public struct InboxFeature`(App이 합성하려면 `State`/`Action`이 `public`). 나머지(하위 Reducer·UseCase·`Data/` 클라이언트 사용부·서브뷰)는 전부 `internal`.
- **Swift `package` 접근수준(5.9+):** 더 엄격히 가리려면 TMA 다중 타깃(`InboxInterface`/`Inbox`/`InboxTesting`)에서 `package`("같은 Swift 패키지 내 공유, 밖에선 은닉")로 컴파일 격리까지 얻는다. 단 의식(ceremony) 증가 — 기본은 "1타깃+폴더 + `internal`", `State` **필드**는 최대한 `internal`/`package`로.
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
    regex: 'import\s+(Chat|Todo|Settings|Login|Onboarding)'
    included: ["feature/.*/Sources/.*"]
    message: "Feature ↛ Feature (App→Feature→Core 만)"
    severity: error
  core_no_feature_import:
    regex: 'import\s+(Chat|Todo|Settings|Login|Onboarding)'
    included: ["core/.*/Sources/.*"]
    message: "Core ↛ Feature"
    severity: error
```

> 정규식은 존재하는 피처 전수를 열거한다(현행 `(Chat|Todo|Settings|Login|Onboarding)` — Settings 는 #50, Login 은 #58, Onboarding 은 #81 추가). Inbox 는 MVP 제외라 정규식에서 제외(재도입 시 `Inbox` 를 추가해 복원). 공유 `Model` 모듈이 없으므로 `import Model` 위반 룰도 불필요(#23).

수동 대조: 각 모듈 `Project.swift`의 `dependencies`에서 `.target(name:)`/`.project(...)` 선언을 수집해 §2 매트릭스와 대조. 매트릭스에 없는 화살표가 있으면 위반. 보강: `grep -rnE 'import\s+(Chat|Todo|Settings|Login|Onboarding)' feature/*/Sources core/*/Sources`로 target 의존엔 없어도 소스에 있는 `import` 누설을 잡는다.

## 6. 새 모듈 추가 시 절차

1. 이 매트릭스에 새 행/열을 추가하고 허용 의존성을 정한다(§3 규칙으로 판단).
2. `tuist-architect`가 `Modules.swift`의 `enum Core`/`enum Feature`에 케이스 추가 + `Workspace.swift`/디렉토리 등록 + 필요 시 `Tuist/Package.swift`에 외부 버전 핀.
3. 담당 엔지니어가 모듈 디렉토리 + `Project.swift`(`Module.core`/`Module.feature` 한 줄 + 허용된 target 의존만) 작성.
4. `integration-qa`가 §5(3중 방어)로 검증.

> 이 파일이 iOS 의존성의 정본이다. 충돌하는 다른 문서가 있으면 이 파일이 우선한다(스택/매핑 배경은 `iOS-Porting-Guide.md`).
