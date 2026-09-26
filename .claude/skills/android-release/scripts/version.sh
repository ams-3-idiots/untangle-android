#!/bin/bash
# version.sh — app/build.gradle.kts 의 versionCode·versionName 을 읽는다.
#
#   version.sh                  # origin/release (정본) 기준
#   version.sh <git-ref>        # 임의 ref 기준 (예: HEAD, origin/main)
#   version.sh --worktree       # 커밋 전 작업 트리 파일 기준
#
# 출력: "<versionCode> <versionName>"   예) 11 2.2.5
#
# ⚠️ 대입문에 앵커한다. `grep versionCode | tr -dc 0-9` 형태는 앞선 주석 속 숫자까지 이어 붙여
#    조용히 틀린 값(예: 1001)을 낸다 — 2026-09-07 CI 에서 실제로 밟았다.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

FILE=app/build.gradle.kts
REF=${1:-origin/release}

if [ "$REF" = "--worktree" ]; then
    SRC=$(cat "$FILE")
else
    SRC=$(git show "$REF:$FILE")
fi

CODE=$(printf '%s\n' "$SRC" | sed -n 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*\([0-9][0-9]*\).*/\1/p' | head -1)
NAME=$(printf '%s\n' "$SRC" | sed -n 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' | head -1)

if [ -z "$CODE" ] || [ -z "$NAME" ]; then
    echo "✗ $REF 의 $FILE 에서 versionCode/versionName 대입문을 찾지 못했다" >&2
    exit 1
fi
echo "$CODE $NAME"
