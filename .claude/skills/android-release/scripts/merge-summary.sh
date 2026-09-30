#!/bin/bash
# merge-summary.sh — release PR 머지를 물을 때 맨 위에 보여줄 버전 표를 만든다.
#
#   merge-summary.sh [head-ref]        기본 HEAD (release-prep 브랜치). 비교 기준은 항상 origin/release.
#
# 출력(마크다운):
#   | | 현재 release | 이번 PR |
#   |---|---|---|
#   | 마케팅 버전 (versionName) | 2.2.5 | 2.2.6 |
#   | 릴리즈 버전 (versionCode) | 11 | 12 |
#   + iOS release 의 마케팅 버전과 정렬 여부 (IOS_REPO 또는 ~/Documents/IOS/Untangle 이 있으면)
#   + 규칙 위반이면 ✗ 줄을 붙이고 exit 1
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
HERE=$(dirname "$0")
HEAD_REF=${1:-HEAD}

git fetch -q origin release 2>/dev/null || true
read -r OLD_CODE OLD_NAME < <("$HERE/version.sh" origin/release)
read -r NEW_CODE NEW_NAME < <("$HERE/version.sh" "$HEAD_REF")

mark() { [ "$1" = "$2" ] && echo "$2 (유지)" || echo "**$2**"; }

echo "| | 현재 release | 이번 PR |"
echo "|---|---|---|"
echo "| 마케팅 버전 (versionName) | $OLD_NAME | $(mark "$OLD_NAME" "$NEW_NAME") |"
echo "| 릴리즈 버전 (versionCode) | $OLD_CODE | $(mark "$OLD_CODE" "$NEW_CODE") |"

IOS_REPO=${IOS_REPO:-$HOME/Documents/IOS/Untangle}
if [ -d "$IOS_REPO/.git" ] || [ -f "$IOS_REPO/.git" ]; then
    git -C "$IOS_REPO" fetch -q origin release 2>/dev/null || true
    IOS_NAME=$(git -C "$IOS_REPO" show origin/release:Tuist/ProjectDescriptionHelpers/Module.swift 2>/dev/null \
        | sed -n 's/.*marketingVersion = "\([^"]*\)".*/\1/p' | head -1)
    if [ -n "$IOS_NAME" ]; then
        [ "$IOS_NAME" = "$NEW_NAME" ] && ALIGN="정렬됨" || ALIGN="⚠️ 다름"
        echo "| iOS release 마케팅 버전 | $IOS_NAME | $ALIGN |"
    fi
fi

FAIL=0
if [ "$NEW_CODE" != "$((OLD_CODE + 1))" ]; then
    echo; echo "✗ 릴리즈 버전 규칙 위반: $NEW_CODE ≠ release $OLD_CODE + 1"; FAIL=1
fi
exit $FAIL
