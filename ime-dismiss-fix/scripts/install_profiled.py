import subprocess,sys,pathlib
p=pathlib.Path('/tmp/untangle-perf-20261020');a=['/Users/beom/Library/Android/sdk/platform-tools/adb','-s','R3CRC0WF54H'];pkg='untangle.ai.kr.dev';outputs=[]
cmds=[['install','-r',sys.argv[1]],['shell','am','force-stop',pkg],['shell','cmd','package','compile','--reset',pkg],['shell','pm','art','clear-app-profiles',pkg],['shell','am','broadcast','-a','androidx.profileinstaller.action.INSTALL_PROFILE','-n',pkg+'/androidx.profileinstaller.ProfileInstallReceiver'],['shell','cmd','package','compile','-f','-m','speed-profile',pkg]]
for cmd in cmds:
 s=subprocess.check_output(a+cmd,text=True,stderr=subprocess.STDOUT);outputs.append(' '.join(cmd)+'\n'+s);print(s,flush=True)
 if 'INSTALL_PROFILE' in ' '.join(cmd) and 'result=1' not in s:raise RuntimeError('Profile installation did not confirm success')
(p/(sys.argv[2]+'-compile.log')).write_text('\n'.join(outputs))
