from pathlib import Path
import subprocess,time,json,csv,io,sys,xml.etree.ElementTree as E,re
p=Path('/tmp/untangle-perf-20261020');out=p/sys.argv[1];out.mkdir(exist_ok=True)
a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H'];pkg='untangle.ai.kr.dev'
def run(*args):return subprocess.check_output(a+list(args),text=True)
def shot(name):(out/(name+'.png')).write_bytes(subprocess.check_output(a+['exec-out','screencap','-p']))
def xml():
 run('shell','uiautomator','dump','/sdcard/untangle-ime.xml');return E.fromstring(run('shell','cat','/sdcard/untangle-ime.xml'))
def node(tree,tag):return next((n for n in tree.iter() if n.get('resource-id')==tag),None)
def tap(n):
 l,t,r,b=map(int,re.findall(r'\d+',n.get('bounds')));run('shell','input','tap',str((l+r)//2),str((t+b)//2))
run('shell','am','force-stop',pkg);run('shell','am','start','-W','-n',pkg+'/com.untangle.app.MainActivity');time.sleep(3)
t=xml();tap(node(t,'chat_fab'));time.sleep(1)
t=xml();assert node(t,'chat_sheet') is not None
normal=node(t,'chat_sheet').get('bounds');(out/'normal.xml').write_bytes(E.tostring(t));shot('normal')
edit=next(n for n in t.iter() if n.get('class')=='android.widget.EditText');tap(edit);time.sleep(1)
ime=run('shell','dumpsys','input_method');assert 'mInputShown=true' in ime,'IME not shown'
t=xml();shown=node(t,'chat_sheet').get('bounds');(out/'ime.xml').write_bytes(E.tostring(t));shot('ime');(out/'bounds.json').write_text(json.dumps(dict(normal=normal,ime=shown)))
pid=run('shell','pidof',pkg).strip();(out/'pid.txt').write_text(pid);(out/'thermal.txt').write_text(run('shell','dumpsys','thermalservice'))
config=(p/'config.pbtxt').read_text().replace('12000','5000')
proc=subprocess.Popen(a+['shell','perfetto','--txt','-c','-','-o','/data/misc/perfetto-traces/untangle-ime.perfetto-trace'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
proc.stdin.write(config.encode());proc.stdin.close();proc.stdin=None;time.sleep(.5)
video=None
if '--video' in sys.argv:
 video=subprocess.Popen(a+['shell','screenrecord','--time-limit','4','/sdcard/untangle-ime-dismiss.mp4'],stdout=subprocess.DEVNULL,stderr=subprocess.PIPE);time.sleep(.4)
run('shell','dumpsys','gfxinfo',pkg,'reset')
start=int(float(run('shell','cat','/proc/uptime').split()[0])*1e9)
if '--drag' in sys.argv:run('shell','input','swipe','540','270','540','1900','500')
else:run('shell','input','tap','965','320')
time.sleep(1.5);end=int(float(run('shell','cat','/proc/uptime').split()[0])*1e9)
(out/'gfx.txt').write_text(run('shell','dumpsys','gfxinfo',pkg,'framestats'))
t=xml();assert node(t,'chat_sheet') is None,'Sheet still open';assert 'mInputShown=true' not in run('shell','dumpsys','input_method'),'IME remained open'
proc.communicate(timeout=10);run('pull','/data/misc/perfetto-traces/untangle-ime.perfetto-trace',str(out/'trace.perfetto-trace'))
if video:
 video.communicate(timeout=10);run('pull','/sdcard/untangle-ime-dismiss.mp4',str(out/'dismiss.mp4'))
(out/'phase.json').write_text(json.dumps(dict(start_ns=start,end_ns=end,pid=int(pid))))
sql=f"SELECT s.id,s.name,ROUND(s.dur/1e6,2) ms,ROUND((s.ts-{start})/1e6,2) at_ms FROM slice s JOIN thread_track tt ON s.track_id=tt.id JOIN thread t USING(utid) WHERE t.tid={pid} AND s.name LIKE 'Choreographer#doFrame %' AND s.name NOT LIKE '%resynced%' AND s.ts BETWEEN {start} AND {end} ORDER BY s.dur DESC"
r=subprocess.run(['python3',str(p/'trace_processor'),'query',str(out/'trace.perfetto-trace'),sql],capture_output=True,text=True,check=True);(out/'frames.csv').write_text(r.stdout)
rows=list(csv.DictReader(io.StringIO(r.stdout)));assert rows
metrics=dict(label=sys.argv[1],max_main_frame_ms=float(rows[0]['ms']),frames=len(rows),over_16ms=sum(float(x['ms'])>16.67 for x in rows),bounds=dict(normal=normal,ime=shown));(out/'summary.json').write_text(json.dumps(metrics,indent=2));print(json.dumps(metrics),flush=True)
