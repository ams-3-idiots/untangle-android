---
name: zsh-shell-pitfalls
description: Bash 도구가 zsh로 돌아 bash 습관이 깨질 때 — "no matches found: --include=*.kt", `$PIPESTATUS`가 비어 있음, 변수에 담은 명령이 "no such file or directory: git -C …"로 실패, "defining function based on alias `g'". 셸 한 줄짜리 파이프·grep·git plumbing을 쓸 때 사용.
---

<!-- learn-eval 2026-10-06 -->
# zsh에서 깨지는 bash 습관

## 문제
이 머신의 Bash 도구는 zsh 5.9로 돈다. bash에서 되던 한 줄이 아래 넷에서 깨진다(#538 실측).

## 해법
| 증상 | 원인 | 바로 쓸 형태 |
|---|---|---|
| `no matches found: --include=*.kt` | 맞는 파일이 없는 glob을 zsh가 오류로 멈춘다 | `--include='*.kt'` — glob 인자는 따옴표로 감싼다 |
| `${PIPESTATUS[0]}`가 빈 값 | zsh 배열은 소문자이고 1부터 센다 | `cmd \| tail -5; echo ${pipestatus[1]}` |
| `G="git -C <wt>"; $G log` → `no such file or directory: git -C …` | zsh는 따옴표 없는 변수도 단어로 나누지 않는다 | 배열 `G=(git -C <wt>); $G log` 또는 `${=G} log` |
| `defining function based on alias 'g'` + `parse error` | `g`는 `git`의 alias다. 파싱 오류라 같은 줄의 앞 명령도 실행되지 않는다 | 다른 함수 이름을 쓴다 |

## 언제 쓰나
위 오류 문구를 봤을 때, 그리고 파이프로 줄인 빌드 출력에서 종료 코드가 필요할 때.
