#!/usr/bin/env python3
"""Optional offline A/B reproduction with the published RC24 sources and the same synthetic host.
No network, device, rendering, message or call; --cache is the Gradle modules-2/files-2.1 cache.
"""
import argparse, ast, hashlib, json, subprocess, tempfile, zipfile
from pathlib import Path

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',required=True,type=Path)
p.add_argument('--rc24-source',required=True,type=Path)
p.add_argument('--report',type=Path)
a=p.parse_args(); root=Path(__file__).resolve().parents[1]
if a.report and a.report.exists(): p.error('--report must be new')
oldsha='7ea44b7ad0c4a9fa38087db5bc1bda7ed7cc33b59ca3410a4dc71c89d7a777e7'
assert hashlib.sha256(a.rc24_source.read_bytes()).hexdigest()==oldsha, 'requires the original RC24 source ZIP'
base=Path('app/src/main/java/com/luckycry/blackearstud')
inputs=[base/'xposed/ChatQuickBarRuntime.kt',base/'config/ChatQuickActionOptions.kt',base/'config/WechatThemeOptions.kt']
# Use the exact existing inert Android, native action counter and API fixtures in both arms.
module=ast.parse((root/'tests/verify-chat-quick-runtime.py').read_text())
constants={n.targets[0].id:ast.literal_eval(n.value) for n in module.body if isinstance(n,ast.Assign) and isinstance(n.targets[0],ast.Name) and n.targets[0].id in {'stubs','api','test'}}
helper,sep,_=constants['test'].partition('fun main(){'); assert sep
exercise=r'''fun main(){
 val f=Fixture(); f.enable(true)
 for ((id,name) in listOf(2 to "视频通话",4 to "语音通话",6 to "位置",12 to "收藏",16 to "个人名片",22 to "音乐",3 to "群聊语音通话（MultiTalk）")) {
  val t=Tree(); if(id==3)t.footer.d="fixture@chatroom"
  f.prefs.changeString(if(id==3)ChatQuickActionOptions.KEY_GROUP else ChatQuickActionOptions.KEY_PERSONAL, id.toString()); Handler.drain()
  f.attach(t)
  val before=ChatQuickActions80.calls.size;t.click(name);val d=AlertDialog.all.last();check(d.isShowing&&!t.owner.hasWindowFocus())
  d.confirm();Handler.drain();check(!d.isShowing&&!t.owner.hasWindowFocus())
  val whileUnfocused=ChatQuickActions80.calls.size-before
  t.owner.focused=true; Handler.drain();t.owner.focused=true; Handler.drain()
  val added=ChatQuickActions80.calls.drop(before);check(added.all{it.first===t.footer && it.second==id})
  println("probe|$id|$whileUnfocused|${added.size}");f.detach(t)
 }
}'''

def jar(g,n,v):
 paths=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(paths)==1,(n,paths);return str(paths[0])
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20'); ann=jar('org.jetbrains','annotations','13.0')
compiler=':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]); result={}
with tempfile.TemporaryDirectory(prefix='blackearstud-confirm-ab-') as tmp, zipfile.ZipFile(a.rc24_source) as archive:
 w=Path(tmp); java=w/'XposedInterface.java';java.write_text(constants['api']); files=[]
 for name,txt in {**constants['stubs'],'Probe.kt':helper+exercise}.items():
  out=w/name;out.write_text(txt);files.append(str(out))
 for ver,expected in [('rc24',0),('rc25',1)]:
  d=w/ver;d.mkdir(); cls=d/'classes';cls.mkdir();cp=':'.join([str(cls),stdlib,ann]);subprocess.run(['javac','-d',str(cls),str(java)],check=True)
  src=[]
  for path in inputs:
   out=d/path.name;out.write_bytes(archive.read('BlackEarStud-0.6.13-rc24/'+str(path)) if ver=='rc24' else (root/path).read_bytes());src.append(str(out))
  subprocess.run(['java','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-nowarn','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',cp,'-d',str(cls),*src,*files],check=True)
  text=subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.ProbeKt'],check=True,capture_output=True,text=True).stdout
  counts={}
  for line in text.splitlines():
   if line.startswith('probe|'):
    _,i,u,v=line.split('|');counts[i]={'beforeFocusGain':int(u),'afterFocusGain':int(v)}
  assert set(counts)==set(map(str,[2,3,4,6,12,16,22])) and all(x=={'beforeFocusGain':0,'afterFocusGain':expected} for x in counts.values()),(ver,counts)
  result[ver]=counts
report={'scenario':'Continue, dismiss, drain ready tasks while Activity still unfocused, then focus restored; count native-bridge test double','results':result,'rc24SourceSha256':oldsha,'deviceVerified':False}
if a.report:
 with a.report.open('x') as f:json.dump(report,f,ensure_ascii=False,indent=2)
print('PASS A/B delayed-focus reproduction: all seven RC24 actions lost; all seven RC25 actions dispatched exactly once after focus. Synthetic counter only.')
