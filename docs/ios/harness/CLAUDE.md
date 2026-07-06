# Untangle (iOS)

ADHD 사용자의 "적어두기만 하고 시작 못 함"을 AI 생각정리로 해결하는 앱 — **iOS 네이티브(SwiftUI) 포트**.
Android의 멀티모듈 + vertical slice 아키텍처를 이식. 피처 모듈: **chat · todo** (동작 미확정, 구조만 확정).

## 하네스: iOS 멀티모듈 아키텍처

**목표:** Core/Feature 모듈을 vertical slice(+공통 API는 Core)로 스캐폴딩·구현하고, 모듈 간 의존성을 에이전트 팀으로 관리·검증한다. (Android 하네스의 iOS 이식본.)

**트리거:** 아키텍처 구성·모듈 추가/수정·의존성 배선/검증·Tuist 셋업·Core/Feature(TCA) 구현 요청 시 `ios-architecture-orchestrator` 스킬을 사용하라. 단일 파일 질문이나 사소한 편집은 직접 응답 가능.

**작업 브리핑:** substantive 작업 시작 전 `task-briefing` 스킬로 작업 방식·산출물 계약을 브리프로 확정하고, 종료 시 계약과 대조한다.

**의존성 정본:** 모듈 경계·허용 의존성은 `module-dependency-contract` 스킬이 단일 출처다. 매니페스트(`Project.swift`)에 의존성을 선언하기 전 반드시 이 계약을 따른다. 핵심 불변(절대 위반 금지):
- 방향: `App → Feature/* → Core/*`
- `feature ↛ feature`, `core ↛ feature/App`
- 피처는 `Database`/`Preferences`/`Networking`를 **직접 의존**(자기 `Data/` 폴더에서 `@Dependency`로 하위 클라이언트를 조합); 공유 Repository 계층 없음(중복 커지면 추후 재도입). `Networking`은 **전송 요소 제공자**(구성된 전송 `@Dependency`[`HTTPClient`, **throwing**] + `checkResponse` 언랩 헬퍼 + `HttpResponseError`/`HttpResponseStatus`/`HttpErrorType` seam + `TokenProvider` seam)일 뿐 서버와 직접 대화하지 않는다 — network datasource·공통 성공/결과 래퍼(`ApiResult`) 없음(#25·TEA-250). 엔드포인트 서비스·DTO·ACL·에러 번역(피처 `Data/`의 do-catch 3계열=HTTP/오프라인/기타)은 각 피처 소유. 교차 sync는 예정된 `Sync` 모듈(App → Sync → Networking + Database)이 소유(후속, 미구축)
- 공통 도메인 버킷 없음 — 도메인은 피처 `Domain/` 소유(`internal`), 공유 `Model` 모듈 폐기(#23); 진짜 공유 도메인(예: User)만 스코프 `<Feature>Common` 모듈로 제한적 접근
- 피처 내부는 `Presentation/Domain/Data` 폴더, 진입점(Route = `public` View + `public` Reducer)만 `public`, 나머지 `internal`/`package`
- feature 간 이동은 `Navigation`의 `AppRoute` **값** + delegate action으로만(서로 import 금지)

**팀:** tuist-architect · core-foundation-engineer · core-data-engineer · network-engineer · analytics-engineer · performance-engineer · feature-engineer · integration-qa (정의: `.claude/agents/`)

**스택:** SwiftUI · TCA(`@Reducer`) · swift-dependencies(`@Dependency`) · **Tuist**(convention = `ProjectDescriptionHelpers`) · GRDB · `@Shared` · URLSession+async/await+Codable · Firebase(Analytics) · MetricKit/Instruments · **iOS 17+ / Swift 6**.

**확정 축:** Native Swift 재작성 · iOS 17+ · TCA · Tuist. (KMP 아님 — 철학·구조만 이식, 로직은 Swift 재구현.)

**Apple 정합성:** 토대(SwiftUI·NavigationStack·URLSession·Swift Concurrency·Swift Testing·MetricKit)는 **100% Apple 공식**. 아키텍처 계층(TCA·swift-dependencies·GRDB·Tuist·@Shared)은 **Android 미러링 목적의 의도적 서드파티** — "Apple이 권장한다"고 표기 금지. (감사 상세: `docs/ios/iOS-Porting-Guide.md` §18)

**정본 가이드:** `docs/ios/iOS-Porting-Guide.md` — Android↔iOS 매핑 테이블·모듈 인벤토리·의존성 계약(iOS 판)·이식 플레이북·버전 핀·Apple 정합성 감사·Tuist 락인 가드레일. Kotlin→Swift 포팅 시 이 문서를 먼저 본다.

**변경 이력:**
| 날짜 | 변경 내용 | 대상 | 사유 |
|------|----------|------|------|
| 2026-07-01 | 하네스 이식 초판 — Android 하네스(agents 8 + skills 6 + 오케스트레이터)를 iOS(Tuist·TCA·GRDB·swift-dependencies)로 이식. iOS `CLAUDE.md` + 의존성 계약(iOS 판) + 정본 가이드 구비 | 전체 | Android 아키텍처 iOS 이식 |
| 2026-07-02 | `Model` 모듈 제거(도메인 피처 소유)[#23] + `Network` 전송 요소 제공자로 재설계(NetworkDataSource·성공 래퍼·공유 DTO 폐기, `ApiResult`/`TokenProvider` seam)[#25] + inbox 제거 반영(chat·todo 2피처)[TEA-245] | CLAUDE.md·계약 스킬·README·bootstrap | Android 하네스 미러링 |
| 2026-07-02 | **네트워크 에러 계약 전환(Android TEA-250 [#32] 미러)** — 결과 래퍼(`ApiResult<T>`) 폐기 → **throwing 계약**: `HTTPClient.send`는 raw `(Data, URLResponse)`를 throws 반환(`URLError`=오프라인/전송은 무매핑 전파) + `checkResponse` 언랩(2xx→body / 비2xx→`HttpResponseError`: `HttpResponseStatus`·rawCode·url·에러 본문) + 피처 `Data/`가 3계열(HTTP/오프라인/기타)→도메인 에러 번역 단일 지점 + `HttpErrorType` seam(키 관례 `api.<feature>.<reason>`·`matchErrorTypeOrNil`·`isCommonErrorHandling`). `Network`→`Networking` rename. 전송 소유권 불변(전송=Networking, 엔드포인트/DTO/ACL/에러 번역=피처) | CLAUDE.md·계약 스킬·core-network-api·가이드 | Android TEA-250 에러 계약 전환 parity 미러 |
| 2026-07-02 | **Android 하네스 스킬 8종 미러(TEA-248/TEA-249)** — AndroidArchi/디자인 파이프라인 스킬 8종을 iOS 하네스에 번안 추가(스킬 6→14): `navigation-conventions`·`api-dto-code-gen`·`performance-measurement`·`build-check`(gradle-build-check 대응)·`verify-screen`·`swiftui-component`(compose-component 대응)·`design-token-sync`·`design-to-feature`. `ios-architecture-orchestrator` 팀-스킬 매핑 갱신(+팀 표 stale 이름 정정: Model 제거·Network→Networking·Analytics→AnalyticsKit). TEA-252 §2-A(:baselineprofile)는 iOS 미반영(사용자 결정 — Baseline Profile은 Android ART 전용) | .claude/skills/*·ios-architecture-orchestrator | Android 하네스 스킬 parity 미러 |

**실행 방식:** 사용자 선호 — 모든 substantive 작업은 subagent(Agent 도구)로 위임하여 빠르고 효율적으로 진행. 메인 컨텍스트는 조율·종합에 집중.
