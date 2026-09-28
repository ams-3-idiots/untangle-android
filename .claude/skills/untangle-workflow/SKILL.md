---
name: untangle-workflow
description: "Untangle substantive 작업의 절차 정본 — Untangle-Project 테크스펙에서 나뉘어 내려온 issue를 구현하는 절차: 계획·리뷰 에이전트 호출 조건, 플랜 산출물 4범주, 구현 중 바뀐 점의 기록, 워크트리 경로, 커밋 단위, 브랜치 이름·Linear 연결, PR 범위·화면 캡처·Codex 리뷰. issue 구현을 시작할 때, 플랜을 쓸 때, 구현 중 issue의 결정·범위가 바뀔 때, 브랜치·워크트리를 만들 때, 커밋·PR을 준비할 때, PR에 캡처를 올릴 때, Codex 리뷰를 요청받았을 때 사용."
---

# Untangle 작업 절차

구현의 입력은 Untangle-Project(`/Users/beom/Desktop/Untangle-Project`) 테크스펙에서 이미 나뉘어 내려온 GitHub issue다. 테크스펙 작성·issue 분할·Linear 등록은 그 저장소의 일이고, 이 저장소는 issue 하나를 구현해 PR 머지로 닫는 데까지 맡는다(2026-09-28 사용자 지시).

- **issue가 spec이다** — issue 본문이 합의된 설계이므로 spec을 다시 짓지 않고, issue를 읽어 아래 계획 에이전트로 구현 계획을 세운다. 결정의 근거는 issue가 가리키는 테크스펙 문서(`techspec/specs/`)에 있다. 테크스펙·issue·sub-issue를 이 저장소에서 새로 만들지 않는다.
- **기록처** — 플랜은 저장소에도 issue에도 올리지 않고 스크래치패드에만 두며, 커밋 단위와 메시지로 표현한다(2026-09-04, #279).
- **구현 중 바뀐 점** — 플랜·구현 중 issue의 결정·범위가 바뀌면 **무엇이** 바뀌었는지는 issue 본문에 반영하고, **왜** 바뀌었는지는 그 테크스펙 문서의 `초안 작성 이후 수정 사항` 표(`| 일시 | 수정 내용 | 변경 사항이 생긴 이유 |`)에 행으로 더한다. issue만 고치면 테크스펙이 배경을 잃고, 테크스펙만 고치면 리뷰어가 옛 범위로 PR을 판정한다(2026-09-28 사용자 지시).
- **산출물 4범주** — 플랜의 **산출물** 절에 코드·문서·프로세스·검증 증거 4범주를 전부 적는다(해당 없으면 "해당 없음" 명시). 완료 판정은 **플랜에 있는 것만** 훑으므로, 플랜에 안 들어간 문서·프로세스 산출물은 모든 항목이 ✅인 채로 유실된다.
- **iOS parity** — 구현을 마치고 PR을 올릴 때 `cross-repo-parity` 스킬로 판정한다(2026-09-28 사용자 지시).

⚠️ 워크트리는 ASCII 경로에 만든다 — **비ASCII 경로에서 Gradle 프로젝트 간 의존성 해석이 깨진다**(실측, 증상·판별은 `gradle-build-check` §5).

## 계획과 리뷰

ECC(affaan-m/ECC@e482e579)에서 번안한 에이전트로 계획하고 리뷰한다(2026-09-28, ECC 로드맵 5-1). 에이전트는 사용자와 대화하지 못하므로 질문은 메인이 하고, 답과 결정은 다음 디스패치 프롬프트에 넣는다.

| 단계 | 에이전트 | 부르는 때 | 결과를 두는 곳 |
|---|---|---|---|
| 탐색 | `code-explorer` | 계획 전, issue가 건드리는 코드를 추적할 때. 넓은 이름 검색은 `Explore` | 메인이 읽고 버린다 |
| 구조 결정 | `architect` | 모듈 경계·의존성 계약·새 간접층이 걸릴 때만 | issue 본문과 `docs/decisions/changelog.md` |
| 청사진 | `code-architect` | 새 화면·모듈·data 경로처럼 새 파일이 여럿 생길 때 | `planner` 입력 |
| 플랜 | `planner` | substantive 작업마다 | 스크래치패드. 사용자 승인 뒤 착수 |
| 태스크 리뷰 | `kotlin-reviewer` | 구현 태스크마다 | 메인이 반영 |
| 문서 | `doc-updater` | 구현을 모두 마친 뒤 최종 리뷰 전에 한 번. 구현 보고의 "필요한 문서 변경"을 프롬프트로 넘긴다 | 모듈 `CLAUDE.md`·`docs/decisions/changelog.md`. 메인이 확인해 문서 커밋으로 나눈다 |
| 최종 리뷰 | `kotlin-reviewer` · `silent-failure-hunter` · `comment-analyzer` 병렬 | PR 전 한 번 | 확신도 80 이상 지적만 심각도순으로 합쳐 반영 |

## 커밋

substantive 작업의 커밋은 **작업 단위별로 쪼갠다**(배선·모듈별·문서 등 독립 단위마다 커밋) — 한 번에 몰아 커밋하지 않는다. 리뷰·되돌리기·이력 추적이 쉬워진다(2026-07-13, #122).

## 브랜치 이름과 Linear 연결

브랜치는 `{종류}/tea-{번호}-{짧은-설명}`(예: `feat/tea-755-card-view-queue`), PR 본문은 `Closes #번호`와 `Part of TEA-번호`(마지막 PR은 `Fixes TEA-번호`)로 쓴다. `tea-{번호}`는 부모 issue 첫 줄의 Linear 플랫폼 이슈 번호다. Linear 이슈가 없는 작업은 `{종류}/{짧은-설명}`으로 쓰고 Linear 줄을 생략한다. 정본은 루트 `AGENTS.md`의 `## 작업 방식`이다(2026-09-27 사용자 지시).

## PR

하나의 PR은 **하나의 issue만** 닫는다 — 여러 sub-issue를 한 브랜치에 몰지 않는다. 리뷰 단위가 그 issue의 완료 판정과 1:1이라야 무엇을 검증하는 PR인지 흔들리지 않고, 되돌릴 때도 issue 단위로 끊긴다. 선행 issue가 있으면 그 브랜치를 base로 삼아 쌓는다(stacked PR — 앞이 머지되면 base가 자동으로 main이 된다). 문서·변경 이력 갱신은 그 변경을 낳은 issue의 PR에 함께 싣는다(2026-09-09, #312·#313). 머지로 issue가 닫히면 이 저장소의 일은 끝난다 — Linear는 `Fixes TEA-`로, Untangle-Project는 닫힌 issue를 보고 각자 상태를 바꾸므로 세션이 따로 갱신하지 않는다(2026-09-28 사용자 지시).

**사용자에게 보이는 화면을 바꾼 PR은 캡처를 반드시 싣는다** — 표면이 새로 생겼으면 **생긴 것만**, 이미 있던 것을 고쳤으면 **전후를 나란히** 놓고 무엇이 달라졌는지 한 줄로 적는다. 글로만 적으면 리뷰어가 무엇이 달라졌는지 앱을 켜 봐야 알고, 머지 뒤에는 그 시점의 화면을 되살릴 방법이 없다. 비공개 저장소라 캡처는 **보관 브랜치에 올려 같은 저장소 raw URL로 임베드**한다(`git hash-object -w` → `mktree` → `commit-tree` → `refs/heads/assets/<이름>` push, 워크트리 무관). GitHub는 자기 도메인 URL을 camo로 치환하지 않아 로그인 사용자에게 그대로 보인다 — 외부 호스트는 camo가 대신 가져가며 비공개 콘텐츠에 닿지 못한다(2026-09-16 #405, 2026-09-17 사용자 지시).

<!-- learn-eval 2026-09-28 -->
캡처 세부: URL은 `https://github.com/<owner>/<repo>/raw/<커밋SHA>/<파일>` 형태다(비인증 `raw.githubusercontent.com`은 404이고, 웹 드래그 `user-attachments`는 CLI 경로가 없다). 보관 브랜치는 `assets/<이슈>-screens`처럼 머지 대상과 구분되게 짓는다(`git update-ref refs/heads/assets/<이름>` → push). 본문에는 `<img width="240">`로 폭을 줄여 표에 나란히 둔다. 캡처는 PR 전 실기기 확인 때 함께 찍는다.

## Codex 리뷰 게이트

머지 전 최종 검수는 **Codex 코드 리뷰**가 맡는다(**자동으로 돌리지 않는다** — 사용자가 요청할 때, 머지 직전에 한 번 PR 코멘트 `@codex review`로 돌린다. 세션이 임의로 트리거하지 않고, PR을 열거나 커밋을 올릴 때마다 리뷰를 기다리지도 않는다. 자동 리뷰 여부는 ChatGPT Codex 설정의 저장소별 토글이라 저장소 파일로는 제어되지 않는다, 2026-09-19 사용자 지시). Codex가 따르는 리뷰 규칙의 정본은 루트 `AGENTS.md`의 `## Code Review Rules` 절이다.
