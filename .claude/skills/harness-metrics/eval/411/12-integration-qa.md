---
pr: 411
branch: "beom84/issue-404"
agent_type: "integration-qa"
model: "opus"
description: "타이머 화면 구현 코드 리뷰"
dispatched_at: "2026-09-16T10:09:23.907Z"
ended_at: "2026-09-16T10:23:17.901Z"
calls: 41
base_commit: "2061254780cc9b71087e2c72d99511ab4ba59325"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/4aea312f-cb7b-4a67-93d1-7ad51fd546c1/subagents/agent-aa95eb60addb1818d.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer-ui`입니다(브랜치 `beom84/issue-405`, base는 `beom84/issue-404`). 세 에이전트가 병렬로 만든 산출물을 방금 합쳤습니다. **읽기만 하고 파일을 고치지 마세요** — 발견한 문제를 보고하면 제가 고칩니다.

검토 대상은 `git diff beom84/issue-404...HEAD`와 미커밋 변경 전부입니다(커밋은 아직 없으니 `git diff beom84/issue-404` + `git status`의 untracked 파일을 보세요). 이슈는 #405(집중 타이머 준비·진행·정지·완료·휴식 화면)입니다.

## 무엇을 봐야 하는가 (중요한 순서)

1. **정확성 결함** — 컴파일은 통과했으니 런타임에 틀리는 것을 찾으세요. 특히:
   - 링의 경과 비율 계산이 정지·복원·시간 초과 구간에서 맞는가(0으로 나누기, 1을 넘는 값, 정한 시간이 없는 세션).
   - 부제의 끝 시각 계산이 정지 중과 재개 후에 맞는가. 준비 상태의 "지금"이 언제 다시 읽히는가.
   - 하위 작업 체크가 낙관적 갱신과 Room 재방출 사이에서 깜빡이거나 어긋나지 않는가.
   - 알림 권한 요청이 이미 허용된 상태에서 다시 뜨지 않는가, 거부해도 시작이 진행되는가, API 33 미만에서 요청 경로를 타지 않는가.
   - 휠이 열린 채로 세션이 시작되거나 상태가 바뀔 때 닫히는가.
   - 화면이 재구성될 때 `remember`의 키가 맞는가(값이 얼어붙거나 매 프레임 다시 계산되는 곳).
2. **모듈 경계와 계약** — `.claude/skills/module-dependency-contract`를 읽고 대조하세요. `feature:timer`가 `feature:todo`를 모르는지, `feature:todo`가 `core:navigation` 키로만 타이머를 여는지, 가시성(`Route`만 public)이 지켜졌는지.
3. **문자열 리소스 규율** — 한 모듈 안에 같은 값의 키가 둘 있으면 `:app`의 `StringResourceHygieneTest`가 실패합니다. `feature/timer`와 `feature/todo`의 `strings.xml`에서 값 중복, 정의했지만 읽지 않는 키, 읽지만 정의하지 않은 키를 확인하세요. 포맷 문자열의 인자 개수와 호출부의 인자가 맞는지도 보세요.
4. **중복과 단순화 여지** — 이미 있는 것을 다시 만든 곳(designsystem·core:ui·core:common에 같은 일을 하는 것이 있는데 새로 만든 코드), 호출자가 없는 코드, 없애도 아무것도 깨지지 않는 간접층. 판정 질문은 하나입니다: "이걸 없애면 무엇이 깨지나?"
5. **주석 규율** — 변경 서사("기존에는 ~"·"#405에서 추가"), 코드가 이미 말하는 내용의 중복, `internal` 심볼의 불필요한 서술형 KDoc, 처리됐는데 남은 TODO를 찾으세요.

## 보고 형식
심각한 것부터 표로 주세요: 파일·줄 / 무엇이 틀렸는가 / 어떤 입력·상태에서 드러나는가 / 고칠 방향. 확실한 결함과 의심스러운 지점을 나누어 적고, 문제가 없는 항목은 "이상 없음" 한 줄로 끝내세요. 한국어로 보고하세요.
