from pathlib import Path
import subprocess as s,json,re,hashlib
r=Path('/Users/beom/.codex/worktrees/android-ui-performance/Untangle');p=Path('/tmp/untangle-perf-20261020/pr740-review-fixes');adb_path='/Users/beom/Library/Android/sdk/platform-tools/adb';rows=s.check_output([adb_path,'devices','-l'],text=True).splitlines()[1:];matches=[line.split()[0] for line in rows if 'R3CRC0WF54H' in line and len(line.split())>1 and line.split()[1]=='device'];assert matches,matches;serial='R3CRC0WF54H' if 'R3CRC0WF54H' in matches else matches[0];a=[adb_path,'-s',serial]
def adb(*args):return s.check_output(a+list(args),text=True,stderr=s.STDOUT).strip()
assert adb('shell','getprop','ro.serialno')=='R3CRC0WF54H'
print('Device:',serial,adb('shell','getprop','ro.product.model'),flush=True)
meta=json.loads((r/'app/build/outputs/apk/dev/nonMinifiedRelease/output-metadata.json').read_text());pkg=meta['applicationId'];assert pkg=='untangle.ai.kr.dev'
apk=r/'app/build/outputs/apk/dev/nonMinifiedRelease'/meta['elements'][0]['outputFile']
print(adb('install','-r',str(apk)),flush=True)
print(adb('shell','am','broadcast','-a','androidx.profileinstaller.action.SKIP_FILE','-n',pkg+'/androidx.profileinstaller.ProfileInstallReceiver','--es','EXTRA_SKIP_FILE_OPERATION','WRITE_SKIP_FILE'),flush=True)
print(adb('shell','am','force-stop',pkg),flush=True)
print(adb('shell','cmd','package','compile','-f','-m','verify',pkg),flush=True)
print(adb('shell','pm','art','clear-app-profiles',pkg),flush=True)
print(adb('install','-r',str(r/'baselineprofile/build/outputs/apk/dev/nonMinifiedRelease/baselineprofile-dev-nonMinifiedRelease.apk')),flush=True)
media='/sdcard/Android/media/com.untangle.baselineprofile/'
files={'journey':'BaselineProfileGenerator_generate-baseline-prof.txt','startup':'BaselineProfileGenerator_startup-startup-prof.txt'}
for f in files.values():adb('shell','rm','-f',media+f)
with (p/'profile-capture.log').open('w') as out:
 result=s.run(a+['shell','am','instrument','-w','-e','class','com.untangle.baselineprofile.BaselineProfileGenerator','-e','androidx.benchmark.enabledRules','BaselineProfile','com.untangle.baselineprofile/androidx.test.runner.AndroidJUnitRunner'],stdout=out,stderr=s.STDOUT)
log=(p/'profile-capture.log').read_text();assert result.returncode==0 and 'OK (2 tests)' in log,log[-2500:]
print(log[-1500:],flush=True)
raw={}
for k,f in files.items():
 dst=p/f;print(adb('pull',media+f,str(dst)),flush=True);raw[k]=dst.read_text().splitlines()
def merged(lines):
 rules={}
 for line in lines:
  m=re.fullmatch(r'(H?S?P?)(L.+)',line);assert m,line
  flags,descriptor=m.groups();rules.setdefault(descriptor,set()).update(flags)
 return rules
def data(rules):return ('\n'.join(''.join(f for f in 'HSP' if f in flags)+desc for desc,flags in rules.items())+'\n').encode()
startup=merged(raw['startup']);assert not any('ChatBottomSheetKt;->ChatBottomSheet(' in d for d in startup),'startup capture contains chat execution';baseline=merged(raw['journey']+raw['startup']);assert startup.keys()<baseline.keys()
assert len(startup)<len(baseline)
output=r/'app/src/main/generated/baselineProfiles';info={'apk_sha256':hashlib.sha256(apk.read_bytes()).hexdigest(),'raw_rules':{k:len(v) for k,v in raw.items()},'baseline_inputs':['journey','startup'],'startup_inputs':['startup'],'normalization':'union only observed H/S/P flags for identical descriptors'}
for kind,rules in [('baseline',baseline),('startup',startup)]:
 content=data(rules);assert b'com/untangle/feature/splash' not in content;assert b'createNavigationState' not in content
 if kind=='baseline':assert b'ChatBottomSheet' in content
 (output/(kind+'-prof.txt')).write_bytes(content)
 info[kind]={'rules':len(rules),'sha256':hashlib.sha256(content).hexdigest()}
(p/'profile-normalization.json').write_text(json.dumps(info,indent=2));print(json.dumps(info,indent=2),flush=True)
