#!/usr/bin/env bash
# 이번 변경이 *.kt에 새로 넣은 주석을 전부 나열한다. 판정은 사람이(에이전트가) 한다 —
# 한 줄마다 "지우면 다음 편집자가 무엇을 잘못하나?"에 답하지 못하면 지운다.
#
# 사용: added-comments.sh [BASE]   (BASE 기본값: 업스트림 브랜치, 없으면 HEAD = 미커밋 변경만)
set -euo pipefail

base="${1:-}"
if [ -z "$base" ]; then
  base="$(git rev-parse --abbrev-ref --symbolic-full-name '@{upstream}' 2>/dev/null || echo HEAD)"
fi

git diff "$base" -- '*.kt' | awk -v base="$base" '
  /^\+\+\+ b\// { file = substr($0, 7); next }
  /^@@/ { split($0, h, /[ +,]/); line = h[4] + 0; next }
  /^\+/ {
    text = substr($0, 2)
    t = text; sub(/^[ \t]+/, "", t)
    if (t ~ /^(\/\/|\/\*|\*)/) {
      kind = (t ~ /^\/\*\*/) ? "KDOC" : "comment"
      printf "%s:%d [%s] %s\n", file, line, kind, t
      n++
    }
    line++; next
  }
  /^-/ { next }
  { line++ }
  END {
    if (n == 0) print "추가된 주석 없음 (base: " base ")"
    else print "\n" n "줄. internal/private 심볼의 KDOC은 삭제가 기본이다. 남기는 줄은 현재형 제약·근거 1~2줄이어야 한다."
  }
'
