---
name: ios-architecture-orchestrator
description: "Untangle iOS(SwiftUI+TCA+Tuist) 멀티모듈 아키텍처 구성을 에이전트 팀으로 조율하는 오케스트레이터. Tuist 토대·core·feature(TCA) 모듈 스캐폴딩/구현, 모듈 간 의존성 배선·검증, vertical slice 경계 강제를 총괄한다. '아키텍처 구성', '모듈 만들어', '멀티모듈 스캐폴딩', '모듈 추가', 'core/feature(TCA) 구현', '의존성 배선/검증', 'Tuist 셋업', 'GRDB/Network/Analytics/성능 구현' 요청 시 사용. 후속 작업: 모듈/에이전트 추가·수정·보완, 부분 재실행, 이전 결과 기반 개선, 다시 빌드(tuist generate/build), 의존성 규칙 변경 시에도 반드시 이 스킬을 사용."
---

# iOS Architecture Orchestrator

Untangle iOS 멀티모듈(vertical slice + 공통 API는 core, SwiftUI+TCA+Tuist) 아키텍처를 에이전트 팀으로 구축·확장·검증하는 통합 스킬. 리더(이 스킬을 실행하는 메인)가 팀을 구성하고, 팀원들이 공유 작업 목록과 SendMessage로 자체 조율한다. 정본 스택은 `docs/ios/iOS-Porting-Guide.md`, 정본 의존성은 `module-dependency-contract` 스킬.

## 실행 모드: 에이전트 팀

## 팀 구성

| 팀원 | agent_type | model | 담당 | 스킬 | 출력 contracts |
|------|-----------|-------|------|------|------|
| tuist-architect | tuist-architect | opus | Tuist(ProjectDescriptionHelpers/Module·Modules)·Package.swift·Workspace·mise·.swiftlint.yml·의존성 그래프 권위 | module-dependency-contract | `tuist-contracts.md` |
| core-foundation-engineer | core-foundation-engineer | opus | Common·DesignSystem·UI·Navigation(AppRoute 값 enum) (공유 Model 없음 #23) | module-dependency-contract, navigation-conventions, swiftui-component, design-token-sync | `core-foundation-api.md` |
| core-data-engineer | core-data-engineer | opus | Database(GRDB record/AppDatabase/`@DependencyClient`)·Preferences(`@Shared`) | module-dependency-contract | `core-data-api.md` |
| network-engineer | network-engineer | opus | Networking 전송 요소(HTTPClient throwing·checkResponse 언랩·HttpErrorType/TokenProvider seam; 엔드포인트/DTO/ACL·에러 번역은 피처 소유 TEA-250) | module-dependency-contract, api-dto-code-gen(피처 배선 자문) | `core-network-api.md` |
| analytics-engineer | analytics-engineer | opus | AnalyticsKit(단일 `AnalyticsClient` + Stub/Firebase 구현 타깃) + UI의 `.trackScreen` 확장 | module-dependency-contract | `core-analytics-api.md` |
| performance-engineer | performance-engineer | opus | 성능(App: MetricKit 구독·Firebase Perf·CADisplayLink 게이트 + UI: `.trackScroll`·OSSignposter) | module-dependency-contract, performance-measurement | `perf-setup.md` |
| feature-engineer | feature-engineer | opus | Chat·Todo(TCA `@Reducer`+View) + App 합성 | feature-module-scaffold, module-dependency-contract, navigation-conventions, api-dto-code-gen | `feature-nav.md` |
| integration-qa | integration-qa | opus | 의존성·계약·빌드 검증(점진적) | module-integration-qa, module-dependency-contract, build-check, verify-screen(화면 시각 검증 시) | `qa/qa-report-*.md` |

> 모든 Agent/TeamCreate 호출에 `model: "opus"`를 명시한다.
> **8개 전부를 매번 띄우지 않는다.** 작업 스코프에 맞는 팀원만 스폰한다 — 풀 빌드면 토대팀(foundation+data+network+analytics)+feature, 특정 도메인만 손볼 땐 해당 전담 + tuist-architect + QA. 활성 팀 크기는 5~7을 목표로 조절(analytics/performance는 cross-cutting이라 최소 빌드엔 생략 가능).

> **공통 스킬(전 에이전트·오케스트레이터 공용):** substantive 작업 시작 전 산출물 계약·완료 기준을 브리프로 확정하고 종료 시 대조하는 `task-briefing`(아래 브리핑 게이트 참조). 팀별 매핑 밖의, 팀 전체가 공유하는 절차.
> **보조 스킬(Android 하네스 미러):** 코드 수정 턴의 경량 빌드 검증은 `build-check`(전체 정합성 QA는 module-integration-qa), 시뮬레이터 화면 시각 검증은 `verify-screen`, 런타임 네비게이션 불변식(AppRoute·@Presents 오버레이·delegate 라우팅)·딥링크 정본은 `navigation-conventions`, 예시 JSON→피처 데이터 레이어(URLSession service·checkResponse·Codable DTO·ACL·에러 번역)는 `api-dto-code-gen`, 성능 측정 플레이북(MetricKit·Firebase Perf·CADisplayLink·OSSignposter)은 `performance-measurement`. **디자인 파이프라인:** 컴포넌트 1개는 `swiftui-component`, 토큰 값 동기화는 `design-token-sync`, 디자인→피처 end-to-end 오케스트레이션은 `design-to-feature`(내부에서 위 스킬들을 순서 배선).

## 워크플로우

> **브리핑 게이트 (Phase 0 선행):** substantive 요청인데 확정된 브리프(`task-briefing`)가 없으면, 팀을 스폰하기 **전에** `task-briefing` 절차를 먼저 수행한다 — 산출물 계약(코드·문서·프로세스·검증 증거)·체크 가능 완료 기준·Android parity 판정(3분기: 비대상/스킵+근거/대상→미러 issue)을 브리프로 고정하고 GitHub issue 본문에 기록한다. Android발 미러 issue가 트리거한 작업이면 그 issue의 산출물 계약을 브리프로 사용한다(`docs/ios/harness/` 스냅샷 동기화 포함). 이미 확정 브리프가 있는 후속/부분 재실행이면 그 브리프를 따르고, 산출물이 바뀔 때만 갱신한다. Phase 5 종료 보고 시 산출물 계약의 모든 행을 실제 결과와 **대조**(✅/❌)한다.

### Phase 0: 컨텍스트 확인 (후속 작업 지원)
1. `_workspace/` 존재 여부 확인.
2. 실행 모드 결정:
   - **`_workspace/` 미존재** → 초기 구축. Phase 1로.
   - **존재 + 부분 수정 요청**(예: "Todo에 화면 추가", "NoteDatabase에 메서드 추가") → 부분 재실행. 해당 팀원만 스폰, 관련 contracts/모듈만 갱신.
   - **존재 + 새 모듈/큰 변경** → 확장 실행. 기존 `_workspace/` 보존, 변경 대상 tier만 재실행.
3. 부분 재실행 시 이전 contracts 경로를 팀원 프롬프트에 포함하여 기존 결과를 읽고 호환성을 지키게 한다.

### Phase 1: 준비
1. 사용자 요청에서 대상(전체 구축 / 특정 모듈 / 의존성 변경) 파악.
2. `_workspace/`, `_workspace/contracts/`, `_workspace/qa/` 생성.
3. 확정 스택·모듈 목록·의존성 규칙을 `_workspace/00_spec.md`에 기록(팀 공용 입력). **지금 확정된 것은 기술 스택·모듈 구조·의존성 규칙뿐 — 도메인 모델과 피처 동작은 미확정이므로 placeholder 범위임을 명시.** 정본 의존성은 `module-dependency-contract`, 정본 스택/매핑은 `iOS-Porting-Guide.md`.

### Phase 2: 팀 구성
1. 팀 생성:
   ```
   TeamCreate(team_name: "untangle-ios-arch", members: [
     { name: "tuist-architect",           agent_type: "tuist-architect",           model: "opus", prompt: "Tuist 토대(ProjectDescriptionHelpers/Module.swift·Modules.swift + Tuist/Package.swift + Workspace.swift + mise.toml + .swiftlint.yml) 구축 + 의존성 그래프 권위. Module.feature/Module.core 팩토리로 convention 대응. tuist generate green 후 contracts/tuist-contracts.md 기록·엔지니어에 알림." },
     { name: "core-foundation-engineer",  agent_type: "core-foundation-engineer",  model: "opus", prompt: "core 토대(Common·DesignSystem·UI·Navigation) 구현. 토대 신호 대기 후 시작. 공유 Model 없음(#23) — 도메인은 피처 Domain/ 소유. Navigation은 AppRoute 값 enum(chat·todo, feature 간 값 이동)." },
     { name: "core-data-engineer",        agent_type: "core-data-engineer",        model: "opus", prompt: "Database(GRDB record + AppDatabase migrator + @DependencyClient, ValueObservation→AsyncStream; record는 Database 소유·record↔도메인 ACL은 피처 Data/) + Preferences(@Shared 키/전략) 구현. T0 후 착수(공유 Model 없음). liveValue/testValue(인메모리 DatabaseQueue) 계약을 contracts에 기록." },
     { name: "network-engineer",          agent_type: "network-engineer",          model: "opus", prompt: "Networking 전송 요소(#25·TEA-250): HTTPClient @DependencyClient throws — baseURL/헤더/auth/logging 은닉, raw (Data, URLResponse) 반환 + checkResponse throws 언랩 헬퍼 + HttpResponseError/HttpResponseStatus/HttpErrorType seam + TokenProvider seam; 결과 래퍼(ApiResult)·datasource·엔벨로프·공유 DTO 없음, URLError 무매핑 전파. 엔드포인트/DTO/ACL/에러 번역은 피처 Data/ 소유. T0 후 착수. 전송 계약만 contracts에 기록·feature에 공유." },
     { name: "analytics-engineer",        agent_type: "analytics-engineer",        model: "opus", prompt: "Analytics(단일 AnalyticsClient 인터페이스 + screenView 확장 + Stub previewValue/미구현 testValue + Firebase 구현 타깃 liveValue) + UI의 .trackScreen 확장 구현. UI 셸 후 시작. UI→Analytics 매트릭스 추가를 tuist-architect에 요청." },
     { name: "performance-engineer",      agent_type: "performance-engineer",      model: "opus", prompt: "성능(App: MXMetricManagerSubscriber 구독·Firebase Perf·CADisplayLink 게이트 + UI: .trackScroll·OSSignposter 확장) 구현. UI·App 셸 후 시작. UntangleApp/AppDelegate 편집은 feature-engineer와 조율." },
     { name: "feature-engineer",          agent_type: "feature-engineer",          model: "opus", prompt: "vertical slice 피처(Chat·Todo TCA @Reducer+View, Presentation/Domain/Data 폴더; 도메인은 피처 Domain/ 소유, 원격은 Data/ own 서비스가 주입 transport(HTTPClient throws)로 checkResponse 언랩) + App 합성(AppFeature: Todo 루트 + Chat 시트(@Presents), StackState는 향후 pushed 피처용 빈 준비 + DI liveValue + FirebaseApp.configure). core 계약 준비 후 시작. 2피처 독립 병렬. 동작 미확정이므로 placeholder 골격만." },
     { name: "integration-qa",            agent_type: "integration-qa",            model: "opus", prompt: "module-integration-qa 스킬로 각 tier 직후 점진 검증(tuist graph·inspect implicit·swiftlint --strict·tuist build). 위반은 책임 엔지니어에 SendMessage. 양쪽 동시 읽기 원칙." }
   ])
   ```
2. 작업 등록 (tier 의존성 명시):
   ```
   TaskCreate(tasks: [
     { title: "T0 Tuist 토대",           assignee: "tuist-architect" },
     { title: "T1 core 토대",            assignee: "core-foundation-engineer", depends_on: ["T0 Tuist 토대"] },
     { title: "T2 데이터 계층",          assignee: "core-data-engineer",       depends_on: ["T0 Tuist 토대"] },
     { title: "T2n Network(전송 요소)",  assignee: "network-engineer",         depends_on: ["T0 Tuist 토대"] },
     { title: "T2a Analytics(+UI확장)",  assignee: "analytics-engineer",       depends_on: ["T1 core 토대"] },
     { title: "QA tier-core",           assignee: "integration-qa",           depends_on: ["T1 core 토대","T2 데이터 계층","T2n Network(전송 요소)","T2a Analytics(+UI확장)"] },
     { title: "T3 피처 Chat/Todo",       assignee: "feature-engineer",         depends_on: ["T2 데이터 계층","T2n Network(전송 요소)","T1 core 토대"] },
     { title: "QA tier-feature",        assignee: "integration-qa",           depends_on: ["T3 피처 Chat/Todo"] },
     { title: "T4 App 합성",            assignee: "feature-engineer",         depends_on: ["T3 피처 Chat/Todo"] },
     { title: "T5 성능 모니터링",         assignee: "performance-engineer",     depends_on: ["T4 App 합성","T1 core 토대"] },
     { title: "QA tier-app(전체빌드)",   assignee: "integration-qa",           depends_on: ["T4 App 합성","T5 성능 모니터링"] }
   ])
   ```
   > Model 제거(#23)로 선행 의존이 사라짐 — core 토대·데이터·네트워크는 T0(Tuist) 이후 **병렬**. 피처 2개(Chat·Todo)는 독립이라 feature-engineer가 병렬 진행. QA는 tier마다 삽입(누적 방지).

### Phase 3: tier별 실행 (팀원 자체 조율)
**실행 방식:** 팀원들이 공유 작업 목록에서 작업을 claim하고 의존성을 존중하며 진행. 리더는 모니터링.

**파이프라인 + 팬아웃 흐름:**
```
T0(tuist) ─┬─→ T1(core 토대) ────┐
           ├─→ T2(데이터 계층) ───┤
           └─→ T2n(Network 전송) ─┴─→ QA(core)
                                      └─→ T3(피처 Chat·Todo ×2 병렬) ─→ QA(feature) ─→ T4(App) ─→ QA(app/전체빌드)
```

**병렬화 규칙 (#45 — 의존성이 안 꼬이는 한 최대 병렬):**
1. **계약 선행(contract-first) 병렬화** — 미러 issue처럼 스펙/브리프가 생산자-소비자 경계 시그니처를 **선확정**한 작업은, 생산자(core) 구현 완료를 기다리지 말고 소비자(feature) 재배선을 동시에 시작할 수 있다. 이때 계약의 정본은 스펙/브리프(issue 본문)이고, 생산자 완료 시 시그니처 드리프트는 QA가 대조한다. 스펙이 시그니처를 못 박지 못한 신규 설계는 기존 tier 순서 유지.
2. **피처 슬라이스 분할 스폰** — 독립 피처(Chat·Todo)가 둘 다 대상이면 feature-engineer를 **슬라이스당 1인** 병렬 스폰. 스폰 프롬프트에 파일 소유권을 명시: 각자 자기 `feature/<F>/**`만 수정, `App/`·공유 계약 문서(`feature-nav.md`)는 **단일 작성자**를 리더가 지정(나머지는 delta 텍스트 반환 → 지정 작성자/리더가 병합).
3. **동일 파일 2-작성자 금지** — 병렬 에이전트 간 공유 표면(`App/`, `_workspace/contracts/`, `CLAUDE.md`, 하네스 스킬)은 소유권 표를 스폰 프롬프트에 박는다. 소유권 없는 병렬화는 충돌로 역효과.
4. **리더 작업의 병렬화** — 에이전트 실행 중 리더가 할 문서 작업(CLAUDE.md 변경 이력 초안·contracts 병합 준비·미러 issue 초안)은 대기하지 말고 병행한다. QA 점진 검증(기존)도 완료된 tier부터 즉시.

**팀 통신 규칙:**
- tuist-architect: T0(`tuist generate` green) 시 `core-*`/`feature-engineer`에 "토대 준비 + contracts 경로" SendMessage.
- core-foundation-engineer: TCA reducer 규약·`AppRoute` enum(chat·todo)·DesignSystem 토큰을 `feature-engineer`에 공유. (데이터·네트워크는 공유 Model이 없어 T0 후 병렬 착수 — #23.)
- core-data-engineer / network-engineer: `@DependencyClient`·transport(`HTTPClient` throws/`checkResponse`/`HttpResponseError`/`TokenProvider`) 계약 확정 시 `feature-engineer`에 시그니처(클로저 파라미터/반환, 서비스는 피처 Data/ 소유) SendMessage.
- feature-engineer: 공통 클라이언트/컴포넌트 부족 시 해당 core 엔지니어에 "이 시그니처 필요" 요청(우회 구현 금지).
- integration-qa: 위반 발견 즉시 책임 엔지니어(경계면이면 양쪽)에 SendMessage. tier QA 리포트를 리더에 요약.

**산출물 경로:**
| 팀원 | 출력 |
|------|------|
| tuist-architect | `Tuist/ProjectDescriptionHelpers/{Module,Modules}.swift`, `Tuist/Package.swift`, `Workspace.swift`, `mise.toml`, `.swiftlint.yml`, `_workspace/contracts/tuist-contracts.md` |
| core-foundation-engineer | `core/{Common,DesignSystem,UI,Navigation}/`, `_workspace/contracts/core-foundation-api.md` |
| core-data-engineer | `core/{Database,Preferences}/`, `_workspace/contracts/core-data-api.md` |
| network-engineer | `core/Network/`, `_workspace/contracts/core-network-api.md` |
| analytics-engineer | `core/Analytics/`, `core/UI/Sources/UI/*Analytics*.swift`, `_workspace/contracts/core-analytics-api.md` |
| performance-engineer | `App/Sources/App/*Metric*.swift`, `core/UI/Sources/UI/*Perf*.swift`, `UntangleApp`/`AppDelegate`(성능 훅), `_workspace/contracts/perf-setup.md` |
| feature-engineer | `feature/{Chat,Todo}/`, `App/`, `_workspace/contracts/feature-nav.md` |
| integration-qa | `_workspace/qa/qa-report-{tier}.md` |

**리더 모니터링:** 팀원 유휴 알림 수신, 막힌 팀원에 SendMessage 개입/재할당, TaskGet으로 진행률 확인.

### Phase 4: 통합 검증
1. 모든 작업 완료 대기(TaskGet).
2. 최종 QA 리포트(`qa-report-app.md`)와 전체 빌드(`tuist build`) 결과 Read.
3. 미해소 위반이 있으면 책임 엔지니어에 1회 추가 수정 요청.
4. 결과 요약: 생성된 모듈, 의존성 그래프 준수 여부(`tuist graph`/`inspect implicit`), 빌드 상태, 미검증/잔여 위반.

### Phase 5: 정리
1. 팀원 종료 요청(SendMessage) 후 TeamDelete.
2. `_workspace/` 보존(감사 추적).
3. 사용자에게 요약 보고 + 피드백 요청.
4. `iOS-Porting-Guide.md`/iOS `CLAUDE.md`(승격 시) 변경 이력 갱신.

## 데이터 흐름
```
[리더] TeamCreate + TaskCreate
   tuist-architect → tuist-contracts.md ────┐
                                            ↓ (SendMessage 해제)
   core-foundation → core-foundation-api.md ┐
   core-data       → core-data-api.md ──────┤→ feature-engineer → feature-nav.md
   network         → core-network-api.md ───┤
                                            ↓
                          integration-qa (각 tier Read + 교차검증 + tuist build)
                                            ↓
                              [리더] 통합 리포트 + 빌드 상태
```

## 에러 핸들링
| 상황 | 전략 |
|------|------|
| 팀원 1명 실패/중지 | 리더 감지 → SendMessage 상태 확인 → 재시작 또는 작업 재할당 |
| 토대(Tuist) 실패 | 전체 블로킹이므로 최우선. `Package.resolved`/버전 핀 불일치면 `tuist generate` 에러에 맞춰 수정. 해결까지 하위 tier 보류 |
| 계약 불일치(`@DependencyClient`/`AppRoute`/reducer 시그니처) | 우회 금지. 생산자 엔지니어가 정정, QA가 재검증. DI는 런타임이라 컴파일이 못 잡음 — 명시 검증 필수 |
| 빌드 환경 없음(Xcode/네트워크) | 정적 의존성·계약 검증(`tuist graph`/`inspect`/`swiftlint`)으로 대체, "빌드 미검증" 명시 |
| 팀원 간 데이터 충돌 | 출처 병기, 삭제 금지. 의존성 규칙은 `module-dependency-contract`가 정본 |
| 무한 수정 루프 | tier당 QA 재검증 2회 한도. 초과 시 잔여 위반을 리포트에 남기고 진행 |

## 테스트 시나리오
### 정상 흐름
1. 사용자가 "iOS 아키텍처 구성/모듈 만들어" 요청.
2. Phase 1에서 스펙·모듈 목록 확정, `_workspace/` 생성.
3. Phase 2에서 스코프별 팀(최소 코어 5인 ~ 최대 8인) + tier 의존 작업 등록.
4. Phase 3에서 T0→(T1∥T2∥T2n)→피처→App 진행, QA가 tier마다 검증, 위반은 즉시 교정.
5. Phase 4에서 `tuist build` 전체 + 의존성 그래프 준수 확인.
6. 예상 결과: 11개 모듈(8 core + 2 feature + App) + Tuist 토대가 의존성 규칙을 지키며 `tuist generate`/빌드(또는 빌드 미가능 환경이면 정적 검증 통과).

### 에러 흐름
1. T2에서 core-data-engineer가 GRDB 마이그레이션/Sendable 에러로 중지.
2. 리더가 유휴 알림 수신 → SendMessage 상태 확인 → 1회 재시작.
3. 재실패 시 에러를 tuist-architect와 공유(버전 핀/`productTypes` 가능성).
4. 데이터 계층 부분 미완이면 피처는 가능한 부분까지 진행, QA가 "Database 일부 미검증" 명시.
5. 최종 리포트에 미완 항목과 원인 기록.

## 후속 작업 (부분 재실행) 예시
- "feature에 Settings 모듈 추가" → tuist-architect(Module 등록·Modules enum) + feature-engineer(구현) + integration-qa(검증)만 스폰. `module-dependency-contract`에 새 행 추가.
- "NoteDatabase에 검색 메서드 추가" → core-data-engineer + 영향받는 feature-engineer + QA.
- "의존성 규칙 변경(피처가 X 직접 의존 허용)" → tuist-architect가 매트릭스/`Module` 팩토리/`.swiftlint.yml` 수정 후 QA 전체 재검증.
