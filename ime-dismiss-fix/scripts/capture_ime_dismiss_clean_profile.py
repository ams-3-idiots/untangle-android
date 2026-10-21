import pathlib,subprocess,time,re,json
p=pathlib.Path('/tmp/untangle-perf-20261020');root=pathlib.Path('/Users/beom/.codex/worktrees/android-ui-performance/Untangle');a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H'];pkg='untangle.ai.kr.dev'
def run(*args):return subprocess.check_output(a+list(args),text=True,stderr=subprocess.STDOUT)
def mode():
 s=run('shell','dumpsys','window','windows');block=next(b for b in s.split('Window #') if 'untangle.ai.kr.dev/com.untangle.app.MainActivity' in b.split('\n')[0]);return re.search(r'adjust=(\w+)',block).group(1)
print(run('install','-r',str(root/'app/build/outputs/apk/dev/nonMinifiedRelease/app-dev-nonMinifiedRelease.apk')),flush=True)
print(run('shell','cmd','package','compile','--reset',pkg),flush=True)
print(run('shell','pm','art','clear-app-profiles',pkg),flush=True)
print(run('install','-r',str(root/'baselineprofile/build/outputs/apk/dev/nonMinifiedRelease/baselineprofile-dev-nonMinifiedRelease.apk')),flush=True)
run('shell','am','force-stop',pkg);run('shell','am','start','-W','-n',pkg+'/com.untangle.app.MainActivity');time.sleep(2)
m={'before':mode()};run('shell','input','tap','905','2140');time.sleep(1);m['during']=mode();run('shell','input','tap','965','320');time.sleep(1);m['after']=mode();(p/'ime-dismiss-clean-soft-input-mode-restoration.json').write_text(json.dumps(m,indent=2));print(m,flush=True);assert m['before']==m['after'] and m['during']=='nothing',m
with (p/'ime-dismiss-clean-profile-capture.log').open('w') as f:
 r=subprocess.run(a+['shell','am','instrument','-w','-e','class','com.untangle.baselineprofile.BaselineProfileGenerator','-e','androidx.benchmark.enabledRules','BaselineProfile','com.untangle.baselineprofile/androidx.test.runner.AndroidJUnitRunner'],stdout=f,stderr=subprocess.STDOUT)
s=(p/'ime-dismiss-clean-profile-capture.log').read_text();assert r.returncode==0 and 'OK (1 test)' in s,s[-3000:]
print(s[-1200:],flush=True)
raw=p/'ime-dismiss-clean-captured-startup-prof.txt';run('pull','/sdcard/Android/media/com.untangle.baselineprofile/BaselineProfileGenerator_generate-startup-prof.txt',str(raw));data=raw.read_bytes()
for n in ['baseline-prof.txt','startup-prof.txt']:(root/'app/src/main/generated/baselineProfiles'/n).write_bytes(data)
print('Profile rules:',len(data.splitlines()),flush=True)
