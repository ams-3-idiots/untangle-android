---
pr: 411
branch: "beom84/issue-404"
agent_type: "general-purpose"
model: "opus"
description: "iOS 구현 issue 생성"
dispatched_at: "2026-09-16T09:09:35.194Z"
ended_at: "2026-09-16T09:13:03.291Z"
calls: 11
base_commit: "2970fb90c9f3221ac780eee099fb5fa0e7abfa8c"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/38f71ee0-ccea-4310-ba75-b27e0ae2c390/subagents/agent-a33ea31abc8510d44.jsonl"
---

Android 저장소 `/Users/beom/orca/workspaces/Untangle/timer`의 변경을 iOS 저장소 `/Users/beom/Documents/IOS/Untangle`에 반영하는 **구현 issue**를 하나 만듭니다.

## 먼저 읽을 것

1. `.claude/skills/cross-repo-parity/` — 판정과 issue 작성 절차의 정본입니다. 이 절차를 따르십시오.
2. 루트 `CLAUDE.md`의 "iOS 병행 포트 (parity)" 절 — 정본 방향·미러 형상 기준·판정 3분기가 값으로 적혀 있습니다.
3. Android PR: `gh pr view 411`(저장소 `ams-3-idiots/untangle-android`)과 그 diff. **이 diff가 이식 스펙입니다.**
4. Android issue 본문: `gh issue view 404`(결정 D4·D5·D6, 규칙 R3·R4)와 부모 `gh issue view 400`.
5. iOS 저장소의 선례: `gh issue view 292`(#403 미러 issue — 같은 타이머 계열이고 형식의 본이 됩니다), `gh issue view 294`(집중 기록 구현 issue). iOS 저장소에서 `gh`를 쓰려면 그 디렉터리에서 실행하십시오.
6. iOS 저장소 `docs/ios/iOS-Porting-Guide.md` — 스택 매핑의 정본입니다.

## 판정 결과 (이미 정해져 있습니다)

이 변경은 **구현 issue**(판정 ②)입니다. 모듈을 새로 만들거나 의존성 방향을 바꾸지 않았고, 바뀐 것은 **제품·도메인 규칙**입니다: 세션 상태 다섯과 그 전이, 남은 시간을 종료 시각에서 역산하는 규칙, 완료 상태를 유지하는 판단, 하위 작업 정렬 규칙, 할 일 완료 시의 쓰기 규약. 미러 issue가 아닙니다.

다만 **`timer_session` 테이블에 컬럼 둘(`session_id` NOT NULL · `planned_seconds` nullable)이 늘어난 것**은 두 플랫폼 공동 계약입니다. 이 사실은 iOS 미러 issue [untangle-ios#292](https://github.com/ams-3-idiots/untangle-ios/issues/292)에 다른 세션이 이미 코멘트로 반영해 두었다고 합니다 — **먼저 #292의 코멘트를 읽어 확인하고**, 이미 반영돼 있으면 새 issue에서는 중복해 옮기지 말고 그 issue를 선행 조건으로 가리키십시오. 반영돼 있지 않으면 새 issue의 ③ 번안 포인트에 스키마 표를 넣으십시오.

## issue가 담아야 할 4요소 + 1

① **정본** — Android PR #411 링크(이식 스펙 = 그 diff)와 issue #404·#400 링크, 디자인 정본 링크(#404 본문에 있습니다). "실행 스펙은 머지 시점 Android main의 형상"이라는 문장은 #292의 것을 따르십시오.

② **산출물 계약의 iOS 번안** — 파일·타입 단위 표. iOS는 TCA `@Reducer`·swift-dependencies·GRDB를 쓰므로 Android의 ViewModel/MVI가 Reducer로, `StateFlow` 구독이 그 스택의 대응물로 번안됩니다. #292가 이미 `feature/Timer/Sources/Timer/...` 아래 파일 구조를 정해 두었으니 그 위에 쌓으십시오.

③ **번안 포인트** — 다음이 핵심입니다. 플랫폼 제약으로 1:1이 불가능한 지점은 근거를 함께 적으십시오.
- 다섯 상태를 **세션 값에서 파생**하고 상태 필드를 들지 않는다는 형상(`TimerPhase` + `phase(nowElapsed)`).
- **포모는 남은 시간이 0에 닿아도 세션이 살아 있다**(완료 화면의 네 갈래를 기다린다). 휴식만 스스로 정리한다. Android는 foreground service가 그 자리를 지키는데 iOS에는 대응물이 없으므로, #292가 후보로 적어 둔 Live Activity 계열과 어떻게 맞물리는지를 짚으십시오.
- **남은 시간을 매 초 빼지 않고 종료 시각에서 역산**한다. 단조 축으로만 계산하고 벽시계 축은 디스크 저장·복원과 사람이 읽는 시각 표시에만 쓴다.
- 하위 작업 체크와 할 일 완료를 **타이머가 직접 쓴다**(모듈 경계 때문). `edited_at`은 건드리지 않는다.
- 완료한 하위 작업 정렬 = **이 세션 동안 기억한 체크 순서**(나중에 체크한 것이 위, 세션 전부터 완료였던 항목은 맨 아래). 저장된 완료 시각으로 바꾸는 일은 후속(#402/iOS #294)이다.
- 초기화·추가 집중·휴식 끝내기·완료하지 않고 끝내기가 **같은 한 경로**라는 것(세션을 버리고 준비로 간다)과 그 근거.
- ⚠️ **완료 상태는 프로세스 죽음을 넘지 못한다**(복원이 종료 시각 지난 행을 지운다). Android는 이것을 #405의 미결정으로 올렸습니다 — iOS도 같은 자리에서 판단이 필요하다는 것을 적으십시오.

④ **선행 조건** — iOS의 타이머 모듈 자체가 아직 없으므로 #292(모듈 신설)가 선행입니다. 그리고 Android PR #411이 머지된 뒤 착수합니다(PR #410 → #411 순서로 쌓여 있습니다).

⑤ **플랫폼 완료 현황** — Android ✅(PR #411) / iOS ⬜.

## 규약

- **issue 본문은 한국어로 씁니다**(코드 식별자만 영어). 이 저장소의 작업 기록물 규약입니다.
- **표 우선으로 짧게.** 제약·설계·계약을 세 번 반복하지 마십시오.
- 상태 줄을 맨 위에 두십시오(#292의 "⏸ 대기: ..." 형식).
- iOS 포팅 가이드를 **직접 고치지 마십시오** — 바뀌어야 할 절과 내용은 ③ 번안 포인트에 적고, 실제 갱신은 이 issue를 실행하는 iOS 작업의 산출물입니다.
- Android 저장소의 파일은 **하나도 고치지 마십시오.** iOS 저장소의 파일도 고치지 않습니다 — 만드는 것은 GitHub issue 하나뿐입니다.

## 보고

만든 issue 번호와 URL, 그리고 ③에 담은 번안 포인트의 목록을 적어 주십시오. #292 코멘트에서 확인한 스키마 반영 여부도 함께 알려 주십시오.
