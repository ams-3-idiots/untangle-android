---
name: untangle-workflow
description: "Untangle substantive 작업의 절차 정본 — Untangle-Project 테크스펙에서 나뉘어 내려온 issue를 구현하는 절차: 계획·구현·문서·리뷰 에이전트 호출 조건, 플랜 산출물 4범주, 구현 중 바뀐 점의 기록, 워크트리 경로, 커밋 단위, 브랜치 이름·Linear 연결, PR 범위·화면 캡처·Codex 리뷰. issue 구현을 시작할 때, 모듈 추가·의존성 배선·core/feature 구현을 요청받았을 때, 플랜을 쓸 때, 구현 중 issue의 결정·범위가 바뀔 때, 브랜치·워크트리를 만들 때, 커밋·PR을 준비할 때, PR에 캡처를 올릴 때, Codex 리뷰를 요청받았을 때 사용."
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

ECC(affaan-m/ECC@e482e579)에서 번안한 에이전트로 계획·구현·리뷰한다(2026-09-28, ECC 로드맵 5-1~5-4). 에이전트는 사용자와 대화하지 못하므로 질문은 메인이 하고, 답과 결정은 다음 디스패치 프롬프트에 넣는다.

| 단계 | 에이전트 | 부르는 때 | 결과를 두는 곳 |
|---|---|---|---|
| 탐색 | `code-explorer` | 계획 전, issue가 건드리는 코드를 추적할 때. 넓은 이름 검색은 `Explore` | 메인이 읽고 버린다 |
| 구조 결정 | `architect` | 모듈 경계·의존성 계약·새 간접층이 걸릴 때만 | issue 본문과 `docs/decisions/changelog.md` |
| 청사진 | `code-architect` | 새 화면·모듈·data 경로처럼 새 파일이 여럿 생길 때 | `planner` 입력 |
| 플랜 | `planner` | substantive 작업마다 | 스크래치패드. 사용자 승인 뒤 착수 |
| 구현 | `implementer` | 플랜의 태스크마다. 프롬프트에 파일 목록·검증 명령을 적는다. 파일이 겹치지 않는 태스크는 병렬로 | 메인이 커밋 단위로 나눠 커밋 |
| 태스크 리뷰 | `kotlin-reviewer` | 구현 태스크마다. 결과를 기다리지 않고 다음 단계와 겹쳐 돌린다(아래 "리뷰와 다음 구현 겹치기") | 메인이 반영 |
| 문서 | `doc-updater` | 구현을 모두 마친 뒤 한 번, 리뷰를 기다리지 않고 마지막 태스크 리뷰와 같은 응답에서 띄운다. 구현 보고의 "필요한 문서 변경"을 프롬프트로 넘긴다 | 모듈 `CLAUDE.md`·`docs/decisions/changelog.md`. 메인이 확인해 문서 커밋으로 나눈다 |
| 최종 리뷰 | `kotlin-reviewer` · `silent-failure-hunter`는 모든 태스크 리뷰의 지적을 반영한 뒤 `doc-updater`를 기다리지 않고 띄우고, `comment-analyzer`는 문서 변경도 감사하므로 `doc-updater` 보고를 받은 뒤 띄운다 | PR 전 한 번 | 확신도 80 이상 지적만 심각도순으로 합쳐 반영 |

**리뷰와 다음 구현 겹치기:** 태스크 리뷰를 띄우는 응답에서 다음 태스크의 `implementer`도 함께 띄운다. 두 태스크의 파일 목록이 겹칠 때만 지금처럼 리뷰 지적을 반영한 뒤 다음 태스크를 띄운다. 리뷰 지적은 도착하는 대로 메인이 리뷰한 태스크의 파일에만 반영하고 그 경로만 커밋한다(`git commit -- <파일들>`). 지적을 고치다 돌고 있는 태스크가 쓰는 시그니처·계약이 바뀌면 그 implementer에 SendMessage로 알린다. 근거: 2026-10-13 실측에서 태스크 리뷰 73회 중 61회는 리뷰가 끝날 때까지 다음 구현을 띄우지 않았고, 그렇게 메인이 멈춘 시간이 3.3시간이었다.

**구현 재개:** `implementer` 보고를 받으면 디스패치 파일 목록과 디스크(`git status --short`)를 대조한다. 바뀌지 않은 파일·태스크가 있는데 "미결정"에 막힌 것이 아니면, 새로 디스패치하지 않고 같은 에이전트에 SendMessage로 남은 항목을 짚는다 — "`A.kt`·`B.kt`가 아직 바뀌지 않았다. 이어서 구현하고, 막힌 것이 있으면 무엇이 막는지 적어라." 재개는 두 번까지이고, 그래도 남으면 사용자에게 보고한다(2026-10-05).

## 커밋

substantive 작업의 커밋은 **작업 단위별로 쪼갠다**(배선·모듈별·문서 등 독립 단위마다 커밋) — 한 번에 몰아 커밋하지 않는다. 리뷰·되돌리기·이력 추적이 쉬워진다(2026-07-13, #122).

<!-- learn-eval 2026-10-01 -->
같은 워크트리에서 implementer를 병렬로 돌리면 implementer는 편집만 하고, 먼저 끝난 태스크부터 메인이 `git commit -m … -- <그 태스크 파일들>`로 커밋한다 — 경로를 준 커밋은 그 경로만 담아 다른 태스크가 스테이징한 `git rm`이 섞이지 않는다. 디스패치에는 "내 파일 밖에서 컴파일 오류가 나면 상대가 편집 중일 수 있으니 1~2분 뒤 다시 돌리고, 그래도 남으면 보고만"을 적는다(#498).

## 브랜치 이름과 Linear 연결

브랜치는 `{종류}/tea-{번호}-{짧은-설명}`(예: `feat/tea-755-card-view-queue`), PR 본문은 `Closes #번호`와 `Part of TEA-번호`(마지막 PR은 `Fixes TEA-번호`)로 쓴다. `tea-{번호}`는 부모 issue 첫 줄의 Linear 플랫폼 이슈 번호다. Linear 이슈가 없는 작업은 `{종류}/{짧은-설명}`으로 쓰고 Linear 줄을 생략한다. 정본은 루트 `AGENTS.md`의 `## 작업 방식`이다(2026-09-27 사용자 지시).

## PR

하나의 PR은 **하나의 issue만** 닫는다 — 여러 sub-issue를 한 브랜치에 몰지 않는다. 리뷰 단위가 그 issue의 완료 판정과 1:1이라야 무엇을 검증하는 PR인지 흔들리지 않고, 되돌릴 때도 issue 단위로 끊긴다. 선행 issue가 있으면 그 브랜치를 base로 삼아 쌓는다(stacked PR). 문서·변경 이력 갱신은 그 변경을 낳은 issue의 PR에 함께 싣는다(2026-09-09, #312·#313). 머지로 issue가 닫히면 이 저장소의 일은 끝난다 — Linear는 `Fixes TEA-`로, Untangle-Project는 닫힌 issue를 보고 각자 상태를 바꾸므로 세션이 따로 갱신하지 않는다(2026-09-28 사용자 지시).

**PR을 올리기 전에 issue의 `## 완료 판정`을 항목마다 판정한다** — 항목 문구를 그대로 옮긴 표(`| 완료 판정 | 결과 | 근거 |`)를 사용자에게 먼저 보이고, 같은 표를 PR 본문 `## 완료 판정` 절에 싣는다. 결과는 ✅(충족)·❌(미충족)·⏸(이 PR 밖, 사유 필수) 셋이고, 근거는 테스트 이름·빌드 명령·실기기 확인·캡처처럼 다시 확인할 수 있는 것을 적는다. ❌가 남으면 PR을 올리지 않고 사용자에게 묻는다(2026-10-05 사용자 지시).

**사용자에게 보이는 화면을 바꾼 PR은 캡처를 반드시 싣는다** — 표면이 새로 생겼으면 **생긴 것만**, 이미 있던 것을 고쳤으면 **전후를 나란히** 놓고 무엇이 달라졌는지 한 줄로 적는다. 글로만 적으면 리뷰어가 무엇이 달라졌는지 앱을 켜 봐야 알고, 머지 뒤에는 그 시점의 화면을 되살릴 방법이 없다. 비공개 저장소라 캡처는 **보관 브랜치에 올려 같은 저장소 raw URL로 임베드**한다(`git hash-object -w` → `mktree` → `commit-tree` → `refs/heads/assets/<이름>` push, 워크트리 무관). GitHub는 자기 도메인 URL을 camo로 치환하지 않아 로그인 사용자에게 그대로 보인다 — 외부 호스트는 camo가 대신 가져가며 비공개 콘텐츠에 닿지 못한다(2026-09-16 #405, 2026-09-17 사용자 지시).

<!-- learn-eval 2026-09-28 -->
캡처 세부: URL은 `https://github.com/<owner>/<repo>/raw/<커밋SHA>/<파일>` 형태다(비인증 `raw.githubusercontent.com`은 404이고, 웹 드래그 `user-attachments`는 CLI 경로가 없다). 보관 브랜치는 `assets/<이슈>-screens`처럼 머지 대상과 구분되게 짓는다(`git update-ref refs/heads/assets/<이름>` → push). 본문에는 `<img width="240">`로 폭을 줄여 표에 나란히 둔다. 캡처는 PR 전 실기기 확인 때 함께 찍는다. 찍을 때 `wm density`·`font_scale`도 함께 적어 두고, 같은 URL을 iOS issue의 `## Android 캡처` 절에도 싣는다(`cross-repo-parity`). 이미 있던 표면의 '전' 캡처와 픽셀 비교는 `verify-screen`의 "이미 있던 화면의 전후를 비교할 때"를 따른다.

<!-- learn-eval 2026-10-06 -->
이미 올린 캡처 한 장만 바꿀 때도 새 커밋의 부모를 보관 브랜치 끝으로 둔다(`git commit-tree <트리> -p assets/<이름>`). 트리는 `git ls-tree assets/<이름>` 출력에서 그 파일 줄의 blob만 `git hash-object -w <새 캡처>` 값으로 바꿔 `git mktree`로 만든다. 부모 없이 ref를 옮기면 옛 커밋이 어느 ref에서도 닿지 않아, 그 SHA를 쓰는 PR 본문의 다른 캡처가 저장소 정리 뒤 깨질 수 있다. 본문에서는 바꾼 장의 URL만 새 SHA로 고친다(#538).

<!-- learn-eval 2026-10-06 -->
`docs/decisions/changelog.md`는 PR마다 표 맨 위에 행을 더하므로, 병렬 PR이 먼저 머지되면 매번 같은 자리에서 충돌한다. main을 병합한 뒤 충돌 마커 세 줄만 지워 두 행을 모두 남기고, 행 내용은 고치지 않는다. 해결 커밋을 푸시한 직후에 `gh pr merge`가 "Base branch was modified"로 실패할 수 있다. 이때는 `git ls-remote origin main`으로 main이 실제로 움직였는지 확인한다. 그대로라면 GitHub가 mergeability를 다시 계산하는 중이므로, `gh pr view <번호> --json mergeable`이 `MERGEABLE`이 될 때까지 백그라운드 until 루프로 기다린 뒤 다시 머지한다. 푸시 직후의 `CONFLICTING`도 이전 head를 기준으로 계산한 낡은 값일 수 있다. `gh pr view <번호> --json headRefOid`가 푸시한 SHA와 같고 로컬 `git merge-tree --write-tree HEAD origin/main`에 충돌이 없으면 같은 방법으로 기다린다(#557).

<!-- learn-eval 2026-10-06 -->
같은 base에 쌓인 PR 여럿은 base PR을 먼저 머지한 뒤, 위 PR마다 `gh pr edit <번호> --base main` → 그 브랜치에 `origin/main` 병합 → 빌드·테스트 → push → `gh pr merge`를 한 PR씩 차례로 한다. 앞 PR이 머지될 때마다 main이 바뀌므로 병합과 검증은 각 PR의 머지 직전에 다시 한다. base 브랜치는 위 PR을 모두 옮긴 뒤 지운다 — CLI로 먼저 지우면 GitHub이 위 PR을 main으로 옮기지 않고 CLOSED로 만든다(#386→#390). 이미 닫혔으면 같은 SHA로 브랜치를 다시 push → `gh pr reopen` → `--base main`. 양쪽이 같은 자리에 함수·테스트를 더해 충돌 덩어리가 엇갈리면 마커를 손으로 풀지 않는다: `git checkout --ours <파일>`로 브랜치 쪽을 둔 뒤 main 쪽 변경만 `git diff $(git merge-base HEAD origin/main) origin/main -- <파일> | git apply --recount -C2`로 얹는다(#568의 `DatabaseModule`·`DatabaseMigrationPolicyTest`).

## Codex 리뷰 게이트

머지 전 최종 검수는 **Codex 코드 리뷰**가 맡는다(**자동으로 돌리지 않는다** — 사용자가 요청할 때, 머지 직전에 한 번 PR 코멘트 `@codex review`로 돌린다. 세션이 임의로 트리거하지 않고, PR을 열거나 커밋을 올릴 때마다 리뷰를 기다리지도 않는다. 자동 리뷰 여부는 ChatGPT Codex 설정의 저장소별 토글이라 저장소 파일로는 제어되지 않는다, 2026-09-19 사용자 지시). Codex가 따르는 리뷰 규칙의 정본은 루트 `AGENTS.md`의 `## Code Review Rules` 절이다.
