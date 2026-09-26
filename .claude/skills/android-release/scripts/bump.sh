#!/bin/bash
# bump.sh — 작업 트리의 app/build.gradle.kts 버전을 바꾼다. 커밋은 하지 않는다.
#
#   bump.sh <versionCode> <versionName>     예) bump.sh 11 2.2.5
#
# 규칙(정본 = origin/release):
#   - versionCode 는 origin/release 값 + 1 이어야 한다. 다르면 거부한다.
#   - versionName 은 iOS 마케팅 버전과 같게 사람이 정한다(같은 값 유지도 허용).
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
HERE=$(dirname "$0")

NEW_CODE=${1:?versionCode 를 넘겨라}
NEW_NAME=${2:?versionName 을 넘겨라}
FILE=app/build.gradle.kts

read -r REL_CODE REL_NAME < <("$HERE/version.sh" origin/release)
EXPECTED=$((REL_CODE + 1))
if [ "$NEW_CODE" != "$EXPECTED" ]; then
    echo "✗ versionCode $NEW_CODE 는 규칙 위반 — origin/release 가 $REL_CODE 이므로 $EXPECTED 여야 한다" >&2
    echo "  (release 가 뒤처져 있다고 의심되면 SKILL.md '초기 정렬'을 먼저 읽어라)" >&2
    exit 1
fi

sed -i '' -E \
    -e "s/^([[:space:]]*versionCode[[:space:]]*=[[:space:]]*)[0-9]+.*/\1${NEW_CODE} \/\/ release ${REL_CODE} + 1/" \
    -e "s/^([[:space:]]*versionName[[:space:]]*=[[:space:]]*)\"[^\"]*\".*/\1\"${NEW_NAME}\" \/\/ iOS 마케팅 버전과 정렬/" \
    "$FILE"

read -r GOT_CODE GOT_NAME < <("$HERE/version.sh" --worktree)
if [ "$GOT_CODE" != "$NEW_CODE" ] || [ "$GOT_NAME" != "$NEW_NAME" ]; then
    echo "✗ 치환 결과가 기대와 다르다: $GOT_CODE $GOT_NAME" >&2
    exit 1
fi
echo "✓ $REL_CODE ($REL_NAME) → $NEW_CODE ($NEW_NAME)"
