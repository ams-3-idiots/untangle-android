from pathlib import Path
import subprocess, json
p=Path('/tmp/untangle-perf-20261020')
apk=p/'chat-route-release.apk'
for trial in range(1,4):
    label=f'chat-route-{trial}'
    subprocess.run(['python3',str(p/'install_profiled.py'),str(apk),label],check=True)
    subprocess.run(['python3',str(p/'chat_focus.py'),label],check=True)
rows=[json.loads((p/f'chat-route-{i}'/'summary.json').read_text()) for i in range(1,4)]
(p/'chat-route-frame-summaries.json').write_text(json.dumps(rows,indent=2))
