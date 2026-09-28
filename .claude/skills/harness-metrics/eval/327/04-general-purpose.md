---
pr: 327
branch: "feat/notification-display-315"
agent_type: "general-purpose"
model: "sonnet"
description: "저장소 규약 문서 동조"
dispatched_at: "2026-09-09T08:13:48.388Z"
ended_at: "2026-09-09T08:17:36.002Z"
calls: 22
base_commit: "2e502e44b0f390803864e5083e588eb3db0dbd87"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle---/7b79cbe9-d7cc-41aa-b965-04abf49abb89/subagents/agent-ad8591c93efca6531.jsonl"
---

작업 저장소는 git worktree이며 경로는 `/Users/beom/orca/workspaces/Untangle/알림`입니다. 브랜치는 `feat/notification-display-315`이고 바꾸지 마십시오. **커밋하지 마십시오** — 커밋은 오케스트레이터가 합니다. 경로에 한글이 있어 Gradle 해석이 깨지므로 빌드도 돌리지 마십시오(별도로 진행 중입니다).

# 맡은 범위 — 규약 문서 3개의 서술 동조

GitHub issue #315 「알림 표출 — 수신자·채널·게시와 계측」의 구현이 방금 끝났습니다. 그 구조 변경을 아래 **세 파일**에만 반영하십시오. 다른 문서(`docs/decisions/changelog.md` · `docs/ios/iOS-Porting-Guide.md`)는 **다른 에이전트가 동시에** 작업하므로 절대 열지 마십시오.

1. `.claude/skills/module-dependency-contract/SKILL.md`
2. `CLAUDE.md` (저장소 루트)
3. `feature/notification/CLAUDE.md`

## 이번 작업이 실제로 바꾼 것 (사실관계)

- **`feature:notification`이 `core:analytics`를 실제로 의존하게 되었습니다.** 이전에 두 규약 문서가 "허용이되 현재 미선언이며 계측을 붙이는 #315에서 선언한다"라고 예고해 둔 바로 그 지점입니다. 의존성 매트릭스의 셀 자체는 이미 ✓였으므로 **매트릭스를 고치는 것이 아니라, 예고하던 서술을 실현된 상태로 바꾸는 것**입니다.
- 그 모듈이 새로 갖게 된 것: 알림 채널 하나(중요도 HIGH) · 게시(`ReminderNotifier`/`SystemReminderNotifier`) · 게시 직전 행 재검사와 발화(`ReminderPublisher`) · 이벤트 택소노미(`ReminderAnalytics` — `reminder_shown`은 `internal`, **`reminder_opened`만 `public`**) · 자기 `res/values/strings.xml`(키 접두 `notification_`) · 자기 알림 small icon 드로어블.
- `app`은 `MainActivity`가 알림 인텐트로 열린 실행을 `taskIdFromReminderUri()`로 알아보고 `logReminderOpened()`를 부릅니다. 콜드 스타트(`onCreate`)와 웜 스타트(`onNewIntent`)가 같은 함수를 지납니다.
- `POST_NOTIFICATIONS` 권한 선언은 **여전히 없습니다** — 그것은 issue #314의 범위입니다. 이 사실을 지우지 마십시오.

## 파일별로 할 일

### 1. `.claude/skills/module-dependency-contract/SKILL.md`

이 파일에서 `notification`을 그렙하면 세 군데가 나옵니다(33행 근처의 2026-09-09 #313 결정 블록 · 59행 근처 의존성 매트릭스 표 · 75행 근처 `app`의 피처 의존 설명 단락).

- 33행 근처 블록의 `(계측은 #315에서 `core:analytics` 추가)` 같은 예고 표현을 **실현된 서술**로 바꾸십시오. 그 모듈이 이제 게시와 계측까지 소유한다는 사실, 그리고 **`reminder_opened`만 public이고 그것을 `app`이 부른다**는 경계면을 담으십시오.
- 75행 근처의 "`feature:notification` 행의 `core:analytics`는 **허용이되 현재 미선언**이며 계측을 붙이는 #315에서 선언한다(매트릭스는 "허용"이지 "필수"가 아니다)" 문장은 이제 사실이 아닙니다. **선언되었다**로 고치되, "매트릭스는 허용이지 필수가 아니다"라는 일반 원칙 자체는 유용하므로 살릴 방법을 찾으십시오(다른 셀에 여전히 적용되는 원칙입니다).
- 매트릭스 표(59행)는 이미 `core:analytics` 셀이 ✓이므로 **고치지 마십시오.** 직접 열어 확인한 뒤 판단하십시오.
- 새 § 를 만들지 말고 기존 서술을 고치는 선에서 끝내십시오.

### 2. 루트 `CLAUDE.md`

- "의존성 정본" 절 안의 `feature:notification` 서술에 있는 `(#315에서 core:analytics 추가)` 예고를 실현된 상태로 고치십시오.
- **"문자열 리소스 규율" 절의 접두 목록에 `notification_`을 더하십시오.** 현재 `todo_`·`chat_`·`settings_`·`onboarding_`·`login_`·`ui_`·`ds_`만 적혀 있고, 이번에 그 모듈이 자기 `strings.xml`을 처음 갖게 되었습니다.
- 루트 `CLAUDE.md`는 매 세션 통째로 로드되는 파일입니다. **분량을 늘리지 말고** 기존 문장을 고치는 쪽으로 하십시오. 변경 이력은 이 파일에 적지 않습니다(별도 파일 소관이며 다른 에이전트가 담당합니다).

### 3. `feature/notification/CLAUDE.md`

이 파일은 구현 에이전트가 이미 대부분 갱신해 두었습니다. 먼저 읽고, **남은 어긋남 하나만** 고치십시오.

- "관례" 절 첫 항목이 "**공개 표면은 최소** — `TaskReminders`와 URI 헬퍼만 `public`, 나머지는 전부 `internal`"로 남아 있는데, 이제 `logReminderOpened`도 `public`입니다("여기 두는 것" 인벤토리에는 이미 적혀 있습니다). 그 목록에 더하십시오.
- 그 밖에 실제 코드와 어긋나는 서술이 보이면 고치십시오. 확인 대상 파일은 `feature/notification/src/main/kotlin/com/untangle/feature/notification/` 아래 전부와 `feature/notification/build.gradle.kts`입니다. 어긋남이 없으면 위 한 건만 고치고 끝내십시오.

## 지켜야 하는 규율

- **변경 서사를 쓰지 마십시오.** 이 저장소의 규약 문서는 "지금 무엇이 참인가"를 적는 자리입니다. "#315에서 바뀜", "이전에는 ~였다" 같은 연대기는 변경 이력 파일 소관이고, 다른 에이전트가 그 파일을 담당합니다. 예외는 기존 문서가 이미 날짜·issue 번호를 달고 쓰는 **결정 블록 형식**이며, 그 경우엔 그 형식을 따르십시오.
- 각 문서의 기존 어조·밀도·표 형식을 모방하십시오. 새 절·새 표를 만들지 말고 기존 자리를 고치십시오.
- 추측으로 서술하지 마십시오. 위 사실관계로 부족한 부분은 실제 소스를 읽고 확인하십시오.

## 보고할 것

1. 파일별로 고친 지점과 그 전후 요지
2. 실제 코드와 어긋나 있어서 추가로 고친 서술이 있다면 그것
3. 고쳐야 할지 판단이 갈려 손대지 않은 지점이 있다면 그것과 이유
