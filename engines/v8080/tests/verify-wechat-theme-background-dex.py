#!/usr/bin/env python3
"""Pinned official APK exact four-tab/background ABI evidence; never executes WeChat."""
from pathlib import Path
import argparse,hashlib,subprocess
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--reverse',type=Path,required=True);a=p.parse_args();rev=a.reverse.resolve();apk=rev/'weixin8080android3220_arm64.apk';checks=0

def check(value,why):
 global checks
 assert value,why
 checks+=1
h=hashlib.sha256()
with apk.open('rb') as f:
 for b in iter(lambda:f.read(1048576),b''):h.update(b)
check(h.hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','fixed official WeChat APK')
def run(*cmd):
 x=subprocess.run([str(rev/'dexsql'),*cmd],cwd=rev,text=True,capture_output=True)
 if x.returncode:raise RuntimeError(f'dexsql exit={x.returncode}: {x.stderr}')
 return x.stdout
def method(file,desc):
 defs=run('query-cache','--cache-file',str(rev/'cache/cache.dxc2'),'--sql',"SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
 rows=[[c.strip() for c in l.split('|')[1:-1]] for l in defs.splitlines() if l.startswith('|')][1:]
 check(len(rows)==1 and rows[0][0]==str(file),'unique exact method definition '+desc)
 check(int(rows[0][2])&1!=0,'public method ABI '+desc)
 text=run('decode','--input',str(apk),'--file-id',str(file),'--method',desc)
 check('descriptor="'+desc+'"' in text,'exact native decode '+desc)
 return text
main=method(2,'Lcom/tencent/mm/ui/conversation/MainUI;->getLayoutView()Landroid/view/View;')
contact=method(2,'Lcom/tencent/mm/ui/contact/address/MvvmAddressUIFragment;->getLayoutView()Landroid/view/View;')
more=method(17,'Lcom/tencent/mm/ui/MoreTabUI;->getLayoutView()Landroid/view/View;')
pref=method(17,'Lcom/tencent/mm/ui/base/preference/MMPreferenceFragment;->getLayoutView()Landroid/view/View;')
check('0x7f0e149c' in main and 'MainUIView;' in main,'main root layout verified')
check('0x7f0e00d6' in contact,'modern address root layout verified')
check('0x7f0e162d' in more and '0x7f0e15c5' in pref,'me and preference root layouts verified')
tabs=method(17,'Lcom/tencent/mm/ui/MainTabUI;->h(I)Lcom/tencent/mm/ui/MMFragment;')
for target in ('Lcom/tencent/mm/ui/conversation/MainUI;','Lcom/tencent/mm/ui/contact/address/MvvmAddressUIFragment;','Lcom/tencent/mm/ui/FindMoreFriendsUI;','Lcom/tencent/mm/ui/MoreTabUI;'):
 check('const-class' in tabs and target in tabs,'exact Launcher-created tab '+target)
for file,desc in [(2,'Lcom/tencent/mm/ui/conversation/MainUI;->u0(Landroid/os/Bundle;)V'),(2,'Lcom/tencent/mm/ui/contact/address/MvvmAddressUIFragment;->u0(Landroid/os/Bundle;)V'),(17,'Lcom/tencent/mm/ui/FindMoreFriendsUI;->onActivityCreated(Landroid/os/Bundle;)V'),(17,'Lcom/tencent/mm/ui/MoreTabUI;->onActivityCreated(Landroid/os/Bundle;)V'),(6,'Lcom/tencent/mm/ui/MMFragment;->onResume()V'),(6,'Lcom/tencent/mm/ui/MMFragment;->onDestroyView()V')]:method(file,desc)
rows=method(17,'Lcom/tencent/mm/ui/base/preference/g0;->getView(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;')
for id in ('0x7f0a164d','0x7f0a163a','0x7f0a69fb'):
 check(id in rows,'native preference background layer '+id)
check('->setBackground(' in rows and '->setBackgroundResource(' in rows,'row background rebound natively; root-only image insufficient')
ctx=method(6,'Lcom/tencent/mm/ui/MMFragment;->getContext()Landroid/app/Activity;')
check('return-object' in ctx,'current fragment host Activity can be exact Launcher guarded')
print(f'PASS {checks} fixed-official-APK four-tab/background ABI assertions (not real resource visibility or device execution)')
