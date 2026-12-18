#!/usr/bin/env python3
"""Pinned official APK evidence for ordinary text-only skin ABI; executes no host code."""
from pathlib import Path
import argparse,hashlib,subprocess
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--reverse',type=Path,required=True);a=p.parse_args();r=a.reverse.resolve();apk=r/'weixin8080android3220_arm64.apk';checks=0

def ck(v,s):
 global checks
 assert v,s
 checks+=1
h=hashlib.sha256()
with apk.open('rb') as f:
 for b in iter(lambda:f.read(1024*1024),b''):h.update(b)
ck(h.hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','pinned official 8.0.80/3220 ARM64')
def call(*args):
 x=subprocess.run([str(r/'dexsql'),*args],text=True,capture_output=True)
 if x.returncode:raise RuntimeError(str(x.returncode)+': '+x.stderr)
 return x.stdout

def decode(desc,fid):
 s=call('query-cache','--cache-file',str(r/'cache/cache.dxc2'),'--sql',"SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
 rows=[[v.strip()for v in l.split('|')[1:-1]]for l in s.splitlines()if l.startswith('|')][1:]
 ck(len(rows)==1 and rows[0][0]==str(fid) and int(rows[0][2])&1,'unique public exact method definition')
 t=call('decode','--input',str(apk),'--file-id',str(fid),'--method',desc);ck('descriptor="'+desc+'"'in t,'exact native decode');return t
for cls,flag in [('ce',0),('ne',1)]:
 owner='Lcom/tencent/mm/ui/chatting/viewitems/'+cls+';'
 n=decode(owner+'->n(Lcom/tencent/mm/ui/chatting/viewitems/h0;Lwk5/d;Lqm5/d;Ljava/lang/String;)V',2)
 ck('Lcom/tencent/mm/ui/chatting/viewitems/be;'in n and 'be;->b:Lcom/tencent/mm/ui/widget/MMNeat7extView;'in n,'ordinary text exact shared holder and primary field')
 ck('Lcom/tencent/mm/ui/chatting/viewitems/ws;'in n,'primary text carries exact message native tag')
 o=decode(owner+'->O()Z',2);ck(('const/4 v0, 0x'+str(flag))in o,'recv/send native direction')
 atext=decode(owner+'->H(Landroid/view/LayoutInflater;Landroid/view/View;)Landroid/view/View;',2)
 ck('new-instance v2, Lcom/tencent/mm/ui/chatting/viewitems/be;'in atext,'text binder only creates verified text holder')
t=decode('Lcom/tencent/mm/ui/chatting/viewitems/be;->a(Landroid/view/View;Z)Lcom/tencent/mm/ui/chatting/viewitems/be;',2)
ck('const v5, 0x7f0a0f7e'in t and 'be;->b:Lcom/tencent/mm/ui/widget/MMNeat7extView;'in t,'exact main text label ID and type')
color=decode('Lcom/tencent/neattextview/textview/view/NeatTextView;->setTextColor(I)V',7)
ck('->i:Landroid/content/res/ColorStateList;'in color and '->getWrappedTextView()Landroid/widget/TextView;'in color and '->m()V'in color,'native setter mutation and matching restore route')
get=decode('Lcom/tencent/neattextview/textview/view/NeatTextView;->getCurrentTextColor()I',7);ck('->o:I'in get,'current effective colour getter')
decode('Lcom/tencent/neattextview/textview/view/NeatTextView;->getWrappedTextView()Landroid/widget/TextView;',7)
decode('Lcom/tencent/neattextview/textview/view/NeatTextView;->m()V',7)
print(f'PASS {checks} pinned official text skin ABI/direction/color-state checks (not device drawing)')
