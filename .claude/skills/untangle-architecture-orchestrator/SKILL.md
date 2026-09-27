---
name: untangle-architecture-orchestrator
description: "Untangle Android 멀티모듈 아키텍처 구성을 에이전트 팀으로 조율하는 오케스트레이터. build-logic·core·feature 모듈 스캐폴딩/구현, 모듈 간 의존성 배선·검증, vertical slice 경계 강제를 총괄한다. '아키텍처 구성', '모듈 만들어', '멀티모듈 스캐폴딩', '모듈 추가', 'core/feature 구현', '의존성 배선/검증', 'build-logic 셋업', 'network/analytics/jankstats(성능·jank·프레임) 구현' 요청 시 사용. 후속 작업: 모듈/에이전트 추가·수정·보완, 부분 재실행, 이전 결과 기반 개선, 다시 빌드, 의존성 규칙 변경 시에도 반드시 이 스킬을 사용."
---

# Untangle Architecture Orchestrator

Untangle Android 멀티모듈(vertical slice + 공통 API는 core) 아키텍처를 에이전트 팀으로 구축·확장·검증하는 통합 스킬. 리더(이 스킬을 실행하는 메인)가 팀을 구성하고, 팀원들이 공유 작업 목록과 SendMessage로 자체 조율한다.

## 실행 모드: 에이전트 팀

## 팀 구성

| 팀원 | agent_type | model | 담당 | 스킬 | 출력 contracts |
|------|-----------|-------|------|------|------|
| gradle-architect | gradle-architect | opus | build-logic·카탈로그·settings·의존성 그래프 권위 | gradle-convention-setup, module-dependency-contract | `gradle-contracts.md` |
| core-foundation-engineer | core-foundation-engineer | sonnet | common·designsystem·ui·navigation (공유 도메인 모델 없음 #23) | core-module-scaffold, module-dependency-contract, justify-or-remove, navigation-conventions | `core-foundation-api.md` |
| core-data-engineer | core-data-engineer | sonnet | database·datastore·data(공통 API) | core-module-scaffold, module-dependency-contract, justify-or-remove | `core-data-api.md` |
| network-engineer | network-engineer | sonnet | core:network 전송 요소(구성된 Retrofit·인터셉터[Header/Auth]·checkResponse 언랩 헬퍼·error/ 에러 타입·TokenProvider seam; CallAdapter 없음 TEA-250; 서버 통신은 피처 소유) | core-module-scaffold, module-dependency-contract, justify-or-remove, api-dto-code-gen(피처 배선 자문) | `core-network-api.md` |
| analytics-engineer | analytics-engineer | sonnet | core:analytics(logEvent·이벤트·Stub/실구현) + core:ui analytics 확장 | core-module-scaffold, module-dependency-contract, justify-or-remove | `core-analytics-api.md` |
| jankstats-engineer | jankstats-engineer | sonnet | jank/프레임 성능(:app JankStatsModule + core:ui jank 확장) | module-dependency-contract, performance-measurement | `jankstats-setup.md` |
| feature-engineer | feature-engineer | sonnet | 피처 모듈(feature/*) + app 조립 | feature-module-scaffold, module-dependency-contract, justify-or-remove, navigation-conventions, api-dto-code-gen | `feature-nav.md` |
| integration-qa | integration-qa | sonnet | 의존성·계약·빌드 검증(점진적) | module-integration-qa, module-dependency-contract, gradle-build-check, verify-screen(화면 시각 검증 시) | `qa/qa-report-*.md` |

> `model` 열은 각 에이전트 frontmatter의 기본값이다. 호출마다 `model`을 명시하되, 의존성 계약·모듈 경계가 걸린 구현만 opus로 올린다(루트 CLAUDE.md "실행 방식"). 각 팀원은 자신의 `.claude/agents/{name}.md` 정의로 스폰된다.
> **8개 전부를 매번 띄우지 않는다.** 작업 스코프에 맞는 팀원만 스폰한다 — 풀 빌드면 토대팀(foundation+data+network+analytics)+feature, 특정 도메인만 손볼 땐 해당 전담 + gradle-architect + QA. 활성 팀 크기는 5~7을 목표로 스코프로 조절(analytics/jankstats는 cross-cutting이라 최소 빌드엔 생략 가능).
> **공통 스킬(전 에이전트·오케스트레이터 공용):** 착수 전 spec·플랜 확정은 `superpowers:brainstorming` → `superpowers:writing-plans`, 종료 대조는 `superpowers:verification-before-completion`(아래 워크플로우의 브리핑 게이트 참조). 위임 산출물 검증은 `verifying-work-artifacts`(**개인 스킬** `~/.claude/skills/` — 저장소에 없으므로 다른 사람 환경엔 없을 수 있다), iOS 반영 판정은 `cross-repo-parity`. 팀별 매핑 밖의, 팀 전체가 공유하는 절차. **모든 subagent dispatch는 모델을 명시한다**(v6.0.0 규율 — 미지정 시 세션 최상위 티어 상속). **모든 코드 dispatch 프롬프트에 주석 규율을 넣는다** — "internal/private KDoc·서술형 주석 금지, 커밋 전 `gradle-build-check` §2-b `added-comments.sh` 실행, 결과를 보고에 한 줄"(2026-09-10 실측: 규율이 루트 CLAUDE.md 산문에만 있을 때 서브에이전트 둘이 KDoc 20여 줄을 써서 통합 단계에서 전부 지웠다).
> **보조 스킬(AndroidArchi 이식, TEA-248):** 코드 수정 턴의 경량 빌드 검증은 `gradle-build-check`(전체 정합성 QA는 module-integration-qa), 화면 시각 검증은 `verify-screen`, 런타임 네비게이션 불변식·딥링크 정본은 `navigation-conventions`, JSON→피처 데이터 레이어는 `api-dto-code-gen`, 성능 측정 플레이북은 `performance-measurement`.

## 워크플로우

> **브리핑 게이트 (Phase 0 선행):** substantive 요청인데 확정된 spec·플랜이 없으면, 팀을 스폰하기 **전에** `superpowers:brainstorming` → `superpowers:writing-plans`를 먼저 수행한다 — 산출물 계약(코드·문서·프로세스·검증 증거 4범주)·체크 가능 완료 기준·iOS parity 판정을 **GitHub issue 본문**에 기록한다(`.github/ISSUE_TEMPLATE/task.md`가 4범주 망라를 강제하고, 기록처가 `docs/superpowers/`가 아닌 이유는 루트 CLAUDE.md "작업 브리핑" 델타 참조). 이미 확정 플랜이 있는 후속/부분 재실행이면 그것을 따르고, 산출물이 바뀔 때만 갱신한다. Phase 5 종료 보고 시 `superpowers:verification-before-completion`으로 산출물 계약의 모든 항목을 실제 결과와 **대조**(✅/❌)하되, 완료 기준은 "전부 ✅"가 아니라 **"모든 항목이 설명됨"** 이다.

### Phase 0: 컨텍스트 확인 (후속 작업 지원)
1. `_workspace/` 존재 여부 확인.
2. 실행 모드 결정:
   - **`_workspace/` 미존재** → 초기 구축. Phase 1로.
   - **존재 + 부분 수정 요청**(예: "todo에 화면 추가", "core:data에 메서드 추가") → 부분 재실행. 해당 팀원만 스폰, 관련 contracts/모듈만 갱신.
   - **존재 + 새 모듈/큰 변경** → 확장 실행. 기존 `_workspace/`는 보존, 변경 대상 tier만 재실행.
3. 부분 재실행 시 이전 contracts 경로를 팀원 프롬프트에 포함하여 기존 결과를 읽고 호환성을 지키게 한다.

### Phase 1: 준비
1. 사용자 요청에서 대상(전체 구축 / 특정 모듈 / 의존성 변경) 파악.
2. `_workspace/`, `_workspace/contracts/`, `_workspace/qa/` 생성.
3. 확정 스택·모듈 목록·의존성 규칙을 `_workspace/00_spec.md`에 기록(팀 공용 입력). **지금 확정된 것은 기술 스택·모듈 구조·의존성 규칙뿐 — 도메인 모델과 피처 동작은 미확정이므로 placeholder 범위임을 명시.** 정본 의존성은 `module-dependency-contract` 스킬.

### Phase 2: 팀 구성
1. 팀 생성:
   ```
   TeamCreate(team_name: "untangle-arch", members: [
     { name: "gradle-architect",         agent_type: "gradle-architect",         model: "opus", prompt: "토대(build-logic/카탈로그/settings) 구축 + 의존성 그래프 권위. gradle-convention-setup 스킬을 따른다. 완료 시 contracts/gradle-contracts.md 기록 후 엔지니어들에게 알림." },
     { name: "core-foundation-engineer", agent_type: "core-foundation-engineer", model: "sonnet", prompt: "core 토대(common·designsystem·ui·navigation) 구현. 토대 신호 대기 후 시작. 공유 도메인 모델 없음(#23) — 데이터·네트워크 엔지니어와 병렬." },
     { name: "core-data-engineer",       agent_type: "core-data-engineer",       model: "sonnet", prompt: "데이터 계층(database·datastore·data) 구현. 토대(gradle) 후 시작(공유 도메인 모델 선행 없음). network-engineer가 제공하는 전송 요소(구성된 Retrofit·checkResponse 언랩·error/ 예외 계약·TokenProvider)로 자기 Retrofit service(Response<Dto>)를 만들어 runCatching 예외 번역 + ACL 매핑(#25·TEA-250 — 공유 NetworkDataSource·CallAdapter 없음). Repository 공통 API 계약을 contracts에 기록." },
     { name: "network-engineer",         agent_type: "network-engineer",         model: "sonnet", prompt: "core:network 전송 요소(구성된 Retrofit + OkHttp 인터셉터[Header/Auth] + kotlinx Converter + checkResponse 언랩 헬퍼 + error/ 에러 타입[HttpResponseException·HttpResponseStatus·isCommonErrorHandling] + TokenProvider seam) 구현 — CallAdapter 없음(TEA-250), 서버와 직접 대화하지 않고 피처가 Retrofit을 주입받아 자기 service(Response<Dto>)를 만든다(#25, NetworkDataSource·공통 성공 래퍼 없음). 토대(gradle) 후 시작(공유 도메인 모델 선행 없음). 전송 요소 계약을 contracts에 기록 후 feature-engineer에 공유." },
     { name: "analytics-engineer",       agent_type: "analytics-engineer",       model: "sonnet", prompt: "core:analytics(단일 logEvent + Stub/실구현 @Binds) + core:ui의 analytics 확장 구현. core:ui 셸 후 시작. core:ui→core:analytics 매트릭스 추가를 gradle-architect에 요청." },
     { name: "jankstats-engineer",       agent_type: "jankstats-engineer",       model: "sonnet", prompt: "JankStats 성능 모니터링(:app JankStatsModule + core:ui jank 확장) 구현. core:ui·app 셸 후 시작. MainActivity 편집은 feature-engineer와 조율." },
     { name: "feature-engineer",         agent_type: "feature-engineer",         model: "sonnet", prompt: "vertical slice 피처 구조 + app 조립. core 계약 준비 후 시작. 피처끼리는 독립 병렬. 동작은 미확정이므로 placeholder 골격만." },
     { name: "integration-qa",           agent_type: "integration-qa",           model: "sonnet", prompt: "module-integration-qa 스킬로 각 tier 직후 점진 검증. 위반은 책임 엔지니어에게 SendMessage. 양쪽 동시 읽기 원칙." }
   ])
   ```
2. 작업 등록 (tier 의존성 명시):
   ```
   TaskCreate(tasks: [
     { title: "T0 토대 구축",            assignee: "gradle-architect" },
     { title: "T1 core 토대",           assignee: "core-foundation-engineer", depends_on: ["T0 토대 구축"] },
     { title: "T3n core:network",        assignee: "network-engineer",         depends_on: ["T0 토대 구축"] },
     { title: "T3 데이터 계층",          assignee: "core-data-engineer",       depends_on: ["T0 토대 구축","T3n core:network"] },
     { title: "T3a core:analytics(+ui확장)", assignee: "analytics-engineer",   depends_on: ["T1 core 토대"] },
     { title: "QA tier-core",           assignee: "integration-qa",           depends_on: ["T1 core 토대","T3 데이터 계층","T3n core:network","T3a core:analytics(+ui확장)"] },
     { title: "T4 피처", assignee: "feature-engineer",       depends_on: ["T3 데이터 계층","T1 core 토대"] },
     { title: "QA tier-feature",        assignee: "integration-qa",           depends_on: ["T4 피처"] },
     { title: "T5 app 조립",            assignee: "feature-engineer",         depends_on: ["T4 피처"] },
     { title: "T6 JankStats 성능 모니터링", assignee: "jankstats-engineer",     depends_on: ["T5 app 조립","T1 core 토대"] },
     { title: "QA tier-app(전체빌드)",   assignee: "integration-qa",           depends_on: ["T5 app 조립","T6 JankStats 성능 모니터링"] }
   ])
   ```
   > 공유 도메인 모델이 없어(#23) core 토대·네트워크·데이터 계층은 T0(gradle) 이후 서로 **병렬**로 진행한다(선행 model 없음). 피처 2개는 서로 독립이라 feature-engineer가 병렬 진행. QA는 tier마다 삽입(누적 방지).

### Phase 3: tier별 실행 (팀원 자체 조율)
**실행 방식:** 팀원들이 공유 작업 목록에서 작업을 claim하고 의존성을 존중하며 진행. 리더는 모니터링.

**파이프라인 + 팬아웃 흐름:**
```
T0(gradle) ─┬─→ T1(core 토대) ───────────────┐
            ├─→ T3n(network) ─→ T3(데이터 계층) ┤
            └─────────────────────────────────┴─→ QA(core)
                                                   └─→ T4(피처 병렬) ─→ QA(feature) ─→ T5(app) ─→ QA(app/전체빌드)
```
> 공유 도메인 모델이 없어(#23) T0 직후 core 토대·network·데이터 계층이 서로 **병렬**로 열린다(선행 model 없음).

**팀 통신 규칙:**
- gradle-architect: T0 완료 시 `core-*`/`feature-engineer`에게 "토대 준비 + contracts 경로" SendMessage.
- core-foundation-engineer: MVI base/NavKey/designsystem 규약 확정 시 `feature-engineer`에게 공유. (공유 도메인 모델이 없어 데이터/네트워크 엔지니어는 T0 후 곧바로 병렬 시작 — model 완료 대기 없음.)
- core-data-engineer: Repository 공통 API 확정 시 `feature-engineer`에게 시그니처 SendMessage.
- feature-engineer: 공통 API/컴포넌트 부족 시 해당 core 엔지니어에게 "이 시그니처 필요" 요청(우회 구현 금지).
- integration-qa: 위반 발견 즉시 책임 엔지니어(경계면이면 양쪽)에게 SendMessage. tier QA 리포트를 리더에게 요약.

**산출물 경로:**
| 팀원 | 출력 |
|------|------|
| gradle-architect | `build-logic/`, `gradle/libs.versions.toml`, `settings.gradle.kts`, `_workspace/contracts/gradle-contracts.md` |
| core-foundation-engineer | `core/{common,designsystem,ui,navigation}/`, `_workspace/contracts/core-foundation-api.md` |
| core-data-engineer | `core/{database,datastore,data}/`, `_workspace/contracts/core-data-api.md` |
| network-engineer | `core/network/`, `_workspace/contracts/core-network-api.md` |
| analytics-engineer | `core/analytics/`, `core/ui/**/AnalyticsExtensions.kt`, `_workspace/contracts/core-analytics-api.md` |
| jankstats-engineer | `app/**/JankStatsModule.kt`, `core/ui/**/JankStatsExtensions.kt`, `MainActivity`(jank 훅), `_workspace/contracts/jankstats-setup.md` |
| feature-engineer | `feature/*/`, `app/`, `_workspace/contracts/feature-nav.md` |
| integration-qa | `_workspace/qa/qa-report-{tier}.md` |

**리더 모니터링:** 팀원 유휴 알림 수신, 막힌 팀원에 SendMessage 개입/재할당, TaskGet으로 진행률 확인.

### Phase 4: 통합 검증
1. 모든 작업 완료 대기(TaskGet).
2. 최종 QA 리포트(`qa-report-app.md`)와 전체 빌드 결과 Read.
3. 미해소 위반이 있으면 책임 엔지니어에게 1회 추가 수정 요청.
4. 결과 요약: 생성된 모듈, 의존성 그래프 준수 여부, 빌드 상태, 미검증/잔여 위반.

### Phase 5: 정리
1. 팀원 종료 요청(SendMessage) 후 TeamDelete.
2. `_workspace/` 보존(감사 추적).
3. 사용자에게 요약 보고 + 피드백 요청(Phase 7 진화 트리거).
4. 변경 이력(`docs/decisions/changelog.md`) 갱신.

## 데이터 흐름
```
[리더] TeamCreate + TaskCreate
   gradle-architect → gradle-contracts.md ─┐
                                            ↓ (SendMessage 해제)
   core-foundation → core-foundation-api.md ┐
   core-data       → core-data-api.md ──────┤→ feature-engineer → feature-nav.md
                                            ↓
                          integration-qa (각 tier Read + 교차검증 + 빌드)
                                            ↓
                              [리더] 통합 리포트 + 빌드 상태
```

## 에러 핸들링
| 상황 | 전략 |
|------|------|
| 팀원 1명 실패/중지 | 리더 감지 → SendMessage 상태 확인 → 재시작 또는 작업 재할당 |
| 토대(gradle) 실패 | 전체 블로킹이므로 최우선. AGP/Kotlin 버전 불일치면 빌드 에러에 맞춰 수정. 해결까지 하위 tier 보류 |
| 계약 불일치(Repository/NavKey 시그니처) | 우회 금지. 생산자 엔지니어가 정정, QA가 재검증 |
| 빌드 환경 없음(SDK/네트워크) | 정적 의존성·계약 검증으로 대체, "빌드 미검증" 명시 |
| 팀원 간 데이터 충돌 | 출처 병기, 삭제 금지. 의존성 규칙은 `module-dependency-contract`가 정본 |
| 무한 수정 루프 | tier당 QA 재검증 2회 한도. 초과 시 잔여 위반을 리포트에 남기고 진행 |

## 테스트 시나리오
### 정상 흐름
1. 사용자가 "아키텍처 구성/모듈 만들어" 요청.
2. Phase 1에서 스펙·모듈 목록 확정, `_workspace/` 생성.
3. Phase 2에서 스코프별 팀(최소 코어 5인 ~ 최대 8인) + tier 의존 작업 등록.
4. Phase 3에서 T0→T1→(T2∥T3)→피처→app 진행, QA가 tier마다 검증, 위반은 즉시 교정.
5. Phase 4에서 전체 빌드 + 의존성 그래프 준수 확인.
6. 예상 결과: 13개 모듈 + build-logic + app이 의존성 규칙을 지키며 컴파일(또는 빌드 미가능 환경이면 정적 검증 통과).

### 에러 흐름
1. T3에서 core-data-engineer가 Room/KSP 에러로 중지.
2. 리더가 유휴 알림 수신 → SendMessage 상태 확인 → 1회 재시작.
3. 재실패 시 에러를 gradle-architect와 공유(버전 정렬 가능성).
4. 데이터 계층 부분 미완 상태로 피처는 가능한 부분까지 진행, QA가 "core:data 일부 미검증" 명시.
5. 최종 리포트에 미완 항목과 원인 기록.

## 후속 작업 (부분 재실행) 예시
- "feature에 settings 모듈 추가" → gradle-architect(등록) + feature-engineer(구현) + integration-qa(검증)만 스폰. `module-dependency-contract`에 새 행 추가.
- "core:data에 검색 메서드 추가" → core-data-engineer + 영향받는 feature-engineer + QA.
- "의존성 규칙 변경(피처가 X 직접 의존 허용)" → gradle-architect가 매트릭스/convention 수정 후 QA 전체 재검증.
