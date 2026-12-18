#!/usr/bin/env python3
"""Fixed official typing signal ABI + read-only FreeMoe reference evidence; no execution/network/device data."""
from pathlib import Path
import argparse,hashlib,re,subprocess,json
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse',required=True,type=Path)
p.add_argument('--reference',required=True,type=Path)
p.add_argument('--reference-cache',required=True,type=Path)
p.add_argument('--evidence-dir',type=Path)
a=p.parse_args();r=a.reverse.resolve();apk=r/'weixin8080android3220_arm64.apk';count=0
out=a.evidence_dir
if out:
 out=out.resolve();assert out.parent==Path('/tmp') and out.name.startswith('blackearstud-0610-typing-');out.mkdir(exist_ok=True)
def check(v,label):
 global count
 assert v,label
 count+=1
def save(n,s):
 if out:(out/n).write_text(s)
def run(args):
 x=subprocess.run([str(t) for t in args],cwd=r,capture_output=True,text=True)
 if x.returncode:raise RuntimeError('tool failed '+str(x.returncode)+': '+x.stderr[-800:])
 return x.stdout
def rows(t):return [[c.strip() for c in s.split('|')[1:-1]] for s in t.splitlines() if s.startswith('|')][1:]
def query(sql,ref=False):return run([r/'dexsql','query-cache','--cache-file',a.reference_cache if ref else r/'cache/cache.dxc2','--sql',sql])
def method(label,desc,fid,ref=False):
 defs=query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'",ref);rr=rows(defs)
 check(len(rr)==1 and rr[0][0]==str(fid),'unique own definition '+label)
 check((ref and not(int(rr[0][2])&0x400)) or int(rr[0][2])&1,'expected defined/public native or concrete reference method '+label)
 s=run([r/'dexsql','decode','--input',a.reference if ref else apk,'--file-id',fid,'--method',desc]);check('descriptor="'+desc+'"' in s,'exact decode '+label);save(label+'.smali',s);save(label+'.definition.txt',defs);return s
check(hashlib.sha256(apk.read_bytes()).hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','fixed official ARM64 8.0.80/3220')
signal=method('signal','Lcom/tencent/mm/ui/chatting/component/nn;->u0(I)V',2)
check('DisableSendTyping' in signal and 'disable send typing, return!' in signal,'native signal gate exists before either send path')
check(signal.index('DisableSendTyping')<signal.index('new-instance v3, Lcom/tencent/mm/modelsimple/k1;'),'native gate before request construction')
check('RepairerConfigTypingSend' in signal and 'Lcom/tencent/mm/modelsimple/g0;-><init>(ILjava/util/List;[B)V' in signal and '0x6f' in signal,'new dedicated and legacy Notify signalling branches both exist')
check('Lsk/u;->d(I)[B' in signal,'legacy branch encodes the same status')
text=method('text','Lcom/tencent/mm/ui/chatting/component/de;->onTextChanged(Ljava/lang/CharSequence;III)V',12)
check('->length()I' in text and 'const/4 v5, 0x1' in text and 'invoke-virtual {v4, v5}, Lcom/tencent/mm/ui/chatting/component/nn;->u0(I)V' in text,'nonempty text signals start1')
check('const/4 v3, 0x2' in text and 'invoke-virtual {v4, v3}, Lcom/tencent/mm/ui/chatting/component/nn;->u0(I)V' in text,'empty text signals stop2')
voice=method('voice-start','Lcom/tencent/mm/ui/chatting/h4;->v(Z)Z',2)
check('startRecording' in voice and 'const/4 v2, 0x3' in voice and 'invoke-virtual {v9, v2}, Lcom/tencent/mm/ui/chatting/component/nn;->u0(I)V' in voice,'voice recording start signals3')
stop=method('voice-stop','Lcom/tencent/mm/ui/chatting/h4;->e()Z',2)
check('voice rcd stop' in stop and 'const/4 v3, 0x4' in stop and 'invoke-virtual {v0, v3}, Lcom/tencent/mm/ui/chatting/component/nn;->u0(I)V' in stop,'voice stop signals4')
ctor=method('typing-request','Lcom/tencent/mm/modelsimple/k1;-><init>(Ljava/lang/String;I)V',11)
check('MMTypingSend.Req' in ctor and 'Lgd5/k86;->e:I' in ctor and 'iput v7, v2, Lgd5/k86;->e:I' in ctor,'dedicated request payload carries status, not ordinary chat body')
scene=method('typing-scene','Lcom/tencent/mm/modelsimple/k1;->doScene(Lcom/tencent/mm/network/s;Lcom/tencent/mm/modelbase/u0;)I',11)
check('->dispatch(' in scene and '->d:Lcom/tencent/mm/modelbase/u0;' in scene,'dedicated scene stores callback then dispatches')
end=method('typing-response','Lcom/tencent/mm/modelsimple/k1;->onGYNetEnd(IIILjava/lang/String;Lcom/tencent/mm/network/y0;[B)V',11)
check('->onSceneEnd(' in end,'completion is separate native response path, return0 must not be called success')
refhash=hashlib.sha256(a.reference.read_bytes()).hexdigest();check(refhash=='b3f18f2d1b010153b37de9c852155af0ddd74cc75055fea2b39d0fc97ecca4c4','pinned supplied FreeMoe5.1.9beta');save('reference-sha256.txt',refhash+'\n')
settings=method('reference-setting','Lz6/b;->b(Landroid/app/Activity;)V',0,True)
check('FuckSendInputStatus' in settings and '\\u53bb\\u9664\\u8f93\\u5165\\u72b6\\u6001' in settings,'reference label and setting key linked')
finder=method('reference-finder','Ld7/z0;->dexFinder()V',0,True)
hook=method('reference-hook','Ld7/z0;->hook_init()V',0,True)
markers={};key=hashlib.sha256(b'freemoe520').digest()
for name in ('bjv','bjw','bjx','bjy'):
 s=method('reference-array-'+name,'Ld7/z0;->'+name+'()[B',0,True);data=s.split('.array-data',1)[1].split('.end array-data',1)[0];cipher=bytes(int(v,0)&255 for v in re.findall(r'(-?0x[0-9a-f]+)t',data));plain=bytes(v^(i&255)^key[i%32] for i,v in enumerate(cipher));check(plain[0]==0 and int.from_bytes(plain[1:5],'big')==len(plain)-5,'reference data decode length '+name);markers[name]=plain[5:].decode()
check(markers=={'bjv':'FuckSendInputStatus','bjw':'com.tencent.mm.modelsimple','bjx':'null cannot be cast to non-null type com.tencent.mm.protocal.MMTypingSend.Req','bjy':'doScene'},'actual reference finder markers')
save('reference-markers.json',json.dumps(markers,indent=2))
for name in ('bjw','bjx','bjy'):check('Ld7/z0;->'+name+'()[B' in finder,'finder actually consumes '+name)
check('TypingSendMethod' in finder and 'getDeclaredMethods' in finder and 'getName()' in finder,'finder selects doScene member in matched typing class')
check('XC_MethodReplacement;->returnConstant' in hook and 'Integer;->valueOf(I)' in hook and 'const/4 v9, 0x0' in hook,'reference replaces dedicated scene with zero for all states')
check('TypingSendMethod' in hook and 'XposedBridge;->hookMethod' in hook,'reference target is dedicated request member, not high-level DisableSendTyping key')
source=(Path(__file__).resolve().parents[1]/'app/src/main/java/com/luckycry/blackearstud/xposed/NoTypingStatusRuntime.kt').read_text()
check('status == 1 || status == 3' in source and 'getDeclaredMethod("u0", Int::class.javaPrimitiveType)' in source,'module intentionally preserves upstream gate with text+voice starts only')
check('doScene' not in source and 'setResult' not in source and 'dispatch(' not in source,'module does not fake queued-scene completion or hook generic network sender')
check('else chain.proceed()' in source,'stop and unknown flow remains native')
print(f'PASS {count} fixed-official typing/status and FreeMoe reference ABI assertions (not device/network verification)')
