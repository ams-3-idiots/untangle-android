from pathlib import Path
import subprocess,time,json,re,xml.etree.ElementTree as E
p=Path('/tmp/untangle-perf-20261020/ime-dismiss-ui');p.mkdir(exist_ok=True)
a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H'];checks={}
def r(*v):return subprocess.check_output(a+list(v))
def tap(x,y,wait=.8):r('shell','input','tap',str(x),str(y));time.sleep(wait)
def xml():
 r('shell','uiautomator','dump','/sdcard/untangle-verify.xml');return E.fromstring(r('shell','cat','/sdcard/untangle-verify.xml'))
def tag(n):return any(x.get('resource-id')==n for x in xml().iter())
def verify(k,v):checks[k]=bool(v);print(k,v,flush=True);assert v,k

def shot(n):
 (p/(n+'.png')).write_bytes(r('exec-out','screencap','-p'))
 subprocess.run(['sips','-Z','1000',str(p/(n+'.png')),'--out',str(p/(n+'-small.png'))],capture_output=True)
def mode():
 s=r('shell','dumpsys','window','windows').decode();b=next(b for b in s.split('Window #') if 'untangle.ai.kr.dev/com.untangle.app.MainActivity' in b.split('\n')[0]);return re.search(r'adjust=(\w+)',b).group(1)
def openchat():tap(905,2140);verify('open_'+str(len(checks)),tag('chat_sheet'))
def drag():r('shell','input','swipe','540','270','540','1900','500');time.sleep(1)
r('shell','am','force-stop','untangle.ai.kr.dev');r('shell','am','start','-W','-n','untangle.ai.kr.dev/com.untangle.app.MainActivity');time.sleep(3)
checks['mode_before']=mode()
v=subprocess.Popen(a+['shell','screenrecord','--time-limit','5','/sdcard/untangle-ime-regression.mp4']);time.sleep(.7);tap(905,2140);shot('chat');v.wait();r('pull','/sdcard/untangle-ime-regression.mp4',str(p/'entry.mp4'))
verify('chat_open',tag('chat_sheet'));checks['mode_during']=mode();verify('background_hidden_from_accessibility',not tag('today_list'))
r('shell','input','swipe','540','650','540','1500','500');time.sleep(.5);verify('transcript_scroll_keeps_sheet',tag('chat_sheet'))
r('shell','input','swipe','540','1500','540','650','500');time.sleep(.5);drag();verify('drag_closes_chat',not tag('chat_sheet'))
openchat();tap(540,170);verify('backdrop_closes_chat',not tag('chat_sheet'))
openchat();tap(400,2140);verify('ime_shown_before_drag',b'mInputShown=true' in r('shell','dumpsys','input_method'));shot('keyboard');drag();verify('drag_with_keyboard_closes_chat',not tag('chat_sheet'));verify('ime_hidden_after_drag',b'mInputShown=true' not in r('shell','dumpsys','input_method'))
for i in range(3):
 tap(905,2140,wait=.10);r('shell','input','keyevent','KEYCODE_BACK');time.sleep(1);verify(f'rapid_open_back_{i+1}',not tag('chat_sheet'))
checks['mode_after']=mode();verify('window_mode_restored',checks['mode_before']==checks['mode_after']=='pan' and checks['mode_during']=='nothing')
verify('home_accessible_after_close',tag('today_list'));tap(540,2140);shot('plan');tap(170,2140);verify('tabs_work_after_chat',tag('today_list'));shot('home')
(p/'checks.json').write_text(json.dumps(checks,ensure_ascii=False,indent=2));print('ALL PASS',flush=True)
