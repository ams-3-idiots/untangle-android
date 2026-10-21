import subprocess as s,time,pathlib,sys,json,hashlib
root=pathlib.Path('/tmp/untangle-perf-20261020/system-splash')
root.mkdir(exist_ok=True)
label=sys.argv[1]; out=root/label; out.mkdir(exist_ok=True)
a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H']
def adb(*args): return s.check_output(a+list(args),text=True).strip()
pkg='untangle.ai.kr.dev'
component=adb('shell','cmd','package','resolve-activity','--brief','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER',pkg).splitlines()[-1]
assert component.startswith(pkg+'/')
path=adb('shell','pm','path',pkg).splitlines()[0].removeprefix('package:')
(out/'installed-hash.txt').write_text(adb('shell','sha256sum',path))
(out/'settings.txt').write_text('\n'.join(adb('shell','settings','get','global',x) for x in ['window_animation_scale','transition_animation_scale','animator_duration_scale']))
for i in range(1,1+(int(sys.argv[2]) if len(sys.argv)>2 else 3)):
 adb('shell','input','keyevent','3'); adb('shell','am','force-stop',pkg); time.sleep(.7)
 remote=f'/sdcard/system-splash-{label}-{i}.mp4'
 p=s.Popen(a+['shell','screenrecord','--bit-rate','10000000','--time-limit','7',remote],stdout=s.PIPE,stderr=s.PIPE)
 time.sleep(.8)
 (out/f'launch-{i}.txt').write_text(adb('shell','am','start','-W','-n',component))
 p.wait(timeout=10)
 adb('pull',remote,str(out/f'launch-{i}.mp4')); adb('shell','rm',remote)
 print(label,i,flush=True)
(out/'ui.xml').write_text(adb('shell','uiautomator','dump','/sdcard/system-splash-ui.xml')+'\n'+adb('shell','cat','/sdcard/system-splash-ui.xml'))
