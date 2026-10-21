from pathlib import Path
import subprocess as s,json,re,hashlib
r=Path('/Users/beom/.codex/worktrees/android-ui-performance/Untangle');p=Path('/tmp/untangle-perf-20261020/system-splash');a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H']
def adb(*args):return s.check_output(a+list(args),text=True,stderr=s.STDOUT).strip()
meta=json.loads((r/'app/build/outputs/apk/dev/nonMinifiedRelease/output-metadata.json').read_text());pkg=meta['applicationId'];assert pkg=='untangle.ai.kr.dev'
apk=r/'app/build/outputs/apk/dev/nonMinifiedRelease'/meta['elements'][0]['outputFile']
print(adb('install','-r',str(apk)),flush=True)
print(adb('shell','am','force-stop',pkg),flush=True)
print(adb('shell','cmd','package','compile','--reset',pkg),flush=True)
print(adb('shell','pm','art','clear-app-profiles',pkg),flush=True)
print(adb('install','-r',str(r/'baselineprofile/build/outputs/apk/dev/nonMinifiedRelease/baselineprofile-dev-nonMinifiedRelease.apk')),flush=True)
with (p/'profile-capture.log').open('w') as f:
 result=s.run(a+['shell','am','instrument','-w','-e','class','com.untangle.baselineprofile.BaselineProfileGenerator','-e','androidx.benchmark.enabledRules','BaselineProfile','com.untangle.baselineprofile/androidx.test.runner.AndroidJUnitRunner'],stdout=f,stderr=s.STDOUT)
log=(p/'profile-capture.log').read_text();assert result.returncode==0 and 'OK (1 test)' in log,log[-2500:]
print(log[-1000:],flush=True)
raw=p/'captured-startup-prof.txt';print(adb('pull','/sdcard/Android/media/com.untangle.baselineprofile/BaselineProfileGenerator_generate-startup-prof.txt',str(raw)),flush=True)
merged={}
for line in raw.read_text().splitlines():
 m=re.fullmatch(r'(H?S?P?)(L.+)',line);assert m,line
 flags,descriptor=m.groups();merged.setdefault(descriptor,set()).update(flags)
normalized=[''.join(f for f in 'HSP' if f in flags)+descriptor for descriptor,flags in merged.items()]
data=('\n'.join(normalized)+'\n').encode()
assert b'com/untangle/feature/splash' not in data
assert b'androidx/core/splashscreen' in data
for n in ('baseline-prof.txt','startup-prof.txt'):(r/'app/src/main/generated/baselineProfiles'/n).write_bytes(data)
(p/'profile-normalization.json').write_text(json.dumps(dict(raw_rules=len(raw.read_text().splitlines()),canonical_rules=len(normalized),sha256=hashlib.sha256(data).hexdigest(),normalization='union only observed H/S/P flags for identical descriptors',apk_sha256=hashlib.sha256(apk.read_bytes()).hexdigest()),indent=2))
print((p/'profile-normalization.json').read_text(),flush=True)
