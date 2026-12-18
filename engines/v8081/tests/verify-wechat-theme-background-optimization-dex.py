#!/usr/bin/env python3
"""Fixed-APK evidence for the 0.6.1/0.6.2 background fixes. No WeChat/device execution."""
from pathlib import Path
import argparse, hashlib, struct, subprocess, zipfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse',type=Path,required=True)
a=p.parse_args();r=a.reverse.resolve();apk=r/'weixin8080android3220_arm64.apk';checks=0

def check(ok,label):
 global checks
 assert ok,label
 checks+=1

def run(*args):
 result=subprocess.run([str(r/'dexsql'),*args],capture_output=True,text=True)
 if result.returncode:raise RuntimeError('dexsql failed '+str(result.returncode)+': '+result.stderr)
 return result.stdout

def decode(fid,desc):
 defs=run('query-cache','--cache-file',str(r/'cache/cache.dxc2'),'--sql',"SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
 rows=[[c.strip() for c in l.split('|')[1:-1]] for l in defs.splitlines() if l.startswith('|')][1:]
 check(len(rows)==1 and rows[0][0]==str(fid),'unique native definition '+desc)
 text=run('decode','--input',str(apk),'--file-id',str(fid),'--method',desc)
 check('descriptor="'+desc+'"' in text,'exact native decode target')
 return text

check(hashlib.sha256(apk.read_bytes()).hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','pinned official target')
main=decode(2,'Lcom/tencent/mm/ui/conversation/MainUI;->u0(Landroid/os/Bundle;)V')
check('0x7f0a4647' in main and 'ConversationListView;' in main,'classic main list ID')
check('ConversationRecyclerView;-><init>' in main and '->removeView(Landroid/view/View;)V' in main and '->addView(Landroid/view/View;ILandroid/view/ViewGroup$LayoutParams;)V' in main,'modern path replaces classic list')
check('->setId(I)V' not in main,'replacement does not inherit old list ID through setId')
check('MainUI;->o:Lcom/tencent/mm/ui/conversation/a6;' in main,'native controller stored on exact page')
for desc,fragment in [('Lip5/n0;->q()Landroid/view/View;','Lip5/n0;->a:Lcom/tencent/mm/ui/conversation/recycler/ConversationRecyclerView;'),('Lcom/tencent/mm/ui/conversation/u3;->q()Landroid/view/View;','Lcom/tencent/mm/ui/conversation/u3;->a:Lcom/tencent/mm/ui/conversation/ConversationListView;')]:
 text=decode(3,desc);check(fragment in text and 'return-object' in text,'q returns real native list instance')
row=decode(17,'Lcom/tencent/mm/ui/base/preference/g0;->getView(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;')
for literal in ['0x7f040397','0x7f0a164d','0x7f0a163a','0x7f0a69fb','0x7f081475']:
 check(literal in row,'verified content-layer/theme attribute '+literal)
me=decode(17,'Lcom/tencent/mm/ui/MoreTabUI;->onActivityCreated(Landroid/os/Bundle;)V')
check('0x7f0403fb' in me and 'MoreTabUI;->u:Lcom/tencent/mm/ui/widget/listview/PullDownListView;' in me and '->setBackground(Landroid/graphics/drawable/Drawable;)V' in me,'Me list native panel overwritten after creation')
with zipfile.ZipFile(apk) as z:
 for name in ['r/z/ao0.9.png','r/z/anz.9.png','r/aj/c7x.9.png','r/aj/bfj.9.png']:
  b=z.read(name);check(b.startswith(b'\x89PNG\r\n\x1a\n'),'native background is PNG '+name)
  offset=8;chunks=[]
  while offset+12<=len(b):
   size=struct.unpack_from('>I',b,offset)[0];kind=b[offset+4:offset+8];check(offset+12+size<=len(b),'bounded native PNG chunk');chunks.append(kind);offset+=12+size
  check(b'npTc' in chunks,'native background has compiled nine-patch chunk '+name)
 b=z.read('r/z/azm.xml')
 check(struct.pack('<I',0x7f060a0b) in b and struct.pack('<I',0x7f06000c) in b,'selector uses distinct active and default fill resources')
create=decode(6,'Lcom/tencent/mm/ui/MMFragment;->onCreateView(Landroid/view/LayoutInflater;Landroid/view/ViewGroup;Landroid/os/Bundle;)Landroid/view/View;')
check('->getContentView()Landroid/view/View;' in create and '->mSwipeBackLayout:Lcom/tencent/mm/ui/widget/SwipeBackLayout;' in create and 'return-object' in create,
      'framework creation returns controller content/swipe root rather than layout getter alone')
contact=decode(2,'Lvo5/f;->h(Lqw5/s0;Lqw5/c;IIZLjava/util/List;)V')
holder=decode(2,'Lvo5/e;-><init>(Lvo5/f;Landroid/view/View;)V')
check('Lvo5/e;->s:Landroid/widget/RelativeLayout;' in contact and '0x7f040397' in contact and '->setBackground(' in contact,
      'ordinary contact converter writes the native panel background')
check('0x7f0a162e' in holder and 'Lvo5/e;->s:Landroid/widget/RelativeLayout;' in holder,
      'contact holder identifies the separate inner content container')
cover=decode(17,'Lcom/tencent/mm/ui/MoreTabUI;->N0()V')
for fragment in ['0x7f0a5497','MoreTabUI;->y:Landroid/view/View;','MoreTabUI;->w:Landroid/widget/RelativeLayout;','->addView(Landroid/view/View;I)V','0x7f060008']:
 check(fragment in cover,'Me-only sibling fill identity '+fragment)
aapt=Path('/root/workspace/blackearstud-build-env/arm64-tools/aapt2')
xml_result=subprocess.run([str(aapt),'dump','xmltree',str(apk),'--file','r/p/de.xml'],capture_output=True,text=True)
check(xml_result.returncode==0,'decode the actual ordinary contact row layout')
import re
nodes=[];stack=[]
for line in xml_result.stdout.splitlines():
 indent=len(line)-len(line.lstrip())
 match=re.search(r'E: ([^ (]+)',line)
 if match:
  while stack and stack[-1]['indent']>=indent:stack.pop()
  node={'tag':match[1],'indent':indent,'parent':stack[-1] if stack else None,'attrs':[]}
  nodes.append(node);stack.append(node)
 elif stack and 'A: ' in line:stack[-1]['attrs'].append(line.strip())
def xml_node(identifier):
 found=[n for n in nodes if any(':id(' in t and '=@'+identifier in t for t in n['attrs'])]
 check(len(found)==1,'unique XML content ID '+identifier)
 return found[0]
for identifier,tag in [('0x7f0a1625','RelativeLayout'),('0x7f0a162e','RelativeLayout'),('0x7f0a4d36','TableLayout')]:
 n=xml_node(identifier);check(n['tag']==tag,'native container type '+identifier)
 if identifier!='0x7f0a162e':check(any(':background(' in t and '0x7f080f20' in t for t in n['attrs']),'native fixed panel fill '+identifier)
parent=xml_node('0x7f0a162e')['parent']
check(parent['tag']=='LinearLayout' and any('0x7f081475' in t for t in parent['attrs']) and not any(':id(' in t for t in parent['attrs']),
      'anonymous contact parent owns selector, not avatar or label')
for identifier,tag in [('0x7f0a06fc','ImageView'),('0x7f0a4d3b','TextView')]:
 check(xml_node(identifier)['tag']==tag,'preserve native content view '+identifier)
main_bg=decode(2,'Lcom/tencent/mm/ui/conversation/g3;->c(Lcp5/s;)V')
main_holder=decode(2,'Lcp5/j0;->b(Lcp5/s;Landroid/view/View;)V')
check('Lcp5/s;->q:Landroid/view/View;' in main_bg and '0x7f0805d7' in main_bg and '0x7f080f25' in main_bg,
      'native main highlight/normal/top backgrounds are assigned to holder q')
check('0x7f0a16c0' in main_holder and 'Lcp5/s;->q:Landroid/view/View;' in main_holder,
      'holder q is exactly the conversation content root')
main_xml=subprocess.run([str(aapt),'dump','xmltree',str(apk),'--file','r/p/e54.xml'],capture_output=True,text=True)
check(main_xml.returncode==0 and 'E: com.tencent.mm.ui.conversation.ConversationFolderItemView' in main_xml.stdout and
      ':id(0x010100d0)=@0x7f0a16c0' in main_xml.stdout,'verified main content class and ID, not generic child background')
print(f'PASS {checks} fixed-official-APK background optimization evidence checks (no Android rendering/device execution)')
