# Untangle

ADHD 사용자의 "적어두기만 하고 시작 못 함"을 AI 생각정리로 해결하는 Android 앱.
멀티모듈 + vertical slice 아키텍처. 피처 모듈: **chat · todo** (동작은 미확정, 구조만 확정).

> ⚠️ **현재 구현된 오늘(Today)·AI 대화 화면은 claude.ai/design 목업의 "예시 구현"**이다 — 디자인·아키텍처 시연 + 데모/seed 데이터. 실제 제품 동작·AI·원격 연동은 미확정이며, 이 UI는 최종 스펙이 아니라 레퍼런스다. [TEA-246]

## 하네스: Android 멀티모듈 아키텍처

**목표:** core/feature 모듈을 vertical slice(+공통 API는 core)로 스캐폴딩·구현하고, 모듈 간 의존성을 에이전트 팀으로 관리·검증한다.

**트리거:** 아키텍처 구성·모듈 추가/수정·의존성 배선/검증·build-logic·core/feature 구현 요청 시 `untangle-architecture-orchestrator` 스킬을 사용하라. 단일 파일 질문이나 사소한 편집은 직접 응답 가능.

**빌드 검증:** `.kt`/`.kts`를 수정한 턴은 종료 전 `gradle-build-check` 스킬로 빌드를 검증한다(`:app:assembleDebug` green 불변).

**의존성 정본:** 모듈 경계·허용 의존성은 `module-dependency-contract` 스킬이 단일 출처다. build.gradle.kts에 의존성을 선언하기 전 반드시 이 계약을 따른다. 핵심 불변(절대 위반 금지):
- 방향: `app → feature/* → core/*`
- `feature ↛ feature`, `core ↛ feature/app`
- 피처는 `core:database`/`core:datastore`/`core:network`를 **직접 의존**(자기 `data/` 패키지의 **Repository**가 하위 datasource(local=database DAO / remote=**피처 소유 Retrofit service**(core:network가 제공하는 구성된 `Retrofit`로 생성) / prefs=datastore DataStore)를 조합; offline-first·ACL 매핑·sync 담당); `core:network`는 전송 요소(구성된 `Retrofit` + 인터셉터[Header/Auth] + `ApiResult` CallAdapter + `TokenProvider` seam)만 제공 — network datasource(`UntangleNetworkDataSource`)·공통 성공 래퍼(`NetworkResponse`)는 없음(#25); 공유(core) Repository 계층은 현재 없음(중복 커지면 추후 `core:data` 재도입). 교차 sync는 예정된 `:sync` 모듈이 소유(app → :sync → core:network + core:database, 후속 PR·미구축)
- 공통 도메인 버킷 없음 — 도메인은 피처 `domain/` 소유(`internal`), 공유 `core:model` 폐기(#23); 진짜 공유 도메인(예: User)만 `:feature:<name>:common:domain` 스코프 서브모듈로 제한적 접근
- 피처 내부는 `ui/domain/data` 패키지, 진입점 Route만 `public` 나머지 `internal`

**팀:** gradle-architect · core-foundation-engineer · core-data-engineer · network-engineer · analytics-engineer · jankstats-engineer · feature-engineer · integration-qa (정의: `.claude/agents/`)

**스택:** Compose · Navigation 3 · Hilt · Room · Preference DataStore · Retrofit+OkHttp+kotlinx.serialization · 자체 서버리스 · build-logic convention plugins · minSdk 28 / compileSdk 36 / Java 17.

**변경 이력:**
| 날짜 | 변경 내용 | 대상 | 사유 |
|------|----------|------|------|
| 2026-06-29 | 초기 하네스 구성 (에이전트 5 + 스킬 6 + 오케스트레이터) | 전체 | - |
| 2026-06-29 | feature:capture→inbox 리네임, chat→core:network 의존 제거(원격은 core:data 경유), 도메인/동작을 placeholder 범위로 완화(확정=기술스택·모듈구조·의존성규칙뿐) | contract·feature·core 전반 | 사용자 검토 피드백 |
| 2026-06-29 | 토대 구현: build-logic(convention 8) + 카탈로그 + 13모듈 stub, compileSdk 36(core-ktx 1.18.0·lifecycle 2.10.0로 정렬), JDK17 daemon toolchain(포터블), android 모듈 manifest 구비, `:app:assembleDebug` green | 토대 전반 | "토대만 먼저" |
| 2026-06-29 | 피처 vertical slice(presentation/domain/data) + 최소 MVI flow 골격(inbox/chat/todo), core:common MVI base 실체화, app NavDisplay 조립. **Orbit 미사용**(자체 base). 하네스 문서 ui→presentation·Nav3 1.1.3 API(EntryProviderScope) 동기화 | feature·core:common·app·하네스 | SixPack(17th-team6) 참고, "패키지만" |
| 2026-06-30 | 전담 에이전트 3 추가(network-engineer·analytics-engineer·jankstats-engineer) + core-data-engineer에서 network 분리·core-foundation-engineer에서 analytics 분리, 오케스트레이터(팀·작업·경로·트리거) 반영 | agents·orchestrator | NIA network/analytics/JankStats 패턴 기반 도메인 전담화 요청 |
| 2026-07-01 | MVI base를 DPlay-Android 패턴으로 이식: core:common `mvi/UiContract`+`MviViewModel` → `base/BaseContract`(sealed: State/Intent/SideEffect)+`BaseViewModel`(uiState·sideEffect·updateState·setSideEffect·handleIntent), 3피처 마이그레이션 [TEA-234] | core:common·feature 전반 | DPlay basecontract 이식 요청 |
| 2026-07-01 | 백엔드 Firebase 전환 착수 — **Analytics만** 실배선: google-services 4.5.0 + firebase-bom 34.15.0(analytics 23.2.0), google-services.json(untangle-a5c8e/com.untangle.app) app 배치, core:analytics에 FirebaseAnalyticsHelper + 빌드타입 @Binds 분리(debug=Stub logcat, release=Firebase). 양 variant clean 빌드 green, firebase 피처 누설 없음(implementation 캡슐화). Google Sign-in/Auth/Firestore는 보류 | 카탈로그·root·app·core:analytics | Firebase Analytics 세팅 요청 |
| 2026-07-01 | **core:data 제거** — 피처가 자기 `data/` 패키지에서 datasource(core:database/datastore/network)를 직접 접근하는 구조로 전환, 공유 Repository 계층 삭제(YAGNI). 계약 §1.6 반전(경유→직접), 매트릭스 core:data 열/행 제거·피처 행 database/datastore/network 허용(✓). settings include·core/data 디렉토리·3피처 build의 projects.core.data 제거(미사용 의존 미추가). core:database(Note Entity/DAO/DB)는 공유 persistence로 유지 [TEA-239] | 계약·settings·feature build·root | core:data 제거 요청 |
| 2026-07-01 | NIA Navigator/NavigationState 패턴을 `core:navigation`에 **one-tab 위상**으로 이식(다중 top-level 스택→단일 백스택+Chat 오버레이로 축약): `NavigationState`(단일 `NavBackStack<NavKey>` start=TodoRoute + 오버레이 state) + `Navigator`(navigate/goBack/dismissChat, ChatRoute 오버레이 가로채기) + `rememberNavigator()`. app `UntangleApp()` 재배선(onNavigate 분기·오버레이 판단을 Navigator로 이관, app은 렌더만). core:navigation `library`→`library.compose`(상태 홀더용 compose-runtime, 프로젝트 의존 불변). `:app:assembleDebug` green [TEA-241] | core:navigation·app | NIA Navigator 이식 요청 |
| 2026-07-01 | Chat 오버레이 상태 모델 정리 — `NavigationState`의 `isChatVisible: Boolean`+`chatItemId: String?` 두 낱개 필드를 단일 `chatOverlay: ChatRoute?`(internal set)로 접어 "닫힘인데 itemId 잔존" illegal state 제거. `isChatVisible`은 `chatOverlay != null` 파생 getter(하위호환). `Navigator` navigate/goBack/dismissChat를 `chatOverlay` 세팅·클리어로 재배선(원자적), app은 `chatOverlay?.let`로 소비. 프로세스 데스 생존 위해 kotlinx JSON 기반 `ChatOverlaySaver`(rememberSaveable)로 저장(기본 autoSaver가 `@Serializable` 타입 Bundle 불가 → 회귀 방지). 의존성 그래프 불변, `:app:assembleDebug` green [TEA-244] | core:navigation·app | 오버레이 상태 책임/형태 검토 |
| 2026-07-01 | feature:inbox 제거 — 제품을 todo·chat 2피처로 축소(settings/app build/디렉토리 + 코드 참조·문서·다이어그램·하네스 정리) [TEA-245] | settings·app·feature·docs·하네스 | inbox 제외 결정 |
| 2026-07-01 | **Untangle App 디자인 구현 (예시/데모)** — claude.ai/design 목업(오늘/Today 우선순위 todo · AI 대화)을 Compose로: core:designsystem untangle 테마(warm-paper·Nunito·pill/16dp)+아톰, core:model Todo/Priority, core:database Todo seed(offline-first·Room=SSOT), feature:todo 데이터→화면·feature:chat 스크립트 mock, app UntangleTheme. **현 UI는 디자인·아키텍처 시연용 예시**(실제 동작·AI·원격 미확정, 최종 스펙 아님). `:app:assembleDebug` green + 에뮬 스크린샷 확인 [TEA-246] | designsystem·model·database·feature·app | 디자인 예시 구현 요청 |
| 2026-07-01 | MVI 컨벤션 정련 — presentation State/Intent/SideEffect를 XxxContract로 통합, Repository 인터페이스=domain·구현=data, 화면전용 컴포저블은 Screen 파일 내부 [TEA-246] | module-dependency-contract·feature-module-scaffold·mvi-data-flow·core:common | MVI 컨벤션 정련 요청 |
| 2026-07-02 | **core:model 제거** — 공유 도메인 버킷 폐기(도메인/모델 공통화 지양, `core`/`common`에 공통이 몰리면 결합도↑). `Todo`/`Priority`→`feature:todo/domain`(`internal`), 7 core 모듈(common·ui·navigation·analytics·datastore·database·network) + feature convention plugin의 core:model 의존 제거. DataStore 소유 원칙(피처 전용 prefs=피처 `data/` + 진짜 공유(세션/인증)만 `core:datastore` 최소 + 로그아웃 `Clearable`/`DataStoreCleaner` clear-all seam = 문서화 패턴·미배선)·`:feature:<name>:common:domain` 스코프 공유 패턴을 계약(§1.5·§2·§3·§3-A)에 명시 [#23] | 계약·CLAUDE.md·feature·core build·settings·convention | 구조 리뷰 피드백(도메인/DataStore 공통화 지양) |
| 2026-07-02 | **core:network 재설계 (전송 요소 제공자로)** — `core:network`는 서버와 대화하지 않고 피처에 주입되는 공유 전송 요소만 선언·관리: 구성된 `Retrofit` 싱글톤(baseUrl + OkHttp[공통 Header 인터셉터 + Auth 토큰 seam + logging] + kotlinx `Converter` + 에러 `CallAdapter`) + 공개 `ApiResult<T>`(`Success`/`Error{Http·Offline·Unknown}`) + 공개 `TokenProvider` seam(기본 no-op). **제거:** `UntangleNetworkDataSource`·`NetworkResponse<data>` 공통 래퍼·공유 DTO `NetworkItem`(NIA 3중 datasource·`.data` 언랩 없음). 각 피처가 `implementation(projects.core.network)` + 공유 `Retrofit` 주입 + 자기 `data/`에 own Retrofit service(`@GET ...: ApiResult<FeatureDto>`)·DTO 소유. 매트릭스 행/열 불변. 교차 sync는 예정된 `:sync` 모듈(app → :sync → core:network + core:database)이 후속 PR로 소유(미구축). 문서만 갱신(계약 §1.6·§2·§3·§4-B·network-engineer·core-data-engineer·feature 스캐폴드·오케스트레이터·피처/DB CLAUDE.md) [#25] | 계약·CLAUDE.md·agents·skills·feature/DB CLAUDE.md | core:network 역할 재정의 |
| 2026-07-02 | **AndroidArchi 레퍼런스 스킬 이식** — `26-mobile-eng-class/AndroidArchi`의 하네스 스킬을 Untangle 계약에 맞게 번안해 5종 추가: `api-dto-code-gen`(예시 JSON→피처 데이터 레이어: 피처 소유 Retrofit service+`ApiResult`+all-nullable DTO→non-null internal 도메인+에러 처리 규약), `navigation-conventions`(Nav3 Navigator/NavigationState/chatOverlay 불변식 정본+딥링크 도입 플레이북), `performance-measurement`(JankStats 운영+집계형 JankReporter 개선 경로+Baseline Profile/Macrobenchmark 도입 플레이북+TTI seam 패턴 — 코드 변경 없음, 문서만), `gradle-build-check`(경량 빌드 검증, 코드 수정 턴 종료 전 필수), `verify-screen`(에뮬 화면 vs 디자인 시각 비교). 오케스트레이터 팀-스킬 매핑·feature-module-scaffold·jankstats-engineer에 포인터 갱신. **이식 제외**(근거): make-new-feature-module=feature-module-scaffold 중복, design-to-feature/design-token-sync/compose-component=Figma 파이프라인 부재+디자인 예시 단계, new-project-from-archi=무관, `-ko` 이중 변형=한국어 단일 하네스. **iOS 미러링 스킵** — 순수 Android 구현 디테일 스킬(Retrofit/Nav3/JankStats/Gradle/에뮬레이터)로 모듈 구조·의존성 계약·매트릭스 불변 [TEA-248][#29] | skills·agents·orchestrator·CLAUDE.md | AndroidArchi 스킬 이식 요청 |
| 2026-07-02 | **디자인 스킬 3종 이식** — AndroidArchi 디자인 파이프라인을 Untangle 디자인시스템에 번안: `compose-component`(아톰 9종 인벤토리·토큰 하드 규칙[색 raw 절대 금지/dimens 슬롯 우선/1회성 미세 조정만 리터럴]·파라미터 순서 실코드 정본·Preview 신규 규약), `design-token-sync`(UntangleColors/Type/Shapes/Dimens 슬롯 값 동기화 — Figma MCP·이미지·목업 3입력, 슬롯 구조 변경은 사용자 확인), `design-to-feature`(디자인 스펙→피처 화면 end-to-end — 새 모듈은 오케스트레이터 경유·라우트 vs 오버레이는 navigation-conventions 위임·검증 체인 gradle-build-check→verify-screen). 곧 실제 디자인 제작 예정이라 선구축. iOS 미러링 스킵(순수 Android Compose 구현 디테일, 계약 불변) [TEA-249][#31] | skills | 디자인 파이프라인 이식 요청 |

**실행 방식:** 사용자 선호 — 모든 substantive 작업은 subagent(Agent 도구)로 위임하여 빠르고 효율적으로 진행. 메인 컨텍스트는 조율·종합에 집중.
