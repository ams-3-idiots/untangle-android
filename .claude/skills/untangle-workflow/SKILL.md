---
name: untangle-workflow
description: "Untangle substantive 작업의 절차 정본 — 브레인스토밍 뒤 테크 스펙·issue 작성, 플랜 산출물 4범주, 워크트리 경로, 커밋 단위, 브랜치 이름·Linear 연결, PR 범위·화면 캡처·Codex 리뷰. issue·테크 스펙·sub-issue를 만들 때, 플랜을 쓸 때, 브랜치·워크트리를 만들 때, 커밋·PR을 준비할 때, PR에 캡처를 올릴 때, Codex 리뷰를 요청받았을 때 사용."
---

# Untangle 작업 절차

substantive 작업은 `superpowers:brainstorming`(spec) → `superpowers:writing-plans`(플랜)로 확정한다. Superpowers 기본값 위에 이 저장소가 덮어쓰는 **적용 델타**:

- **테크 스펙 단계** — `brainstorming`(설계 합의) 다음, issue 생성 **앞**에 테크 스펙을 쓴다: 10절 양식(요약/배경/목표/계획/보안·리스크/초안 이후 수정/마일스톤/질문/QA 히스토리/체크리스트, `.github/ISSUE_TEMPLATE/tech-spec.md`)을 **부모 issue 본문**에 채우고 사용자 검토를 받는다. 스펙 없이 issue를 먼저 만들지 않는다. issue 작성은 **표 우선** — 부모는 테크 스펙, 파일 목록·검증 세부는 sub-issue로 내린다(2026-09-03, #254).
- **기록처** — 플랜은 `docs/superpowers/plans/*.md`에도 issue에도 올리지 않고 스크래치패드에만 두며, 커밋 단위와 메시지로 표현한다(2026-09-04, #279). spec은 위 테크 스펙 단계대로 issue 본문에 쓴다. 두 스킬 모두 "User preferences for location override this default"를 명시하므로 규약 위반이 아니다. 작업 추적은 Android GitHub issue로 일원화 — Linear 티켓은 만들지 않는다(2026-07-07, #65).
- **산출물 4범주** — `writing-plans`의 **Global Constraints** 블록에 코드·문서·프로세스·검증 증거 4범주를 전부 적는다(해당 없으면 "해당 없음" 명시). 완료 판정은 **플랜에 있는 것만** 훑으므로, 플랜에 안 들어간 문서·프로세스 산출물은 모든 항목이 ✅인 채로 유실된다 — `.github/ISSUE_TEMPLATE/task.md`가 그 망라를 강제한다.
- **iOS parity** — issue를 만드는 시점에 `cross-repo-parity` 스킬로 판정한다.

⚠️ `superpowers:using-git-worktrees`는 6.x부터 프로젝트 `.worktrees/`에 워크트리를 만든다 — 이 저장소는 **비ASCII 경로에서 Gradle 프로젝트 간 의존성 해석이 깨지므로**(실측) 저장소 경로가 ASCII인지 먼저 확인한다(증상·판별은 `gradle-build-check` §5).

## 커밋

substantive 작업의 커밋은 **작업 단위별로 쪼갠다**(배선·모듈별·문서 등 독립 단위마다 커밋) — 한 번에 몰아 커밋하지 않는다. 리뷰·되돌리기·이력 추적이 쉬워진다(2026-07-13, #122).

## 브랜치 이름과 Linear 연결

브랜치는 `{종류}/tea-{번호}-{짧은-설명}`(예: `feat/tea-755-card-view-queue`), PR 본문은 `Closes #번호`와 `Part of TEA-번호`(마지막 PR은 `Fixes TEA-번호`)로 쓴다. `tea-{번호}`는 부모 issue 첫 줄의 Linear 플랫폼 이슈 번호이고, Linear 티켓은 여전히 만들지 않는다. Linear 이슈가 없는 작업은 `{종류}/{짧은-설명}`으로 쓰고 Linear 줄을 생략한다. 정본은 루트 `AGENTS.md`의 `## 작업 방식`이다(2026-09-27 사용자 지시).

## PR

하나의 PR은 **하나의 issue만** 닫는다 — 여러 sub-issue를 한 브랜치에 몰지 않는다. 리뷰 단위가 그 issue의 완료 판정과 1:1이라야 무엇을 검증하는 PR인지 흔들리지 않고, 되돌릴 때도 issue 단위로 끊긴다. 선행 issue가 있으면 그 브랜치를 base로 삼아 쌓는다(stacked PR — 앞이 머지되면 base가 자동으로 main이 된다). 문서·변경 이력 갱신은 그 변경을 낳은 issue의 PR에 함께 싣는다(2026-09-09, #312·#313).

**사용자에게 보이는 화면을 바꾼 PR은 캡처를 반드시 싣는다** — 표면이 새로 생겼으면 **생긴 것만**, 이미 있던 것을 고쳤으면 **전후를 나란히** 놓고 무엇이 달라졌는지 한 줄로 적는다. 글로만 적으면 리뷰어가 무엇이 달라졌는지 앱을 켜 봐야 알고, 머지 뒤에는 그 시점의 화면을 되살릴 방법이 없다. 비공개 저장소라 캡처는 **보관 브랜치에 올려 같은 저장소 raw URL로 임베드**한다(`git hash-object -w` → `mktree` → `commit-tree` → `refs/heads/assets/<이름>` push, 워크트리 무관). GitHub는 자기 도메인 URL을 camo로 치환하지 않아 로그인 사용자에게 그대로 보인다 — 외부 호스트는 camo가 대신 가져가며 비공개 콘텐츠에 닿지 못한다(2026-09-16 #405, 2026-09-17 사용자 지시).

<!-- learn-eval 2026-09-28 -->
캡처 세부: URL은 `https://github.com/<owner>/<repo>/raw/<커밋SHA>/<파일>` 형태다(비인증 `raw.githubusercontent.com`은 404이고, 웹 드래그 `user-attachments`는 CLI 경로가 없다). 보관 브랜치는 `assets/<이슈>-screens`처럼 머지 대상과 구분되게 짓는다(`git update-ref refs/heads/assets/<이름>` → push). 본문에는 `<img width="240">`로 폭을 줄여 표에 나란히 둔다. 캡처는 PR 전 실기기 확인 때 함께 찍는다.

## Codex 리뷰 게이트

머지 전 최종 검수는 **Codex 코드 리뷰**가 맡는다(**자동으로 돌리지 않는다** — 사용자가 요청할 때, 머지 직전에 한 번 PR 코멘트 `@codex review`로 돌린다. 세션이 임의로 트리거하지 않고, PR을 열거나 커밋을 올릴 때마다 리뷰를 기다리지도 않는다. 자동 리뷰 여부는 ChatGPT Codex 설정의 저장소별 토글이라 저장소 파일로는 제어되지 않는다, 2026-09-19 사용자 지시). Codex가 따르는 리뷰 규칙의 정본은 루트 `AGENTS.md`의 `## Code Review Rules` 절이다.
