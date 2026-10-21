from pathlib import Path
import subprocess,time,json,re,xml.etree.ElementTree as E
from PIL import Image
from collections import Counter
p=Path('/tmp/untangle-perf-20261020/solid-input-after');p.mkdir(exist_ok=True)
a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H'];checks={}
def r(*v):return subprocess.check_output(a+list(v))
def xml():
 r('shell','uiautomator','dump','/sdcard/untangle-solid-input.xml');return E.fromstring(r('shell','cat','/sdcard/untangle-solid-input.xml'))
def find(t,tag):return next(n for n in t.iter() if n.get('resource-id')==tag)
def edit(t):return next(n for n in t.iter() if n.get('class')=='android.widget.EditText')
def bounds(n):return list(map(int,re.findall(r'\d+',n.get('bounds'))))
def tap(n):
 l,t,rr,b=bounds(n);r('shell','input','tap',str((l+rr)//2),str((t+b)//2));time.sleep(.8)
def shot(name):
 t=xml();(p/(name+'.xml')).write_bytes(E.tostring(t));(p/(name+'.png')).write_bytes(r('exec-out','screencap','-p'));return t
def check(name,value):checks[name]=bool(value);print(name,value,flush=True);assert value,name
r('shell','am','force-stop','untangle.ai.kr.dev');r('shell','am','start','-W','-n','untangle.ai.kr.dev/com.untangle.app.MainActivity');time.sleep(3)
tap(find(xml(),'chat_fab'));t=shot('normal');normal=bounds(find(t,'chat_sheet'));single=bounds(edit(t));checks['normal_sheet_bounds']=normal;checks['single_line_edit_bounds']=single
r('shell','input','swipe','540','850','540','1400','600');time.sleep(.5);shot('scrolled');pixels=Counter(Image.open(p/'scrolled.png').convert('RGB').crop((0,2230,1080,2270)).getdata());check('no_transcript_behind_input_bottom_gap',pixels==Counter({(249,249,251):43200}))
r('shell','input','swipe','540','1600','540','600','600');time.sleep(.5);t=shot('tail');tap(edit(t));check('ime_shown',b'mInputShown=true' in r('shell','dumpsys','input_method'));t=shot('keyboard');check('stable_sheet_bounds',bounds(find(t,'chat_sheet'))==normal);ime_edit=bounds(edit(t));checks['ime_edit_bounds']=ime_edit;ime_action=bounds(next(n for n in t.iter() if n.get('content-desc')=='음성으로 입력'))
r('shell','input','text','Floating%sinput%sverification%swith%sseveral%slines%sand%sno%ssend%saction.%s'*5);time.sleep(.5);t=shot('multiline');multi=bounds(edit(t));checks['multiline_edit_bounds']=multi;multi_action=bounds(next(n for n in t.iter() if n.get('content-desc')=='보내기'));check('input_grows_upward',multi[1]<ime_edit[1] and multi_action==ime_action)
r('shell','input','keycombination','113','29');r('shell','input','keyevent','KEYCODE_DEL');time.sleep(.5);check('draft_cleared',edit(xml()).get('text') in ('','무엇이든 편하게 적어보세요...'))
r('shell','input','keyevent','KEYCODE_BACK');time.sleep(.7);check('first_back_keeps_sheet',any(n.get('resource-id')=='chat_sheet' for n in xml().iter()));check('first_back_hides_ime',b'mInputShown=true' not in r('shell','dumpsys','input_method'))
r('shell','input','swipe','540','270','540','1900','500');time.sleep(1);check('invisible_header_drag_closes',not any(n.get('resource-id')=='chat_sheet' for n in xml().iter()))
(p/'checks.json').write_text(json.dumps(checks,ensure_ascii=False,indent=2));print('ALL PASS',flush=True)
