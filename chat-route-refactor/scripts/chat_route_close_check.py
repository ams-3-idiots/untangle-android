from pathlib import Path
import subprocess,time,json,re,xml.etree.ElementTree as E
p=Path('/tmp/untangle-perf-20261020');a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H']
def run(*args):return subprocess.check_output(a+list(args))
def xml():
    run('shell','uiautomator','dump','/sdcard/untangle-verify.xml')
    return E.fromstring(run('shell','cat','/sdcard/untangle-verify.xml'))
def tagged(tree,tag):return next((n for n in tree.iter() if n.get('resource-id')==tag),None)
def wait(predicate):
    deadline=time.monotonic()+12
    while True:
        tree=xml()
        if predicate(tree):return tree
        if time.monotonic()>=deadline:raise AssertionError('Required UI state did not arrive')
        time.sleep(.1)
def tap_node(node):
    l,t,r,b=map(int,re.findall(r'\d+',node.get('bounds')))
    run('shell','input','tap',str((l+r)//2),str((t+b)//2))
run('shell','am','force-stop','untangle.ai.kr.dev')
run('shell','am','start','-W','-n','untangle.ai.kr.dev/com.untangle.app.MainActivity')
wait(lambda t:tagged(t,'chat_fab') is not None and tagged(t,'chat_sheet') is None)
rows=[]
for i in range(3):
    tree=xml();assert tagged(tree,'chat_sheet') is None
    fab=tagged(tree,'chat_fab');assert fab is not None
    tap_node(fab)
    tree=wait(lambda t:tagged(t,'chat_sheet') is not None)
    sheet=tagged(tree,'chat_sheet')
    close=next((n for n in sheet.iter() if n.get('content-desc')=='닫기'),None)
    assert close is not None
    tap_node(close)
    wait(lambda t:tagged(t,'chat_sheet') is None)
    rows.append(dict(trial=i+1,opened=True,closed=True));print(rows[-1],flush=True)
(p/'chat-route-close-check.json').write_text(json.dumps(rows,indent=2))
