from pathlib import Path
import subprocess as s,json,numpy as np
from PIL import Image,ImageDraw
p=Path('/tmp/untangle-perf-20261020/system-splash')
for label in ('before','after'):
 d=p/label
 if not d.exists():continue
 rows=[]
 for video in sorted(d.glob('launch-*.mp4')):
  info=json.loads(s.check_output(['ffprobe','-v','error','-select_streams','v:0','-show_frames','-show_entries','frame=best_effort_timestamp_time','-of','json',str(video)]))['frames']
  data=s.check_output(['ffmpeg','-loglevel','error','-i',str(video),'-vf','scale=270:600','-fps_mode','passthrough','-f','rawvideo','-pix_fmt','rgb24','-'])
  frames=np.frombuffer(data,dtype=np.uint8).reshape((-1,600,270,3));assert len(frames)==len(info)
  metrics=[]
  for i,(f,t) in enumerate(zip(frames,info)):
   roi=f[30:560,14:256];white=float(np.mean(np.all(roi>=253,axis=2)));std=float(np.std(roi))
   metrics.append(dict(frame=i,time=float(t['best_effort_timestamp_time']),white_fraction=round(white,5),std=round(std,3),blank_white=white>.995 and std<3))
  blank=[m for m in metrics if m['blank_white']]
  rows.append(dict(video=video.name,frame_count=len(frames),blank_frames=blank))
  (d/(video.stem+'-frames.json')).write_text(json.dumps(metrics,indent=2))
  # Timeline at 50ms intervals through the first 2.5 seconds; fixed rate is visual only.
  if video.stem=='launch-1':
   pts=np.array([float(t['best_effort_timestamp_time']) for t in info]);times=np.arange(.7,2.2,.05)
   sheet=Image.new('RGB',(150*10,356*3),'#e8e8e8');draw=ImageDraw.Draw(sheet)
   for j,t in enumerate(times):
    i=max(0,int(np.searchsorted(pts,t,side='right')-1));im=Image.fromarray(frames[i]).resize((150,333));x=(j%10)*150;y=(j//10)*356;sheet.paste(im,(x,y+20));draw.text((x+4,y+3),f'{pts[i]:.3f}s f{i}',fill='black')
   sheet.save(d/'transition-contact.jpg')
 (d/'analysis.json').write_text(json.dumps(rows,indent=2));print(label,json.dumps(rows))
