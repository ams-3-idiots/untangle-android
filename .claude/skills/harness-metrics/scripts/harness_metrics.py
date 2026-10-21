#!/usr/bin/env python3
# Untangle 세션 트랜스크립트(~/.claude/projects)에서 하네스의 비용 구조와 시간 분해를 집계한다.
# 사용: harness_metrics.py --since 2026-08-28 [--until 2026-09-27] [--with-commit <sha>]
import argparse
import glob
import json
import os
import re
import statistics as st
import subprocess
from collections import defaultdict
from datetime import datetime, timezone

ROOT = os.path.expanduser('~/.claude/projects')
REPO = os.path.abspath(os.path.join(os.path.dirname(__file__), '../../../..'))
# 입력 단가를 1로 둔 가격 비율. 캐시 쓰기는 1시간 TTL 단가(2배)로 본다.
W = dict(inp=1, cc=2, cr=0.1, out=5)
BUCKETS = [(0, 100e3, '<100K'), (100e3, 200e3, '100-200K'), (200e3, 400e3, '200-400K'), (400e3, float('inf'), '400K+')]
MAX_GAP = 3600  # 이보다 긴 간격은 자리를 비운 시간으로 보고 시간 분해에서 뺀다


def untangle_dirs():
    # 워크트리 세션은 저장소 본체가 아닌 폴더에 쌓이므로 워크트리 폴더까지 포함해야 위임 실태가 잡힌다
    return [d for d in glob.glob(ROOT + '/*') if 'Android-Untangle' in d or 'orca-workspaces-Untangle' in d]


def entries(path):
    out = []
    for line in open(path, errors='ignore'):
        try:
            o = json.loads(line)
        except ValueError:
            continue
        if o.get('timestamp') and o.get('type') in ('user', 'assistant'):
            out.append(o)
    return out


def calls_of(ents):
    # 응답 하나가 콘텐츠 블록마다 한 줄씩 기록되고 줄마다 같은 usage가 반복되므로 message.id로 한 번만 센다
    seen = {}
    for o in ents:
        m = o.get('message') or {}
        u, mid = m.get('usage'), m.get('id')
        if o['type'] != 'assistant' or not u or not mid or mid in seen:
            continue
        seen[mid] = dict(ts=o['timestamp'], inp=u.get('input_tokens', 0), cc=u.get('cache_creation_input_tokens', 0),
                         cr=u.get('cache_read_input_tokens', 0), out=u.get('output_tokens', 0))
    calls = sorted(seen.values(), key=lambda c: c['ts'])
    for c in calls:
        c['ctx'] = c['inp'] + c['cc'] + c['cr']
    return calls


class BranchFilter:
    def __init__(self, sha):
        self.sha, self.cache, self.unknown = sha, {}, 0

    def ok(self, branch):
        if not self.sha:
            return True
        if branch not in self.cache:
            codes = [subprocess.run(['git', '-C', REPO, 'merge-base', '--is-ancestor', self.sha, ref],
                                    capture_output=True).returncode for ref in (branch, 'origin/' + (branch or ''))]
            self.cache[branch] = 0 in codes
            self.unknown += 0 not in codes and 1 not in codes  # 브랜치가 지워져 판정할 수 없는 경우
        return self.cache[branch]


def select(paths, args, bf):
    picked = []
    for p in paths:
        ents = entries(p)
        if args.branch:
            # 메인 세션은 도중에 브랜치를 바꾸므로 세션이 아니라 줄 단위로 거른다
            ents = [o for o in ents if o.get('gitBranch') == args.branch]
        if not ents:
            continue
        t0 = ents[0]['timestamp']
        if t0 < args.since or (args.until and t0 >= args.until) or not bf.ok(ents[0].get('gitBranch')):
            continue
        picked.append((p, ents))
    return picked


def weighted(t):
    return sum(t[k] * W[k] for k in W)


def totals(calls):
    return {k: sum(c[k] for c in calls) for k in W}


def p90(a):
    return sorted(a)[min(len(a) - 1, int(len(a) * 0.9))]


def agent_type(path):
    try:
        return json.load(open(path[:-len('.jsonl')] + '.meta.json')).get('agentType', '?')
    except (OSError, ValueError):
        return '(meta 없음)'


def tool_names(entry):
    c = (entry.get('message') or {}).get('content')
    return [x.get('name') for x in c if isinstance(x, dict) and x.get('type') == 'tool_use'] if isinstance(c, list) else []


def is_tool_result(entry):
    c = (entry.get('message') or {}).get('content')
    return isinstance(c, list) and any(isinstance(x, dict) and x.get('type') == 'tool_result' for x in c)


def text_of(entry):
    c = (entry.get('message') or {}).get('content')
    if isinstance(c, str):
        return c
    return ' '.join(x.get('text', '') for x in c if isinstance(x, dict)) if isinstance(c, list) else ''


def st_ts(o):
    return datetime.fromisoformat(o['timestamp'].replace('Z', '+00:00')).timestamp()


def gaps(ents):
    for a, b in zip(ents, ents[1:]):
        dt = st_ts(b) - st_ts(a)
        if 0 <= dt <= MAX_GAP:
            yield a, b, dt


def report_cost(mains, subs):
    ms = [calls_of(e) for _, e in mains]
    ms = [c for c in ms if c]
    sub_calls = [(agent_type(p), calls_of(e)) for p, e in subs]
    sub_calls = [(t, c) for t, c in sub_calls if c]
    mt = {k: sum(totals(c)[k] for c in ms) for k in W}
    stt = {k: sum(totals(c)[k] for _, c in sub_calls) for k in W}
    total = weighted(mt) + weighted(stt)
    print(f"## 비용 구조: 메인 세션 {len(ms)}개, 서브에이전트 실행 {len(sub_calls)}회")
    print(f"비용 비중(가격 비율 가중) 메인 {weighted(mt) / total * 100:.0f} : 서브 {weighted(stt) / total * 100:.0f}")
    print('항목별 비중: ' + ', '.join(f"{k} {(mt[k] + stt[k]) * W[k] / total * 100:.1f}%" for k in W))
    n = [len(c) for c in ms]
    print(f"합계 호출 메인 {sum(n)} · 서브 {sum(len(c) for _, c in sub_calls)} · 가중 비용 {total / 1e6:.1f}M(입력 토큰 환산)")
    peaks = [max(x['ctx'] for x in c) for c in ms]
    firsts = [c[0]['ctx'] for c in ms]
    print(f"세션당 호출 수 중앙 {st.median(n):.0f} · p90 {p90(n)} · 최대 {max(n)}")
    print(f"세션 최대 컨텍스트 중앙 {st.median(peaks) / 1e3:.0f}K · p90 {p90(peaks) / 1e3:.0f}K · 최대 {max(peaks) / 1e3:.0f}K"
          f" · 200K 초과 {sum(p > 200e3 for p in peaks)}/{len(peaks)} · 400K 초과 {sum(p > 400e3 for p in peaks)}")
    all_calls = [x for c in ms for x in c]
    cr = sum(x['cr'] for x in all_calls)
    print(f"메인 캐시 읽기 중 200K 초과 호출 몫 {sum(x['cr'] for x in all_calls if x['ctx'] > 200e3) / cr * 100:.0f}%"
          f" · 400K 초과 몫 {sum(x['cr'] for x in all_calls if x['ctx'] > 400e3) / cr * 100:.0f}%")
    print(f"첫 호출 컨텍스트(고정 오버헤드) 메인 중앙 {st.median(firsts) / 1e3:.0f}K"
          f" · 고정분 재전송이 메인 캐시 읽기에서 차지하는 몫 약 {sum(c[0]['ctx'] * len(c) for c in ms) / cr * 100:.0f}%")
    costs = sorted((weighted(totals(c)) for c in ms), reverse=True)
    top = max(1, len(costs) // 10)
    print(f"비용 상위 10% 세션이 메인 비용에서 차지하는 몫 {sum(costs[:top]) / sum(costs) * 100:.0f}%")
    by = defaultdict(list)
    for t, c in sub_calls:
        by[t].append(c)
    sub_total = weighted(stt)
    print("서브에이전트 유형별(비용순):")
    for t, runs in sorted(by.items(), key=lambda kv: -sum(weighted(totals(c)) for c in kv[1]))[:8]:
        print(f"  {t:26s} 실행 {len(runs):4d} · 첫 호출 중앙 {st.median(c[0]['ctx'] for c in runs) / 1e3:5.1f}K"
              f" · 호출 중앙 {st.median(len(c) for c in runs):4.0f} · 비용 {sum(weighted(totals(c)) for c in runs) / sub_total * 100:5.1f}%"
              f" ({sum(weighted(totals(c)) for c in runs) / 1e6:.2f}M)")


def read_paths(ents, lo, hi):
    return {x.get('input', {}).get('file_path') for o in ents if lo < o['timestamp'] <= hi
            for x in ((o.get('message') or {}).get('content') or []) if isinstance(x, dict) and x.get('name') == 'Read'}


def report_compaction(mains):
    # 압축 표지 형식은 실측한 적이 없으므로 직전 호출 대비 컨텍스트가 절반 아래로 떨어진 지점을 압축으로 본다
    cuts, sessions, reread = 0, 0, 0
    for _, ents in mains:
        calls = calls_of(ents)
        ts = [b['ts'] for a, b in zip(calls, calls[1:]) if a['ctx'] > 100e3 and b['ctx'] < a['ctx'] / 2]
        if not ts:
            continue
        cuts, sessions = cuts + len(ts), sessions + 1
        for t, nxt in zip(ts, ts[1:] + ['~']):
            reread += len(read_paths(ents, '', t) & read_paths(ents, t, nxt))
    per = f" · 압축 뒤 다시 읽은 파일 압축당 {reread / cuts:.1f}개" if cuts else ''
    print(f"압축(자동·수동) {cuts}회 · 압축이 있었던 세션 {sessions}개{per}")


def report_learning(mains, subs):
    # 날짜가 든 표지만 센다 — 표지 형식을 설명하는 문서(learn-eval·이 스킬)가 걸리지 않게 한다
    mark = re.compile(r'<!-- learn-eval \d{4}-\d{2}-\d{2} -->')
    files = glob.glob(REPO + '/.claude/rules/**/*.md', recursive=True) + glob.glob(REPO + '/.claude/skills/*/SKILL.md')
    marks = {p: len(mark.findall(open(p).read())) for p in files}
    learned = {p.split('/')[-2] for p, n in marks.items() if n and p.endswith('SKILL.md')}
    runs = used = 0
    for _, ents in mains + subs:
        for o in ents:
            t = text_of(o)
            runs += '<command-name>/learn-eval</command-name>' in t
            used += any(f'<command-name>/{s}</command-name>' in t for s in learned)
            for x in (o.get('message') or {}).get('content') or []:
                if isinstance(x, dict) and x.get('name') == 'Skill':
                    s = (x.get('input') or {}).get('skill')
                    runs, used = runs + (s == 'learn-eval'), used + (s in learned)
    idx = os.path.join(ROOT, REPO.replace('/', '-'), 'memory', 'MEMORY.md')
    lines = open(idx).read().count('\n- ') if os.path.exists(idx) else 0
    size = os.path.getsize(idx) if os.path.exists(idx) else 0
    print(f"\n## 학습 루프\nlearn-eval 실행 {runs}회 · 학습 표지 {sum(marks.values())}개(표지가 있는 스킬 {len(learned)}개, 그 스킬 호출 {used}회)"
          f" · 메모리 인덱스 {lines}항목 {size / 1e3:.1f}KB(집계 구간과 무관한 현재 값)")


def report_time(mains, subs):
    cat, lat, inputs = defaultdict(float), defaultdict(list), 0
    for _, ents in mains:
        for a, b, dt in gaps(ents):
            if b['type'] == 'assistant':
                # 2분 넘는 응답은 출력이 수백 토큰뿐인 API 정체였다(2026-10-18 실측)
                cat['응답 정체(2분 초과 응답)' if dt > 120 else '모델 응답'] += dt
            elif is_tool_result(b):
                names = tool_names(a)
                if 'AskUserQuestion' in names:
                    cat['사용자 결정(AskUserQuestion)'] += dt
                elif 'gradlew' in json.dumps((a.get('message') or {}).get('content')):
                    cat['Gradle 빌드·테스트'] += dt
                else:
                    cat['기타 도구 실행'] += dt
            else:
                t = text_of(b)
                if 'task-notification' in t:
                    cat['백그라운드 서브에이전트 대기'] += dt
                elif 'Another Claude session sent a message' in t[:200] or 'Cross-session idle notice' in t[:200]:
                    cat['교차 세션 대기'] += dt
                elif b.get('isMeta') or '<system-reminder>' in t[:200] or 'command-name' in t:
                    cat['시스템 이벤트'] += dt
                else:
                    cat['사용자 입력 사이 간격'] += dt
                    inputs += 1
        prev, seen = None, set()
        for o in ents:
            if o['type'] == 'user':
                prev = o
                continue
            m = o.get('message') or {}
            u, mid = m.get('usage'), m.get('id')
            if not u or mid in seen or prev is None:
                continue
            seen.add(mid)
            dt = st_ts(o) - st_ts(prev)
            ctx = u.get('input_tokens', 0) + u.get('cache_creation_input_tokens', 0) + u.get('cache_read_input_tokens', 0)
            if 0 < dt < 600:
                lat[next(k for lo, hi, k in BUCKETS if lo <= ctx < hi)].append(dt)
            prev = None
    total = sum(cat.values())
    print(f"\n## 시간 분해: 메인 세션 벽시계 {total / 3600:.1f}시간({MAX_GAP // 60}분 넘는 간격 제외) · 사용자 입력 {inputs}회")
    for k, v in sorted(cat.items(), key=lambda kv: -kv[1]):
        print(f"  {k:26s} {v / 3600:6.1f}시간 {v / total * 100:5.1f}%")
    print("컨텍스트 크기별 모델 응답 지연(중앙 · p90):")
    for _, _, k in BUCKETS:
        if lat[k]:
            print(f"  {k:9s} n={len(lat[k]):5d} {st.median(lat[k]):5.1f}s · {p90(lat[k]):5.1f}s")
    scat = defaultdict(float)
    for _, ents in subs:
        for a, b, dt in gaps(ents):
            if b['type'] == 'assistant':
                scat['모델 응답'] += dt
            elif 'gradlew' in json.dumps((a.get('message') or {}).get('content')):
                scat['Gradle'] += dt
            else:
                scat['도구 실행'] += dt
    stotal = sum(scat.values())
    if stotal:
        print(f"서브에이전트 누적 {stotal / 3600:.0f}시간: " + ' · '.join(
            f"{k} {v / stotal * 100:.0f}%" for k, v in sorted(scat.items(), key=lambda kv: -kv[1])))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--since', required=True, help='세션 시작 시각 하한(YYYY-MM-DD, UTC)')
    ap.add_argument('--until', help='세션 시작 시각 상한(미포함)')
    ap.add_argument('--with-commit', help='이 커밋을 포함한 브랜치에서 돈 세션만 센다')
    ap.add_argument('--branch', help='이 브랜치에서 기록된 줄만 센다(과제별 기준선)')
    ap.add_argument('--dirs', help='이 문자열이 든 프로젝트 폴더만 읽는다(집계 경로 밖에 둔 5단계 재실행 워크트리)')
    args = ap.parse_args()
    if args.with_commit:
        # 브랜치 포함 여부는 지금 시점의 ref로만 판정되므로, 커밋 전에 시작한 세션은 시각으로 거른다
        iso = subprocess.run(['git', '-C', REPO, 'show', '-s', '--format=%cI', args.with_commit],
                             capture_output=True, text=True, check=True).stdout.strip()
        committed = datetime.fromisoformat(iso).astimezone(timezone.utc).strftime('%Y-%m-%dT%H:%M:%S')
        args.since = max(args.since, committed)
    bf = BranchFilter(args.with_commit)
    dirs = [d for d in glob.glob(ROOT + '/*') if args.dirs in d] if args.dirs else untangle_dirs()
    # 서브에이전트는 메인 트랜스크립트에 없고 <세션id>/subagents/ 아래 따로 쌓인다
    mains = select([f for d in dirs for f in glob.glob(d + '/*.jsonl')], args, bf)
    subs = select([f for d in dirs for f in glob.glob(d + '/*/subagents/agent-*.jsonl')], args, bf)
    window = f"{args.since} ~ {args.until or '현재'}" + (f", {args.with_commit[:8]} 포함 브랜치만" if args.with_commit else '') \
        + (f", 브랜치 {args.branch}" if args.branch else '')
    print(f"# 하네스 지표 ({window})")
    if bf.unknown:
        print(f"(브랜치가 지워져 판정하지 못해 제외한 브랜치 {bf.unknown}개)")
    if not mains:
        print('해당 구간의 세션이 없다')
        return
    report_cost(mains, subs)
    report_compaction(mains)
    report_learning(mains, subs)
    report_time(mains, subs)


if __name__ == '__main__':
    main()
