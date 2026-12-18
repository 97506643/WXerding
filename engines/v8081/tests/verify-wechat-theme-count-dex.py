#!/usr/bin/env python3
"""Pinned official ContactCountView background-only role evidence.
No host execution, phone, private data, network or production source modifications.
"""
from pathlib import Path
import argparse, hashlib, re, subprocess
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse',type=Path,required=True)
p.add_argument('--evidence-dir',type=Path)
a=p.parse_args();r=a.reverse.resolve();apk=r/'weixin8080android3220_arm64.apk';checks=0
folder=a.evidence_dir.resolve() if a.evidence_dir else None
if folder:
 assert folder.parent==Path('/tmp') and folder.name.startswith('blackearstud-065-')
 folder.mkdir(exist_ok=True)
def check(v,label):
 global checks
 assert v,label
 checks+=1
def save(name,value):
 if folder:
  dest=folder/name
  if dest.exists():assert dest.read_text()==value,('immutable evidence differs',name)
  else:dest.write_text(value)
def run(args):
 result=subprocess.run(args,cwd=r,capture_output=True,text=True)
 if result.returncode:raise RuntimeError('tool exit='+str(result.returncode)+': '+result.stderr[-1000:])
 return result.stdout
def query(sql):return run([str(r/'dexsql'),'query-cache','--cache-file',str(r/'cache/cache.dxc2'),'--sql',sql])
def rows(t):return [[c.strip() for c in l.split('|')[1:-1]] for l in t.splitlines() if l.startswith('|')][1:]
def method(label,desc):
 defs=query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
 items=rows(defs);check(len(items)==1 and items[0][0]=='12','unique file12 definition '+label)
 check(int(items[0][2])&1,'public native method '+label)
 text=run([str(r/'dexsql'),'decode','--input',str(apk),'--file-id','12','--method',desc])
 check('descriptor="'+desc+'"' in text,'exact decode '+label);save(label+'.definition.txt',defs);save(label+'.smali',text);return text
check(hashlib.sha256(apk.read_bytes()).hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','pinned official 8.0.80/3220 ARM64')
base='Lcom/tencent/mm/ui/contact/ContactCountView;'
construct=method('count-constructor',base+'-><init>(Landroid/content/Context;)V')
measure=method('count-measure',base+'->onMeasure(II)V')
visible=method('count-visible',base+'->setVisible(Z)V')
publish=method('count-publish','Lcom/tencent/mm/ui/contact/g1;->run()V')
check('Landroid/widget/FrameLayout;-><init>(Landroid/content/Context;)V' in construct,'ContactCountView is native FrameLayout')
check('0x7f0e04d9' in construct and 'Landroid/view/View;->inflate(Landroid/content/Context;ILandroid/view/ViewGroup;)Landroid/view/View;' in construct,'native constructor inflates the verified layout into self')
check('0x7f0a14fd' in measure and 'check-cast v0, Landroid/widget/FrameLayout;' in measure and 'ContactCountView;->d:Landroid/view/View;' in measure,'d holds the exact FrameLayout panel')
check('0x7f0a14fc' in measure and 'check-cast v0, Landroid/widget/TextView;' in measure and 'ContactCountView;->e:Landroid/widget/TextView;' in measure,'e is separate count label, not a panel')
check('Landroid/view/View;->setVisibility(I)V' in visible and 'ContactCountView;->d:Landroid/view/View;' in visible,'native visibility is on panel d and must remain untouched')
check('Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V' in publish and 'ContactCountView;->e:Landroid/widget/TextView;' in publish,'native asynchronous update owns label text')
for text,label in [(measure,'measure'),(visible,'visibility'),(publish,'publish')]:
 check('->setBackground' not in text,'no background rewrite hidden in '+label)
fields=query("SELECT file_id,field_descriptor,access_flags FROM class_fields WHERE class_descriptor='"+base+"' AND field_name IN ('d','e')")
save('own-fields.txt',fields);items=rows(fields)
check(items==[['12',base+'->d:Landroid/view/View;','1'],['12',base+'->e:Landroid/widget/TextView;','1']],'exact public own field ABI')
aapt='/root/workspace/blackearstud-build-env/arm64-tools/aapt2'
xml=run([aapt,'dump','xmltree',str(apk),'--file','r/p/a0a.xml']);save('count-layout.xml.txt',xml)
nodes=[];stack=[]
for line in xml.splitlines():
 indent=len(line)-len(line.lstrip());m=re.search(r'E: ([^ (]+)',line)
 if m:
  while stack and stack[-1]['indent']>=indent:stack.pop()
  n={'tag':m[1],'parent':stack[-1] if stack else None,'indent':indent,'attrs':[]};nodes.append(n);stack.append(n)
 elif stack and 'A: ' in line:stack[-1]['attrs'].append(line.strip())
check(len(nodes)==2,'layout has exactly one panel and one count label')
root,label=nodes
check(root['tag']=='FrameLayout' and root['parent'] is None,'XML root is background panel')
check(any(':id(' in x and '=@0x7f0a14fd' in x for x in root['attrs']),'root ID14fd')
check(any(':background(' in x and '=@0x7f06000c' in x for x in root['attrs']),'verified plain color background, not image content')
check(any(':clickable(' in x and '=false' in x for x in root['attrs']),'panel has no own click action')
check(label['tag']=='TextView' and label['parent'] is root,'count label is direct panel child')
check(any(':id(' in x and '=@0x7f0a14fc' in x for x in label['attrs']),'label ID14fc')
check(not any(':background(' in x or ':src(' in x for x in label['attrs']),'label has no explicit background/source to replace')
resources=run([aapt,'dump','resources',str(apk)])
section=resources.split('resource 0x7f0e04d9 layout/a0a',1)[1].split('resource ',1)[0]
check('"r/p/a0a.xml"' in section,'constructor resource maps to actual verified XML')
save('resource-map.txt','resource 0x7f0e04d9 layout/a0a'+section)
print(f'PASS {checks} pinned-official-APK ContactCountView panel ABI/XML assertions (not device/render tests)')
