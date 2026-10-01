#!/usr/bin/env python3
# Stop 훅: 메인 세션 컨텍스트가 THRESHOLD를 넘은 뒤 STEP만큼 자랄 때마다 한 번 사용자에게 압축·새 세션을 권한다.
# /compact는 사용자만 실행할 수 있으므로 모델 컨텍스트(additionalContext)가 아니라 systemMessage로 사용자에게 보낸다.
# 컨텍스트 신호는 affaan-m/ECC@e482e579 scripts/hooks/suggest-compact.js에서 옮겼다(MIT, LICENSE-ECC).
import json
import os
import sys
import tempfile

THRESHOLD = 200_000  # .claude/settings.json autoCompactWindow보다 낮아야 자동 압축 전에 알린다
STEP = 50_000
TAIL = 256 * 1024


def latest_context(path):
    with open(path, 'rb') as f:
        size = f.seek(0, os.SEEK_END)
        f.seek(max(0, size - TAIL))
        lines = f.read().decode('utf-8', 'ignore').splitlines()[1 if size > TAIL else 0:]
    for line in reversed(lines):
        try:
            u = json.loads(line)['message']['usage']
            n = u.get('input_tokens', 0) + u.get('cache_read_input_tokens', 0) + u.get('cache_creation_input_tokens', 0)
        except (ValueError, KeyError, TypeError, AttributeError):
            continue
        if n > 0:  # 합성 메시지는 usage가 전부 0이다
            return n
    return 0


def main():
    try:
        hook = json.load(sys.stdin)
        tokens = latest_context(hook['transcript_path'])
    except (OSError, ValueError, KeyError, TypeError):
        return
    sid = ''.join(c for c in str(hook.get('session_id', '')) if c.isalnum() or c == '-')
    state = os.path.join(tempfile.gettempdir(), 'untangle-compact-' + sid)
    bucket = (tokens - THRESHOLD) // STEP if tokens >= THRESHOLD else -1
    try:
        with open(state) as f:
            last = int(f.read())
    except (OSError, ValueError):
        last = -1
    if bucket == last:
        return
    # 압축으로 버킷이 내려가도 기록해야 다음에 다시 넘을 때 알린다
    with open(state, 'w') as f:
        f.write(str(bucket))
    if bucket > last:
        print(json.dumps({'systemMessage': f'컨텍스트 약 {tokens // 1000}K: 다음 요청이 새 작업 단위라면 /compact 하거나 새 세션에서 이어가세요(남길 패턴이 있으면 먼저 /learn-eval).'},
                         ensure_ascii=False))


if __name__ == '__main__':
    main()
