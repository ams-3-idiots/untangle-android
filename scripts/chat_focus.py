import pathlib,subprocess,time,sys,json,csv,io
p=pathlib.Path('/tmp/untangle-perf-20261020');out=p/sys.argv[1];out.mkdir(exist_ok=True);a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H'];pkg='untangle.ai.kr.dev'
def run(*v):return subprocess.check_output(a+list(v),text=True)
def uptime():return int(float(run('shell','cat','/proc/uptime').split()[0])*1e9)
run('shell','input','keyevent','KEYCODE_WAKEUP');run('shell','wm','dismiss-keyguard');run('shell','am','force-stop',pkg)
(out/'start.txt').write_text(run('shell','am','start','-W','-n',pkg+'/com.untangle.app.MainActivity'));time.sleep(3)
pid=run('shell','pidof',pkg).strip();(out/'pid.txt').write_text(pid)
(out/'thermal.txt').write_text(run('shell','dumpsys','thermalservice'))
config=(p/'config.pbtxt').read_text().replace('12000','6000')
tp=subprocess.Popen(a+['shell','perfetto','--txt','-c','-','-o','/data/misc/perfetto-traces/untangle-chat.perfetto-trace'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE);tp.stdin.write(config.encode());tp.stdin.close();tp.stdin=None;time.sleep(.6)
run('shell','dumpsys','gfxinfo',pkg,'reset');start=uptime();run('shell','input','tap','905','2140');time.sleep(1.2)
end=uptime();(out/'chat-gfx.txt').write_text(run('shell','dumpsys','gfxinfo',pkg,'framestats'))
run('shell','input','tap','965','320');tp.communicate(timeout=12);run('pull','/data/misc/perfetto-traces/untangle-chat.perfetto-trace',str(out/'trace.perfetto-trace'))
(out/'phase.json').write_text(json.dumps(dict(start_ns=start,end_ns=end)))
sql=f"SELECT s.id, s.name, ROUND(s.dur/1e6,2) ms, ROUND((s.ts-{start})/1e6,2) at_ms FROM slice s JOIN thread_track tt ON s.track_id=tt.id JOIN thread t USING(utid) WHERE t.tid={pid} AND s.name LIKE 'Choreographer#doFrame %' AND s.name NOT LIKE '%resynced%' AND s.ts BETWEEN {start} AND {end} ORDER BY s.dur DESC"
r=subprocess.run(['python3',str(p/'trace_processor'),'query',str(out/'trace.perfetto-trace'),sql],text=True,capture_output=True,check=True);(out/'frames.csv').write_text(r.stdout)
rows=list(csv.DictReader(io.StringIO(r.stdout)));assert rows,'No measured frames';metrics=dict(label=sys.argv[1],max_main_frame_ms=float(rows[0]['ms']),frames=len(rows),over_16ms=sum(float(x['ms'])>16.67 for x in rows));(out/'summary.json').write_text(json.dumps(metrics,indent=2));print(json.dumps(metrics),flush=True)
