#!/usr/bin/env python3
"""Offline fixed-official-APK evidence for Improve fake-like display and local refresh.
No WeChat execution, user DB access, networking or device operations.
"""
from pathlib import Path
import argparse
import subprocess

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse',type=Path,required=True)
p.add_argument('--evidence-dir',type=Path)
a=p.parse_args();reverse=a.reverse.resolve();root=Path(__file__).resolve().parents[1]
# Independently reverify the fixed SHA, fresh T7 cursor materialization, pure a8 UPDATE,
# account receiver lookup and force-diff consumer. This does not run host code.
subprocess.run(['python3',str(root/'tests/verify-sns-ui-refresh-dex.py'),'--reverse',str(reverse)],check=True)
checks=0
evidence=a.evidence_dir.resolve() if a.evidence_dir else None
if evidence:
 assert evidence.parent==Path('/tmp') and evidence.name.startswith('blackearstud-'),evidence
 evidence.mkdir(exist_ok=True)
def save(name,text):
 if evidence:
  dest=evidence/name
  if dest.exists():assert dest.read_text()==text,(name,'immutable evidence changed')
  else:dest.write_text(text)
def check(value,message):
 global checks
 assert value,message
 checks+=1
def run(*args):
 result=subprocess.run([str(reverse/'dexsql'),*args],cwd=reverse,text=True,capture_output=True)
 if result.returncode:raise RuntimeError(str(result.returncode)+': '+result.stderr)
 return result.stdout
def query(sql):return run('query-cache','--cache-file',str(reverse/'cache/cache.dxc2'),'--sql',sql)
def rows(text):return [[c.strip() for c in l.split('|')[1:-1]] for l in text.splitlines() if l.startswith('|')][1:]
def decode(name,file,desc):
 definitions=query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
 defs=rows(definitions);check(len(defs)==1 and defs[0][0]==str(file),'unique real definition '+name)
 text=run('decode','--input',str(reverse/'weixin8080android3220_arm64.apk'),'--file-id',str(file),'--method',desc)
 check('descriptor="'+desc+'"' in text and '# file_id='+str(file)+' ' in text,'exact decode '+name)
 save(name+'.smali',text);save(name+'.definition.txt',definitions)
 return text
get=decode('improve-R0',14,'Lcl4/p;->R0()Lpv5/c;')
lazy=decode('improve-lazy',14,'Lcl4/d;->invoke()Ljava/lang/Object;')
layout=decode('likes-layout',14,'Lcom/tencent/mm/plugin/sns/ui/improve/view/ImproveInteractionLayout;->setupLikeLayout(Lcl4/p;)V')
gate=decode('empty-interaction-gate',14,'Lyk4/o2;->q()V')
divider=decode('interaction-divider',14,'Lcom/tencent/mm/plugin/sns/ui/improve/view/ImproveInteractionLayout;->setupDivider(Lcl4/p;)V')
measure=decode('item-measure',14,'Lyk4/d1;->H(Lyk4/d1;Lqw5/s0;Lel4/b;IZLkotlin/coroutines/Continuation;)Ljava/lang/Object;')
access=decode('tuple-access',17,'Lvv5/j;->a(I)Ljava/lang/Object;')
factory=decode('tuple-factory',17,'Lvv5/j;->e(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Lvv5/d;')
container=decode('display-container',14,'Lpv5/c;-><init>(Ljava/util/List;Lpv5/b;)V')
count=decode('display-size',14,'Lpv5/c;->b()I')
item=decode('display-item',14,'Lpv5/c;->a(I)Ljava/lang/Object;')
menu=decode('improve-menu',14,'Lzk4/w;->b(Landroid/view/View;)Z')
local=decode('improve-local-id',14,'Lcl4/p;->U0()Ljava/lang/String;')
bylocal=decode('native-by-local-id',14,'Lcom/tencent/mm/plugin/sns/storage/f2;->I2(Ljava/lang/String;)Lcom/tencent/mm/plugin/sns/storage/SnsInfo;')
create=decode('shared-menu-create',14,'Lcom/tencent/mm/plugin/sns/ui/listener/h1;->onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V')
check('getLikeUserList' in get and '->f2:Lpa6/g;' in get and '->getValue()' in get,'R0 uses its own native lazy display list')
check('likeUserList$2' in lazy and 'Lcl4/p;->a1()' in lazy and '->LikeUserList:' in lazy,'Improve list built independently from original server object')
check('Lvv5/j;->e(' in lazy and 'Lpv5/c;-><init>(Ljava/util/List;Lpv5/b;)V' in lazy,'real native tuple/container factories')
check('Lcl4/p;->R0()Lpv5/c;' in layout and '->getLikeLayout()' in layout and '->setText(' in layout,'actual new UI reads R0 and paints likes')
check('Lcl4/p;->R0()Lpv5/c;' in gate and 'Lpv5/c;->b()I' in gate and '->setupLayout(Lcl4/p;)V' in gate,'empty real-like gate must see fake tuples before constructing container')
check('Lcl4/p;->R0()Lpv5/c;' in divider and 'Lcl4/p;->R0()Lpv5/c;' in measure,'divider and measurement use same presentation wrapper')
check('new-instance' in factory and 'Lvv5/d;' in factory and 'Lvv5/j;' in access,'tuple public factory/accessor ABI')
check('Ljava/util/List;' in container and 'return' in count and 'return-object' in item,'native wrapper ctor/count/access ABI')
check('Lcl4/p;->U0()Ljava/lang/String;' in menu and 'listener/c;->e(' in menu,'new UI menu uses existing selected hook')
check('getLocalIDString' in local and 'getByLocalId' in bylocal,'new selected localID matches current storage lookup')
check('listener/h1;->b(' in create and 'listener/h1;->a(' in create,'shared context-menu native order preserved')
callers=query("SELECT DISTINCT file_id,method FROM method_calls WHERE callee_class='Lcl4/p;' AND callee_name='R0'")
save('all-R0-callers.txt',callers)
expected={
 'Lcom/tencent/mm/plugin/sns/ui/improve/component/y0;->h(Lqw5/s0;Lqw5/c;IIZLjava/util/List;)V',
 'Lcom/tencent/mm/plugin/sns/ui/improve/view/ImproveInteractionLayout;->setupDivider(Lcl4/p;)V',
 'Lcom/tencent/mm/plugin/sns/ui/improve/view/ImproveInteractionLayout;->setupLikeLayout(Lcl4/p;)V',
 'Lcom/tencent/mm/plugin/sns/ui/wsfold/u0;->h(Lqw5/s0;Lqw5/c;IIZLjava/util/List;)V',
 'Lyk4/d1;->H(Lyk4/d1;Lqw5/s0;Lel4/b;IZLkotlin/coroutines/Continuation;)Ljava/lang/Object;',
 'Lyk4/o2;->q()V'}
check({r[1] for r in rows(callers)}==expected,'all R0 consumers are exactly six verified display callers, no native like/storage/network APIs')
for i,desc in enumerate(sorted(expected)):
 check(all(r[0]=='14' for r in rows(query("SELECT file_id FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'"))),'deopt real definition '+str(i))
legacy=query("SELECT DISTINCT file_id,method FROM method_field_accesses WHERE field_class='Lcom/tencent/mm/plugin/sns/ui/ou;' AND field_name='U' AND using_type='get'")
save('legacy-ou-U-consumers.txt',legacy)
check('ImproveInteractionLayout' not in legacy and 'Lyk4/o2;' not in legacy,'legacy F0/ou.U does not feed new Improve likes UI')
production=(root/'app/src/main/java/com/luckycry/blackearstud/xposed/MomentsFakeLikeRuntime.kt').read_text()
helper=(root/'app/src/main/java/com/luckycry/blackearstud/xposed/MomentsFakeLikeUiRefresh.kt').read_text()
check('fake_like.presentation' in production and 'fake_like.improve' in production,'both old factory and new getter hooks retained')
check('createList.newInstance(tuples, null)' in production and '->f2' not in production,'new private display container; no lazy-field rewrite')
for forbidden in ('setAttrBuf(', 'setTimeLine(', 'ContentValues', 'doScene', '.sendLike(', 'getDeclaredMethod("replace"', 'getDeclaredMethod("update"'):
 check(forbidden not in production+helper,'no real native mutations/network '+forbidden)
print(f'Fake likes Improve DEX/source: {checks} checks PASS, plus 68 independently rechecked fixed-APK local-refresh ABI checks')
if evidence:print('Evidence: '+str(evidence))
