#!/usr/bin/env python3
"""Pinned official APK evidence for Me status/enterprise-contact panels.
No WeChat code execution, user database, phone tools or network.
"""
from pathlib import Path
import argparse,hashlib,re,subprocess
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse',type=Path,required=True)
p.add_argument('--evidence-dir',type=Path)
a=p.parse_args();r=a.reverse.resolve();apk=r/'weixin8080android3220_arm64.apk';count=0
folder=a.evidence_dir.resolve() if a.evidence_dir else None
if folder:
 assert folder.parent==Path('/tmp') and folder.name.startswith('blackearstud-064-')
 folder.mkdir(exist_ok=True)
def check(v,label):
 global count
 assert v,label
 count+=1
def save(n,t):
 if folder:
  f=folder/n
  if f.exists():assert f.read_text()==t,('immutable evidence differs',n)
  else:f.write_text(t)
def run(args):
 result=subprocess.run(args,cwd=r,text=True,capture_output=True)
 if result.returncode:raise RuntimeError('tool exit='+str(result.returncode)+': '+result.stderr[-2000:])
 return result.stdout
def query(s):return run([str(r/'dexsql'),'query-cache','--cache-file',str(r/'cache/cache.dxc2'),'--sql',s])
def rows(s):return [[x.strip() for x in l.split('|')[1:-1]] for l in s.splitlines() if l.startswith('|')][1:]
def method(label,fid,desc):
 defs=query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'");rr=rows(defs)
 check(len(rr)==1 and rr[0][0]==str(fid),'unique native method/file '+label)
 check(int(rr[0][2])&1,'public native method '+label)
 text=run([str(r/'dexsql'),'decode','--input',str(apk),'--file-id',str(fid),'--method',desc])
 check('descriptor="'+desc+'"' in text,'exact decode '+label)
 save(label+'.definition.txt',defs);save(label+'.smali',text);return text
def xml(label,name):
 text=run(['/root/workspace/blackearstud-build-env/arm64-tools/aapt2','dump','xmltree',str(apk),'--file',name]);save(label+'.xml.txt',text)
 nodes=[];stack=[]
 for line in text.splitlines():
  indent=len(line)-len(line.lstrip());m=re.search(r'E: ([^ (]+)',line)
  if m:
   while stack and stack[-1]['indent']>=indent:stack.pop()
   n={'tag':m[1],'indent':indent,'parent':stack[-1] if stack else None,'attrs':[]};nodes.append(n);stack.append(n)
  elif stack and 'A: ' in line:stack[-1]['attrs'].append(line.strip())
 check(bool(nodes),'actual compiled XML '+label)
 return nodes
def node(nodes,id,tag):
 found=[n for n in nodes if any(':id(' in x and '=@'+id in x for x in n['attrs'])]
 check(len(found)==1,'unique XML id '+id);check(found[0]['tag']==tag,'native XML type '+id);return found[0]
def has(n,part):return any(part in x for x in n['attrs'])
check(hashlib.sha256(apk.read_bytes()).hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','pinned official ARM64 8.0.80/3220')
account=method('account-bind',17,'Lcom/tencent/mm/pluginsdk/ui/preference/AccountInfoPreference;->x(Landroid/view/View;)V')
status=method('status-owner',3,'Lcom/tencent/mm/plugin/textstatus/ui/h1;-><init>(Landroid/content/Context;Landroid/widget/RelativeLayout;Landroid/widget/LinearLayout;I)V')
update=method('status-update',3,'Lcom/tencent/mm/plugin/textstatus/ui/h1;->l(Lvr4/h;)V')
check('AccountInfoPreference;->Q:Landroid/view/View;' in account,'existing exact preference root')
check('Lcom/tencent/mm/plugin/textstatus/ui/h1;-><init>' in account and 'Lcom/tencent/mm/plugin/textstatus/ui/h1;->g:Landroid/view/View;' in account and '->addView(Landroid/view/View;)V' in account,'account binds native status child into its own root')
callers=rows(query("SELECT DISTINCT file_id,method FROM method_calls WHERE callee_class='Lcom/tencent/mm/plugin/textstatus/ui/h1;' AND callee_name='<init>'"))
check(callers==[['17','Lcom/tencent/mm/pluginsdk/ui/preference/AccountInfoPreference;->x(Landroid/view/View;)V']],'status owner constructed only by account preference in pinned cache')
check('0x7f0e1c9d' in status and '->inflate(ILandroid/view/ViewGroup;Z)' in status and '->g:Landroid/view/View;' in status,'exact status XML inflation stored as root')
check('0x7f0a3e5a' in status and '->t:Landroid/view/View;' in status,'status white panel native field mapping')
check('->t:Landroid/view/View;' in update and 'setVisibility' in update and 'setBackground' not in update,'status panel state consumer does not recolor its XML background')
sn=xml('status','r/p/czt.xml');sr=node(sn,'0x7f0a6853','RelativeLayout');sp=node(sn,'0x7f0a3e5a','LinearLayout')
check(sp['parent'] is sr and has(sp,':background(0x010100d4)=@0x7f06000c'),'white status panel is direct child of exact native status root')
for id in ['0x7f0a3df0','0x7f0a3e93']:
 n=node(sn,id,'LinearLayout');check(n['parent'] is sp and has(n,':background(0x010100d4)=@0x7f081691'),'buttons have independent selectors and must be preserved '+id)
t3=method('enterprise-owner',2,'Lcom/tencent/mm/ui/contact/t3;-><init>(Landroid/content/Context;Lcom/tencent/mm/ui/contact/s3;)V')
assembly=method('enterprise-assembly',2,'Lcom/tencent/mm/ui/contact/p3;->run()V')
m8=method('enterprise-row',12,'Lcom/tencent/mm/ui/contact/m8;->a()V')
check('Landroid/widget/LinearLayout;-><init>' in t3,'enterprise entrance really extends LinearLayout, not RelativeLayout')
check('0x7f0e06b4' in assembly and '0x7f0a163a' in assembly and 't3;->e:Landroid/widget/LinearLayout;' in assembly,'native enterprise root/container mapping')
check('Lcom/tencent/mm/ui/contact/m8;-><init>(Landroid/content/Context;Ljava/lang/String;)V' in assembly and '->addView(Landroid/view/View;)V' in assembly,'enterprise white rows are native m8 children, not just empty e container')
for lit in ['0x7f0a1db3','0x7f0a1db5','0x7f040397']:
 check(lit in assembly,'native enterprise row background role '+lit)
check('0x7f0e1731' in m8 and '0x7f0a1db3' in m8 and '0x7f0a1db4' in m8,'native m8 row layout and label identity')
check('invoke-static {v0, v1, v6}, Landroid/view/View;->inflate(Landroid/content/Context;ILandroid/view/ViewGroup;)Landroid/view/View;' in m8,
      'm8 inflates c8s into itself: XML anonymous root becomes its child, not the m8 owner')
m8init=method('enterprise-row-constructor',12,'Lcom/tencent/mm/ui/contact/m8;-><init>(Landroid/content/Context;Ljava/lang/String;I)V')
check('Landroid/widget/LinearLayout;-><init>' in m8init,'m8 native row owner extends LinearLayout')
en=xml('enterprise','r/p/a8z.xml');title=node(en,'0x7f0a08da','TextView');container=node(en,'0x7f0a163a','LinearLayout')
check(title['parent'] is container['parent'] and title['parent']['tag']=='LinearLayout','dedicated group title and e container are exact XML siblings')
check(has(title,'style=@0x7f120262'),'group title carries the native opaque section-header style')
mn=xml('enterprise-row','r/p/c8s.xml');panel=node(mn,'0x7f0a1db3','LinearLayout');text_panel=node(mn,'0x7f0a1db5','LinearLayout');label=node(mn,'0x7f0a1db4','TextView');icon=node(mn,'0x7f0a164d','ImageView')
check(panel['parent'] is mn[0] and text_panel['parent'] is panel and label['parent'] is text_panel,'m8 root/panel/text-panel hierarchy verified, label remains content')
for n in [panel,text_panel]:check(has(n,':background(0x010100d4)=@0x7f080f20'),'m8 native fixed panel background')
check(has(icon,':src(') and icon['parent']['tag']=='com.tencent.mm.ui.base.MaskLayout','m8 icon/src/Mask are independent and must not be cleared')
fields=query("SELECT file_id,class_descriptor,field_name,field_descriptor,access_flags FROM class_fields WHERE (class_descriptor='Lcom/tencent/mm/ui/contact/t3;' AND field_name='e') OR (class_descriptor='Lcom/tencent/mm/plugin/textstatus/ui/h1;' AND field_name IN ('g','t'))")
save('own-fields.txt',fields)
for desc in ['t3;->e:Landroid/widget/LinearLayout;','h1;->g:Landroid/view/View;','h1;->t:Landroid/view/View;']:check(desc in fields,'own native field ABI '+desc)
resources=run(['/root/workspace/blackearstud-build-env/arm64-tools/aapt2','dump','resources',str(apk)]);save('resource-evidence.txt','\n'.join(line for line in resources.splitlines() if any(k in line for k in ['resource 0x7f0e06b4','resource 0x7f0e1731','resource 0x7f0e1c9d'])))
for id,name,path in [('0x7f0e06b4','a8z','r/p/a8z.xml'),('0x7f0e1731','c8s','r/p/c8s.xml'),('0x7f0e1c9d','czt','r/p/czt.xml')]:
 check('resource '+id+' layout/'+name in resources and '"'+path+'"' in resources,'resource integer to exact XML '+id)
style=resources.split('resource 0x7f120262 style/jt',1)[1].split('resource ',1)[0]
check('0x010100d4=@drawable/bfj' in style,'group-header TextView white fill is its verified native style, not text payload')
print(f'PASS {count} fixed-official-APK final status/enterprise panel ABI and XML assertions (not device/render tests)')
