from pathlib import Path
import subprocess as s,time,json,xml.etree.ElementTree as E,re,shlex
r=Path('/Users/beom/.codex/worktrees/android-ui-performance/Untangle');p=Path('/tmp/untangle-perf-20261020/system-splash/device');p.mkdir(exist_ok=True);a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H'];checks={}
def adb(*args):return s.check_output(a+list(args),text=True,stderr=s.STDOUT).strip()
meta=json.loads((r/'app/build/outputs/apk/dev/release/output-metadata.json').read_text());pkg=meta['applicationId'];comp=adb('shell','cmd','package','resolve-activity','--brief','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER',pkg).splitlines()[-1];assert comp.startswith(pkg+'/')
def check(k,b):checks[k]=b;print(k,b,flush=True);assert b,k
def tree(label):
 adb('shell','uiautomator','dump','/sdcard/system-splash-life.xml');t=E.fromstring(adb('shell','cat','/sdcard/system-splash-life.xml'));(p/(label+'.xml')).write_bytes(E.tostring(t));return t
def node(t,tag):return next(n for n in t.iter() if n.get('resource-id')==tag)
def has(t,tag):return any(n.get('resource-id')==tag for n in t.iter())
def selected(t,label):return any(n.get('selected')=='true' and any(c.get('text')==label or c.get('content-desc')==label for c in n.iter()) for n in t.iter())
def tap(n):
 l,t,rr,b=map(int,re.findall(r'\d+',n.get('bounds')));adb('shell','input','tap',str((l+rr)//2),str((t+b)//2));time.sleep(.8)
def link(uri):return adb('shell',shlex.join(['am','start','-W','-a','android.intent.action.VIEW','-d',uri,'-n',comp]))
adb('shell','am','force-stop',pkg);(p/'cold-link-launch.txt').write_text(link('untangle://plan?source=widget&remaining=1'));time.sleep(2)
t=tree('cold-plan');check('cold_deeplink_opens_plan',selected(t,'계획'))
tap(node(t,'chat_fab'));check('chat_on_plan_open',has(tree('plan-chat'),'chat_sheet'))
night=adb('shell','cmd','uimode','night');mode=night.split(':')[-1].strip();check('night_mode_recognized',mode in ('yes','no','auto','custom'))
try:
 adb('shell','cmd','uimode','night','no' if mode=='yes' else 'yes');time.sleep(1.5)
 check('configuration_change_keeps_chat',has(tree('config-chat'),'chat_sheet'))
finally:
 adb('shell','cmd','uimode','night',mode);time.sleep(1)
oldpid=adb('shell','pidof',pkg);adb('shell','input','keyevent','3');time.sleep(1);adb('shell','am','kill',pkg);time.sleep(1)
proc=s.run(a+['shell','pidof',pkg],capture_output=True,text=True);check('background_process_killed',proc.returncode!=0)
(p/'restored-launch.txt').write_text(adb('shell','am','start','-W','-a','android.intent.action.MAIN','-c','android.intent.category.LAUNCHER','-f','0x10200000','-n',comp));time.sleep(2)
newpid=adb('shell','pidof',pkg);checks['old_pid']=oldpid;checks['restored_pid']=newpid;check('new_process_created',oldpid!=newpid)
t=tree('process-restored-chat');check('process_restore_keeps_chat',has(t,'chat_sheet'))
adb('shell','input','keyevent','4');time.sleep(1);check('process_restore_keeps_plan_tab',selected(tree('process-restored-plan'),'계획'))
(p/'warm-link-launch.txt').write_text(link('untangle://plan?source=widget&remaining=1'));time.sleep(1);check('warm_deeplink_opens_plan',selected(tree('warm-plan'),'계획'))
# Return to home using the actual tab node.
t=tree('before-home');home=next(n for n in t.iter() if n.get('clickable')=='true' and any(c.get('text')=='할 일' for c in n.iter()));tap(home);check('home_after_backstack_work',selected(tree('home-final'),'할 일'))
(p/'checks.json').write_text(json.dumps(checks,ensure_ascii=False,indent=2));print('ALL PASS',flush=True)
