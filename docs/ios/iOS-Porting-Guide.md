# Untangle iOS 이식 가이드 (Android 멀티모듈 → SwiftUI + TCA)

> **이 문서의 목적 (두 가지로 쓴다)**
> 1. **iOS 앱을 새로 만들 때의 아키텍처 청사진** — Android의 멀티모듈 + vertical slice 구조/철학을 iOS에 1:1로 이식하기 위한 매핑·결정·학습 가이드.
> 2. **나중에 Kotlin 코드를 Swift로 옮길 때의 이식 참조서** — 모듈별·계층별로 "이 Kotlin 구성요소는 이 Swift 구성요소가 된다"를 못박아, 포팅을 기계적으로 만든다.
>
> 대상 독자: 이 저장소의 아키텍처를 아는 사람(=Android 쪽 정본은 `module-dependency-contract` 스킬과 루트 `CLAUDE.md`). **iOS 저장소는 이미 존재**(`/Users/beom/Documents/IOS/Untangle`, SwiftUI·TCA·Tuist)하며 그쪽 `CLAUDE.md`가 iOS 정본이다. **본 문서는 두 저장소를 잇는 크로스플랫폼 매핑 정본**(Android↔iOS 대응표·포팅 참조서)으로 유지한다.

> **Android↔iOS Parity 프로토콜 (정본 방향 = Android → iOS)**
> Android 저장소의 아키텍처 정본(`module-dependency-contract` 스킬 · 루트 `CLAUDE.md`)이 상위 소스이고, iOS는 이를 미러링한다. Android에서 **구조 변경**(모듈 추가/제거/리네임 · 의존성 방향·매트릭스 변경 · 계약 §변경 · 하네스 에이전트/스킬 변경 = 루트 `CLAUDE.md` "변경 이력"에 행이 추가되는 수준)이 생기면 반드시:
> 1. **동반(같은 PR):** **본 문서**의 해당 매핑·계약(§1·§11 등)·아래 변경 이력을 갱신(Android 저장소 내 문서라 여전히 동반).
> 2. **미러 issue 생성(Android issue 생성 시):** iOS 저장소 미러링은 같은 PR에서 동반 실행하지 않고, **Android issue(스펙) 생성 시점**에 **iOS 저장소**(`/Users/beom/Documents/IOS/Untangle`)에 **미러 issue**를 생성한다. 실행은 그 issue가 트리거하는 **별도 작업**(iOS `ios-architecture-orchestrator` 위임)이며 `docs/ios/harness/` 스냅샷 동기화도 iOS 최종본이 생긴 뒤 그 미러 실행 작업의 산출물이다. 미러 issue 4요소: ① Android PR/커밋 링크(정본 diff=스펙) ② 산출물 계약 iOS 번안 ③ 번안 포인트(스택 매핑·본 가이드 § 참조) ④ 선행 조건(iOS WIP·머지 대기). 이 중 **스펙 링크(①)만 Android PR이 생긴 뒤 그 diff로 채운다** — 머지된 PR diff + 산출물 계약이 최고의 이식 스펙이라 미러 실행은 그 시점부터가 정확하다. 근거: 판정을 PR까지 미루면 지시 대기로 흘러 누락되고 실행을 같은 PR에 붙이면 드리프트가 생기므로(동반 실행이 세션 ~70% 차지 — TEA-344 실측), **판정·issue 생성은 issue 시점, 미러 실행은 별도 작업**으로 가른다. iOS WIP 충돌 선례(TEA-250/258 연기)는 issue 선행 조건으로 흡수한다.
>
> 순수 Android 구현 디테일(디자인 예시·seed 데이터 등 iOS 무관)은 스킵 가능하되 근거를 변경 이력에 남기고, 이 경우 **미러 issue도 생성하지 않는다**.
>
> **iOS 반영 issue 자동 생성 — 판정 3분기(#102 · 시점 개정 2026-09-03):** **Android issue(스펙) 생성 시점**에 자동 판정·생성한다(사용자 별도 지시 불요 — **Android 특화가 아니면 반드시 생성**한다): 구조 변경 → **미러 issue**(위 규칙 그대로) / 구조는 아니지만 iOS에도 동일 반영이 필요한 **제품·데이터 변경**(화면·UX 동작 · DB 스키마/저장 계약 · 도메인 규칙 · 플랫폼 공유 계약 값) → **구현 issue**(동일 4요소 + 플랫폼 완료 현황 Android ✅/iOS ⬜; 본 문서 동반 갱신 의무는 매핑에 닿는 경우만) / 순수 Android 플랫폼 디테일 → issue 없음 + 근거 기록. 애매하면 생성 쪽이 기본(누락 비용 > 중복 비용). 첫 적용: tasks 스키마 구현 issue untangle-ios#45(Android #95/PR #101).
>
> **미러 형상 기준(#69):** 미러는 값·계약뿐 아니라 **타입·파일 구조·전달 메커니즘까지 최대한 1:1**로 이식한다 — 플랫폼 제약이 1:1을 불가능하게 만드는 지점만 편차로 허용하고 반드시 근거를 기록한다(예: CompositionLocal 직행→`EnvironmentValues`[커스텀 `EnvironmentKey`]는 형상 대응 / 가변 폰트→정적 4 weight·Compose lineHeight→`.lineSpacing` 환산·`object` 접근자→`@Environment`는 제약 편차). **"상대 저장소 기존 관례 우선" 판단은 폐기 — 정본 형상이 iOS 기존 관례에 우선한다**(선행 iOS 코드가 있으면 관례 우선 조항이 매번 정본 형상에서 멀어지는 방향으로 작동 — TEA-293 실측). 역반영(iOS→Android)에도 대칭.

---

## 0. 확정된 축 (이 문서 전체가 여기서 갈린다)

| 축 | 결정 | 함의 |
|----|------|------|
| **코드 전략** | **Native Swift 재작성** — 아키텍처 "철학·구조"만 이식, 로직은 Swift로 재구현 | KMP 아님. 툴체인 단순, 완전한 네이티브 UX. 도메인 규칙은 두 플랫폼이 각자 구현하되 **같은 계약**을 공유 |
| **최소 iOS** | **iOS 17+** | SwiftData·`@Observable`(Observation)·성숙한 `NavigationStack`·TCA `@ObservableState` 무보일러플레이트 경로 전부 사용 가능 |
| **아키텍처 패턴** | **TCA (The Composable Architecture)** | 현재 자체 MVI(`BaseContract`/`BaseViewModel`)를 TCA `@Reducer`(State/Action/Effect)로 이식. Hilt는 `swift-dependencies`로 대체 |
| **빌드/모듈 도구** | **Tuist (확정 2026-07-01)** | convention plugin 자산 이식을 위해 확정. 서드파티지만 표준 `.xcodeproj`를 생성해 락인 낮음(이젝트 가능). Apple 순정 SPM은 convention 재사용 불가·app 타깃 못 빌드. 상세 §19 |

> **왜 TCA가 자체 MVI의 자연스러운 후계인가:** `BaseContract`의 sealed `State/Intent/SideEffect` → TCA의 `@ObservableState struct State` + `enum Action` + `Effect`로 거의 기계적으로 대응된다. `handleIntent(intent)`의 `when` 블록이 그대로 `Reduce { state, action in switch action { … } }`가 된다. Hilt의 interface+`@Binds`+빌드타입 스왑도 `swift-dependencies`의 `DependencyKey`(`liveValue`/`previewValue`/`testValue`)로 대응된다.

---

## 1. 마스터 매핑 테이블 (Android → iOS)

포팅할 때 이 표를 먼저 본다. 이후 각 절에서 상세화한다.

### 1.1 기술 스택

| 영역 | Android (현재) | iOS (이식 대상, 2026) | 성격 |
|------|----------------|------------------------|------|
| 언어 | Kotlin 2.2 | Swift 6 (language mode는 점진 도입) | — |
| UI | Jetpack Compose | **SwiftUI** | 선언형, 거의 1:1 사고방식 |
| 아키텍처 | 자체 MVI (`BaseViewModel`) | **TCA `@Reducer`** | State/Action/Effect |
| DI | Hilt (Dagger) | **swift-dependencies** (`@Dependency`) | 런타임 DI(컴파일 검증 아님) |
| 네비게이션 | Navigation 3 (`NavKey`) | **TCA stack-based** (`StackState`+`NavigationStack`) | 타입드 백스택 |
| 로컬 DB | Room (Entity→DAO→DB) | **GRDB** (또는 SQLiteData) | 오프라인 SSOT |
| 환경설정 | Preference DataStore | **`@Shared(.appStorage/.fileStorage)`** | swift-sharing |
| 네트워크 | Retrofit3+OkHttp+kotlinx.serialization | **URLSession + async/await + Codable** | 전송 요소(구성된 URLSession 전송 `@Dependency`(**throws**) + `checkResponse` 언랩 헬퍼/에러 타입 + `TokenProvider` seam), datasource 아님 — 결과 래퍼 없음(TEA-250) |
| 직렬화 | kotlinx.serialization | **Codable** | — |
| 분석 | Firebase Analytics (Stub/Firebase `@Binds`) | **Firebase Analytics** + `AnalyticsClient` `@Dependency` | 인터페이스/구현 분리 동일 |
| 성능 | JankStats (androidx.metrics) | **MetricKit + Firebase Perf + CADisplayLink + Instruments** | 단일 대체 없음(§10) |
| 빌드/모듈 | Gradle + build-logic convention plugins | **Tuist** (ProjectDescriptionHelpers) | convention plugin의 진짜 대응물 |
| 버전 카탈로그 | `libs.versions.toml` | **단일 `Tuist/Package.swift` + `Package.resolved`** | 버전 단일 출처 |
| 가시성 | Kotlin `internal`/`public` | Swift `internal`/`package`/`public` | `package`=Swift 5.9+ |
| 백엔드 | Firebase (Analytics만 배선) | Firebase (동일 프로젝트 untangle-a5c8e) | 크로스플랫폼 공유 |

### 1.2 모듈 인벤토리 (13모듈 → iOS 모듈)

| Android 모듈 | iOS 모듈 | 이식 메모 |
|--------------|----------|-----------|
| `:app` | **App** (composition root) | 유일하게 모든 feature를 import. `AppFeature` 리듀서 합성 + `NavigationStack` + DI 라이브값 등록 + `FirebaseApp.configure()` + MetricKit 구독 |
| `:core:common` | **(대부분 소멸)** → 얇은 **Common** | MVI base(`BaseContract`/`BaseViewModel`)는 **TCA가 대체**하므로 사라짐. 남는 순수 유틸만 `Common`에 |
| `:core:designsystem` | **DesignSystem** | `UntangleTheme`(bare MaterialTheme + 토큰 CompositionLocal 직행) → SwiftUI 테마(Color/Font/spacing 토큰 + 컴포넌트). **테마 전달 형상(#69 확정)**: 토큰=`struct` 인스턴스 + **`EnvironmentValues`(커스텀 `EnvironmentKey`) 4키**(`\.untangleColors`·`\.untangleTypography`·`\.untangleShapes`·`\.untangleDimens` = CompositionLocal 대응) + **`UntangleTheme { }` 래퍼**(ProvideTextStyle·전역 tint 미러) + 콜사이트 `@Environment` 4키. **정적 토큰 네임스페이스 아님**(형상 1:1). 테마 파일도 Android `theme/*.kt` 동명 5분할 미러(`UntangleColors`/`UntangleType`/`UntangleShapes`/`UntangleDimens`/`UntangleTheme`) |
| `:core:ui` | **UI** | 공유 stateful SwiftUI 컴포넌트 + 성능 확장(`.trackScroll` 등). **`UntangleReportSheet`**(도메인-free 공용 신고/피드백 모달, 소비자 chat·settings, Android #91) → iOS `UI/Components`의 SwiftUI `.sheet` 번안 — 형상 1:1 원칙(#69, 유형 드롭다운 필수·세부 입력·취소/제출·title 진입점별 구분) |
| `:core:navigation` | **Navigation** (route-by-value) | `NavKey`(TodoRoute/ChatRoute) → `AppRoute` 값 타입 enum. feature 간 직접 import 없이 값으로 이동 |
| `:core:analytics` | **Analytics** (인터페이스) + Firebase 구현 타깃 | `AnalyticsHelper` → `AnalyticsClient` `@Dependency`, Stub vs Firebase 스왑. 내부 폴더 배치는 §1.4-A(#230) |
| `:core:datastore` | **Preferences** (또는 `@Shared`로 흡수) | 키 정의 + `@Shared` 전략. imperative 접근용 `UserDefaultsClient`만 별도 |
| `:core:database` | **Database** | `NoteEntity`/`NoteDao`/`UntangleDatabase` → GRDB `Note` record + `AppDatabase` + `NoteDatabase` 클라이언트 |
| `:core:network` | **Network** | 전송 요소 제공자 → 구성된 URLSession 전송 `@Dependency`(baseURL+헤더/auth/logging, **throws**) + `checkResponse` throws 언랩 헬퍼 + `HttpResponseError`/`HttpResponseStatus`/`HttpErrorType` seam + `public TokenProvider` seam. 결과 래퍼(`ApiResult`)·datasource·성공 래퍼·공유 DTO 없음(TEA-250) |
| `:core:auth` | **Auth** | **신규(Android 2026-08-07)** — 토큰 수명주기 전담: 메모리 캐시(동기 스냅샷)·영속 사본·콜드스타트 하이드레이션·`auth/refresh` single-flight 갱신·강제 로그아웃·`TokenProvider`/`TokenRefresher` 실 바인딩. **`feature:auth`가 아닌 이유는 `feature ↛ feature`** — 로그인이 의존해야 해서 core다(iOS도 같은 이유로 feature 타깃이 아니라 코어 타깃). 공개 표면은 `TokenManager`(`authState`·`userId`·`ensureGuestSession()`·`persist`·`forgetSession`)·`AuthTokens`·`AuthState`이고 **토큰 문자열을 꺼내는 API는 없다**(`StartupAuthBootstrap`은 2026-08-07 은퇴). **api/impl로 나누지 않는다** — 구현이 하나뿐이고 buildType 변형도 없어 core:analytics의 `event/{api,impl}`(벤더 교체가 근거)과 축이 다르다. 패키지는 평면이다. **엔드포인트 경계**: `auth/guest`·`auth/refresh`가 **전부 여기다** — 계정 로그인 제거로 `auth/login`(LoginFeature 소유)과 `auth/logout`이 앱에서 사라졌다. 로그아웃은 게스트 전용에서 돌아갈 계정이 없어 순수 파괴적이라 진입점째 없앴고, 같은 결과는 계정 삭제(`DELETE /me` = "앱 초기화하기")가 더 정직하게 제공한다. `forgetSession()`(로컬 clear)은 그 삭제 경로가 계속 쓴다. 익명 발급(`auth/guest`)이 여기인 이유는 교환할 자격 증명이 없어 프로토콜이 아니고, 서버가 **멱등을 보장하지 않아**(부를 때마다 새 계정) 호출 조건("저장된 토큰이 있으면 금지"·single-flight)을 클라이언트가 지는데 그 조건이 토큰 캐시와 **원자적**이어야 하기 때문이다 — `ensureGuestSession()`은 새 락을 만들지 않고 갱신·로그아웃과 **같은 락**을 재사용한다(iOS도 같은 `actor` 하나를 공유해야 한다). `signOut()`과 `auth/logout`은 **제거됐다(#281)** — 게스트 전용에선 로그아웃에 돌아갈 계정이 없어 순수 파괴적이다. 남은 로컬 clear는 `forgetSession()`이고 계정 삭제(`DELETE /me`)가 부른다. **갱신 실패 중 세션을 비우는 것은 서버 거절(401·403)뿐이다** — 오프라인·5xx로 비우면 복구가 새 계정이라 되돌릴 수 없다. 하이드레이션은 생성자가 아니라 `start()`가 걸고 컴포지션 루트가 부른다 |
| `:feature:login` | **LoginFeature** | ⚠️ **계정 로그인은 제거됐다(Android #281)** — 이 피처는 이제 "시작하기" 버튼 하나로 익명 세션을 여는 **게스트 시작 화면**이고, Credential Manager·`auth/login`·테스트 로그인 seam은 앱에 없다. 화면 자체가 남는 이유는 **만 14세 하한 고지**(개인정보 보호법 제22조의2)를 놓을 표면이 이것뿐이기 때문이라, iOS도 자동 발급으로 화면을 없애려면 대체 고지 표면을 먼저 만들어야 한다. 발급 트리거는 콜드스타트 자동이 아니라 **버튼**이다. 아래는 제거 이전 형상 기록이다 — 신규(Android #113 — Google 로그인 **필수 게이트**). vertical slice(`Data/{Remote/{DTO,Service,DataSource}, DI, Repository}` + `Domain`) + 유일 public `LoginGate { content }` = **Navigator "위" 컴포지션 게이트**(NavKey/`Path` 아님) → iOS는 **루트 게이트**(auth 상태 스위치, `NavigationStack` **위**; nav 목적지 아님, §5). Credential Manager(`androidx.credentials`+`googleid`)로 Google **ID 토큰** 획득 → `POST /api/v1/auth/login`→앱 전용 access/refresh JWT. **편차:** iOS는 **GoogleSignIn SDK(`GIDSignIn`)** 또는 `ASWebAuthenticationSession`(다른 SDK, 같은 'Google ID 토큰 획득' 역할, §8) |
| `:feature:onboarding` | **OnboardingFeature** | (이력 — 로그인 직후 이름 입력 slice였던 옛 `feature:onboarding`은 이름 개념 자체와 함께 삭제됐다(Android #352); 지금 이 행은 그와 무관하게 새로 신설된 온보딩 챗 피처다.) **현재 형상(Android #368·S1 #369):** 강제 온보딩 챗을 `feature:chat`에서 분리한 자립 피처 — 공개 표면은 `OnboardingSheet(onDismiss)` 하나뿐이고, app의 강제 온보딩 시트(래치·Hidden 재표시·제스처 차단은 app 소유 셸, `app/CLAUDE.md`)가 그 content로 렌더한다. `feature:chat`을 import하지 않는다(`feature ↛ feature`) — 온보딩 대화에 필요한 조각(턴 도메인 모델·DTO·매퍼·화면 컴포넌트)을 전부 **복제**해 자체 소유하고, 두 모듈 사이 변환 브리지는 없다(공유는 chat과의 결합을 만드므로 의도된 중복). **대화를 저장하지 않는다** — Room 없이 ViewModel 메모리가 전사를 들고, 강제 시트 래치가 plain `remember`라 프로세스 데스 복원의 가치가 낮다. **서버 세션은 repository 메모리가 소유**한다 — 세션이 없으면 새로 열고, **404를 받으면 그 세션을 버리고 새 세션으로 같은 턴을 1회 재전송**한다(재진입·장기 백그라운드 뒤 만료 세션 대응, 재시도 1회 예산과는 별개). ViewModel `init`이 인사 시드 + `onboarding_chat_entered` 계측 + 완료 플래그(`setOnboardingChatDone`, `core:datastore`) fire-and-forget을 건다. **계측 계약은 chat과 완전히 공유**된다 — 이벤트 이름·파라미터·화면명(`chat_onboarding`)·TTI(`chat:turn`) 불변, onboarding은 `onboarding=true`·chat은 같은 키에 `false`를 고정해 같은 컬럼에서 갈린다(iOS·BigQuery 조인 계약). 카드 수정 시트·휠 팝업·진입 칩·쪼개기 후보·되돌리기·더 불러오기·드래그 가드는 없다. → **iOS `OnboardingFeature`**: 위 계약을 편차 없이 그대로 미러 — 공개 표면 하나·대화 미보관·세션은 in-memory 소유 + 404 1회 재시도·계측 값 고정 |
| `:feature:chat` | **ChatFeature** | `ChatSheet`(오버레이 leaf) → `@Presents` 시트로 표시(백스택 아님) |
| `:feature:todo` | **TodoFeature** | `TodoRoute`(홈/시작) → 루트 화면 |
| `:feature:settings` | **SettingsFeature** | 신규(Android #91). 최소 설정 화면(피드백 보내기 행+앱 버전) + 자체 신고/피드백 전송(`Data/Remote`: `ReportRequest` DTO·`ReportService` POST `/reports`·`RemoteDataSource`·`Repository`, `Network` 전송 의존). `SettingsRoute`(루트 아님) → **백스택 push 목적지** = `Path.settings(SettingsFeature)`(§5) |
| `feature:notification` | **Notification** (Feature 계층 타깃) | 신규(Android #313) — 로컬 알림의 예약·재동기화·시스템 수신자. **경계와 의존 방향은 1:1 이식**: `App → Notification → Database · Common · Analytics`(마지막은 Android #315), 화면 없는 피처라 Feature 계층에 서며 **`TodoFeature`를 import하지 않는다** — `tasks` 레코드 컬럼(`status`·`deletedAt`·`parentId`·`remindAt`)으로만 예약 대상을 판정한다. 역방향(`TodoFeature → Notification`)도 없다. **플랫폼 제약 편차(근거 기록)**: `AlarmManager`(정확/비정확 분기·`canScheduleExactAlarms()`)와 `BroadcastReceiver` 3종(`BOOT_COMPLETED`·`MY_PACKAGE_REPLACED`·`ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`)에 대응하는 iOS API가 없다. iOS는 `UNUserNotificationCenter`에 `UNCalendarNotificationTrigger`로 **미리 등록**하는 모델이라 시스템이 재부팅·앱 업데이트 뒤에도 등록을 보존해 그 수신자 3종이 필요 없고, 정확/비정확 권한 축도 없다(대신 pending 64개 한도와 알림 권한 요청이 그 자리에 온다). 그래서 재동기화 진입점은 **앱 실행 + `tasks` 관찰(GRDB `ValueObservation`) 둘**로 줄어든다. `PendingIntent` 동일성을 위해 할 일 id를 인텐트 `data` URI에 싣는 규칙의 대응물은 `UNNotificationRequest.identifier` = 할 일 id다(같은 id면 등록이 대체되므로 중복 예약이 불가능하고, 취소도 그 id로 한다). **게시·계측(Android #315)**: 게시와 탭 계측이 붙으며 `Analytics` 의존이 실선언됐다. **1:1 이식**: ① 알림을 띄우기 직전 저장된 행을 다시 읽어 판정을 재검사하는 방어 계층 — 쓰기 경로가 알림을 모르고 저장된 상태에서 매번 다시 계산하는 구조라 취소가 누락된 등록과 계정 초기화 뒤 남은 등록이 그대로 울릴 수 있고, 이 재검사가 그 최종 방어선이다 ② 판정을 한 자리(`isRemindable()` 대응물: 활성 ∧ 미삭제 ∧ 최상위 ∧ 알림 시각 있음)에 모으고 **"미래인가"는 예약 쪽만 덧붙이는 형상** — 울린 시점에는 그 값이 이미 과거라 재검사가 그 조건까지 보면 모든 게시가 걸러진다 ③ 제목은 예약 페이로드가 아니라 **게시 시점의 저장값**에서 읽는 계약 ④ 이벤트 이름·파라미터 키(`reminder_shown`/`task_id`·`delay_seconds`, `reminder_opened`/`task_id`)와 비율 `reminder_opened ÷ reminder_shown` — **양 플랫폼 공유 계약 값이라 이름이나 키가 갈리면 두 플랫폼 데이터가 합쳐지지 않는다** ⑤ 이벤트 택소노미를 이 타깃이 소유하고 **탭 발화만 App 계층에 공개**하는 경계면 ⑥ 알림 식별자를 할 일 id에서 유도하는 규칙(Android는 id 해시가 알림 id 겸 탭 요청 코드, iOS는 `UNNotificationRequest.identifier`가 할 일 id). **플랫폼 제약 편차(근거 기록)**: ⓐ **발화 시점에 앱이 깨지 않는다** — `UNCalendarNotificationTrigger`는 미리 등록해 두고 시스템이 띄우므로 Android의 "게시 직전 재검사"와 `reminder_shown` 발화에 **직접 대응하는 자리가 없다**(이 장의 최대 편차). 대응 후보는 등록 시점 발화로 대체 · 다음 앱 실행에서 `getDeliveredNotifications()`로 지연 집계 · 분모를 등록 수로 대체이며, **어느 것을 고를지는 iOS 쪽 결정으로 남긴다**(선택에 따라 `delay_seconds`의 의미와 그 비율의 분모가 함께 정해진다). ⓑ **제목 최신성이 성립하는 방식이 다르다** — Android는 게시 시점에 다시 읽지만 iOS는 재동기화가 같은 identifier(할 일 id)로 `UNNotificationRequest`를 **덮어써서 등록을 갱신**한다. ⓒ **채널과 중요도(`IMPORTANCE_HIGH`)에 대응하는 축이 없다** — 가장 가까운 것은 `UNNotificationInterruptionLevel`이고, 사용자에게 노출되는 채널이라는 단위 자체가 없다. small icon도 대응물이 없어 **그 드로어블과 "모듈이 자기 자산으로 갖는다"는 판단 자체가 이식 대상이 아니다**(iOS 알림 아이콘은 앱 아이콘 고정). ⓓ **탭 처리 경로가 하나다** — `UNUserNotificationCenterDelegate`의 응답 수신 한 자리를 지나므로 Android의 "콜드·웜 두 경로를 한 함수로 모은다"는 주의도, `app`을 의존할 수 없어 여는 화면을 FQCN 문자열로 가리키는 우회도 필요 없다 |
| **(대응 모듈 없음 — `:app`이 직접 링크)** | **AnalyticsMeta** (별도 타깃) | Meta SDK = 인스타/페북 앱 설치 광고 어트리뷰션(iOS #163/PR #164 → Android #214 역반영). **의도된 구조 편차이지 누락이 아니다** — iOS는 `ApplicationDelegate.shared.initializeSDK()` **명시 호출**이 필요해 그 호출을 담을 타깃이 있어야 하지만, Android SDK는 `FacebookInitProvider`(ContentProvider)로 **스스로 초기화**해 담을 코드가 **0줄**이다. Android 쪽 대응물은 `app`의 의존 선언 한 줄(`implementation(libs.facebook.core)`)과 매니페스트 meta-data 4종(`com.facebook.sdk.ApplicationId`·`ClientToken`·`AutoLogAppEventsEnabled`·`AdvertiserIDCollectionEnabled` = iOS `Info.plist` 4키)뿐이라, 빈 모듈을 만들면 `build.gradle.kts`와 빈 매니페스트만 남고 격리가 사는 유일한 값("app도 facebook 심볼을 못 본다")도 우리 코드가 그 심볼을 쓰지 않아 실현되지 않는다. **되돌리지 말 것** — 이 칸을 "모듈 누락"으로 읽고 `core:analytics-meta`를 만들면 코드 없는 모듈이 생긴다 |

> **주의(현재 코드 상태 반영):** `core:data`(공유 Repository 계층)는 **이미 제거됨**. 피처는 자기 `data/` 패키지에서 `core:database`/`core:datastore`/`core:network` 전송/저장 요소를 **직접** 소비한다. iOS도 동일하게 간다 — 공유 Repository 모듈 없이, 각 feature가 `@Dependency`로 DB/전송 클라이언트를 직접 주입받는다. (중복이 ≥2 feature에서 커지면 그때 `Repository` 코어 모듈 재도입.)
>
> **`core:model` 제거(#23):** 공유 도메인 버킷 폐기 — `Model` 모듈은 **없다**. 도메인 타입(`Todo`/`Priority`/`Note`)은 각 피처 `Sources/<Feature>/Domain/`에 `internal` 값 타입(`struct`/`enum`, `Sendable`, `Equatable`)으로 소유(비공유). 진짜 공유 도메인(크로스피처 `User` 등)만 스코프 `<Feature>Common` 모듈(Android `:feature:<name>:common:domain` 미러)로 제한적 접근 — 일반 버킷 아님.
>
> **`Network` 재설계(#25):** `Network`는 서버와 직접 대화하지 않고 datasource도 없다 — 피처에 주입되는 **공유 전송 요소만** 제공(구성된 URLSession 전송 `@Dependency` + `checkResponse` throws 언랩 헬퍼/에러 타입 + `TokenProvider` seam — 당시 도입된 `ApiResult<T>` 결과 래퍼는 **TEA-250으로 폐기**, §8). 각 피처가 자기 `Data/`에 own 엔드포인트 서비스·DTO·ACL·예외→도메인 에러 번역을 소유(§8). 교차 sync는 **예정된 `Sync` 모듈**(App → Sync → Network + Database, 미구축)이 소유한다.

### 1.3 계층/패턴

| Android | iOS (TCA) |
|---------|-----------|
| `sealed interface XxxState : BaseContract.State` | `@ObservableState struct State: Equatable` |
| `sealed interface XxxIntent : BaseContract.Intent` | `enum Action` (`@CasePathable` 자동) |
| `sealed interface XxxSideEffect : BaseContract.SideEffect` | Effect(`.run`) + one-off는 **delegate action** 또는 `@Presents` |
| `handleIntent(intent)` when 블록 | `var body: some ReducerOf<Self> { Reduce { state, action in switch action {…} } }` |
| `updateState { copy(...) }` | `state.field = ...` (직접 `inout` 변이) |
| `setSideEffect(effect)` | `return .run { send in await send(.x) }` / delegate |
| `viewModelScope.launch { }` | `return .run { send in … }` (Effect) |
| `uiState: StateFlow` + `collectAsStateWithLifecycle()` | `let store: StoreOf<Feature>` → `store.count` 직접 읽기(Observation 자동) |
| `sideEffect: Channel(receiveAsFlow)` in `LaunchedEffect` | one-off는 상태화(`@Presents`) 또는 delegate action |
| `@HiltViewModel @Inject constructor(...)` | `@Dependency(\.x) var x` (리듀서 프로퍼티) |
| `hiltViewModel()` in Route | 부모가 `store.scope(...)`로 자식 Store 주입 |

### 1.4-A core 모듈 내부 폴더 — 신호 도메인 × api/impl (`core:analytics`, #230)

`core:analytics`가 seam·구현·DI를 한 평면 패키지에 쌓아 두던 것을 **수집하는 신호의 종류**로 나누고, 각 도메인 안에서 소비 표면과 구현을 갈랐다. 폴더명은 벤더가 아니라 신호를 가리킨다(`crashlytics`가 아니라 `crash` — 그 안의 seam은 백엔드를 모르는 `CrashReporter`다).

**iOS 현재 형상과의 간극**: iOS는 벤더별 **타깃**으로 이미 갈라져 있다(`AnalyticsKit` seam + `AnalyticsFirebase`·`AnalyticsMeta` 구현) — 즉 축이 **벤더**이고, `AnalyticsKit/Sources/`는 Android가 방금 떠난 **평면 배치**로 seam(`AnalyticsClient`·`CrashReporter`·`SessionRecorder`)과 구현(`AnalyticsWire`·`AnalyticsClient+Live`·`ClaritySessionRecorder`)이 섞여 있다. 미러의 대상은 **신호 도메인이 1차 축**이라는 것이다.

| Android (`core/analytics/src/<set>/…/analytics/`) | iOS (`core/AnalyticsKit/Sources/AnalyticsKit/`) | 내용 |
|---|---|---|
| `event/api` · `event/impl` | `Event/API`(`AnalyticsClient`) · `Event/Impl`(`AnalyticsWire`·`+Live`) | 제품 이벤트 |
| `crash/api` · `crash/impl` | `Crash/API`(`CrashReporter`) · `Crash/Impl` | non-fatal 크래시 |
| `replay/api` · `replay/impl` | `Replay/API`(`SessionRecorder`) · `Replay/Impl`(`ClaritySessionRecorder`) | 세션 리플레이 |
| `tti/` (분할하지 않음) | **iOS 미도입**(#199) — 도입 시 `TTI/`를 분할 없이 | `TtiTracker`가 교체 대상이 아니라 **수집 로직 자체**라 api/impl 경계가 그 안을 가로지른다 |
| `di/` | `AnalyticsClient+Live` / App의 `prepareDependencies` | Hilt 배선 → `DependencyKey.liveValue` 등록 |
| (해당 없음) | `AnalyticsFirebase`·`AnalyticsMeta` **별도 타깃** | 벤더 구현. Firebase는 Android도 같은 모듈 안 `impl/`이라 대응 **폴더**가 없고, **Meta는 Android에 코드 자체가 없다**(§1.2 — SDK가 ContentProvider로 스스로 초기화해 담을 코드가 0줄) |

- **불변 "`impl`에 공개 심볼 없음"은 같은 타깃 안에서만 1:1이다.** Kotlin `internal`(Gradle 모듈 범위)과 Swift 기본 접근 수준(타깃 범위)이 대응하므로 `AnalyticsKit` **내부**의 `Impl/`은 `public` 0을 그대로 요구할 수 있다. 그러나 `AnalyticsFirebase`·`AnalyticsMeta`처럼 **구현이 별도 타깃**이면 App이 등록해야 하므로 `public`이 불가피하다 — 그쪽의 등가 보호막은 가시성이 아니라 **타깃 의존 방향**(구현 타깃을 import하는 것은 App 하나뿐, feature는 `AnalyticsKit`만 본다)이다. 폴더가 경계인 Android와 타깃이 경계인 iOS의 구조적 편차이고, iOS 쪽이 더 강한 격리다.
- **플랫폼 제약 편차 — build type별 구현 교체:** Android는 `src/debug`·`src/release` **소스셋**이 같은 패키지 이름 아래에서 파일을 갈라 담고 `@Binds` 모듈도 소스셋별 미러로 둔다(한 빌드엔 한쪽만 존재). iOS엔 소스셋이 없으므로 **`#if DEBUG` 컴파일 조건**이 대응물이다(컴파일 자체에서 배제되므로 "release 산출물에 그 타입이 아예 없다"는 성질은 보존된다). 파일 배치는 `Event/Impl/` 한 곳으로 합치고 교체 지점만 조건부로 둔다.
- **release 전용 구현을 `src/main`(공용)에 남기는 규칙은 Android 국소 제약이다** — 이 저장소엔 `testDevDebugUnitTest`만 생성되어 `src/release`에 둔 클래스는 검증할 태스크가 없다. iOS는 테스트 타깃이 variant로 갈리지 않으므로 이 제약이 없고, `#if DEBUG` 밖의 구현은 그대로 테스트된다.

### 1.4 피처 내부 폴더 (feature-internal layout — TEA-258)

Android 피처 내부 패키지 컨벤션이 flat `presentation/domain/data`(+`di/`)에서 **데이터 레이어(remote + repository 구현)를 `data/` 아래로 묶고 `domain`을 형제로 두는 구조 + RemoteDataSource seam**으로 재편됐다(TEA-258). iOS는 폴더명만 동일하게 미러한다(`Presentation` · `Data/{Remote/{DTO,Service,DataSource}, DI, Repository}` · `Domain/{Model,UseCase,Repository}`) — **모듈 경계·의존성 매트릭스·`App→Feature→Core` 방향·`checkResponse` 에러 계약(TEA-250)·단일 에러 번역 지점은 전부 불변**(순수 내부 패키지 리네임, 그래프 변화 없음).

| Android (`feature/<name>/`) | iOS (`Sources/<Feature>/`) | 내용 |
|---|---|---|
| `<Name>Route.kt` (root package) | `<Name>View` + `@Reducer <Name>Feature` (root) | 유일 public 진입점 |
| `presentation/` (Contract/Screen/ViewModel) | `Presentation/` (State/Action/Reducer/View) | **UNCHANGED** — MVI→TCA |
| `presentation/component/` (화면 전용 컴포저블 `internal` sibling 파일 — 파일 커지면 분리, #75) | `Presentation/Component/` (화면 전용 SwiftUI subview — `View`가 커지면 분리, `internal`/파일-스코프) | 화면 조립 View만 진입점에 남기고 하위 뷰는 sibling 파일로. transcript 모델/State/Reducer는 컴포넌트 아님(별도 유지) |
| `domain/model/` | `Domain/Model/` | 도메인 값 타입 + 피처 에러 타입(`struct`/`enum`, `Sendable`, `Equatable`; `Codable` 금지) |
| `domain/usecase/` | `Domain/UseCase/` | thin UseCase(`struct`). TCA는 Reducer가 Repository `@Dependency`를 직접 호출하는 것도 관용 — 값 없으면 생략 |
| `domain/repository/` (인터페이스) | `Domain/Repository/` | Repository **계약**: protocol 또는 `@DependencyClient` struct-of-closures |
| `data/repository/` (구현) | `Data/Repository/` | Repository **구현**(impl factory) — offline-first, local+remote 조합, record↔domain ACL/merge 소유, 예외→도메인 에러 번역 단일 지점. `DependencyKey.liveValue` 바인딩은 `Data/DI/` 소관 |
| `data/remote/dto/` | `Data/Remote/DTO/` | Codable DTO(decode-tolerant·전 필드 Optional) + DTO→도메인 매퍼 |
| `data/remote/service/` | `Data/Remote/Service/` | 피처 소유 엔드포인트 서비스(주입된 `HTTPClient` transport, throwing) |
| `data/remote/datasource/` | `Data/Remote/DataSource/` | **RemoteDataSource** — 얇은 seam: `send` + `checkResponse` 언랩 → DTO 반환 |
| `data/di/` (Hilt ServiceModule/RepositoryModule; `remote/`·`repository/`의 형제) | `Data/DI/` (`DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩) | iOS도 `Data/DI/` 폴더(형제)를 둔다 — `DependencyValues` 등록 **및** `DependencyKey.liveValue` 바인딩(= Android ServiceModule/RepositoryModule 대응)이 여기에. Repository 구현(impl factory)은 `Data/Repository/`. RemoteDataSource는 `@Dependency(\.httpClient)`를 쓰는 순수 struct. **플랫폼별 확정 매핑이 서로 다름** — Android `data/di`=Hilt `@Module`/`@Binds`, iOS `Data/DI/`=swift-dependencies 등록 파일 배치(프레임워크 DI 아님). iOS의 `Data/DI/` 분리는 사용자 결정(TEA-258 후속, iOS 커밋 8aa7270)으로 **확정** |
| local datasource = `core:database` DAO | `Database`(GRDB `NoteDatabase` 클라이언트, `@Dependency` 주입) | core 소유 — 피처 폴더 아님 |
| `data/local/` — **피처 전용 Room DB**(첫 사례 `feature:chat` `ChatDatabase`: 현재 대화 포인터 `chat_pointer` + 로컬 대화 id로 묶인 `chat_messages`, Android #342·#355 · 계약 §3-A 피처 전용 셀). **세션 소실(계정 삭제·강제 로그아웃) 시 피처가 스스로 비운다** — 공유 wipe 경로가 피처 DB에 닿지 못해(`feature ↛ feature`), 세션 store를 관찰하는 피처 소유 seam(`feature:chat`의 public `ChatHistoryWipe`, 시작점은 app)이 대신한다(#345) | `Data/Local/` — 그 피처 타깃 안의 GRDB 테이블(같은 `AppDatabase` 마이그레이터에 등록해도 되고 별도 `DatabaseQueue`여도 된다 — **iOS 편차(근거 기록)**: Android가 별도 DB 파일을 두는 이유는 Gradle 모듈 경계(`feature ↛ feature`·`core ↛ feature`)라 공유 DB 모듈이 피처 테이블을 알 수 없어서인데, iOS는 GRDB 스키마가 한 파일이어도 접근을 타깃 가시성으로 막을 수 있다) | 그 피처만 읽고 쓰며 `tasks`와 조인하지 않는 테이블. 다른 피처가 필요로 하면 공유 `Database`로 올린다. 세션 소실 자가 wipe도 같은 이유로 미러 필요(untangle-ios#249) |

> **Chat 예외:** `feature:Chat`은 `Domain/`+`Data/Repository/` 컨벤션만 적용하고 `Data/Remote/`는 유보한다(백엔드 미정). Todo가 원격 3계층의 골든 슬라이스.

---

## 2. 모듈 시스템 & 빌드 토대 (Gradle convention plugins → Tuist)

**권장: Tuist.** Gradle 모듈 + convention plugins에 크게 투자한 이 팀에게 유일하게 진짜 대응물을 주는 도구다. 랭킹: **Tuist ≫ SPM 로컬 패키지 > XcodeGen > 순수 .xcodeproj.**

- **왜 Tuist인가:** `Tuist/ProjectDescriptionHelpers/`에 둔 팩토리 함수가 **컴파일되어 모든 `Project.swift`에 import**된다 — 이게 정확히 convention plugin이 모든 모듈에 적용되는 방식이다. Tuist는 의존성 그래프를 생성 시점에 검증(사이클/불법 엣지 거부)하고 `tuist graph`로 시각화한다.
- **SPM 단독의 한계:** SPM은 **app 타깃을 빌드하지 못하고**(별도 `.xcodeproj` 필요), 각 `Package.swift`가 고립되어 **convention 로직 공유 수단이 없다**(모듈마다 설정 복붙). 13모듈에서 Android와 같은 스케일 통증.

### 2.1 convention plugin 대응물 — `Module` 팩토리

```swift
// Tuist/ProjectDescriptionHelpers/Module.swift  ← AndroidFeature/AndroidLibrary convention plugin 대응
import ProjectDescription

public enum Module {
    /// == untangle.android.feature ==  (feature가 공통으로 받는 core 의존 자동 주입)
    public static func feature(name: String, coreDeps: [TargetDependency] = []) -> Project {
        base(name: name, product: .staticFramework,
             dependencies: coreDeps + [
                .external(name: "ComposableArchitecture"),
                .target(name: "DesignSystem"),
                .target(name: "UI"),
                .target(name: "Navigation"),
                .target(name: "Analytics"),
             ])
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
                .target(name: name, destinations: .iOS, product: product,
                        bundleId: "com.untangle.\(name.lowercased())",
                        deploymentTargets: .iOS("17.0"),            // minSdk 28 대응(단일 출처)
                        sources: ["Sources/**"], dependencies: dependencies),
                .target(name: "\(name)Tests", destinations: .iOS, product: .unitTests,
                        bundleId: "com.untangle.\(name.lowercased())Tests",
                        deploymentTargets: .iOS("17.0"),
                        sources: ["Tests/**"], dependencies: [.target(name: name)]),
            ])
    }
}
```

```swift
// feature/Todo/Project.swift  ← Gradle feature 모듈처럼 한 줄로 유지
import ProjectDescription
import ProjectDescriptionHelpers
// 도메인은 피처 소유(Sources/Todo/Domain/) — 공유 Model 모듈 없음(#23).
// DB/Network 등 데이터 계층 core 의존만 coreDeps 로 추가.
let project = Module.feature(name: "Todo", coreDeps: [.target(name: "Database"), .target(name: "Network")])
```

### 2.2 버전 카탈로그 대응물 — 단일 `Package.swift`

외부 버전은 **오직 한 파일**에서 핀한다(`libs.versions.toml` 대응). 생성되는 `Package.resolved`가 잠금파일.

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

내부 모듈 식별자(=어떤 모듈이 존재하는가)는 타입드 상수로:

```swift
// Tuist/ProjectDescriptionHelpers/Modules.swift  ← 계약의 소스이기도 함(§11)
public enum Core: String { case common, designSystem, ui, navigation, analytics, database, datastore, network }
public enum Feature: String { case chat, todo }
```

### 2.3 툴체인 핀

`mise.toml`(또는 `.tuist-version`)로 Tuist·Swift 툴체인을 핀 — Android의 JDK toolchain 규율과 동일. `Package.resolved` 커밋 → 재현 가능한 CI.

### 2.4 빌드 구성 매핑 (flavor × build type ↔ Tuist configuration)

Android는 축이 둘(`env` flavor × build type)이고 iOS는 configuration 하나뿐이라, **곱집합을 이름 하나로 눌러 담는다**.

| Android variant | iOS configuration | 용도 |
|---|---|---|
| devDebug | `Debug` | 개발 |
| devRelease | `DevRelease` | 스토어 전 release 검증·QA(최적화 켠 채) |
| prodRelease | `Release` | 스토어 |
| prodDebug (비활성) | — | 쓰지 않는다 |

| 관심사 | Android | iOS |
|---|---|---|
| 식별자 분리 | `applicationIdSuffix = ".dev"` → `untangle.ai.kr.dev` | 앱 타깃 bundle id `untangle.ai.kr` → `untangle.ai.kr.dev`(configuration별 설정 — 모듈 bundle id는 `Module` 팩토리가 `untangle.ai.kr.<모듈>`로 만든다) |
| Firebase 설정 파일 | `app/src/<flavor>/google-services.json` (루트 파일 없음 = 폴백 차단) | configuration별 `GoogleService-Info.plist`, 빌드 페이즈에서 복사 |
| 환경 전용 코드 | flavor 소스셋 `src/dev`·`src/prod` (컴파일에서 제외 = 아티팩트에 없음) | `#if DEV` 컴파일 조건 + `Module` 팩토리의 소스 경로 분리 |
| 앱 라벨 | dev = `Untangle Dev` | `INFOPLIST_KEY_CFBundleDisplayName` per configuration |
| 서명 | dev 4종(`devDebug`·`devRelease` + `androidx.baselineprofile`이 만드는 `devBenchmarkRelease`·`devNonMinifiedRelease`) = debug 키 / `prodRelease` = upload 키 | dev = Development / prod = Distribution 프로파일 |

**형상 1:1이 깨지는 지점과 근거**: Android의 flavor 소스셋은 **컴파일 단위에서 파일을 빼는** 반면 `#if`는 같은 파일 안에서 코드를 지운다. 결과(스토어 아티팩트에 그 심볼이 없다)는 같지만, iOS는 파일 자체를 타깃 소스에서 제외해야 동등해진다 — `Module` 팩토리에서 configuration별 소스 경로를 나누는 쪽이 정본 형상에 가깝다.

---

## 3. 아키텍처: 자체 MVI → TCA

### 3.1 최소 완전 피처 (현재 TCA 1.26 문법)

```swift
import ComposableArchitecture
import SwiftUI

@Reducer
struct TodoFeature {
  @ObservableState
  struct State: Equatable {                 // ← TodoState : BaseContract.State
    var isLoading = false
  }
  enum Action {                             // ← TodoIntent + 효과결과 + delegate 를 모두 포함
    case refreshTapped
    case openChatTapped
    case delegate(Delegate)                 // ← SideEffect.Navigate 대응(부모가 듣는다)
    enum Delegate: Equatable { case navigate(AppRoute) }
  }
  @Dependency(\.analytics) var analytics    // ← @Inject constructor 대응

  var body: some ReducerOf<Self> {          // ← handleIntent(intent) 대응
    Reduce { state, action in
      switch action {
      case .refreshTapped:
        state.isLoading = false
        return .none
      case .openChatTapped:
        return .run { _ in analytics.logEvent(.chatOpened) }   // fire-and-forget 효과
          .concatenate(with: .send(.delegate(.navigate(.chat(itemId: nil)))))   // ← setSideEffect(Navigate(ChatRoute))
      case .delegate:
        return .none                        // 부모가 처리, 자식은 무시
      }
    }
  }
}
```

```swift
struct TodoView: View {                     // ← TodoScreen (stateless)
  let store: StoreOf<TodoFeature>           // ViewStore/WithViewStore 불필요(iOS 17 Observation)
  var body: some View {
    VStack {
      if store.isLoading { ProgressView() }
      Button("Chat")  { store.send(.openChatTapped) }    // ← onIntent(OpenChatClicked)
    }
  }
}
```

### 3.2 "SideEffect(one-off)" 개념은 어디로 가나

MVI가 별도 `SideEffect` 스트림을 둔 이유 = Compose가 재구성 시 재방출되면 안 되는 1회성 이벤트(네비게이션/토스트)를 다루기 위함. TCA는 같은 문제를 **다르게** 푼다:

- **네비게이션/결과 반환** → **delegate action 패턴**: 자식이 `enum Action { case delegate(Delegate) }`를 노출, 부모가 `.child(.delegate(.navigate(...)))`를 듣는다. (§3.1의 `Delegate.navigate`)
- **순수 fire-and-forget**(분석·햅틱) → `return .run { _ in await client.log(...) }` (액션 콜백 없음)
- **알럿/시트 등 표시성 이벤트** → **상태화**: `@Presents var alert` — 그래서 테스트 가능해진다.

즉 3분할 정신모델은 이렇게 생존한다: **State(그대로) · Intent→Action(상위집합, 효과결과도 포함) · SideEffect→(작업은 Effect)+(1회성 이벤트는 delegate action/`@Presents`).**

### 3.3 폼 바인딩(MVI의 OnXxxChanged)

텍스트필드마다 Intent 하나씩 만들지 말고 `BindableAction`+`BindingReducer()`+`@Bindable var store` → `$store.query` 바인딩.

---

## 4. DI: Hilt → swift-dependencies

`swift-dependencies`는 TCA에 번들·재노출됨(`import ComposableArchitecture`로 `@Dependency` 사용). **런타임 DI**(Dagger 같은 컴파일 그래프 아님) — "missing binding" 컴파일 에러가 없다는 점을 반드시 인지.

| Hilt | swift-dependencies |
|------|--------------------|
| `interface AnalyticsHelper` | `struct AnalyticsClient` (클로저 묶음) — 관용적. protocol도 가능 |
| `@Module @Binds fun bind(impl): Helper` | `extension AnalyticsClient: DependencyKey { static let liveValue = … }` |
| `@Inject constructor(helper)` | 리듀서에 `@Dependency(\.analytics) var analytics` |
| `@Singleton` | `liveValue`는 프로세스당 1회 생성·캐시. 서브트리 스코프는 `withDependencies{}` |
| `@TestInstallIn` / 테스트 더블 | `testValue`(미구현이면 테스트 실패로 강제) + `withDependencies{ $0.x = … }` |
| Preview | `previewValue` |
| **debug=Stub / release=Firebase `@Binds` 스왑** | 빌드변이 축이 **없음** → `#if DEBUG` in `liveValue` **또는** app 진입점 `prepareDependencies{}` (§4.1) |

> **유일하게 1:1이 아닌 지점:** `previewValue`/`testValue`는 "Xcode 프리뷰/테스트" 컨텍스트용이지 debug 디바이스 빌드용이 아니다. Android의 빌드타입 스왑은 아래 둘 중 하나로 매핑.

### 4.1 클라이언트-as-dependency (interface+@Binds의 관용적 대체)

```swift
import Dependencies
import DependenciesMacros

@DependencyClient
struct AnalyticsClient: Sendable {
  var logEvent: @Sendable (_ event: AnalyticsEvent) -> Void
  var setUserId: @Sendable (_ id: String?) -> Void
}

extension AnalyticsClient: DependencyKey {
  static var liveValue: AnalyticsClient {
    #if DEBUG
    return .stub                    // debug 디바이스 = logcat 스텁(Android debug @Binds 대응)
    #else
    return .firebase                // release = Firebase(Android release @Binds 대응)
    #endif
  }
  static let previewValue = AnalyticsClient(logEvent: { print("📊 \($0.name)") }, setUserId: { _ in })
  // testValue 는 @DependencyClient 가 "미구현(호출 시 실패)"으로 자동 생성 → 테스트 안전망
}
extension DependencyValues {
  var analytics: AnalyticsClient {
    get { self[AnalyticsClient.self] }; set { self[AnalyticsClient.self] = newValue }
  }
}
```

```swift
// 대안: app 진입점에서 런타임 오버라이드(더 유연·테스트 친화)
@main struct UntangleApp: App {
  init() { prepareDependencies { $0.analytics = .liveValue } }  // 여기서 그래프 한 번 선택
  var body: some Scene { WindowGroup { AppView(store: Self.store) } }
}
```

**핵심 결정:** protocol보다 **struct-of-closures 클라이언트**를 기본으로(부분 의존 `@Dependency(\.analytics.logEvent)`·엔드포인트별 테스트 오버라이드 가능). `@DependencyClient` 채택으로 미구현 `testValue` 자동 생성.

---

## 5. 네비게이션: Nav3 → TCA stack-based

Nav3의 타입드 `NavKey` 백스택 → **TCA stack-based** (`StackState` + `NavigationStack`)가 직접 대응. 현재 앱은 **단일 탭 토폴로지**(NIA식 다중 스택 없음)라 더 단순하다. **현재 위상: Todo(루트) + Chat(오버레이 `@Presents` 시트) + Settings(백스택 push).** Chat은 오버레이지만 **`SettingsRoute`(Android #91)가 첫 백스택 push 피처 목적지**다(todo 홈 오버플로 "설정"→일반 백스택 push, 오버레이 아님) — 그간 비워 두었던 `StackState`/`Path` 기계의 **첫 실사용**이며, iOS는 이를 `Path.settings` 케이스 + `state.path.append(.settings(...))`로 미러한다.

- `NavKey`(TodoRoute) → 루트 화면(push 아님). 향후 push 목적지가 생기면 `@Reducer enum Path`의 케이스로 추가
- app의 `NavDisplay`/`EntryProvider` switch → `NavigationStack`의 `destination:`(현재 `Path` 비어 있음)
- `NavBackStack<NavKey>` → `StackState<Path.State>` (진짜 `Collection` — 지금은 비어 있으나 검사·변이·딥링크 준비됨)
- **`ChatRoute` 오버레이(백스택에 안 올라감, `ModalBottomSheet`)** → **tree-based `@Presents` 시트**로 표시(스택 아님). **payload는 `itemId: String?` 하나**다(홈 카드 [쪼개기]가 넘기는 대상 id, 없으면 일반 진입) — 열자마자 특정 대화로 직행시키는 **진입 모드 파라미터는 없다**. Android는 재방문(회고) CTA 전용으로 `ChatStartMode` enum + `ChatRoute.startMode`를 두었다가 옛 4모드 대화 경로와 함께 제거했고(2026-09-10 행), 그 CTA도 이제 인자 없는 `ChatRoute()`로 연다: 챗을 열면 인사와 진입 칩이 뜨고 무엇을 할지는 사용자가 고른다. **iOS는 대화 전환 자체가 아직 미구현이므로(untangle-ios#230) 처음부터 이 경로 없이 `case chat(itemId: String?)` 하나로 구현한다** — 진입 모드 케이스를 새로 만들지 않는다.
- **`SettingsRoute`(백스택 push 목적지, Android #91)** → `@Reducer enum Path`의 `case settings(SettingsFeature)` + `state.path.append(.settings(...))`(Nav3 백스택 push ↔ TCA `StackState` path append). Chat 오버레이(`@Presents` 시트)와 대비되는 **첫 stack(tree 아님) 목적지** — app entryProvider `settingsEntry` ↔ `NavigationStack`의 `destination:`(`Path.settings`)
- **`LoginGate`(로그인 필수 게이트, Android #113)** → **루트 게이트**: auth 상태(Loading→Splash / Unauthenticated→Login / Authenticated→앱)에 스위치하는 뷰로 **`NavigationStack`(=Navigator) 전체를 감싼다**. `Path` 케이스도 `@Presents`도 **아니다**(nav 목적지 아님) — Android `LoginGate { UntangleApp() }`가 Navigator "위" 컴포지션 게이트인 것과 형상 1:1. iOS: `AppView` 최상위에서 `switch store.auth.status { case .loading: SplashView(); case .unauthenticated: LoginView(store: …); case .authenticated: <위 NavigationStack 조립> }`(app이 `LoginFeature`를 최상위 자식 리듀서로 합성). 세션 하이드레이션(콜드스타트 Keychain→메모리, §7)이 끝날 때까지 `.loading`이 배리어 — nav 불변식(§5의 stack/overlay 규칙)은 게이트 **아래**에서 그대로 유지된다. **로그아웃(#113)은 게이트가 세션 store를 관찰하는 것으로 처리된다**: `feature:settings`가 공유 세션 store를 clear하면(§7) 그것을 관찰하는 `SessionManager`/루트 게이트가 `.unauthenticated`로 전환돼 로그인으로 복귀한다(전용 `AuthController`·app-hoist `onLogout` 없음 — store 관찰 하나로 대칭, §7 로그아웃 매핑 참조). ⚠️ **#129로 추가됐던 Onboarding 분기는 제거됐다(Android #352)** — 게이트는 다시 **3분기**(Loading/Login/App)이고 `authState × onboardingChatDone` 2신호로 고른다. 아래는 그 확장 당시의 형상 기록이다 — 게이트는 **4분기**(Loading / Unauthenticated / **Onboarding**[인증됨 ∧ 이름 미설정] / App(justOnboarded — 이번 세션 온보딩 완료 시 챗 오버레이 1회 자동 오픈 신호))가 됐고, 온보딩 화면은 `feature:onboarding` 소유라 login이 import하지 않는다 — **슬롯 주입**(`LoginGate(onboarding = { OnboardingNameRoute() }) { content }`, app이 배선). iOS 미러: 루트 switch에 `.onboarding` 분기 추가, 그 분기의 뷰는 app이 `OnboardingFeature`로 합성(게이트 리듀서는 auth × userName 파생 상태만 소유 — 온보딩 화면 타입을 모른다).
- **`pendingTodoId`(홈 밖 상세 열기 요청, Android #302)** → 루트 상태의 optional 값(예: `AppFeature.State.pendingTodoID: String?`) — 알림 응답 델리게이트가 세팅하고, 홈 reducer가 목록을 받은 뒤 그 id가 있을 때만 소비해 상세 시트를 연다. `ChatRoute`처럼 오버레이 상태로 렌더되는 값이 아니라 **소비되면 곧장 nil로 접히는 단일 값**이라는 점이 이식 포인트다.

```swift
// core:navigation 의 route 값 — 현재 위상은 루트 Todo + 오버레이 Chat 뿐
public enum AppRoute: Equatable {
  case todo                       // 시작/루트
  case chat(itemId: String?)      // 오버레이(시트)
}

@Reducer
struct AppFeature {                        // ← :app 의 NavDisplay 조립 대응
  @Reducer enum Path {                     // 백스택에 push 가능한 목적지들(=NavKey)
    case settings(SettingsFeature)         // 첫 push 목적지(=SettingsRoute, Android #91)
    // 향후 pushed 피처가 더 생기면 여기 케이스 추가(예: case detail(DetailFeature)).
  }
  @ObservableState struct State: Equatable {
    var todo = TodoFeature.State()          // 루트(시작=TodoRoute)
    var path = StackState<Path.State>()     // SettingsRoute push 시 .settings append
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
      switch action {
      // 자식 delegate 를 듣고 라우팅(feature↛feature 유지: feature는 서로 모른다)
      case let .todo(.delegate(.navigate(route))):
        switch route {
        case let .chat(itemId): state.chat = ChatFeature.State(itemId: itemId)   // 오버레이
        case .todo: state.path.removeAll()   // 시작키로 → 루트로 pop
        }
        return .none
      default: return .none
      }
    }
    .forEach(\.path, action: \.path)         // Path 비어도 기계는 준비됨(향후 pushed 피처)
    .ifLet(\.$chat, action: \.chat) { ChatFeature() }
  }
}
```

```swift
struct AppView: View {                     // NavDisplay + ModalBottomSheet 조립 대응
  @Bindable var store: StoreOf<AppFeature>
  var body: some View {
    NavigationStack(path: $store.scope(state: \.path, action: \.path)) {
      TodoView(store: store.scope(state: \.todo, action: \.todo))
    } destination: { store in
      switch store.case {                    // ← app entryProvider(settingsEntry) 대응
      case let .settings(store): SettingsView(store: store)   // SettingsRoute push
      }
    }
    .sheet(item: $store.scope(state: \.chat, action: \.chat)) { store in
      ChatView(store: store)               // ← ChatSheet 오버레이 leaf
    }
  }
}
```

**결정:** 주 흐름은 stack-based(Nav3 대응, `SettingsRoute`가 첫 push 목적지 = `Path.settings`), 모달/알럿은 tree-based `@Presents`(Chat 오버레이). 혼용을 피처마다 즉흥적으로 하지 말고 이 규칙을 못박는다.

---

## 6. 데이터: Room → GRDB (SwiftData 아님)

**권장: GRDB**(직접 `@Dependency` DB 클라이언트 뒤) 또는 Point-Free의 **SQLiteData**(`@FetchAll`). Point-Free는 공개적으로 SwiftData보다 GRDB 기반을 권장한다.

> **TCA와 SwiftData의 긴장:** TCA는 뷰 레벨 `@Query`보다 `@Dependency` 주입 클라이언트를 선호한다 — `@Query`는 뷰 안에서 돌아 리듀서/스토어를 우회하고 `TestStore`에서 오버라이드/검증 불가. SwiftData의 `@Model`은 non-`Sendable` 참조타입, `ModelContext`도 non-`Sendable`이라 Swift 6 strict concurrency·TCA 결정론과 충돌. → **GRDB를 택한다.**

Android 매핑: Room `@Entity` → GRDB record `struct`; `@Dao` → 클라이언트 클로저/쿼리; `RoomDatabase`+migration → `DatabaseQueue`+`DatabaseMigrator`; Room `Flow<List<T>>`(반응형 SSOT) → `ValueObservation.values`(AsyncStream); Repository → TCA `@Dependency` 클라이언트.

```swift
struct Note: Codable, FetchableRecord, MutablePersistableRecord, Identifiable, Sendable {
  var id: Int64?; var content: String; var updatedAt: Date     // ← NoteEntity
}

@DependencyClient
struct NoteDatabase: Sendable {                                 // ← NoteDao + Repository
  var observeAll: @Sendable () -> AsyncStream<[Note]> = { .finished }   // Flow<List<Note>> 대응
  var upsert:     @Sendable (_ note: Note) async throws -> Void
  var delete:     @Sendable (_ id: Int64) async throws -> Void
}

extension NoteDatabase: DependencyKey {
  static func make(_ writer: any DatabaseWriter) -> NoteDatabase {
    NoteDatabase(
      observeAll: {
        AsyncStream(ValueObservation
          .tracking { try Note.order(Column("updatedAt").desc).fetchAll($0) }
          .values(in: writer))     // 스트림당 구독자 1개 — 매 호출 새로 vend
      },
      upsert: { note in var n = note; try await writer.write { try n.save($0) } },
      delete: { id in _ = try await writer.write { try Note.deleteOne($0, key: id) } })
  }
  static var liveValue: NoteDatabase { make(try! AppDatabase.makeShared()) }
  static var testValue: NoteDatabase {                          // 인메모리·마이그레이션·디스크 무접촉
    let q = try! DatabaseQueue(); try! AppDatabase.migrator.migrate(q); return make(q)
  }
}
```

> **`tasks`는 모바일 공동 확정 DDL이다 — 컬럼이 늘면 GRDB 스키마도 같이 는다.** 2026-09-09 `remind_at`(알림 시각, UTC ISO-8601 밀리초 TEXT · nullable · null=알림 없음)이 추가되고 Android DB version이 6→7로 올랐다(Android #312). iOS도 `DatabaseMigrator`에 대응 마이그레이션을 더해 **같은 이름·같은 형식·같은 nullable 의미**로 갖는다. `due_date`·`due_time`·`reminder_minutes_before`는 알림 시각이 **아니다** — 추후 도입할 "할 일을 몇 시에 할지"의 자리이고 AI가 이미 채우고 있어 알림에 쓰면 사용자가 정하지 않은 시각에 알림이 간다. 쓰기는 `remind_at`+`updated_at`만 바꾸는 부분 update다(`edited_at`은 사용자 편집=AI locked 판별 마커라 건드리지 않는다).

마이그레이션은 GRDB `DatabaseMigrator`(Room 마이그레이션 대응). Writer는 `DatabaseQueue`(직렬·인메모리 가능, "모르겠으면 이것") vs `DatabasePool`(WAL 동시읽기, 인메모리 불가).

**결정:** (A) 자체 GRDB 클라이언트(완전한 `TestStore` 소진 테스트, 코드 多) vs (B) SQLiteData `@FetchAll`(코드 少, Point-Free 축복, 단 fetch된 프로퍼티의 소진 검증 포기). CloudKit 동기화 필요하면 SQLiteData `SyncEngine`(iOS 17+).

---

## 7. 환경설정: DataStore → `@Shared`

```swift
@ObservableState struct State: Equatable {
  @Shared(.appStorage("soundsOn")) var soundsOn = true            // ← Preference DataStore(원시/enum)
  @Shared(.appStorage("theme"))    var theme: AppTheme = .system  // RawRepresentable enum
  @Shared(.fileStorage(.settingsURL)) var advanced: AdvancedSettings = .init()  // 구조체(=Proto DataStore)
}
// 변이(Sharing 2.0): state.$soundsOn.withLock { $0.toggle() }
```

- `.appStorage`(UserDefaults) ≈ Preference DataStore, `.fileStorage`(Codable→파일) ≈ Typed/Proto DataStore, `.inMemory` ≈ 비영속 `MutableStateFlow`.
- 테스트: `defaultAppStorage`의 `testValue`는 실행마다 임시 `UserDefaults`(누수 없음). imperative 접근만 필요하면 `UserDefaultsClient` `@Dependency` 별도.
- **민감정보/토큰은 `@Shared` 대상 아님**(Keychain 아님) → 커스텀 `SharedKey` 필요.
- **토큰 영속(Android core:datastore `UserPreferencesDataSource` — 2026-08-07 `SessionPreferencesDataSource`가 여기로 **병합**됐다: 토큰·온보딩·Revisit이 로그아웃에서 늘 함께 사라져 수명이 같으므로 파일도 하나이고, 그 덕에 로그아웃 clear가 **한 번의 원자적 edit**이다(⚠️ 이 파일이 한때 억제하던 "인증됨 ∧ 이름 없음" 중간 상태는 `userName` 키 제거[Android #352]로 더 이상 존재하지 않는다). 세션 Flow엔 `distinctUntilChanged()`가 필수 — 같은 파일의 온보딩·Revisit 키 쓰기가 세션 관찰자를 깨운다. 절대 만료 시각은 읽는 코드가 없어 제거됐다)** → iOS 토큰 영속화. **iOS 편차 주의:** Keychain(토큰)과 `@Shared`(온보딩)는 저장소가 갈리므로 Android의 원자성이 그대로 성립하지 않는다 — 로그아웃은 **토큰을 먼저** 비워 그 중간 창을 최소화하고, 게이트 판정이 두 값을 함께 읽는지 확인할 것. **플랫폼 강제 편차(근거 기록):** refresh 토큰은 민감정보(유효 **180일**)라 `@Shared`/GRDB가 아니라 **Keychain**(커스텀 `SharedKey` 또는 `KeychainClient` `@Dependency`)에 저장 권장 — Android는 Preference DataStore(평문)지만 iOS는 Keychain이 정본 토큰 저장소(D8·위 민감정보 원칙과 동조). 세션 store **관찰**(콜드스타트 하이드레이션 + 이후 **지속 관찰**; Keychain→메모리 세션 스냅샷, §5 `LoginGate` 배리어)은 Android `SessionManager`와 형상 1:1 — `SessionManager`는 `SessionPreferencesDataSource.session`을 1회 하이드레이션이 아니라 **연속 Flow로 관찰**한다. 비민감 세션 메타(로그인 힌트 등)만 `@Shared(.appStorage)` 가능. **로그아웃 매핑(#113):** Android 로그아웃 = `feature:settings`가 `core:datastore` 세션 store(`SessionPreferencesDataSource.clear()`)를 비우고, 그 store를 관찰하던 `feature:login`의 `SessionManager`가 clear를 감지해 `LoginGate`를 로그인 화면으로 되돌린다(전용 `AuthController`·app-hoist `onLogout` 콜백 **없음** — `feature:settings`는 `core:datastore`만 의존, feature↛feature 유지). **iOS 미러:** 공유 토큰 store(Keychain/`@Shared`)를 비우면 그것을 관찰하는 **루트 게이트**(§5)가 스스로 로그인으로 복귀한다 — 전용 로그아웃 컨트롤러 없이 store 관찰 하나로 대칭.

---

## 8. 네트워크: Retrofit → 전송 요소 제공자 (URLSession `@Dependency`)

**권장: 순수 URLSession + async/await + Codable**(Alamofire 아님). **`Network` 모듈은 서버와 직접 대화하지 않고 datasource도 없다** — 피처에 주입되는 **공유 전송 요소만** 선언·관리한다(구성된 `Retrofit`의 iOS 대응물, #25 미러). 인터셉터·인증·멀티파트가 많으면 Alamofire를 **같은 전송 경계 뒤에서** 나중에 스왑.

> **에러 계약 전환(TEA-250):** #25 당시의 `ApiResult<T>` 결과 래퍼(+Android의 에러 `CallAdapter`)는 **폐기**됐다. 원격 호출은 이제 **throwing 함수**다 — Android에서 피처 service가 `Response<Dto>`를 반환하고 `checkResponse`로 언랩하듯, iOS에서 전송 `send`는 raw `(Data, URLResponse)`를 `throws`로 반환하고 피처가 `checkResponse`로 언랩한다. 오프라인/전송 실패(`URLError` = Android `IOException` 대응)는 **공유 계층에서 매핑하지 않고 표준 예외로 전파** — 3계열(HTTP/오프라인/기타)→도메인 에러 번역은 **피처 `Data/`의 단일 지점**(Android Repository `runCatching` 3분기 미러)이 소유한다.

`Network`가 제공하는 것은 **오직 3가지**:

1. **구성된 전송 요소** — 구성된 `Retrofit` 싱글톤의 iOS 대응물: URLSession 위에 baseURL + 공통 헤더 주입 + auth 토큰 부착 + 로깅을 얹은, 주입 가능한 공유 전송. `@Dependency`로 노출(`\.httpClient`), **throwing**. 결과는 raw `(Data, URLResponse)`이고 **비2xx를 실패로 매핑하지 않는다**(상태 판정은 피처가 `checkResponse`로) — 전송/연결 실패(`URLError`)만 그대로 throw. **전송 요소이지 엔드포인트/datasource 클라이언트가 아니다.**
2. **`checkResponse` throws 언랩 헬퍼 + 에러 타입** — Android `checkResponse`/`HttpResponseException` 미러: 2xx는 body를 반환, 비2xx는 `HttpResponseError`(coarse `HttpResponseStatus` + 정확한 `rawCode` + 요청 `url` + 서버 에러 본문 `errorBody`) throw. 변환 오버로드 포함. 피처별 에러 enum이 구현하는 `HttpErrorType` seam(`type` 키 관례 `api.<feature>.<reason>`) + `matchErrorTypeOrNil`/`isCommonErrorHandling`(401/404/5xx)도 여기서 제공.
3. **`public TokenProvider` seam** — auth seam, 기본 no-op(`nil`=미인증). 실제 auth 소스 생기면 app/피처가 override — non-nil이면 `Authorization: Bearer <token>` 부착.

> **인증 시임 확장(Android #113 — Google 로그인):** #113로 `Network`(core:network)에 공개 **`TokenRefresher` seam**(okhttp-free — refresh 토큰으로 새 access/refresh 발급)이 추가되고 내부 **`TokenAuthenticator`**(OkHttp `Authenticator`: 401→single-flight refresh→원요청 재시도·rotation)가 신설됐다. no-op `TokenProvider` 기본 바인딩은 삭제 — 실 `TokenProvider`/`TokenRefresher` 바인딩은 **`:core:auth`**가 제공한다(2026-08-07 이전엔 `feature:login`). **iOS 번안:** URLSession 인증은 (a) **요청 어댑터**가 `Authorization: Bearer <token>` 부착(= `TokenProvider`) + (b) **401 리트라이어**가 single-flight refresh 후 원요청 재시도(= `TokenRefresher`/`TokenAuthenticator`) — 둘 다 swift-dependencies seam(`@Dependency`)으로 `TokenProvider`/`TokenRefresher` 형상 미러(전송 경계 뒤 은닉, `HTTPClient.send` 래퍼 또는 `URLProtocol`). **`AUTH_SKIP_HEADER` 재귀 방지 헤더는 1:1 미러**(refresh 호출 자체엔 Bearer·retry 미적용). single-flight는 Swift `actor`(회전 1건 공유)로 Android `Mutex` 대응. **Google ID 토큰 획득 편차:** Credential Manager(`androidx.credentials`+`googleid`) → iOS **GoogleSignIn SDK(`GIDSignIn`)** 또는 `ASWebAuthenticationSession`(SDK 편차, 같은 '서버 검증용 Google ID 토큰 획득' 역할). 토큰 영속화는 Keychain 권장(§7), 게이트 UI 형상은 §5(`LoginGate`) 참조.

내부 전용(모듈 뒤 은닉): 헤더 주입·auth 부착·로깅 — URLSession `send` 래퍼 / `URLProtocol` / `URLSessionDelegate`로 구현(OkHttp 인터셉터 대응).

```swift
// Network 모듈 공개 API — 전송 요소만(엔드포인트·datasource·성공/결과 래퍼·공유 DTO 없음)
public struct HttpResponseError: Error, Sendable {        // ← Android HttpResponseException 미러
  public let status: HttpResponseStatus                   // coarse 분류(미모델 코드는 .unknown 폴백)
  public let rawCode: Int                                  // 정확한 숫자 코드(정보 손실 없음)
  public let url: String?                                  // 실패 요청 URL(로그/디버그)
  public let errorBody: String?                            // 서버 에러 본문(Android cause?.message 대응) — HttpErrorType 매칭 대상
}

public enum HttpResponseStatus: Int, Sendable {            // ← Android HttpResponseStatus enum 미러
  case ok = 200, created = 201, accepted = 202, noContent = 204
  case badRequest = 400, unauthorized = 401, forbidden = 403, notFound = 404
  case conflict = 409, unprocessableEntity = 422, tooManyRequests = 429
  case internalServerError = 500, badGateway = 502, serviceUnavailable = 503, gatewayTimeout = 504
  case unknown = -1
  public init(code: Int) { self = Self(rawValue: code) ?? .unknown }
}

public protocol HttpErrorType: Sendable {                  // ← 피처 소유 에러 enum seam(공유 에러 enum 없음)
  var type: String { get }                                 // 서버 에러 키 — 관례 "api.<feature>.<reason>"
  var errorMsg: String { get }                             // 개발자용 설명(유저 카피는 Presentation 소관)
  var isHandledOnDomain: Bool { get }                      // 피처가 명시 처리하는 항목만 매칭 참여
}
public extension HttpResponseError {                       // ← matchErrorTypeOrNull/isCommonErrorHandling 미러
  func matchErrorTypeOrNil<E: HttpErrorType & CaseIterable>() -> E? {
    E.allCases.first { $0.isHandledOnDomain && $0.type == errorBody }
  }
  var isCommonErrorHandling: Bool { rawCode == 401 || rawCode == 404 || rawCode >= 500 }
}

// 언랩 헬퍼 — Android checkResponse 미러: 2xx→body 반환 / 비2xx→HttpResponseError throw.
// URLError(오프라인/전송)는 여기 오기 전에 send 에서 이미 전파됨 — 어디서도 매핑하지 않는다.
public func checkResponse(_ data: Data, _ response: URLResponse) throws -> Data { /* … */ }
public func checkResponse<T>(_ data: Data, _ response: URLResponse,
                             transform: (Data) throws -> T) throws -> T {        // 변환 오버로드
  try transform(checkResponse(data, response))
}

public protocol TokenProvider: Sendable {                // ← Auth 토큰 seam
  func currentToken() async -> String?                   // nil = 미인증
}
public struct NoOpTokenProvider: TokenProvider {         // 기본값(no-op)
  public init() {}
  public func currentToken() async -> String? { nil }
}

// 구성된 공유 전송 — 구성된 Retrofit 대응(baseURL+공통 헤더+auth+logging 을 은닉). throws — 결과 래퍼 없음.
@DependencyClient public struct HTTPClient: Sendable {
  // "구성된 전송 한 번" — 피처 서비스가 이걸 주입받아 자기 엔드포인트를 만든다.
  // path 는 구성된 baseURL 에 상대. 헤더/auth(Bearer)/로깅은 전송이 적용.
  // 반환은 raw (Data, URLResponse) — Retrofit 의 Response<Dto> 반환 대응(상태 판정은 피처의 checkResponse).
  // URLError(=IOException 대응)는 매핑 없이 그대로 throw.
  public var send: @Sendable (_ path: String, _ method: String, _ body: Data?) async throws -> (Data, URLResponse)
}
extension HTTPClient: DependencyKey {
  public static var liveValue: HTTPClient {
    let transport = ConfiguredTransport(base: URL(string: "https://api.untangle.app")!,
                                        tokenProvider: NoOpTokenProvider())   // seam(기본 no-op)
    return HTTPClient(send: { try await transport.send(path: $0, method: $1, body: $2) })
  }
}
extension DependencyValues {
  public var httpClient: HTTPClient {
    get { self[HTTPClient.self] }; set { self[HTTPClient.self] = newValue }
  }
}
```

각 **피처**는 자기 `Data/` 폴더에 **own 엔드포인트 서비스 + Codable DTO + DTO→Domain ACL + 예외→도메인 에러 번역**을 소유한다(주입된 전송 사용, **throwing** — 결과 래퍼 없음):

```swift
// feature/Todo/Sources/Todo/Data/TodoRemoteSource.swift — 피처 소유(Network 모듈 아님)
struct TodoDto: Decodable, Sendable { let id: Int64; let title: String; let priority: Int }  // 피처 DTO

struct TodoRemoteSource: Sendable {                       // ← 피처 소유 Retrofit service 대응
  @Dependency(\.httpClient) var http                      // 구성된 전송 주입(baseURL·헤더·auth 내장)
  func fetchTodos() async throws -> [TodoDto] {           // throws — Response<Dto> + checkResponse 언랩 대응
    let (data, response) = try await http.send("/todos", "GET", nil)  // URLError 는 그대로 전파
    return try checkResponse(data, response) { try JSONDecoder().decode([TodoDto].self, from: $0) }
  }
}
// DTO→Domain ACL 은 피처 Data/ 에서: TodoDto → 피처 Domain 의 Todo(internal 값 타입, Sources/Todo/Domain/)
extension Todo { init(dto: TodoDto) { self.init(id: dto.id, title: dto.title,
                                                 priority: Priority(rawValue: dto.priority) ?? .normal) } }

// 3계열(HTTP/오프라인/기타)→도메인 에러 번역의 단일 지점 — 피처 Data/(Android Repository runCatching 3분기 미러)
enum TodoErrorType: String, HttpErrorType, CaseIterable {  // 피처 소유 에러 enum(HttpErrorType seam 구현)
  case duplicate
  var type: String { "api.todo.duplicate" }                // 키 관례 api.<feature>.<reason>
  var errorMsg: String { "Todo already exists" }
  var isHandledOnDomain: Bool { true }
}
do { let todos = try await remote.fetchTodos().map(Todo.init(dto:)) /* … */ }
catch let e as HttpResponseError {                         // ① 서버 거절: status·rawCode·errorBody
  if let known: TodoErrorType = e.matchErrorTypeOrNil() { /* 피처 도메인 에러로 번역 */ }
  else if e.isCommonErrorHandling { /* 401/404/5xx 공통 정책으로 라우팅 */ }
}
catch is URLError { /* ② 오프라인/전송(IOException 대응) — 공유 계층 무매핑, 여기서 번역 */ }
catch { /* ③ 기타(디코딩 버그 등) */ }
```

> 백엔드가 응답을 `data`로 감싸면 그 **피처가 자기 DTO**에 그 형태를 모델링한다 — `Network`에 공통 `NetworkResponse<T>` 성공 래퍼(`.data` 언랩)는 두지 않는다(제거됨).

**Firebase/Firestore 백엔드:** 같은 전송 `@Dependency` seam 뒤에 Firestore를 숨긴다 — `liveValue`만 URLSession↔Firestore로 바뀌고 테스트/프리뷰는 여전히 가짜 주입(TCA 헤르메틱성 보존). **SDK > REST**(오프라인 영속·실시간 리스너·`getDocument(as:)` Codable). 리스너는 `AsyncThrowingStream`으로 브릿지. 주의: `FirebaseFirestore`를 **테스트 타깃에도 링크**해야 "Missing FirebaseCore" 회피. Firestore 타입을 절대 TCA `State`에 누설 금지(DTO는 edge에만).

**교차 sync:** 여러 피처에 걸친 동기화는 **예정된 `Sync` 모듈**(App → Sync → Network + Database, 미구축)이 소유한다 — Android `:sync` 미러. 피처 단위 원격은 위처럼 각 피처 `Data/`가 직접.

---

## 9. 분석: Firebase Analytics → `AnalyticsClient` `@Dependency`

Android NIA `AnalyticsHelper` + Stub/Firebase `@Binds`의 직접 대응. **2026 사실:** `FirebaseAnalyticsSwift`는 Firebase 11에서 제거됨 → `.analyticsScreen(...)` 포함 모든 Swift API가 **`FirebaseAnalytics`** 모듈에 있음(추가할 SPM product는 그것 하나).

**Android 확정 seam(#191) = 메서드 3개** — `logEvent(type, params)` · `setUserId(id)` · `setUserProperty(name, value)`. iOS `AnalyticsClient`도 셋을 모두 갖는다.

```swift
// 인터페이스 모듈(Firebase import 없음) — Analytics 코어
// GA4가 받는 파라미터 값은 String / Int64 / Double 셋뿐(§9-A) → 타입으로 봉인
enum AnalyticsValue: Equatable, Sendable { case string(String), int(Int64), double(Double) }

struct AnalyticsEvent: Equatable, Sendable { var name: String; var parameters: [String: AnalyticsValue] }
@DependencyClient struct AnalyticsClient: Sendable {              // ← 단일 logEvent 인터페이스
  var logEvent: @Sendable (_ e: AnalyticsEvent) -> Void
  var setUserId: @Sendable (_ id: String?) -> Void
  var setUserProperty: @Sendable (_ name: String, _ value: String?) -> Void
}
extension AnalyticsClient: TestDependencyKey {
  static let testValue = Self()                                   // 미구현 → 예기치 못한 호출 시 실패
  static let previewValue = Self(                                 // Stub
    logEvent: { print("[Analytics] \($0.name)") }, setUserId: { _ in }, setUserProperty: { _, _ in })
}
```

```swift
// 구현 모듈(유일하게 Firebase import — Gradle implementation 캡슐화 대응)
import FirebaseAnalytics
extension AnalyticsClient: DependencyKey {                        // ← release @Binds → Firebase
  static let liveValue = Self(
    logEvent:  { Analytics.logEvent($0.name, parameters: $0.parameters.mapValues(\.firebaseValue)) },
    setUserId: { Analytics.setUserID($0) },
    setUserProperty: { Analytics.setUserProperty($1, forName: $0) })  // Firebase는 (value, forName:) 순
}
```

```swift
// UI 모듈 — logXxx 확장 + .trackScreen (Android core:ui AnalyticsExtensions.kt 미러, §11.1 UI → Analytics)
extension AnalyticsEvent {
  static func screenView(_ name: String, class c: String = "View") -> Self {
    .init(name: "screen_view", parameters: ["screen_name": .string(name), "screen_class": .string(c)]) }
}
```

> **편차(#69 기록): 파라미터 값 타입 — `Map<String, Any?>` → `enum AnalyticsValue`.** Android는 `Any?`로 받아 **런타임에** 3종(String/Long/Double)을 걸러내지만, Swift 6 strict concurrency에서 `[String: Any]`는 `Sendable`도 `Equatable`도 아니라 `AnalyticsEvent`가 성립하지 않는다. 허용 값 집합은 동일하고(= wire 계약 1:1) **집행 시점만 런타임→컴파일타임**으로 앞당겨진다. 플랫폼 제약에 의한 편차이며 계약을 좁히거나 넓히지 않는다.

### 9-A. GA4 wire 규칙 — 플랫폼 무관, iOS도 같은 집행 지점이 필요하다

아래 셋은 Untangle의 관례가 아니라 **Firebase SDK/GA4 자체 제약**이다. Android는 `FirebaseAnalyticsHelper`(구현 모듈)에서 집행하므로, iOS도 같은 자리 = `liveValue`(구현 모듈)에서 집행한다.

| 규칙 | 내용 | iOS 집행 |
|---|---|---|
| **값 타입 3종** | 파라미터 값은 `String`·`Long`(Int64)·`Double`만. 그 외는 SDK가 조용히 드롭 | `AnalyticsValue` enum이 타입으로 봉인(위) + `firebaseValue` 변환에서 `NSNumber`/`String`으로 |
| **예약 접두사 금지** | 이벤트명·파라미터명 모두 `firebase_`/`google_`/`ga_`로 시작 불가 — **예외 없음** | `liveValue`에서 검사 후 드롭(+debug assert). 규칙 위반은 SDK가 **거부**한다 |
| **문자열 100자 상한** | 파라미터 문자열 값이 100자를 넘으면 잘린다 | 잘림을 SDK에 맡기지 말고 직접 절단 + **마커를 붙여** 절단 사실이 데이터에 남게 |

> **실측 근거(Android #191, 실기기):** 예약 접두사는 문서상 제약이 아니라 SDK가 실제로 거부하는 항목이다. 특히 `firebase_screen`은 **BigQuery export에서 SDK가 만들어 주는 컬럼 이름**이지 클라이언트가 보내는 파라미터명이 아니다 — 클라이언트가 `screen_view`에 실어 보내는 것은 `screen_name`·`screen_class`다. 이 혼동으로 `firebase_screen`을 직접 보내면 이벤트가 통째로 유실된다.

### 9-B. 화면 조회(`screen_view`) — 화면 이름은 코드 심볼이 아니라 고정 문자열

Android는 `TrackScreenViewEvent`(core:ui)로 GA4 표준 `screen_view` 이벤트를 보내고, **화면 이름을 snake_case 고정 문자열로 못박는다**: `home`·`archive`·`settings`·`chat`·`chat_onboarding`·`splash`·`login`(⚠️ `onboarding_name`은 Android #352로 제거됐다 — 이름 입력 화면 자체가 사라졌다). NavKey `simpleName`을 쓰지 않는 이유는 **코드 심볼이라 리네임 한 번이 택소노미를 조용히 바꾸기 때문**(과거 데이터와 조인이 끊긴다).

iOS도 동일 문제를 겪는다 — Firebase는 UIKit만 자동 스위즐하므로 **SwiftUI 화면은 자동 `screen_view`가 화면을 구분하지 못한다**(§9의 수동 로깅 근거와 같은 뿌리). 따라서 `.trackScreen(_:)`에 넘기는 이름도 **View 타입명(`String(describing: Self.self)`)이 아니라 위와 같은 고정 문자열**을 쓰고, 양 플랫폼이 같은 8개 값을 공유한다(공유 계약 값 — 한쪽만 바꾸면 대시보드가 갈린다).

**화면추적(`TrackScreenViewEvent` 대응):** 커스텀 modifier로 뷰 레이어에서 Firebase 격리. **이 modifier는 `UI` 모듈이 소유한다**(Android가 `AnalyticsExtensions.kt`를 core:ui에 두는 것의 형상 미러 → §11.1 `UI → Analytics` 셀):

```swift
private struct TrackScreenModifier: ViewModifier {
  let name: String; @Dependency(\.analytics) var analytics
  func body(content: Content) -> some View { content.onAppear { analytics.logEvent(.screenView(name)) } }
}
extension View { func trackScreen(_ n: String) -> some View { modifier(TrackScreenModifier(name: n)) } }
// TodoView().trackScreen("home")   ← 고정 문자열(§9-B). View 타입명 금지
```

**캡슐화:** 인터페이스 모듈은 `Dependencies`만 import, `liveValue`(retroactive conformance)는 `FirebaseAnalytics`를 링크하는 별도 타깃에만 → Gradle `implementation`의 타깃 대응. **debug=Stub 의도 정확 재현:** debug 빌드에서 `prepareDependencies`로 `previewValue`(no-op) 오버라이드.

---

## 10. 성능: JankStats → (단일 대체 없음)

**iOS엔 JankStats처럼 실시간·프레임별·프로덕션 콜백이 하나로 없다.** 4개로 나뉜다:

| 도구 | 역할 | JankStats 대비 |
|------|------|----------------|
| **MetricKit** (`MXMetricManager`) | 프로덕션 집계. `MXAnimationMetric.scrollHitchTimeRatio`(ms/s) = "구간당 jank" 개념 대응 | 정확하지만 **~하루 1회 집계**(실시간 아님). 앱 실행/응답성/종료/진단도 |
| **Firebase Performance** | 자동 slow(>16ms)/frozen(>700ms) 프레임, 화면별 | 가장 턴키. 단 **60Hz 가정** → ProMotion 왜곡. 이미 Firebase 사용 중 |
| **CADisplayLink** | 유일한 실시간 프로덕션 프레임 신호 | 실시간이지만 집계/업로드는 직접(JankStats가 공짜로 주던 것) |
| **Instruments** | 개발용: Animation Hitches / Time Profiler / SwiftUI instrument | 개발 시점만 |

`OSSignposter`(iOS 15+)로 커스텀 구간(todo 로드, chat 전송) 마킹 = JankStats 커스텀 상태 주석 대응. Sentry는 실제 리프레시레이트 감지(120Hz 정확)라는 대안.

**결정:** 대부분 앱은 **MetricKit(무료·정확·일일) + Firebase Perf(자동 slow/frozen)**로 충분. 실시간 프레임이 꼭 필요하면 CADisplayLink 모니터를 **debug 또는 샘플%**로 게이트(`.main`만, 백그라운드 중지). 두 지표축(hitch ms/s vs slow/frozen frame %)을 리포팅에서 화해시킬 것.

> **연구 교정 2건:** (1) MetricKit엔 `hangTimeRatio` 없음 → `histogrammedApplicationHangTime`(히스토그램). (2) `FirebaseAnalyticsSwift` 없음(Firebase 11 제거) → `FirebaseAnalytics`.

---

## 11. 의존성 계약 (iOS 판)

Android 계약을 그대로 이식한다. **방향: `App → Feature/* → Core/*`**, `Feature ↛ Feature`, `Core ↛ Feature/App`.

### 11.1 매트릭스 (소비 행 → 생산 열, ✓=허용)

| 소비 \ 생산 | Common | DesignSystem | UI | Navigation | Analytics | Preferences | Database | Network |
|---|---|---|---|---|---|---|---|---|
| Common | — | | | | | | | |
| DesignSystem | | — | | | | | | |
| UI | ✓ | ✓ | — | | ✓ | | | |
| Navigation | | | | — | | | | |
| Analytics | | | | | — | | | |
| Preferences | ✓ | | | | | — | | |
| Database | ✓ | | | | | | — | |
| Network | ✓ | | | | | | | — |
| Chat | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Todo | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| App | ✓ | ✓ | ✓ | ✓ | ✓ | | | |

- 도메인은 각 피처(Chat/Todo) `Domain/` 소유 — 공유 `Model` 모듈 없음(#23). App은 조립 전용이라 데이터 계층(Database/Preferences/Network)은 feature 통해 전이만(+ Chat·Todo 2피처 직접 의존).
- `Network`/`Database`는 `Common`에만 의존(전송 요소·영속 요소; 공유 도메인 없음). 피처(Chat/Todo)가 `Database`/`Network`를 직접 주입받아 자기 `Data/`에서 조합.
- **feature↛feature 유지 장치:** feature 간 이동은 `Navigation`의 `AppRoute` **값**으로만(§5의 delegate→AppFeature 라우팅). 어떤 feature도 다른 feature를 import하지 않는다.
- **`UI → Analytics`(Android #191 미러):** Compose 계측 확장(`LocalAnalyticsHelper`·`TrackScreenViewEvent`)이 `core:ui`에 살아 `AnalyticsHelper` 타입을 core:ui public API에 올리므로 Android가 이 셀을 열었다. iOS 대응물은 `.trackScreen(_:)` modifier + `AnalyticsEvent.screenView` 확장(§9·§9-B)이 `UI` 모듈에 살고 `AnalyticsClient`/`AnalyticsEvent`는 `Analytics` 모듈에 남는 형상 — 그래서 `UI`가 `Analytics`를 의존한다. **방향·순환 안전:** Core→Core 하강이라 `Core ↛ Feature/App` 불변이고, `Analytics`는 프로젝트 의존이 **0**인 그래프의 sink라(행 전체가 빈칸) 어떤 모듈이 의존해도 사이클이 불가능 — Tuist 그래프 검증(§11.2 1번)도 이를 자동 확인한다.
- **예정 `Sync` 모듈:** 교차 피처 동기화는 `Sync`(App → Sync → Network + Database, 미구축)가 소유 — Android `:sync` 미러.
- **`Notification` 모듈(Android #313 미러):** 로컬 알림 예약·재동기화는 `Notification`(App → Notification → Database + Common + Analytics — 마지막은 Android #315에서 실선언)이 소유 — Android `feature:notification` 미러이고, 화면이 없어 Route·NavKey를 갖지 않는 피처다. **feature를 import하지 않는다**(`tasks` 레코드만 읽는다) · **역방향도 없다**(`TodoFeature`는 이 타깃을 의존하지 않고 알림의 존재도 모른다). 예약 트리거 구성은 플랫폼 제약으로 갈리지만(§1.2) **경계·의존 방향은 1:1**이다. 게시·탭 계측 이벤트 택소노미(`reminder_shown`·`reminder_opened`)도 이 타깃이 소유하고 **App에 공개하는 것은 탭 발화 하나**다(알림 응답을 받는 자리가 App 계층이기 때문). 게시 직전 재검사·제목 계약·이벤트 키의 1:1과 그 플랫폼 편차는 §1.2.

> **편차(#69 기록): Gradle `api`/`implementation` 구분은 Swift에 대응물이 없다.** Android는 `core:ui`가 `api(projects.core.analytics)`로 선언해 `AnalyticsHelper`를 **전이 노출**하고, 그 덕에 core:ui 확장(`LocalAnalyticsHelper`·`TrackScreenViewEvent`)을 쓰는 소비자는 좌표를 따로 선언하지 않아도 된다. (`:app`은 `AnalyticsHelper`·`SessionRecorder`를 컴포지션 루트에서 직접 주입받아 좌표를 **명시 선언**하므로 이 편차의 실질 간극은 좁다 — 양쪽 다 App이 Analytics를 선언한다.) Swift/SPM엔 이 "전이 재수출"이 없다 — 공식 수단은 언더스코어 API `@_exported import`뿐이라 채택하지 않는다. **iOS 번안:** `App`이 `Analytics`를 **명시 선언**한다. 이는 매트릭스가 이미 허용하는 셀(`App → Analytics` = ✓)이라 **계약은 1:1로 유지**되고, 달라지는 것은 *선언 방식*(Android=전이 노출 / iOS=명시 선언) 하나뿐이다. 즉 **의존 그래프의 편차가 아니라 빌드 시스템 표현력의 편차**다. `@_exported import`로 Android 형상(전이 노출)까지 흉내내는 쪽이 형상 1:1엔 더 가깝지만, 언더스코어 API는 Swift 진화 보증 밖이고 §19 "탈출을 싸게 유지하는 가드레일"에 반해 채택하지 않았다.
>
> **부기(형상 판단):** 계측 확장을 `Analytics`가 아니라 `UI`에 두는 Android의 이유는 "계측 seam을 compose-free로 유지"인데, iOS에서 SwiftUI는 OS SDK라 그 기술적 압력이 약하다(`Analytics` 모듈이 SwiftUI를 import해도 비용이 거의 없다). 그럼에도 **정본 형상을 따라 `UI`에 둔다**(#69 — 정본 형상이 상대 플랫폼 관례에 우선). 이는 플랫폼 제약에 의한 편차가 아니라 **의도적 형상 미러**이므로 편차로 기록하지 않는다.

### 11.2 계약 강제(3중 방어)

1. **타입드 팩토리(예방):** `Module.feature`는 `coreDeps`만 받고 `feature` 파라미터가 없음 → 불법 엣지가 **표현 불가**. Tuist가 생성 시 그래프 검증(사이클/불법 거부).
2. **CI 게이트(탐지):** `tuist inspect dependencies --only implicit`(선언 안 된 import 발견 시 non-zero exit). 단 `#if` 뒤 import는 못 봄.
3. **SwiftLint 커스텀 룰(벨트+멜빵):** 경로별 금지 import 정규식(`severity: error`). Tuist 없어도 동작.

```yaml
# .swiftlint.yml
custom_rules:
  feature_no_cross_feature_import:
    regex: 'import\s+(Chat|Todo)'
    included: ["feature/.*/Sources/.*"]
    message: "Feature ↛ Feature (App→Feature→Core 만)"; severity: error
  core_no_feature_import:
    regex: 'import\s+(Chat|Todo)'
    included: ["core/.*/Sources/.*"]
    message: "Core ↛ Feature"; severity: error
```

### 11.3 가시성 (vertical slice)

- **모듈 = 1타깃 + 내부 폴더**(`Sources/Todo/{Presentation, Domain/{Model,UseCase,Repository}, Data/{Remote/{DTO,Service,DataSource}, DI, Repository}}`, TEA-258·§1.4) 권장 — Kotlin 패키지 레이아웃과 동일. 폴더는 경계 아님(내부에서 `internal` 상호 참조 자유). **진입점(`TodoView`+`@Reducer TodoFeature`)만 `public`**, 나머지(Domain·Data(Remote·Repository) 전부, 도메인 타입 포함) `internal`. 로컬 datasource는 `Database`(core) 클라이언트를 `@Dependency`로 주입하고, `data/di`(Android에선 `remote/`·`repository/`의 형제)는 iOS에서도 `Data/DI/` 폴더(형제)에 `DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩으로 대응(Repository 구현(impl factory)은 `Data/Repository/`). Chat은 `Domain/`+`Data/Repository/`만·`Data/Remote/` 유보(백엔드 미정).
- 더 엄격히 가려면 **TMA 다중 타깃**(`TodoInterface`/`Todo`/`TodoTesting`) + `package` 접근수준(Swift 5.9+, "같은 패키지 내 공유, 밖에선 은닉"). 컴파일 격리까지 얻지만 의식(ceremony) 증가.
- TCA 특성상 `State`/`Action`은 App이 합성하려면 `public`이어야 함 — 단 `State` **필드**는 최대한 `internal`/`package`로.

---

## 12. 제안 디렉토리 구조

```
UntangleiOS/
├─ Tuist/
│  ├─ Package.swift                      # 외부 버전 단일 출처(§2.2)
│  └─ ProjectDescriptionHelpers/
│     ├─ Module.swift                    # convention plugin 대응(§2.1)
│     └─ Modules.swift                   # Core/Feature enum(계약 소스)
├─ mise.toml                             # Tuist/Swift 툴체인 핀
├─ .swiftlint.yml                        # 계약 강제(§11.2)
├─ Workspace.swift
├─ App/                                  # composition root(AppFeature/AppView/UntangleApp)
│  └─ Sources/App/ ...
├─ core/
│  ├─ Common/      Sources/Common/
│  ├─ DesignSystem/Sources/DesignSystem/
│  ├─ UI/          Sources/UI/
│  ├─ Navigation/  Sources/Navigation/   # AppRoute 값 타입
│  ├─ Analytics/   Sources/Analytics/    # 인터페이스 + Firebase 구현 타깃
│  ├─ Preferences/ Sources/Preferences/
│  ├─ Database/    Sources/Database/     # GRDB Note/AppDatabase/NoteDatabase
│  └─ Network/     Sources/Network/      # 전송 요소: HTTPClient/checkResponse/HttpResponseError/TokenProvider
└─ feature/                                  # 피처 내부 폴더(TEA-258·§1.4): Presentation + Domain/{Model,UseCase,Repository} + Data/{Remote/{DTO,Service,DataSource}, DI, Repository(구현)}
   ├─ Chat/  Sources/Chat/{Presentation, Domain/{Model,UseCase,Repository}, Data/{Repository}}/  Tests/     # Data/Remote/ 유보(백엔드 미정)
   └─ Todo/  Sources/Todo/{Presentation, Domain/{Model,UseCase,Repository}, Data/{Remote/{DTO,Service,DataSource}, DI, Repository}}/  Tests/
        # local datasource=Database(core) 클라이언트 @Dependency 주입 · data/di=Data/DI/(DependencyValues 등록 + DependencyKey.liveValue 바인딩) · Repository 구현(impl factory)은 Data/Repository/
```

각 모듈 `Project.swift`는 `Module.feature(...)`/`Module.core(...)` 한 줄. `.xcodeproj`는 **커밋하지 않음**(`tuist generate`로 생성).

---

## 13. 이식 절차 (마이그레이션 플레이북)

Kotlin→Swift를 옮길 때 이 순서로. **하위(의존 없는) 모듈부터, feature는 마지막.**

1. **툴체인** — `mise` + Tuist 설치, 레포 스캐폴드, `Tuist/Package.swift`에 버전 핀.
2. **convention 계층** — `Module` 팩토리 + `Modules` enum 작성(§2.1). 빈 모듈들 `tuist generate` green 확인. (공유 `Model` 모듈 없음 — 도메인은 피처 소유(#23).)
3. **DesignSystem + UI** — `UntangleTheme` → SwiftUI 테마 토큰/컴포넌트, 성능 확장(`.trackScroll`).
4. **Navigation** — `NavKey`(TodoRoute/ChatRoute) → `AppRoute` 값 enum(현재 위상: 루트 Todo + 오버레이 Chat, pushed 목적지 없음). (feature가 값으로 이동.)
5. **Database** — `NoteEntity`/`NoteDao`/`UntangleDatabase` → GRDB `Note` record + `AppDatabase`(migrator) + `NoteDatabase` `@Dependency` 클라이언트(§6).
6. **Network** — 전송 요소 제공자 → 구성된 전송 `HTTPClient` `@Dependency`(baseURL+헤더/auth/logging, **throws**) + `checkResponse` throws 언랩 헬퍼 + `HttpResponseError`(status·rawCode·url·에러 본문)/`HttpErrorType` seam + `public TokenProvider` seam. 결과 래퍼(`ApiResult`)·datasource·성공 래퍼·공유 DTO 없음(TEA-250) — 엔드포인트 서비스(`Data/Remote/Service/`)·RemoteDataSource(`Data/Remote/DataSource/`)·DTO(`Data/Remote/DTO/`)·ACL·예외→도메인 에러 번역(`Data/Repository/`)은 각 피처 소유(§8; 폴더는 §1.4·TEA-258).
7. **Analytics** — `AnalyticsHelper` → `AnalyticsClient`(인터페이스 모듈) + Firebase 구현 타깃, `.trackScreen`(§9).
8. **Preferences** — DataStore → `@Shared` 전략 + 키 정의(§7).
9. **Features(하나씩, Todo 먼저=홈/시작, 그다음 Chat=오버레이)** — 아래 "피처 이식 레시피". 각 피처가 자기 `Domain/{Model,UseCase,Repository}`·`Data/{Remote/{DTO,Service,DataSource}, DI, Repository}`(Repository=구현) 소유(TEA-258·§1.4). Chat은 `Data/Remote/` 유보(백엔드 미정).
10. **App** — `AppFeature` 합성 + `NavigationStack`/`.sheet`(Chat) + DI 라이브값 등록 + `FirebaseApp.configure()`(AppDelegate) + MetricKit 구독 + Firebase Perf.
11. **CI 계약 강제** — `tuist inspect dependencies --only implicit` + `swiftlint --strict`를 PR 게이트로.
12. **(예정) Sync** — 교차 피처 동기화가 필요해지면 `Sync` 모듈(App → Sync → Network + Database) 추가 — Android `:sync` 미러, 후속.

### 피처 이식 레시피 (Kotlin feature 1개 → Swift)

| Kotlin | Swift |
|--------|-------|
| `TodoContract`(State/Intent/SideEffect) | `@ObservableState struct State` + `enum Action`(+`Delegate`) |
| `TodoViewModel.handleIntent` when | `@Reducer var body { Reduce { state, action in switch … } }` |
| `updateState { copy(...) }` | `state.field = ...` |
| `setSideEffect(Navigate(key))` | `.send(.delegate(.navigate(route)))` |
| `TodoScreen(state, onIntent)` | `struct TodoView { let store; store.send(...) }` |
| `hiltViewModel()` in `TodoRoute` | 부모 `AppFeature`가 `store.scope`로 주입 |
| `data/{remote,repository}`·`domain/`(`@Inject`) | `Data/{Remote/{DTO,Service,DataSource}, DI, Repository}`(Repository=구현)·`Domain/{Model,UseCase,Repository}` (`Data/DI/` = `DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩) |
| `internal` 나머지 / `public` Route | `internal` 나머지 / `public` View+Reducer |

---

## 14. 공부해야 할 것 (학습 로드맵, 순서대로)

1. **TCA 코어 루프** — `@Reducer` + `@ObservableState` + `Reduce` + `Effect.run`. "효과 결과도 Action이다"(리듀서 안에서 `updateState` 호출이 아니라 액션을 `send`하고 리듀서에서 변이)라는 **가장 큰 재프레이밍**.
2. **swift-dependencies** — `@Dependency`/`DependencyKey`/struct 클라이언트/`withDependencies`. DI가 **런타임**이고 컴파일 검증이 아님을 체득(`testValue` 미구현이 안전망).
3. **iOS 17 Observation** — `@Bindable var store` / `$store` 바인딩(팀이 내재화할 유일한 "새 문법").
4. **TestStore** — 소진(exhaustive) vs `.exhaustivity = .off`, `withDependencies` 오버라이드, controlled clock(실제 `Task.sleep` 금지). **swift-testing**(`@Test`/`@MainActor`) 채택.
5. **네비게이션** — stack-based(`StackState`/`.forEach`) 먼저, 그다음 tree-based(`@Presents`). 부모↔자식 delegate 패턴("결과 반환하며 pop").
6. **Effect 취소** — `viewModelScope` 자동취소와 달리 TCA 효과는 끝까지 실행. `.cancellable(id:)`/`.cancel(id:)`, 디바운스는 `cancelInFlight: true`.
7. **폼 바인딩** — `BindingReducer`/`@Bindable`(안 배우면 필드마다 Action).
8. **Tuist** — 생성형 워크플로(`tuist generate`, `.xcodeproj` 커밋 안 함), ProjectDescriptionHelpers, `tuist graph`/`inspect`.
9. **GRDB** — record 프로토콜(`FetchableRecord`/`PersistableRecord`), `ValueObservation`→`AsyncStream` 브릿지, `DatabaseMigrator`, `DatabaseQueue` vs `Pool`.
10. **Swift 6 동시성** — `Sendable`, `@Sendable` 클로저, actor, strict concurrency(Firebase/GRDB 경계에서 특히).
11. **Firebase iOS** — SPM 통합(`-ObjC` 링커 플래그), `GoogleService-Info.plist` per-config, `PrivacyInfo.xcprivacy`(앱 자체 것 필수), App Check.
12. **성능** — MetricKit `MXMetricManagerSubscriber`, Firebase Perf, (선택) CADisplayLink, `OSSignposter`, Instruments Animation Hitches.

---

## 15. 결정해야 할 것 (오픈 결정 목록 · 권장안 포함)

| # | 결정 | 권장 | 대안/주의 |
|---|------|------|-----------|
| D1 | 프로젝트 생성 도구 | **Tuist (✅확정)** | SPM 단독(convention 공유 불가·app 타깃 못 빌드), XcodeGen(로직 없음). 락인/탈출 가드레일 §19 |
| D2 | 모듈 = 1타깃+폴더 vs TMA 다중타깃 | **1타깃+폴더**(Kotlin 유사, 단순) | TMA(컴파일 격리·`package` 활용, 의식 증가) |
| D3 | Stub/Firebase 스왑 방식 | `#if DEBUG` in `liveValue` **또는** `prepareDependencies` | 빌드변이 축이 없음을 인지 |
| D4 | 로컬 DB | **GRDB + 자체 `@Dependency` 클라이언트**(소진 테스트) | SQLiteData `@FetchAll`(코드 少, 소진검증 포기) / SwiftData(TCA와 충돌) |
| D5 | DB writer | `DatabaseQueue`(인메모리 가능) | `DatabasePool`(WAL 동시읽기) |
| D6 | 네트워크 라이브러리 | **URLSession** | Alamofire(인터셉터/멀티파트 많을 때, 경계 뒤 스왑) |
| D7 | 백엔드 접근 | **Firestore SDK**(오프라인·실시간·Codable), `@Dependency` 뒤 은닉 | REST(3가지 상실) |
| D8 | 환경설정 | **`@Shared`** 기본 | 토큰/민감정보는 Keychain(커스텀 `SharedKey`) |
| D9 | 성능 텔레메트리 | **MetricKit + Firebase Perf** | +CADisplayLink(실시간 필요 시, 게이트) / Sentry(120Hz 정확) |
| D10 | 테스트 프레임워크 | **swift-testing**(`@Test`) | XCTest도 지원 |
| D11 | `core:common` 처리 | MVI base 소멸 → **얇은 Common** 또는 제거 | TCA가 base 대체 |
| D12 | CloudKit 동기화 | 필요 시 SQLiteData `SyncEngine`(iOS 17+) | 지금은 보류 |
| D13 | CI | GitHub Actions + Tuist(+fastlane) vs Xcode Cloud | Android와 동일한 이슈→PR 워크플로 유지 |

---

## 16. 버전 핀 (2026-07 검증)

| 패키지 | 버전 | 비고 |
|--------|------|------|
| swift-composable-architecture | **1.26.0** | 2.0은 beta preview만; 1.26 stable 위에 구축 |
| swift-dependencies | **1.14.1** | TCA에 번들·재노출 |
| swift-sharing | **2.9.0** | `@Shared`(TCA 1.17.1에서 분리) |
| swift-navigation | 2.10.2 | — |
| GRDB.swift | **7.11.1** | Swift 6.1+/Xcode 16.3+, iOS 13+ |
| SQLiteData | 1.0 | GRDB+sharing+StructuredQueries 포함, CloudKit iOS 17+ |
| firebase-ios-sdk | **12.15.0** | Xcode 26.2+, iOS 15+ 배포타깃, SPM(`-ObjC`), CocoaPods 2026-10 sunset |
| Alamofire | 5.12.0 | 선택 |

---

## 17. 핵심 참고 자료

- **TCA:** repo/README, DocC(Tree/StackBasedNavigation, TestingTCA), 2.0 beta preview — github.com/pointfreeco/swift-composable-architecture
- **swift-dependencies:** DesigningDependencies, live/preview/test — github.com/pointfreeco/swift-dependencies
- **모듈화:** Tuist docs(dependencies, TMA, inspect implicit), jsorge/tuist-modules(Module 팩토리 예), Swift SE-0386(`package`)
- **DB:** pointfree.co/blog/168·184(SQLiteData=SwiftData 대안), github.com/pointfreeco/sqlite-data, github.com/groue/GRDB.swift(Migrations)
- **설정:** github.com/pointfreeco/swift-sharing, pointfree.co/blog/159
- **네트워크/Firestore+TCA:** developer.apple.com URLSession, github.com/yyokii/RelNet(TCA×Firestore 실앱)
- **분석:** firebase.google.com/docs/analytics/screenviews, firebase-ios-sdk#12092(AnalyticsSwift 제거)
- **성능:** developer.apple.com MXAnimationMetric·CADisplayLink·OSSignposter, nshipster.com/metrickit, firebase.google.com/docs/perf-mon/screen-traces
- **Firebase 셋업:** firebase.google.com/docs/ios/setup·installation-methods, FirebaseCore PrivacyInfo.xcprivacy

## 18. Apple 공식 정합성 감사 (2026-07 검증)

Apple 공식 문서(developer.apple.com·swift.org·WWDC) 기준으로 이 가이드의 선택을 대조한 결과. **토대 계층은 100% Apple 공식, 아키텍처 계층은 의도적으로 서드파티(Android 미러링 목적).**

### 18.1 토대 계층 — 6/6 Apple 공식 (이탈 없음)

| 선택 | Apple 공식 근거 | 판정 |
|------|------------------|------|
| SwiftUI (선언형 UI) | "새 앱엔 SwiftUI가 옳은 도구"(WWDC24 SwiftUI essentials) | ✅ APPLE-OFFICIAL |
| NavigationStack + 타입드 path | 공식 API + 권장 패턴("Migrating to new navigation types") | ✅ APPLE-OFFICIAL (TCA 래퍼는 neutral) |
| URLSession + async/await + Codable | 1st-party 스택, Alamofire 불필요 | ✅ APPLE-OFFICIAL |
| Swift Concurrency (async/await·actor·Sendable·@MainActor) | Apple 동시성 모델, GCD보다 권장 | ✅ APPLE-OFFICIAL |
| Swift Testing (@Test/#expect) | "새 테스트 권장 프레임워크"(WWDC24), XCTest는 UI·성능용 | ✅ APPLE-OFFICIAL |
| MetricKit·Instruments·os_signpost·CADisplayLink | 전부 1st-party, hitch-time-ratio가 Apple 공식 지표 | ✅ APPLE-OFFICIAL |

토대 주의점(Apple 자체 권고): UIKit interop 기대할 것 · Swift 6 language mode는 **점진 도입**(모듈 단위) · XCTest는 UI 자동화/성능 테스트용으로 유지.

### 18.2 아키텍처 계층 — 5/5 의도적 이탈

| 선택 | Apple 기본 default | 이탈 성격 |
|------|--------------------|-----------|
| **TCA** | 정해진 아키텍처 없음 + `@Observable` 모델 + 순정 SwiftUI(Scrumdinger·Backyard Birds) | 구조적. 단 TCA `@ObservableState`는 Apple Observation 위에 지어짐(충돌 아님) |
| **swift-dependencies** | SwiftUI Environment(`@Environment`/`@Entry`) | **Apple 메커니즘의 복제**(뷰 밖에서 쓰려 확장) — 가벼운 이탈 |
| **GRDB (SwiftData 대신)** | **SwiftData(`@Model`/`@Query`)** 신규 앱 1순위, Core Data 폴백 | **가장 날카로운 이탈** — Apple #1 권장을 의식적으로 거부(이유: `@Query`가 TCA 단방향과 충돌) |
| **Tuist (SPM 대신)** | SPM 로컬 패키지 | 구조적이지만 SPM의 app-타깃 공백을 메움(§19 확정) |
| **@Shared** | `@AppStorage`/`@SceneStorage` | **Apple 메커니즘의 복제**(뷰 밖 접근) — 가벼운 이탈 |

정리: 5개 중 **swift-dependencies·@Shared는 Apple 네이티브(@Environment/@AppStorage)를 뷰 밖으로 확장한 복제**라 가벼운 이탈, **TCA·GRDB·Tuist는 구조적 이탈**, 그중 **GRDB가 Apple 권장과 가장 정면 충돌**. 배관(네트워크·동시성·UI·네비·테스트·성능)은 전부 Apple 순정이고, 오피니언 계층만 Android 대칭성·테스트성·하네스 자산을 위해 Point-Free·Tuist를 택함 — **어느 것도 "Apple이 권장한다"고 표기하지 말 것.**

> **순정 Apple 대안(참고):** `@Observable` 모델 + `@Environment` DI + SwiftData + SPM 로컬 패키지 + `@AppStorage`. 100% Apple 공식(Apple 샘플앱 스택)이지만 Android 아키텍처 대칭성·하네스 재사용·포팅 기계성을 포기.

---

## 19. Tuist 확정 & 락인/탈출 가드레일

**결정(2026-07-01): 빌드/모듈 도구 = Tuist 확정.** 이유: Android 하네스의 핵심 자산(convention plugin·의존성 계약 자동화)을 iOS에서 재현할 유일한 대응물. SPM 로컬 패키지는 Apple 순정이나 convention 재사용이 약하고 **app 타깃을 빌드하지 못함**(SPM엔 application product 타입 없음 → 서명/entitlement/Info.plist/asset을 표현 못 함, `.xcodeproj` app 껍데기 필요).

### 19.1 왜 락인이 낮은가
- Tuist는 **표준 `.xcodeproj`를 생성**할 뿐 독자 포맷·런타임 의존이 없음(출시 앱은 Tuist에 무의존).
- **소스 코드에 무침투** — `Project.swift` 매니페스트만 Tuist-specific.
- 외부 의존은 표준 `Tuist/Package.swift`(SPM 문법)로 관리 → 이미 포터블.
- **이젝트 경로 상시 개방:** `tuist generate` → 나온 `.xcodeproj` 커밋 → 매니페스트 삭제 → Tuist 제거.

### 19.2 탈출 비용(13모듈 기준)
- 이젝트(→ 커밋된 `.xcodeproj`): **시간 단위**.
- → SPM 로컬 패키지 전환: **며칠**(매니페스트 번역 + 얇은 app 타깃 재설정, 소스·그래프 불변).
- 진짜 비용 = convention DRY 상실 + Tuist 전용 유료기능(Cloud·바이너리 캐시·Registry)에 엮인 워크플로.
- **락인 순위: TCA > GRDB > Tuist** — Tuist가 스택에서 가장 가벼운 베팅(TCA가 소스에 침투해 가장 무거움).

### 19.3 탈출을 싸게 유지하는 가드레일 (day-one, 반드시 지킬 것)
1. 표준 `Sources/**`·`Tests/**` 레이아웃 유지 → SPM drop-in 가능.
2. 외부 의존은 `Tuist/Package.swift`에만(표준 SPM 문법).
3. `Project.swift`는 얇게, 커스텀 로직은 `ProjectDescriptionHelpers` 한 곳에 → 번역 지점 최소화.
4. 의존성 계약을 **SwiftLint 룰로도** 강제(=`tuist inspect`에만 의존 금지) → 툴 교체해도 계약 생존.
5. 유료/독자 기능(Cloud·캐시·Registry)은 **의식적으로만** 도입 → 락인 핵심 지점.

---

## 변경 이력

| 날짜 | 변경 | 사유 |
|------|------|------|
| 2026-07-01 | 초안 작성 — Android 멀티모듈(13모듈, vertical slice, 자체 MVI, NIA network/analytics, JankStats)의 iOS 이식 청사진. 확정 축: Native Swift · iOS 17+ · TCA. Tuist·GRDB·swift-dependencies·`@Shared`·Firebase(iOS)·MetricKit 매핑 + 계약(iOS 판) + 학습/결정 목록 + 이식 플레이북 | 사용자 요청: "아키텍처를 iOS(Xcode)에 이식, 공부/결정거리 정리, 추후 코드 포팅에도 사용" |
| 2026-07-01 | §18 Apple 공식 정합성 감사 추가(토대 6/6 Apple 공식, 아키텍처 계층 5/5 의도적 이탈, GRDB 최다) · §19 Tuist 빌드도구 확정 + 락인/탈출 가드레일 · §0 확정축·D1 갱신 | 사용자 검증 요청 + Tuist 확정 |
| 2026-07-01 | iOS 하네스 드롭인 패키지 생성(`docs/ios/harness/`): iOS `CLAUDE.md` + `.claude/agents`(8) + `.claude/skills`(6) + `bootstrap.sh` — 새 Xcode 저장소에서 컨텍스트 자동 로드용 | 사용자 요청: 하네스 이식 + 프롬프트 시 컨텍스트 공유 |
| 2026-07-02 | core:model 제거(도메인 피처 소유)[#23] + core:network 전송 요소 제공자로 재설계(NetworkDataSource·성공 래퍼·공유 DTO 폐기, ApiResult/TokenProvider seam)[#25] + inbox 제거 반영(chat·todo 2피처)[TEA-245] — Android 하네스 미러링. §1.1·§1.2·§2.1·§2.2·§3.1·§5·§8·§9·§10·§11.1·§11.2·§11.3·§12·§13 갱신 | Android 구조 변경 3건 반영 |
| 2026-07-02 | 상단 목적 블록에 **Android↔iOS Parity 프로토콜** 명문화(정본 방향 Android→iOS, 구조 변경 시 본 문서+iOS 저장소 필수 미러링) + "iOS 저장소 이미 존재(`/Users/beom/Documents/IOS/Untangle`)·본 문서=크로스플랫폼 매핑 정본"으로 대상 독자 문구 갱신. Android 루트 `CLAUDE.md`에도 대응 parity 절/이력 추가 | Android 변경의 iOS 전파 경로를 문서 정본으로 고정 |
| 2026-07-02 | **네트워크 에러 계약 전환(TEA-250 미러)** — 결과 래퍼(`ApiResult<T>`)+에러 CallAdapter 폐기: 원격 호출은 **throwing**. iOS 번안: `HTTPClient.send`는 raw `(Data, URLResponse)`를 `throws`로 반환(`URLError`=Android `IOException` 대응, 무매핑 전파) + `checkResponse` throws 언랩 헬퍼(2xx→body / 비2xx→`HttpResponseError`: `HttpResponseStatus`·rawCode·url·서버 에러 본문 = Android `checkResponse`/`HttpResponseException` 미러, 변환 오버로드 포함) + 3계열(HTTP/오프라인/기타)→도메인 에러 번역은 피처 `Data/` 단일 지점 + `HttpErrorType` seam(키 관례 `api.<feature>.<reason>`·`matchErrorTypeOrNil`·`isCommonErrorHandling` 401/404/5xx). 매트릭스·전송 요소 소유권(전송=Network, 엔드포인트/DTO/ACL=피처) 불변. §1.1·§1.2·§8·§12·§13 갱신 — iOS가 역피드백한 §8 편차(중첩 `Failure`→최상위 `ApiFailure` 필요)는 래퍼 자체 폐기로 해소 | Android TEA-250 [#32] 반영(에러 처리 AndroidArchi 방식 전환) |
| 2026-07-02 | **하네스 스킬 parity — Android 8종(TEA-248/TEA-249) iOS 미러** — Android가 AndroidArchi/디자인 파이프라인에서 이식한 스킬 8종을 iOS 하네스(iOS 저장소 `.claude/skills/` + 본 저장소 스냅샷 `docs/ios/harness/.claude/skills/`)에 번안 추가: `navigation-conventions`(§5)·`api-dto-code-gen`(§8)·`performance-measurement`(§10)·`build-check`(Android `gradle-build-check`→`tuist`/`xcodebuild`)·`verify-screen`(에뮬→시뮬레이터 `simctl`)·`swiftui-component`(Android `compose-component`→SwiftUI)·`design-token-sync`·`design-to-feature`. 절차 지식의 iOS 대응은 본 가이드 §5/§8/§10에 이미 존재하므로 **매핑 본문 변경 없음(이력만)**. `ios-architecture-orchestrator` 팀-스킬 매핑 갱신 + iOS 저장소 CLAUDE.md 이력 행 추가. **TEA-252(:baselineprofile) §2-A는 iOS 미반영(사용자 결정)** — Baseline Profile은 Android ART 전용 AOT라 iOS 대응물 없음(iOS 시작 최적화는 dyld/order-file/prewarming 등 상이) | docs/ios/harness, iOS 저장소 하네스·CLAUDE.md | Android 하네스 스킬 parity 미러(사용자 승인) |
| 2026-07-02 | **피처 내부 폴더 3계층 미러(TEA-258)** — Android 피처 내부 컨벤션이 flat `presentation/domain/data`+`di/`에서 `Presentation` + `Domain/{Model,UseCase,Repository}` + `Data/{Remote/{DTO,Service,DataSource}, Repository(구현)}` + **RemoteDataSource seam**으로 재편된 것을 iOS 매핑에 반영: §1.4(신설 매핑 표)·§11.3·§12·§13·하네스 스냅샷 스킬 갱신. iOS 번안: `data/di`(Hilt ServiceModule/RepositoryModule; Android에선 `remote/`·`repository/`의 형제)→`@Dependency`(`DependencyKey`/`liveValue`) 등록(별도 폴더 없음), local datasource=`Database`(GRDB) 클라이언트, RemoteDataSource=`@Dependency(\.httpClient)` 순수 struct, Repository 구현=`DependencyKey.liveValue`, 도메인 에러 타입=`Domain/Model`. **매트릭스·`App→Feature→Core`·에러 계약(TEA-250)·단일 번역 지점 불변**(순수 폴더 리네임). **iOS 코드 미러는 연기** — iOS 저장소의 Note→TaskItem 미커밋 WIP 이후로 Repository+UseCase 계층 추가·폴더 재편을 미루고, 지금은 본 가이드/매핑·하네스 스냅샷 문서만 갱신 | docs/ios(가이드/매핑·하네스 스냅샷) | Android TEA-258 반영(피처 내부 3계층 정식화) |
| 2026-07-06 | **`task-briefing` 스킬 미러(TEA-344/#51)** — Android가 mattpocock productivity 스킬(grilling·handoff·writing-great-skills)에서 이식한 `task-briefing`(substantive 작업 시작 전 셀프 조사→잔여 결정 질문→브리프[작업 방식·산출물 계약(코드/문서/프로세스/검증 4범주)·체크 가능 완료 기준·parity 판정]→확인 게이트→Linear 티켓 기록→종료 대조의 절차 정본)을 iOS 하네스(iOS 저장소 `.claude/skills/` + 본 저장소 스냅샷 `docs/ios/harness/.claude/skills/`)에 번안 추가(스킬 14→15). iOS 번안: `build-check`·`swiftui-component`·`ios-architecture-orchestrator`·`Project.swift`/`Tuist/Package.swift`/`mise.toml` 참조, "iOS parity 판정"→"Android parity 판정"(Android 정본 추종 + 역반영 필요 여부). `ios-architecture-orchestrator`에 브리핑 게이트(Phase 0 선행)+공통 스킬 매핑, iOS 저장소 CLAUDE.md 하네스 절 "작업 브리핑" 한 줄+이력 행 추가. 플랫폼 중립 절차 스킬(양 플랫폼 공통) | docs/ios/harness, iOS 저장소 하네스·CLAUDE.md | Android 하네스 스킬 parity 미러 |
| 2026-07-06 | **iOS parity 프로토콜 개정 미러(TEA-345/#54)** — Android가 parity 정책을 "구조 변경 시 iOS 저장소 동반 미러 실행" → "Android 완료(PR 생성) 시 iOS 저장소에 **미러 issue** 생성, 실행은 그 issue가 트리거하는 별도 작업(`ios-architecture-orchestrator` 위임)"으로 개정. 본 가이드 상단 Parity 프로토콜 블록을 동조 개정: 1) 본 문서 갱신은 동반(같은 PR) 유지, 2) iOS 저장소 미러링은 미러 issue(4요소: Android PR 링크·산출물 계약 iOS 번안·번안 포인트·선행 조건)로 이행하고 `docs/ios/harness/` 스냅샷 동기화는 미러 실행 작업 산출물로 이동(iOS 최종본 선행). 근거 압축: 머지된 PR diff+task-briefing 계약=최고 이식 스펙(머지 전 복제 드리프트)·동반 실행 세션 ~70%(TEA-344)·iOS WIP 충돌 선례(TEA-250/258 연기). 매핑 본문 변경 없음(상단 프로토콜 블록+이력만) | 상단 Parity 프로토콜 블록·변경 이력 | Android parity 프로토콜 개정 반영(사용자 결정) |
| 2026-07-07 | **작업 추적 GitHub issue 일원화(#65) — task-briefing 개정 전파 대기** — Android가 브리프 기록처를 Linear 티켓 → Android GitHub issue 본문으로 전환하고 브리프 템플릿에서 '작업 방식' 섹션을 제거(추적 일원화, Linear 티켓 생성 중단). iOS 하네스의 task-briefing 미러(TEA-344)도 동일 개정 필요 — iOS 저장소 미러 issue로 이행(실행은 별도 작업, TEA-345 프로토콜). 매핑 본문 변경 없음(이력만) | 변경 이력 | Android #65 반영(사용자 결정) |
| 2026-07-07 | **iOS-di 매핑 stale 정정(TEA-258 후속 역반영)** — "iOS엔 `di/` 폴더 없음 → `@Dependency` 등록" 서술을 iOS 확정 매핑으로 정정: iOS도 `Data/DI/` 폴더(형제)를 두고 `DependencyValues` 등록 + `DependencyKey.liveValue` 바인딩을 배치. iOS TEA-258 미러 때 **사용자 결정**("따로 빼줘", iOS 커밋 8aa7270)으로 확정 — iOS 실코드·`feature-nav` 계약·iOS 가이드 사본은 이미 `Data/DI/`로 정착(본 정본만 stale였음). di 배선은 플랫폼별 확정 매핑이 서로 다름을 §1.4 di 행에 부기(Android `data/di`=Hilt `@Module`/`@Binds`, iOS `Data/DI/`=swift-dependencies 등록 파일 배치 — 프레임워크 DI 아님). §1.4(intro·repository/di 행)·§11.3·§12 폴더 트리·§11 이식 순서 9·§13 레시피 갱신 — 문서 정정만, 구조·매트릭스 불변 | §1.4·§11.3·§12·§13·변경 이력 | iOS TEA-258 미러 결과 역반영(정본 stale 해소) |
| 2026-07-08 | **parity 형상 기준 개정 (Android #69 — iOS #23/#26 역반영)** — 상단 Parity 프로토콜 블록에 **미러 형상 기준** 추가: 미러는 값·계약뿐 아니라 **타입·파일 구조·전달 메커니즘까지 최대한 1:1**(플랫폼 제약 지점만 편차 허용+기록), "상대 저장소 기존 관례 우선" 폐기(정본 형상 우선 — TEA-293 실측: 정적 네임스페이스 수렴·`UntangleTheme`/`Shapes`/`Dimens` 구조 누락). §1.2 DesignSystem 행에 테마 전달 형상 매핑 확정: CompositionLocal 직행 → `EnvironmentValues`(커스텀 `EnvironmentKey`) 4키 + `UntangleTheme { }` 래퍼 + 테마 파일 5분할 미러(정적 토큰 네임스페이스 아님). Android 루트 `CLAUDE.md` parity 절·`task-briefing` 스킬 동조. 상단 블록+§1.2+이력만(매핑 골격 불변) | 상단 Parity 블록·§1.2·변경 이력 | iOS 저장소 결정(untangle-ios#23/#26) 역반영 |
| 2026-07-10 | **iOS 반영 issue 자동 생성 규칙 신설(Android #102)** — 상단 Parity 프로토콜 블록에 판정 3분기 추가: 구조 변경=**미러 issue**(기존) / 구조 아닌 제품·데이터 변경(화면·UX 동작·DB 스키마/저장 계약·도메인 규칙·공유 계약 값)=**구현 issue 신설**(동일 4요소+플랫폼 완료 현황, 과거 "iOS는 별도 구현 이슈" 수동 서술의 의무 자동화 — TEA-295/296 산개 방지) / 순수 Android 플랫폼 디테일=issue 없음+근거. 생성 시점=Android PR 생성, 자동(사용자 지시 불요), 애매하면 생성이 기본. Android 루트 `CLAUDE.md` parity 절·`task-briefing` 스킬(판정 3분기+예외 스킵) 동조. 첫 적용: tasks 스키마 구현 issue untangle-ios#45(Android #95/PR #101). 매핑 본문 변경 없음(상단 블록+이력만) | 상단 Parity 블록·변경 이력 | 사용자 결정(iOS 반영 issue 자동 생성) |
| 2026-07-10 | **feature:settings 신설 + 인앱 신고/피드백 매핑(Android #91) — 구조 변경 동반 갱신** — Android가 신규 피처 모듈 `feature:settings`(최소 설정 화면[피드백 보내기 행+앱 버전] + 자체 신고/피드백 `data/remote` 3계층[`ReportRequest`·`ReportService` POST `/reports`·datasource·repository], `core:network` 의존)를 추가하고 `SettingsRoute`(백스택 push 목적지)·`UntangleReportSheet`(core:ui 승격, 소비자 chat·settings)·feature:chat `data/remote` 첫 개설(👍/👎 AI 응답 피드백·`checkResponse`·runCatching 3분기·POST `/reports`)로 Play·App Store 생성형 AI 정책 C1(인앱 신고)·C3(AI 고지)에 대응. 본 가이드 동반 갱신(같은 PR): §1.2에 `:feature:settings`→**SettingsFeature** 행 + `:core:ui` 행에 `UntangleReportSheet`→SwiftUI `.sheet`(형상 1:1 #69) 매핑, §5에 `SettingsRoute`(Nav3 백스택 push ↔ TCA `StackState` path append = `Path.settings` 첫 stack 목적지) 추가·"push 목적지 없음" stale 서술 정정. 구조 변경(모듈 신설) → Android PR 생성 시 **iOS 미러 issue**(TEA-345·#102 판정 ①) 별도 생성 | §1.2·§5·변경 이력 | Android #91 구조 변경 반영(feature:settings 신설) |
| 2026-07-11 | **Google 로그인 매핑(Android #113) — 신규 `feature:login` 필수 게이트 + 인증 시임/세션 저장 동반 갱신** — Android가 신규 피처 모듈 `feature:login`(Credential Manager Google ID 토큰→`POST /api/v1/auth/login`→앱 전용 access(30m)/refresh(180d rotation) JWT, 유일 public `LoginGate { UntangleApp() }` = Navigator "위" 컴포지션 게이트)를 추가하고, core:network에 공개 `TokenRefresher` seam+internal `TokenAuthenticator`(401 single-flight refresh·rotation) 신설·no-op `TokenProvider` 기본 바인딩 삭제(실 바인딩=feature:login), core:datastore §3-A 세션/인증 prefs를 `SessionPreferencesDataSource`로 실체화. 본 가이드 동반 갱신(같은 PR): §1.2 `:feature:login`→**LoginFeature** 행(LoginGate=루트 게이트·GoogleSignIn 편차) + §5 `LoginGate` 루트 게이트 매핑(`NavigationStack` "위"·`Path`/`@Presents` 아님) + §8 인증 시임 확장(URLSession 요청 어댑터+401 리트라이어=`TokenProvider`/`TokenRefresher` 형상 미러·`AUTH_SKIP_HEADER` 1:1·GoogleSignIn/`ASWebAuthenticationSession` 편차) + §7 토큰=Keychain 편차(refresh 180일 민감정보). 구조 변경(모듈 신설) → Android PR 생성 시 **iOS 미러 issue**(TEA-345·#102 판정 ①) 별도 생성 | §1.2·§5·§7·§8·변경 이력 | Android #113 구조 변경 반영(feature:login 신설) |
| 2026-07-22 | **feature:onboarding 분리 매핑(Android #129) — 온보딩 이름 스텝 모듈 신설 동반 갱신** — Android가 온보딩 이름 입력(로그인 직후 프로필 셋업)을 feature:login에서 신규 `feature:onboarding`으로 분리: `LoginGate` 4분기(Onboarding 추가) + 화면은 **슬롯 주입**(app 배선, feature↛feature 해소), 이름=core:datastore user prefs(`untangle_user` 파일 분리), 뒤로가기 로그아웃=세션 store clear 직접 호출(§3-A seam·settings 선례·`SignOutUseCase`), 온보딩 직후 챗 오버레이 1회 자동 오픈(justOnboarded) 유지. 본 가이드 동반 갱신(같은 PR): §1.2 `:feature:onboarding`→**OnboardingFeature** 행 + §5 `LoginGate` 4분기·슬롯 매핑. 구조 변경(모듈 신설) → Android PR 갱신 시 **iOS 미러 issue**(#102 판정 ①) 생성 | §1.2·§5·변경 이력 | Android #129 구조 변경 반영(feature:onboarding 신설) |
| 2026-08-07 | **`:core:auth` 신설 매핑(Android) — 토큰 수명주기를 로그인에서 분리, 구조 변경 동반 갱신** — Android가 `feature:login`에 섞여 있던 토큰 관리(메모리 캐시·prefs 영속·콜드스타트 하이드레이션·401 single-flight 갱신·강제 로그아웃·`TokenProvider`/`TokenRefresher` 바인딩)를 신규 **`:core:auth`**로 분리했다. `feature:auth`가 아닌 이유는 계약 §1.1(`feature ↛ feature`) — 로그인이 의존해야 하므로 core다. 엔드포인트 경계는 `auth/login`=feature:login / `auth/refresh`=core:auth이고, 로그인은 교환 응답을 `TokenManager.persist(AuthTokens)`로 넘길 뿐 토큰 문자열을 보지 못한다. 함께 `core:datastore`의 `SessionPreferencesDataSource`가 `UserPreferencesDataSource`로 **병합**(수명 = 파일)되고, 읽는 코드가 없던 절대 만료 시각과 UUID 형태 검증(`analyticsUserId`)·죽은 `auth/logout` 체인이 제거됐다. 본 가이드 동반 갱신(같은 PR): §1.2 `:core:auth`→**Auth** 행 + §7 토큰 영속 매핑(병합·원자성·iOS Keychain 편차) + §8 seam 바인딩 소유자 정정. 구조 변경(모듈 신설) → Android PR 생성 시 **iOS 미러 issue**(#102 판정 ①) 별도 생성 | §1.2·§7·§8·변경 이력 | Android 구조 변경 반영(:core:auth 신설) |
| 2026-08-07 | **auth 재구성 2차 매핑(Android) — 로그인 게이트가 컴포지션 루트로, 구조 변경 동반 갱신** — Android가 `feature:login`의 public `LoginGate`(nav host 위 슬롯 게이트)를 폐기하고 **app의 `MainActivity`+`MainActivityViewModel`**이 `authState × userName × onboardingChatDone`을 조합해 Splash/Login/Onboarding/App을 고르도록 바꿨다(NIA `MainActivityViewModel` 형상). `feature:login`의 public 표면은 `LoginRoute` 하나가 되고 스플래시는 app으로, 게이트 신호 UseCase 2종은 삭제된다. 함께 `core:auth`가 `auth/logout` 폐기를 실배선(`signOut()`)하고, api/impl 분리와 `TokenProvider` 위임 어댑터를 폐기했으며, 하이드레이션이 생성자에서 `start()`로 나왔다. **iOS 번안**: §5의 `LoginGate` 루트 게이트 매핑은 **위치가 바뀐다** — 게이트 상태를 소유하는 것은 LoginFeature가 아니라 **app 진입점의 루트 reducer/뷰**이고, iOS도 그 셋을 한 곳에서 combine 해 분기한다. **payload 없는 상태가 핵심 편차 포인트**다: Android는 `onboardingChatPending`을 상태에 실으면 `AnimatedContent`가 화면 전환으로 읽어 백스택이 유실되므로 별도 스트림으로 뺐는데, SwiftUI도 `.id`/전환 트리거가 값에 묶이면 같은 형태의 뷰 재생성이 일어난다 — 분기 상태는 payload 없이 두고 그 값은 따로 읽을 것. `feature:auth`가 아닌 core인 근거(`feature ↛ feature`)와 `TokenRefresher` seam이 **순환을 끊는 유일한 지점**이라는 사실은 그대로다. 본 가이드 동반 갱신(같은 PR): §1.2 Auth 행(엔드포인트 경계·api/impl 미분리·start) + §5 루트 게이트 소유자 + 변경 이력. 구조 변경 → **iOS 미러 issue**(#102 판정 ①) | §1.2·§5·변경 이력 | Android 구조 변경 반영(게이트 소유자 이동 + 로그아웃 실배선) |
| 2026-07-29 | **`UI → Analytics` 매트릭스 셀 + 분석 seam 계약 확장 매핑(Android #191) — 구조 변경 동반 갱신** — Android가 Compose 계측 확장(`LocalAnalyticsHelper`·`TrackScreenViewEvent`)을 `core:ui`에 두기 위해 의존성 매트릭스에 **`core:ui → core:analytics`를 신규 등록**(`api` 선언 — 확장 시그니처가 `AnalyticsHelper`를 core:ui public API에 노출, `:app`은 core:analytics 미선언이라 전이 노출로만 컴포지션 루트 provide 가능; `core:analytics`는 프로젝트 의존 0인 sink라 순환 불가)하고, seam 계약을 3메서드(`logEvent(type, params)`·`setUserId`·`setUserProperty`)로 확정. 본 가이드 동반 갱신(같은 PR): **§11.1** 매트릭스 `UI → Analytics` ✓ + 근거·순환 안전 + **`api`/`implementation` 편차 기록**(Swift엔 전이 재수출 없음 → `App`이 `Analytics` 명시 선언, 이미 허용 셀이라 계약 1:1·선언 방식만 상이; `@_exported import`는 언더스코어 API라 미채택) + 확장을 `UI`에 두는 것은 **의도적 형상 미러**(플랫폼 제약 편차 아님, #69), **§9** `AnalyticsClient`에 `setUserProperty` 추가·파라미터 값 타입 `[String: String]`→`AnalyticsValue` enum(편차 기록: Swift 6 `Sendable`/`Equatable` 제약으로 `Any` 불가 → 허용 값 집합은 1:1, 집행만 런타임→컴파일타임), **§9-A 신설**(GA4 wire 규칙 = 플랫폼 무관 Firebase SDK 제약: 값 타입 3종·예약 접두사 `firebase_`/`google_`/`ga_` 예외 없이 금지[Android 실기기 실측·`firebase_screen`은 SDK가 만드는 BigQuery 컬럼명이지 클라이언트 파라미터명 아님]·문자열 100자 절단 시 마커 — iOS 집행 지점은 `liveValue`), **§9-B 신설**(`screen_view` 화면 이름을 snake_case **고정 문자열** 8종으로 못박음 — 코드 심볼[NavKey `simpleName`/View 타입명]은 리네임이 택소노미를 조용히 바꿔 과거 데이터 조인이 끊긴다; SwiftUI도 자동 `screen_view`가 화면을 구분 못 하는 같은 문제라 대응 필요, 양 플랫폼 공유 계약 값). 매트릭스 변경(구조 변경) → Android PR 생성 시 **iOS 미러 issue**(#102 판정 ①) 별도 생성 | §9·§9-A·§9-B·§11.1·변경 이력 | Android #191 구조 변경 반영(`core:ui → core:analytics` 신규 셀) |
| 2026-09-04 | **Meta SDK 매핑(Android #214 = iOS #163/PR #164 역반영) — iOS `AnalyticsMeta`에 대응 모듈을 두지 않는다는 구조 편차 기록** — Android가 인스타/페북 앱 설치 광고 어트리뷰션용 Meta SDK를 붙이면서 **모듈을 만들지 않았다**. 이슈 초안은 iOS 타깃을 1:1로 번안해 격리 모듈 `core:analytics-meta` + 자격증명 초기화 게이트를 요구했지만, `facebook-core:18.3.0` AAR 실측이 그 근거를 무너뜨렸다 — SDK가 `FacebookInitProvider`(ContentProvider)로 **스스로 초기화**하고(v4.18+ 자동 초기화라 명시 호출이 불필요) 자격증명이 비면 `sdkInitialize`가 검증 단계에서 던져 아무것도 무장되지 않으며 그 예외는 provider가 삼킨다. 게이트를 없애도 깨지는 것이 없고, 게이트가 없으면 담을 코드가 **0줄**이라 모듈은 `build.gradle.kts`와 빈 매니페스트만 남는다. **형상 1:1(#69)이 성립하지 않는 지점이라 플랫폼 제약 편차로 기록한다** — iOS는 `ApplicationDelegate.shared.initializeSDK()` 명시 호출이 필요해 그 호출을 담을 타깃(`core/AnalyticsMeta`)이 반드시 있어야 하고, Android는 그 호출 자체가 없다. Android 대응물은 `app`의 의존 선언 한 줄과 매니페스트 meta-data 4종(`ApplicationId`·`ClientToken`·`AutoLogAppEventsEnabled`·`AdvertiserIDCollectionEnabled` = iOS `Info.plist` 4키)이며, GAID 미수집(iOS IDFA 미수집 대응)은 그 4번째 키 + 광고 관련 권한 5종 `tools:node="remove"`가 함께 집행한다. 본 가이드 동반 갱신(같은 PR): **§1.2**에 "(대응 모듈 없음 — `:app`이 직접 링크)" 행 신설(되돌림 방지 근거 포함) + **§1.4-A** 벤더 타깃 행 정정(Firebase는 폴더가 없는 것이고 Meta는 **코드 자체가 없다**). **신규 iOS issue 없음** — 이 작업이 iOS 선행 변경의 역반영이라 iOS가 이미 정본 source이고(#102 판정 ③) 모듈 신설·의존성 방향 변경이 없어 애초에 구조 변경이 아니다 | §1.2·§1.4-A·변경 이력 | Android #214 반영(모듈 없는 Meta SDK 배치 = 구조 편차) |
| 2026-09-04 | **빌드 구성 매핑 §2.4 신설(Android #254·#259 / PR #274) — flavor × build type ↔ Tuist configuration** — Android가 `env` flavor(dev/prod)를 도입해 빌드 축이 **flavor × build type 둘**이 된 반면 iOS는 configuration 축 하나뿐이라, **곱집합을 이름 하나로 눌러 담는** 매핑을 §2.4로 신설했다: variant↔configuration 대응표(devDebug→`Debug` / devRelease→`DevRelease` / prodRelease→`Release`) + 관심사별 매핑 5행(식별자 접미사 `applicationIdSuffix`→configuration별 bundle id · Firebase 설정 파일 위치[flavor 소스셋→빌드 페이즈 복사] · 환경 전용 코드 · 앱 라벨 · 서명). **형상 편차 1건을 근거와 함께 기록**: flavor 소스셋은 컴파일 단위에서 파일을 빼지만 `#if DEV`는 같은 파일 안에서 코드를 지우므로, 정본 형상에 가까운 쪽은 `Module` 팩토리에서 configuration별 소스 경로를 나누는 것이다. 같은 PR이 상단 Parity 프로토콜 블록의 **판정 시점**도 "Android 작업 완료(PR 생성)"에서 **"Android issue(스펙) 생성 시점"**으로 개정했다(루트 `CLAUDE.md`·`cross-repo-parity` 스킬과 동조). iOS 실행은 미러 issue untangle-ios#201 | §2.4(신설)·상단 Parity 프로토콜 블록·변경 이력 | Android #254·#259 구조 변경 반영(env flavor 도입) + parity 판정 시점 개정 |
| 2026-09-09 | **`tasks.remind_at` 매핑(Android #312)** — 모바일 공동 확정 `tasks` DDL에 **`remind_at`**(알림 시각, UTC ISO-8601 밀리초 TEXT · nullable · null=알림 없음)이 추가되고 Android DB version이 6→7로 올랐다. 본 가이드 동반 갱신(같은 PR): **§6** `tasks` 공동 DDL 부기 — iOS `DatabaseMigrator`도 **같은 이름·같은 형식·같은 nullable 의미**로 컬럼을 더하고, `due_*`는 알림 시각이 아니라는 것을 함께 적었다. iOS 실행은 별도 작업 — DB 스키마·저장 계약이라 **구현 issue**(#102 판정 ②) | §6·변경 이력 | Android #312 스키마 변경 반영(tasks 공동 DDL 컬럼 추가) |
| 2026-09-09 | **`feature:notification` 모듈 매핑(Android #313)** — 로컬 알림의 예약·재동기화·시스템 수신자가 화면 없는 피처 **`feature:notification`**(app → feature:notification → core:database·core:common, `:sync`와 같은 자리)으로 분리됐다. 본 가이드 동반 갱신(같은 PR): **§1.2** `feature:notification` → **Notification** 타깃 행 신설 · **§11.1** `Notification` 계약 불릿(`Sync` 옆). **1:1로 이식되는 것**은 모듈 경계·의존 방향·"`tasks` 테이블만 알고 todo 피처를 모른다"(역방향도 없음)이고, **플랫폼 제약 편차로 기록한 것**은 예약 메커니즘이다 — `AlarmManager`·`BroadcastReceiver` 3종에 대응하는 iOS API가 없고 `UNCalendarNotificationTrigger` 사전 등록이 재부팅·업데이트를 넘어 보존돼 수신자 자체가 불필요하며, 정확/비정확 권한 축 대신 pending 64개 한도가 온다(`PendingIntent` id-in-URI 규칙 → `UNNotificationRequest.identifier`). iOS 실행은 별도 작업 — 구조 변경이라 **미러 issue**(#102 판정 ①) | §1.2·§11.1·변경 이력 | Android #313 구조 변경 반영(:notification 신설) |
| 2026-09-09 | **알림 게시·계측 매핑(Android #315)** — Android가 알람이 울린 뒤를 이었다: 게시 직전 `tasks` 행 재조회 + 판정 재검사, 게시 시점 제목, `IMPORTANCE_HIGH` 채널 하나, 탭 `PendingIntent`, 이벤트 둘(`reminder_shown`·`reminder_opened`). `feature:notification → core:analytics`가 실선언됐지만 **의존성 매트릭스는 그대로다**(#313에서 이미 허용된 셀). 본 가이드 동반 갱신(같은 PR): **§1.2** `Notification` 행에 게시·계측 이식 메모 추가 · **§11.1** 계약 불릿에 `Analytics` 실선언과 "이벤트 택소노미는 타깃 소유, 탭 발화만 App 공개" 반영. **1:1로 이식되는 것**은 게시 직전 재검사라는 방어 계층과 그 이유, 판정을 한 자리에 모으고 예약 쪽만 "미래"를 덧붙이는 형상, 제목을 게시 시점 저장값에서 읽는 계약, 이벤트 이름·파라미터 키와 비율(`reminder_opened ÷ reminder_shown` — 공유 계약 값이라 갈리면 두 플랫폼 데이터가 합쳐지지 않는다), 알림 식별자를 할 일 id에서 유도하는 규칙이다. **플랫폼 제약 편차로 기록한 것**은 발화 시점에 앱이 깨지 않아 재검사와 `reminder_shown`에 대응하는 자리가 없다는 점(대응 후보만 적고 선택은 iOS 결정으로 열어 뒀다) · 제목 최신성이 같은 identifier의 등록 덮어쓰기로 성립한다는 점 · 채널과 중요도, small icon에 대응 축이 없다는 점 · 탭 처리 경로가 하나라는 점이다. Robolectric 도입은 Android 테스트 하네스 디테일이라 이식 대상이 아니다. iOS 실행은 별도 작업 — 화면/UX 동작 + 공유 계약 값이라 **구현 issue**(#102 판정 ②) | §1.2·§11.1·변경 이력 | Android #315 제품·계약 변경 반영(알림 게시·계측 이벤트 2종) |
| 2026-09-09 | **알림 탭 → 할 일 상세 열기 매핑(Android #302, 부모 #298 S2)** — Android가 알림 탭 시 홈만이 아니라 그 알림이 가리키는 할 일의 상세 시트가 열린 홈으로 잇는다: `core:navigation`에 `NavigationState.pendingTodoId: String?`(홈 밖에서 온 상세 열기 요청을 나르는 단일 nullable 값, 기본 autoSaver로 충분해 커스텀 Saver 불요) + `Navigator.requestOpenTodo(id)`(clear-to-root 후 세팅)/`consumePendingTodo()`, `feature:todo`가 목록에 있는 id일 때만 여는 `Intent.OpenFromReminder`, `app`의 `MainActivity` `singleTop`+`onNewIntent`→Activity 브리지→`requestOpenTodo` 흐름. 본 가이드 **§5**(Navigator/NavigationState 매핑)에 `pendingTodoId` 대응 한 줄 추가 — iOS는 루트 상태의 optional 값(알림 응답 델리게이트가 세팅) + 홈 reducer가 목록을 받은 뒤 소비하는 형태로 미러한다. 모듈·의존 방향 변화 없음(구조 변경 아님) — iOS 실행은 별도 작업, 화면/UX 동작이라 **구현 issue**(#102 판정 ②) | §5·변경 이력 | Android #302 제품 변경 반영(알림 탭 딥링크형 상세 열기) |
| 2026-09-10 | **`ChatRoute` payload 축소 매핑(Android #309) — `ChatStartMode` 제거** — Android가 chat의 옛 4모드 대화 경로를 삭제하면서 `core:navigation`의 `enum class ChatStartMode`와 `ChatRoute.startMode` 프로퍼티, `ChatSheet(startMode)` 파라미터를 함께 없앴다. `core:navigation`은 두 피처가 값으로만 오가는 **공개 계약**이라 이 축소는 계약 값 변경이다. 본 가이드 동반 갱신(같은 PR): **§5** `ChatRoute` 오버레이 불릿에 "payload는 `itemId: String?` 하나 · 진입 모드 파라미터 없음"을 명시. **1:1로 이식되는 것**은 오버레이 route가 나르는 값이 대상 id 하나라는 사실과, 챗을 여는 **예외 진입 경로를 만들지 않는다**는 규칙이다 — 재방문(회고)의 [오늘 시작하기]도 인자 없는 `ChatRoute()`로 열고, 무엇을 할지는 열린 뒤 인사·진입 칩에서 사용자가 고른다(Android에서 이 직행 경로는 하루 정원 판정을 건너뛰는 구멍이기도 했다). **iOS는 대화 전환 자체가 아직 미구현이라(untangle-ios#230) 제거할 것이 없다** — 처음부터 이 경로 없이 `case chat(itemId: String?)` 하나로 구현하면 되고, 진입 모드 케이스를 새로 만들지 않는 것이 이 행의 요지다. 모듈·의존 방향 변화 없음(모듈 신설·제거 아님) | §5·변경 이력 | Android #309 계약 값 변경 반영(`ChatStartMode` 제거) |
| 2026-09-10 | **온보딩 이름 입력 제거 매핑(Android #352) — `:feature:onboarding` 모듈 소멸, 구조 변경 동반 갱신** — Android가 로그인 직후 강제하던 이름 입력 화면과 사용자 이름 개념 자체를 걷어내고 `feature:onboarding` 모듈을 저장소에서 삭제했다. 루트 게이트는 `authState × onboardingChatDone` 2신호(`Splash`/`Login`/`App` 3분기)로 되돌아갔고, `core:datastore`의 이름 저장 계약(`userName` Flow·`setUserName()`)도 함께 사라졌다(기기 잔존값은 마이그레이션 없이 방치). `feature:chat`·`feature:todo`의 이름 치환 인사말 로직도 걷혀 고정 폴백 카피 하나로 남는다. **온보딩 챗**(강제 시트)은 무관하게 그대로다. 본 가이드 동반 갱신(같은 PR): §1.2 `:feature:onboarding` 행을 `:feature:login` 행과 같은 방식으로 ⚠️ 제거 표기 + 제거 이전 형상 기록으로 전환, §5 `LoginGate`의 `#129 확장`(4분기) 서술도 같은 방식으로 되돌림 표기, §7 토큰 영속 병합 서술에서 `userName` 관련 절 정정, §9-B `screen_view` 고정 문자열 목록에서 `onboarding_name` 제거. 구조 변경(모듈 소멸) → Android issue(스펙) 생성 시 **iOS 미러 issue**(#102 판정 ①) — 화면/카피 변경(제품 동작)도 같은 모듈 제거에서 비롯되므로 별도 구현 issue 없이 이 미러 issue 하나로 포괄 | §1.2·§5·§7·§9-B·변경 이력 | Android #352 구조 변경 반영(feature:onboarding 소멸 + 이름 개념 삭제) |
| 2026-09-14 | **세션 소실 시 피처 전용 DB 자가 wipe 매핑(Android #345)** — 계정 삭제 wipe(`TaskDao.deleteAll()`+`forgetSession()`)가 `feature ↛ feature`라 `feature:chat`의 `ChatDatabase`를 지우지 못해, 재가입 뒤 첫 턴이 만료된 `server_session_id`로 404를 받던 결함을 고쳤다. `feature:chat`에 public `ChatHistoryWipe`를 신설 — `start()`가 `UserPreferencesDataSource.session`을 관찰하다 세션이 null이면(전이가 아니라 **상태** 판정) `ChatDatabase.clearAllTables()`를 호출하고, 시작점은 app(`UntangleApplication.onCreate`)이 `TaskReminders.start()`와 같은 자리에서 부른다. 계정 삭제뿐 아니라 **강제 로그아웃**(refresh 401/403 거절)에서도 같은 경로로 비워지며, `tasks`는 강제 로그아웃에서 남으므로 그 차이가 사실로 남는다. 기각안: core `Clearable` 멀티바인딩(구현 1개뿐이라 YAGNI). 본 가이드 동반 갱신(같은 PR): §1.4 `data/local/` 행에 세션 소실 자가 wipe 계약 추가. 구조 변경(계약 §3-A 셀 실체화) → **iOS 미러 issue**: untangle-ios#249 | §1.4·변경 이력 | Android #345 구조 변경 반영(계정 삭제·강제 로그아웃에서 chat 기록이 지워지지 않던 결함 수정) |
| 2026-09-14 | **온보딩 챗을 `feature:onboarding`으로 분리 매핑(Android #368, S1 #369) — 모듈 신설, 구조 변경 동반 갱신** — Android가 강제 온보딩 챗을 `feature:chat`에서 떼어 새 피처 `feature:onboarding`으로 옮겼다(S1: 모듈 신설·코드 복제·app 전환. `feature:chat`의 온보딩 분기 삭제는 후속 S2 #370). 결정 요지: ① 공유 방식은 **복제**(core 승격 없음, 도메인=피처 소유 원칙 유지) ② 강제 시트 셸(래치·Hidden 재표시·제스처 차단)은 app에 그대로 두고 content만 `OnboardingSheet`로 교체 ③ **대화를 Room에 저장하지 않는다**(ViewModel 메모리, 복원 가치 낮음) ④ 서버 세션은 repository 메모리 소유, **404면 세션을 버리고 새로 열어 같은 턴을 1회 재전송** ⑤ 계측 이벤트 이름·파라미터·화면명(`chat_onboarding`)·TTI(`chat:turn`) **불변**. 본 가이드 동반 갱신(같은 PR): §1.2 `:feature:onboarding` 행을 현재 형상으로 재정의(옛 이름 입력 slice 기록은 한 줄 이력으로 축소) + 그 행이 안고 있던 "온보딩 챗은 `feature:chat` 소유" 서술 정정. 구조 변경(모듈 신설 + 소유권 이관) → Android issue(스펙) 생성 시 **iOS 미러 issue**: [untangle-ios#267](https://github.com/ams-3-idiots/untangle-ios/issues/267) | §1.2·변경 이력 | Android #368/#369 구조 변경 반영(feature:onboarding 신설 + 온보딩 챗 소유권 이관) |
| 2026-09-14 | **chat 온보딩 분기 삭제 매핑(Android #368, S2 #370) — 구조 변경 동반 갱신** — S1(#369)이 온보딩 챗을 `feature:onboarding`으로 옮긴 뒤 `feature:chat`에 남은 온보딩 코드를 전부 걷어냈다: `ChatSheet`의 `onboarding` 인자·화면명 `chat_onboarding` 분기, State 온보딩 필드·`Event.OnboardingStarted`·`SideEffect.NavigateHome`·live 마커 `HomeCta`([홈으로 가기]), 온보딩 시드·선택지·완주 버블·턴 재시도 루프, `logOnboardingChatEntered`·`logOnboardingCompleted`, `ChatRepository.setOnboardingChatDone`, `ConversationKind` enum(대화 보관 API에서 kind 인자 제거). **계약 불변**: 공유 이벤트(`chat_turn_sent`·`chat_card_saved`·`task_created`·`task_split_saved`·`chat_ai_failed`·`chat_split_more_tapped`)의 `onboarding` 키는 남기고 chat은 늘 `false`를 싣는다 · Room 스키마·version 불변(포인터 `kind` 컬럼은 CHAT 값 `1` 고정, 기기에 남은 온보딩 대화 행 kind=2는 읽지도 지우지도 않음, migration 없음). `feature:chat → core:datastore` 엣지는 `ChatHistoryWipe`의 세션 관찰(#345)이 쓰므로 남는다. 본 가이드 동반 갱신(같은 PR): §1.4 `data/local/` 행의 "종류별 `chat_pointer`" 서술 정정. iOS 미러는 S1과 한 건 → [untangle-ios#267](https://github.com/ams-3-idiots/untangle-ios/issues/267) | §1.4·변경 이력 | Android #368/#370 구조 변경 반영(chat의 온보딩 분기 삭제) |
