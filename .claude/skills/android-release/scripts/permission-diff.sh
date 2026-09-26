#!/bin/bash
# permission-diff.sh — 두 ref 사이에 새로 생긴 권한·포그라운드 서비스 유형을 찾는다.
#
#   permission-diff.sh [base-ref] [head-ref]      기본: origin/release HEAD
#
# 왜: Play 는 특정 권한을 쓰면 "앱 콘텐츠" 선언을 요구하는데, 번들을 올릴 때가 아니라
#     **검토 전송 직전**에야 오류로 막는다(2026-09-26 FOREGROUND_SERVICE_SPECIAL_USE — 동영상까지 요구).
#     release PR 단계에서 미리 알면 선언·동영상을 병행 준비할 수 있다.
#
# 범위: 저장소 소스의 AndroidManifest.xml 만 본다. 라이브러리가 병합으로 끌고 오는 권한은
#       `app/build/intermediates/merged_manifest/prodRelease/**/AndroidManifest.xml` 로 따로 확인한다.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

BASE=${1:-origin/release}
HEAD_REF=${2:-HEAD}

collect() {
    git grep -h -o -E 'android:name="android\.permission\.[A-Z_]+"|foregroundServiceType="[a-zA-Z|]+"' "$1" -- '*AndroidManifest.xml' 2>/dev/null \
        | sed -E 's/android:name="android\.permission\.([A-Z_]+)"/permission:\1/; s/foregroundServiceType="([^"]+)"/fgsType:\1/' \
        | sort -u
}

ADDED=$(comm -13 <(collect "$BASE") <(collect "$HEAD_REF"))
REMOVED=$(comm -23 <(collect "$BASE") <(collect "$HEAD_REF"))

if [ -z "$ADDED" ] && [ -z "$REMOVED" ]; then
    echo "✓ 권한 변화 없음 ($BASE → $HEAD_REF)"
    exit 0
fi

[ -n "$REMOVED" ] && { echo "− 제거:"; printf '   %s\n' $REMOVED; }
if [ -n "$ADDED" ]; then
    echo "+ 추가:"
    for p in $ADDED; do
        case "$p" in
            permission:FOREGROUND_SERVICE|permission:FOREGROUND_SERVICE_*|fgsType:*) note="Play 앱 콘텐츠 > 포그라운드 서비스 권한 선언 (사용 설명 + 동영상 링크 필수)";;
            permission:SCHEDULE_EXACT_ALARM|permission:USE_EXACT_ALARM) note="앱 콘텐츠 > 정확한 알람 권한 선언";;
            permission:ACCESS_*LOCATION) note="앱 콘텐츠 > 위치 권한 선언 + 데이터 보안 갱신";;
            permission:READ_MEDIA_*|permission:READ_EXTERNAL_STORAGE) note="앱 콘텐츠 > 사진·동영상 권한 선언";;
            permission:QUERY_ALL_PACKAGES|permission:REQUEST_INSTALL_PACKAGES|permission:MANAGE_EXTERNAL_STORAGE) note="고위험 권한 — 앱 콘텐츠 선언 필수, 거절 위험 큼";;
            permission:READ_CONTACTS|permission:READ_CALL_LOG|permission:READ_SMS|permission:RECORD_AUDIO|permission:CAMERA) note="데이터 보안 양식 갱신 필요";;
            permission:POST_NOTIFICATIONS|permission:RECEIVE_BOOT_COMPLETED|permission:VIBRATE|permission:WAKE_LOCK|permission:INTERNET|permission:ACCESS_NETWORK_STATE) note="일반 권한 — 선언 불필요";;
            *) note="선언 필요 여부 확인";;
        esac
        echo "   $p → $note"
    done
    exit 2
fi
