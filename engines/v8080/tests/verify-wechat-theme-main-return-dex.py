#!/usr/bin/env python3
"""Pinned official Main taskbar close-tail evidence; no APK execution or device data."""
from pathlib import Path
import argparse,hashlib,subprocess
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse',type=Path,required=True)
p.add_argument('--evidence-dir',type=Path)
a=p.parse_args();r=a.reverse.resolve();apk=r/'weixin8080android3220_arm64.apk';checks=0
folder=a.evidence_dir.resolve() if a.evidence_dir else None
if folder:
 assert folder.parent==Path('/tmp') and folder.name.startswith('blackearstud-067-')
 folder.mkdir(exist_ok=True)
def check(v,label):
 global checks
 assert v,label
 checks+=1
def save(n,t):
 if folder:
  q=folder/n
  if q.exists():assert q.read_text()==t,('immutable evidence differs',n)
  else:q.write_text(t)
def run(args):
 x=subprocess.run(args,cwd=r,capture_output=True,text=True)
 if x.returncode:raise RuntimeError('tool exit='+str(x.returncode)+': '+x.stderr[-1200:])
 return x.stdout
def query(s):return run([str(r/'dexsql'),'query-cache','--cache-file',str(r/'cache/cache.dxc2'),'--sql',s])
def rows(t):return [[c.strip() for c in l.split('|')[1:-1]] for l in t.splitlines() if l.startswith('|')][1:]
def method(label,fid,desc):
 defs=query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
 rr=rows(defs);check(len(rr)==1 and rr[0][0]==str(fid),'unique native method/file '+label);check(int(rr[0][2])&1,'public native method '+label)
 t=run([str(r/'dexsql'),'decode','--input',str(apk),'--file-id',str(fid),'--method',desc]);check('descriptor="'+desc+'"' in t,'exact decode '+label)
 save(label+'.definition.txt',defs);save(label+'.smali',t);return t
check(hashlib.sha256(apk.read_bytes()).hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','pinned official 8.0.80/3220 ARM64')
b='Lcom/tencent/mm/plugin/taskbar/ui/b0;';dyn='Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;';tc='Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;'
close=method('close',3,b+'->n(Z)V')
delayed=method('delayed-hide',3,'Lcom/tencent/mm/plugin/taskbar/ui/o0;->run()V')
hide=method('hide',3,b+'->i()V')
visible=method('header-visible',3,b+'->k()Z')
scroll=method('close-scroll',3,'Lcom/tencent/mm/plugin/taskbar/ui/i0;->run()V')
notify=method('notify',3,b+'->m(ZZII)V')
stop=method('dynamic-stop',3,dyn+'->b(Z)V')
association=method('list-background-binding',3,'Lcom/tencent/mm/ui/conversation/u3;->H(Landroid/view/View;Landroid/view/View;)V')
setanim=method('container-controller-binding',3,tc+'->setAnimController(Lcom/tencent/mm/plugin/taskbar/ui/r;)V')
check('iput-boolean v1, v0, '+b+'->R:Z' in close,'onClose clears open R flag')
check(b+'->B:Ljava/lang/Runnable;' in close and 'Lcom/tencent/mm/sdk/platformtools/u3;->k(Ljava/lang/Runnable;)V' in close,'onClose cancels prior background-hide callback before replacing it')
check('iget-boolean v2, v0, '+b+'->I:Z\n    if-eqz' in close,'500ms branch is guarded by I mode')
check('new-instance v2, Lcom/tencent/mm/plugin/taskbar/ui/o0;' in close and 'iput-object v2, v0, '+b+'->B:' in close,'exact delayed Runnable object is stored in B')
check('const-wide/16 v4, 0x1f4' in close and 'Lcom/tencent/mm/sdk/platformtools/u3;->h(Ljava/lang/Runnable;J)V' in close,'native background-hide tail delay is exactly 500ms')
check(close.index('const-wide/16 v4, 0x1f4')<close.index('->W1:Landroid/view/View;'),'500ms background delay is independent of W1 animation path')
check('delayHideBackgroundView' in delayed and delayed.count(b+'->i()V')==1,'delayed runnable invokes native hide exactly once')
check('->k()Z' in hide and '->I:Z' in hide and 'return-void' in hide[:hide.index('\n    :label_0021')],'native hide preserves still-visible header in I mode')
check('->Q:Z' in hide and '->u:Z' in hide and 'if-nez v0, :label_0045' in hide,'native hide only does work when dynamic enabled and not already paused')
check('Lmd0/o;->Jj(Landroid/content/Context;)Z' in hide and dyn+'->b(Z)V' in hide,'native hide retains keepGradient platform policy')
check('const/4 v0, 0x1\n    iput-boolean v0, v5, '+b+'->u:Z' in hide,'native hide marks u paused after full cleanup')
check('->g:'+tc in visible and '->getBottom()I' in visible and '->n:I' in visible,'native visible predicate uses exact header geometry')
check('add-int/lit8 v2, v2, 0xa' in visible and 'if-lt v0, v2' in visible,'native visible threshold is bottom >= n+10')
check('->getFirstVisiblePosition()I' in visible and 'if-nez v0, :label_001c' in visible,'first-visible-position participates; k false alone is not enough to prove settled geometry')
check('iget v2, v0, '+b+'->n:I\n    sub-int/2addr v1, v2' in scroll,'native close scroll distance is bottom minus n')
check('->smoothScrollBy(II)V' in scroll and 'const/16 v2, 0x258' in scroll and 'const/16 v2, 0xa' in scroll,'native close movement has 600ms or 10ms modes; do not globally change duration')
check('xor-int/lit8 v1, v1, 0x1\n    iput-boolean v1, v0, '+b+'->I:Z' in scroll,'I is close-mode state rather than current open predicate')
check('invoke-virtual {v0, v1, v1, v3, v2}, '+b+'->m(ZZII)V' in scroll,'close geometry callback publishes isOpen=false')
check('invoke-virtual {v5, v7}, '+b+'->n(Z)V' in notify,'closed notification reaches n after native smoothScrollBy dispatch')
check('->setVisibility(I)V' in stop and '->getGradientBgView()' in stop,'dynamic stop handles container and gradient visibility')
for part,label in [('GameGLSurfaceView;->b()V','pause GL renderer'),('->removeView(Landroid/view/View;)V','detach GL surface'),('->sendEmptyMessage(I)Z','notify GL thread'),('->e:Lcom/tencent/mm/dynamicbackground/view/DynamicBackgroundGLSurfaceView;','clear surface ownership')]:check(part in stop,label)
check('keepGradientBgViewVisible:' in stop,'stop is not just a module visibility overwrite')
for part,label in [('ConversationListView;->i:Lcom/tencent/mm/plugin/taskbar/ui/s;','classic list owns native taskbar'),(tc+'->f:'+dyn,'taskbar dynamic identity'),(tc+'->g:Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;','taskbar gradient identity'),(b+'->s:'+dyn,'controller dynamic identity'),(b+'->w:Landroid/view/View;','controller gradient identity')]:check(part in association,label)
check('check-cast v3, '+b in setanim and tc+'->d:'+b in setanim,'container owns the exact animation controller')
fields=query("SELECT file_id,field_descriptor,access_flags FROM class_fields WHERE class_descriptor IN ('"+b+"','"+tc+"','Lcom/tencent/mm/ui/conversation/MainUI;','Lcom/tencent/mm/ui/conversation/ConversationListView;')")
save('own-fields.txt',fields);rr=rows(fields)
for fid,owner,name,typ in [(3,b,'B','Ljava/lang/Runnable;'),(3,b,'I','Z'),(3,b,'R','Z'),(3,b,'Q','Z'),(3,b,'u','Z'),(3,b,'n','I'),(3,b,'s',dyn),(3,b,'g',tc),(3,b,'w','Landroid/view/View;'),(3,tc,'d',b),(3,tc,'f',dyn),(3,tc,'g','Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;'),(2,'Lcom/tencent/mm/ui/conversation/MainUI;','r','Landroid/view/View;'),(2,'Lcom/tencent/mm/ui/conversation/MainUI;','s','Landroid/view/View;'),(3,'Lcom/tencent/mm/ui/conversation/ConversationListView;','i','Lcom/tencent/mm/plugin/taskbar/ui/s;')]:
 matches=[x for x in rr if x[0]==str(fid) and x[1]==owner+'->'+name+':'+typ]
 check(len(matches)==1 and int(matches[0][2])&1,'own public field ABI '+owner+name)
print(f'PASS {checks} pinned-official-APK Main taskbar return delay and closed-guard ABI assertions (not device/render tests)')
