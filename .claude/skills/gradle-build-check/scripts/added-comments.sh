#!/usr/bin/env bash
# 이번 변경이 새로 넣은 주석을 전부 나열한다. 판정은 사람이(에이전트가) 한다 —
# 한 줄마다 "지우면 다음 편집자가 무엇을 잘못하나?"에 답하지 못하면 지운다.
#
# 사용: added-comments.sh [BASE]   (BASE 기본값: 업스트림 브랜치, 없으면 HEAD = 미커밋 변경만)
# 대상: *.kt·*.kts의 // /* KDoc·코드 뒤 주석, *.xml의 <!-- -->, *.pro·*.toml의 #. untracked 새 파일 포함.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

base="${1:-}"
if [ -z "$base" ]; then
  base="$(git rev-parse --abbrev-ref --symbolic-full-name '@{upstream}' 2>/dev/null || echo HEAD)"
fi
specs=('*.kt' '*.kts' '*.xml' '*.pro' '*.toml')

# -U 전체 문맥: hunk 앞에서 열린 블록 주석의 연속 줄을 판정하려면 파일 처음부터 상태를 따라가야 한다.
{
  git diff -U1000000 "$base" -- "${specs[@]}"
  git ls-files -z --others --exclude-standard -- "${specs[@]}" |
    while IFS= read -r -d '' f; do git diff --no-index /dev/null "$f" || true; done
} | awk -v base="$base" '
  # 문자열 리터럴을 지운 뒤 주석 시작을 찾는다("https://..." 오탐 방지). blk = 열린 블록 주석의 종류.
  function classify(t,   s, p, q, c, k) {
    if (blk != "") { k = blk; if (index(t, ext == "xml" ? "-->" : "*/")) blk = ""; return k }
    s = t; gsub(/"([^"\\]|\\.)*"/, "\"\"", s)
    if (ext == "xml") {
      if (!(c = index(s, "<!--"))) return ""
      if (!index(substr(s, c + 4), "-->")) blk = "comment"
      return c == 1 ? "comment" : "inline"
    }
    if (ext == "pro" || ext == "toml") return (c = index(s, "#")) ? (c == 1 ? "comment" : "inline") : ""
    p = index(s, "//"); q = index(s, "/*")
    c = (p && (!q || p < q)) ? p : q
    if (!c) return ""
    k = (c == 1) ? (s ~ /^\/\*\*/ ? "KDOC" : "comment") : "inline"
    if (c == q && !index(substr(s, q + 2), "*/")) blk = (k == "KDOC") ? k : "comment"
    return k
  }
  /^diff / { hdr = 1; next }
  hdr && /^\+\+\+ / { file = substr($0, 7); ext = file; sub(/.*\./, "", ext); next }
  /^@@/ { hdr = 0; blk = ""; match($0, /\+[0-9]+/); line = substr($0, RSTART + 1, RLENGTH - 1) + 0; next }
  hdr || /^[-\\]/ { next }
  {
    t = substr($0, 2); sub(/^[ \t]+/, "", t)
    kind = classify(t)
    if (kind != "" && substr($0, 1, 1) == "+") { printf "%s:%d [%s] %s\n", file, line, kind, t; n++ }
    line++
  }
  END {
    if (n == 0) print "추가된 주석 없음 (base: " base ")"
    else print "\n" n "줄. internal/private 심볼의 KDOC은 삭제가 기본이다. 남기는 줄은 현재형 제약·근거 1~2줄이어야 한다."
  }
'
