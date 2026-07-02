#!/usr/bin/env bash
# Untangle iOS 하네스 부트스트랩
# Android 저장소의 iOS 하네스를 새 iOS(Xcode) 저장소 루트에 복사한다.
#
# 사용법:  ./bootstrap.sh /path/to/UntangleiOS
#
# 복사 대상:
#   CLAUDE.md               → <iOS repo>/CLAUDE.md            (자동 로드되는 프로젝트 컨텍스트)
#   .claude/{agents,skills} → <iOS repo>/.claude/...          (에이전트 8 + 스킬 6)
#   ../iOS-Porting-Guide.md → <iOS repo>/docs/ios/iOS-Porting-Guide.md  (정본 가이드)
set -euo pipefail

TARGET="${1:?사용법: ./bootstrap.sh <iOS 저장소 경로>}"
SRC="$(cd "$(dirname "$0")" && pwd)"

if [ ! -d "$TARGET" ]; then
  echo "❌ 대상 경로가 없습니다: $TARGET" >&2
  echo "   먼저 iOS 저장소를 만드세요 (예: mkdir -p '$TARGET' && cd '$TARGET' && git init)." >&2
  exit 1
fi

mkdir -p "$TARGET/docs/ios"

# 1) 하네스(자동 로드): CLAUDE.md + .claude/{agents,skills}
cp "$SRC/CLAUDE.md" "$TARGET/CLAUDE.md"
cp -R "$SRC/.claude" "$TARGET/.claude"

# 2) 정본 가이드
if [ -f "$SRC/../iOS-Porting-Guide.md" ]; then
  cp "$SRC/../iOS-Porting-Guide.md" "$TARGET/docs/ios/iOS-Porting-Guide.md"
fi

echo "✅ 하네스 이식 완료 → $TARGET"
echo "   - CLAUDE.md (루트 컨텍스트, 자동 로드)"
echo "   - .claude/agents/ (8) · .claude/skills/ (6)"
echo "   - docs/ios/iOS-Porting-Guide.md (정본 가이드)"
echo ""
echo "다음: cd '$TARGET' && claude  → CLAUDE.md가 자동 로드됩니다."
