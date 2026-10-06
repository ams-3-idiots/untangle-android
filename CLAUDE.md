# Untangle

ADHD 사용자의 "적어두기만 하고 시작 못 함"을 AI 생각정리로 해결하는 Android 앱.
멀티모듈 + vertical slice 아키텍처. 피처 모듈: **login · chat · todo · plan · timer · settings · notification · widget**(notification·widget은 앱 화면이 없다). 서버 동기화는 피처가 아닌 최상위 `:sync` 층이다. 제품 동작 정본은 Android 저장소 밖의 Untangle-Project(`/Users/beom/Desktop/Untangle-Project`, 원격 없음)에 있다: 기능별 동작은 테크스펙 카탈로그 `techspec/specs/index.md`와 각 기능 폴더, 경험 원칙은 위키 `wiki/02-디자인/핵심-경험-원칙.md`. 화면과 문구의 정본은 Figma다.

**스택:** Compose · Navigation 3 · Hilt · Room · Preference DataStore · Retrofit+OkHttp+kotlinx.serialization · 팀 백엔드 REST API(`api.gbstudio.kr`) · build-logic convention plugins · minSdk 28 / compileSdk 36 / Java 17.

## 하네스

**트리거:** 모듈 추가/수정·의존성 배선·build-logic·core/feature 구현 요청은 `untangle-workflow` 스킬 절차로 한다 — 구현은 태스크마다 `implementer`, 문서는 `doc-updater`, 의존성 규칙은 `module-dependency-contract` 스킬이 정본이다. 단일 파일 질문이나 사소한 편집은 직접 응답 가능.

**작업 브리핑:** substantive 작업의 spec은 Untangle-Project 테크스펙에서 나뉘어 내려온 **GitHub issue 본문**이다. 계획은 `code-explorer`(현황 추적) → 필요하면 `architect`(구조 결정)·`code-architect`(청사진) → `planner`(플랜) 에이전트로 세우고, 리뷰는 태스크마다 `kotlin-reviewer`, PR 전에 `kotlin-reviewer`·`silent-failure-hunter`·`comment-analyzer`로 한다 — 호출 조건과 구현 중 바뀐 점·브랜치·커밋·PR 절차는 `untangle-workflow` 스킬을 따른다. 에이전트는 사용자와 대화하지 못하므로 질문은 메인이 한다. 플랜은 스크래치패드에만 둔다(저장소 안에 브리프 파일 금지). issue 없는 substantive 작업은 설계를 사용자에게 승인받은 뒤 착수한다 — **정보성 질문·단일 파일 사소 수정**(오타·주석·한 줄 값 조정)은 면제. 별도 검증 단계는 두지 않는다 — 외부 증거는 `gradle-build-check`(빌드)와 디스크 대조(위임 산출물)가 맡는다.

**경로별 규율:** 빌드 검증·테스트 범위·주석·구조 근거·문자열 리소스·모듈 의존성·모듈 문서·하네스 변경 규율은 `.claude/rules/`에 있고, 그 경로의 파일을 `Read`할 때 로드된다. Bash(`sed`·`cat`)로 읽거나 고치면 로드되지 않으므로, 규율이 걸린 파일은 `Read`(범위 지정 가능)로 연 뒤 고친다.

**학습 기록:** 코드를 어떻게 쓰고 도구를 어떻게 다루는가(오류의 원인과 해법·우회·여러 모듈에 걸친 작성 관례)는 자동 메모리가 아니라 `learn-eval` 스킬로 `.claude/rules/`·`.claude/skills/`에 둔다. 자동 메모리에는 사용자·선호·피드백·진행 상태·외부 자원 위치만 쓴다.

**iOS 병행 포트:** 동일 제품의 iOS 네이티브 포트를 별도 저장소 `/Users/beom/Documents/IOS/Untangle`에서 병행 개발한다. **Android가 아키텍처 정본**이고 iOS가 미러다. **Android 구현을 마치고 PR을 올릴 때** `cross-repo-parity` 스킬로 iOS 반영을 판정하고, Android 특화가 아니면 iOS 저장소에 issue를 자동 생성한다(사용자 별도 지시 불요).

**변경 이력:** `docs/decisions/changelog.md` — 구조·계약·제품 결정 이력 전량. 루트는 매 세션 로드되므로 이력은 여기 두지 않으며, 새 행도 그 파일에 쓴다. 현재 규칙은 이력이 아니라 정본 3층(테스트 · 모듈 `CLAUDE.md` · 그 자리 주석)에서 찾는다.

**실행 방식:** 사용자 선호 — 모든 substantive 작업은 subagent(Agent 도구)로 위임하여 빠르고 효율적으로 진행. 메인 컨텍스트는 조율·종합에 집중. 비용은 **출력이 아니라 컨텍스트 재전송**이 지배하므로(실측 2026-09-19, message id 기준: 캐시읽기 75% · 캐시쓰기 15% · 출력 10%) 아래를 지킨다.
- **대기를 폴링으로 하지 않는다** — 다른 세션·빌드·CI의 완료를 기다릴 때 `git status`류를 반복 호출하면 호출 한 번마다 전체 컨텍스트를 다시 읽는다(실측: 한 세션의 API 호출 794회 중 693회가 `git status -s | wc -l`이었다). `Monitor` 도구나 백그라운드 Bash의 `until` 루프를 쓰면 하네스가 완료 시 자동으로 재호출하므로 대기가 컨텍스트 밖에서 일어난다.
- **세션은 issue 하나 단위로 끊고, 1시간 넘게 쉰 큰 세션은 이어가지 않는다** — 캐시읽기는 턴별 컨텍스트의 합이라 세션이 길어지면 비용이 턴 수의 제곱에 가깝게 자란다(실측: 말기 컨텍스트 55만 토큰). 프로젝트 설정 `autoCompactWindow`(300K)가 자동 압축으로 상한을 걸지만 압축은 작업 도중에도 일어나므로, Stop 훅(`.claude/hooks/suggest-compact.py`)이 200K부터 알리면 작업 단위가 끝난 자리에서 `/compact`하거나 새 세션으로 옮긴다. 캐시는 1시간이면 만료되고, 그 뒤 첫 턴은 컨텍스트 전체를 쓰기 단가로 다시 낸다(실측: 메인 세션 캐시쓰기의 45%가 이 재기록). 쉬었다 돌아오면 새 세션에서 issue·브랜치를 읽고 시작한다.
- **dispatch 모델은 작업 성격으로 고르고, 모든 dispatch에 명시한다** — 구현은 sonnet이 기본이고, 의존성 계약·모듈 경계가 걸린 구현만 opus로 올린다(실측: opus 실행이 서브에이전트 턴의 31%로 비용의 52%를 썼다). 프로젝트 에이전트는 프론트매터의 `model:`이 기본값이고 dispatch의 `model`이 그것을 덮는다. 모델을 적지 않은 내장 에이전트는 세션 최상위 티어를 상속한다(실측: 한 실행의 reviewer 26개가 전부 top tier로 돌았다). **파일·패턴이 정해진 조회는 서브에이전트를 쓰지 않는다** — 메인에서 `grep`·`sed -n`으로 직접 읽는다. 탐색처럼 중간 산출물이 크고 결론만 필요한 작업이 위임의 제자리다.
- **서브에이전트는 가볍게 띄우고 좁게 읽힌다** — 서브에이전트 캐시읽기의 43%가 시작 컨텍스트 × 턴 수다. 프로젝트 에이전트는 `tools:`로 도구를 제한해 두었고(실험: 시작 39K → 24K, Skill 도구의 스킬 목록만 13K) 새 에이전트도 그렇게 만든다. 내장 `general-purpose`보다 프로젝트 에이전트나 `Explore`를 먼저 고른다. dispatch 프롬프트에는 **파일 경로·심볼·검증 명령**을 적어 탐색 턴을 없애고, 파일은 통째로 읽지 않고 `grep -n`으로 찾은 범위만 읽게 한다(실측: 서브에이전트 tool_result의 56%가 호출당 평균 13KB짜리 Read).
