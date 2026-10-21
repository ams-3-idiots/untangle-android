from pathlib import Path
import re,json,hashlib
p=Path('/tmp/untangle-perf-20261020');root=Path('/Users/beom/.codex/worktrees/android-ui-performance/Untangle');raw=(p/'ime-dismiss-clean-captured-startup-prof.txt').read_text().splitlines();merged={}
for line in raw:
 match=re.fullmatch(r'(H?S?P?)(L.+)',line);assert match,line
 flags,descriptor=match.groups();merged.setdefault(descriptor,set()).update(flags)
normalized=[''.join(flag for flag in 'HSP' if flag in flags)+descriptor for descriptor,flags in merged.items()]
assert len(normalized)==len(set(line[line.index('L'):] for line in raw))
for line in normalized:
 match=re.fullmatch(r'(H?S?P?)(L.+)',line);flags,descriptor=match.groups();assert set(flags)==merged[descriptor]
data=('\n'.join(normalized)+'\n').encode()
for name in ['baseline-prof.txt','startup-prof.txt']:(root/'app/src/main/generated/baselineProfiles'/name).write_bytes(data)
j=dict(raw_rules=len(raw),canonical_rules=len(normalized),merge='identical descriptors merge observed H/S/P flags by set union; no descriptors added or dropped',sha256=hashlib.sha256(data).hexdigest());(p/'ime-dismiss-profile-normalization.json').write_text(json.dumps(j,indent=2));print(j)
