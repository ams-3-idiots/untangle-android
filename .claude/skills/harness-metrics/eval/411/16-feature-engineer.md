---
pr: 411
branch: "beom84/issue-404"
agent_type: "feature-engineer"
model: "sonnet"
description: "알림 아이콘을 마스코트로 교체"
dispatched_at: "2026-09-16T11:36:50.606Z"
ended_at: "2026-09-16T11:38:03.330Z"
calls: 11
base_commit: "ede732c16faef88bbfe883c58f62a85341b5518f"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle-timer/4aea312f-cb7b-4a67-93d1-7ad51fd546c1/subagents/agent-ad26a1ced6eb61ddc.jsonl"
---

작업 디렉터리는 `/Users/beom/orca/workspaces/Untangle/timer-ui`입니다(브랜치 `beom84/issue-405`). 이 경로에서만 작업하세요.

타이머 알림의 small icon을 **시계에서 마스코트(탱글이) 실루엣으로** 바꿔 주세요. 사용자 요청입니다.

## 담당 파일 (이 목록 밖은 읽기만)
1. `feature/timer/src/main/res/drawable/ic_notification_timer.xml` — 신규
2. `feature/timer/src/main/kotlin/com/untangle/feature/timer/notification/TimerNotifier.kt` — `setSmallIcon` 한 줄

## 따라야 할 선례
`feature/notification/src/main/res/drawable/ic_notification_reminder.xml`을 **먼저 읽으세요.** 그 파일 머리의 주석이 왜 피처가 자기 알림 아이콘을 갖는지, 규격을 어떻게 맞추는지 적어 두었습니다(플랫폼은 small icon의 알파 채널만 읽어 흰 실루엣으로 렌더하므로 화면용 UI 글리프와 쓰임이 갈리고, 리소스 하나 때문에 모듈 의존 엣지를 늘리지 않는다). 같은 방식으로 `feature:timer`에 자기 자산을 둡니다 — `core:designsystem`에 넣지 마세요.

## 마스코트 기하의 정본
`app/src/main/res/drawable/ic_launcher_monochrome.xml`입니다. **그 파일을 읽고 path 데이터를 그대로 옮기세요** — 얼굴 실루엣에서 눈을 도려낸(`evenOdd`) 한 덩어리이며, 시스템이 단색으로 틴트하는 조건이 알림 small icon과 같습니다. 원본은 108dp/viewport 108에 원 중심 (54,54)·반지름 27이라 **아이콘이 캔버스의 절반만 차지합니다**. 알림 아이콘은 24dp 규격에서 글리프가 캔버스를 채워야 하니, `viewportWidth`/`viewportHeight`를 글리프의 실제 바운딩 박스에 맞추거나 `group`의 `scale`·`translate`로 맞춰 주세요. 어느 쪽을 골랐든 **왜 그 값인지 주석 한 줄**로 남기세요(선례 파일이 같은 일을 합니다).

path를 직접 그리거나 좌표를 손으로 만들지 마세요 — 런처 모노크롬 파일의 데이터가 유일한 출처입니다.

## 확인 방법
`ic_notification_reminder.xml`의 width/height/viewport 관계와 대조해 규격이 같은 축에 있는지 보세요. 그리고 알림 아이콘은 **단색**이므로 `fillColor`는 선례와 같게 두고 그라디언트나 여러 색을 쓰지 마세요.

## 반드시 지킬 규율
- **주석은 현재형 제약과 근거만** 남깁니다. 변경 서사("시계에서 바꿈")를 쓰지 마세요.
- **빌드와 커밋을 실행하지 마세요.** 통합 담당이 한 번에 합니다.
- `feature/timer`의 다른 파일(`presentation/` 아래 전부)은 다른 작업이 같은 시간에 고치고 있으니 건드리지 마세요.

작업이 끝나면 만든 파일, viewport/scale을 어떻게 맞췄고 그 근거가 무엇인지, `TimerNotifier`에서 고친 줄을 한국어로 보고해 주세요.
