from pathlib import Path
import subprocess,json,numpy as np
p=Path('/tmp/untangle-perf-20261020');o=Path('/Users/beom/.codex/visualizations/2026/10/20/01a15989-91db-73b3-8d07-439d9dde1694/android-performance/ime-dismiss-fix');inputs=[];starts=[]
for label in ['ime-dismiss-before-profiled-1','ime-dismiss-after-profiled-1']:
 v=p/label/'dismiss.mp4';raw=subprocess.check_output(['ffmpeg','-v','error','-i',str(v),'-vf','scale=270:600','-f','rawvideo','-pix_fmt','rgb24','-']);fs=np.frombuffer(raw,np.uint8).reshape(-1,600,270,3);ts=json.loads(subprocess.check_output(['ffprobe','-v','error','-select_streams','v:0','-show_entries','frame=best_effort_timestamp_time','-of','json',str(v)]))['frames'];times=np.array([float(x['best_effort_timestamp_time']) for x in ts]);d=abs(fs[:,55:110].astype(int)-fs[0,55:110].astype(int));frac=(d.max(axis=3)>20).mean(axis=(1,2));idx=np.where(frac>.1)[0][0];inputs.append(str(v));starts.append(float(times[idx])-.12)
filters=';'.join(f'[{i}:v]trim=start={s}:end={s+.8},setpts=4*(PTS-STARTPTS),scale=360:800,fps=60[v{i}]' for i,s in enumerate(starts))+';[v0][v1]hstack=inputs=2[v]'
subprocess.run(['ffmpeg','-v','error','-y','-i',inputs[0],'-i',inputs[1],'-filter_complex',filters,'-map','[v]','-an','-c:v','libx264','-crf','21','-pix_fmt','yuv420p','-movflags','+faststart',str(o/'dismiss-before-after-4x.mp4')],check=True)
(o/'video-alignment.json').write_text(json.dumps(dict(source=inputs,trim_start_seconds=starts,speed='0.25x',alignment='first visible sheet-header change (ROI threshold), not input time'),indent=2))
with (o/'results.md').open('a') as f:f.write('\n[닫기 전후 영상(왼쪽 전·오른쪽 후, 4배 느리게)](dismiss-before-after-4x.mp4). 각 녹화의 첫 시트 이동 프레임을 기준으로 맞췄다. 입력 시점 정렬이 아니므로 반응 시간 비교에 쓰지 않는다. [드래그 닫기 원본](evidence/ime-dismiss-after-drag/dismiss.mp4).\n')
