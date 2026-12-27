from pathlib import Path
import subprocess,json,hashlib,os,shutil
root=Path(__file__).resolve().parents[1];src=root/'app/src/main/java/org/opensaiclink/trial';out=root/'build/host-tests';out.mkdir(parents=True,exist_ok=True)
def java_tool(name):
 candidate=Path(os.environ['JAVA_HOME'])/'bin'/(name+('.exe' if os.name=='nt' else '')) if os.environ.get('JAVA_HOME') else None
 resolved=str(candidate) if candidate and candidate.is_file() else shutil.which(name)
 if not resolved:raise RuntimeError('Set JAVA_HOME to a JDK containing '+name)
 return resolved
classes=['WlFrame','VideoQueue','PcmPacket','PcmQueue','AudioLog','AnnexB','WlPacketWriter','TouchInput','TouchFrames','DisplayGeometry','HomeLayout','SessionState','ConfigurationLogic','WallpaperGeometry','DisplayPowerLease','ForcedRotation','AppOrientation','StreamBytes','ProjectionDirection','WindowRotationCommands','RotationLease','TouchRelayHealth','TouchBatcher','DirectTouchState','TouchRoute']
subprocess.run([java_tool('javac'),'-encoding','UTF-8','-d',str(out),*[str(src/(c+'.java')) for c in classes],*[str(root/'tests'/n) for n in ['ProtocolTest.java','E5HostTest.java','E6HostTest.java','FormalTest.java','UsbAudioTest.java','AudioLogTest.java','DisplayPowerTest.java','ForcedRotationTest.java','StreamBytesTest.java','ProjectionDirectionTest.java','WindowRotationTest.java','RotationLeaseTest.java','TouchRelayHealthTest.java','TouchLatencyTest.java']]],check=True)
results=[]
for name,args in [('ProtocolTest',[]),('E5HostTest',[root/'tests/fixtures/session-20261024-125141-touch.txt']),('E6HostTest',[root/'tests/fixtures/session-20261024-143311-touch.txt']),('FormalTest',[]),('UsbAudioTest',[]),('AudioLogTest',[]),('DisplayPowerTest',[]),('ForcedRotationTest',[]),('StreamBytesTest',[]),('ProjectionDirectionTest',[]),('WindowRotationTest',[]),('RotationLeaseTest',[]),('TouchRelayHealthTest',[]),('TouchLatencyTest',[root/'tests/fixtures/session-20261024-125141-touch.txt',root/'tests/fixtures/session-20261024-143311-touch.txt'])]:
 p=subprocess.run([java_tool('java'),'-cp',str(out),'org.opensaiclink.trial.'+name,*map(str,args)],check=True,capture_output=True,text=True,encoding='utf-8');results.append(p.stdout.strip());print(p.stdout.strip())
(root/'dist/offline-checks.json').write_text(json.dumps({'checks':results,'phoneOrEmulatorUsed':False},indent=2),encoding='utf-8-sig')
