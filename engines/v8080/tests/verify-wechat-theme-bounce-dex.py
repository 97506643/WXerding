#!/usr/bin/env python3
"""Pinned official bounce sibling-fill evidence; no native APK execution or device data."""
from pathlib import Path
import argparse,hashlib,subprocess
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse',type=Path,required=True)
p.add_argument('--evidence-dir',type=Path)
a=p.parse_args();r=a.reverse.resolve();apk=r/'weixin8080android3220_arm64.apk';checks=0
folder=a.evidence_dir.resolve() if a.evidence_dir else None
if folder:
 assert folder.parent==Path('/tmp') and folder.name.startswith('blackearstud-066-')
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
 result=subprocess.run(args,cwd=r,capture_output=True,text=True)
 if result.returncode:raise RuntimeError('tool exit='+str(result.returncode)+': '+result.stderr[-1200:])
 return result.stdout
def query(s):return run([str(r/'dexsql'),'query-cache','--cache-file',str(r/'cache/cache.dxc2'),'--sql',s])
def rows(t):return [[c.strip() for c in l.split('|')[1:-1]] for l in t.splitlines() if l.startswith('|')][1:]
def method(label,fid,desc):
 defs=query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
 rr=rows(defs);check(len(rr)==1 and rr[0][0]==str(fid),'unique native method/file '+label);check(int(rr[0][2])&1,'public method '+label)
 t=run([str(r/'dexsql'),'decode','--input',str(apk),'--file-id',str(fid),'--method',desc])
 check('descriptor="'+desc+'"' in t,'exact decode '+label);save(label+'.definition.txt',defs);save(label+'.smali',t);return t
check(hashlib.sha256(apk.read_bytes()).hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','fixed official 8.0.80/3220 ARM64')
mm='Lcom/tencent/mm/ui/widget/pulldown/MMWeUIBounceView;';base='Lcom/tencent/mm/ui/widget/pulldown/WeUIBounceViewV2;'
leaf=method('mm-offset',3,mm+'->c(Landroid/view/View;I)V')
offset=method('base-offset',3,base+'->c(Landroid/view/View;I)V')
view=method('base-setview',3,base+'->setView(Landroid/view/View;)V')
getter=method('fragment-bounce',6,'Lcom/tencent/mm/ui/MMFragment;->getBounceView()Lcv5/k;')
selfview=method('bounce-self-view',3,base+'->getView()Landroid/view/View;')
setcolor=method('bounce-down-color',3,base+'->setStart2EndBgColor(I)V')
me=method('me-create',17,'Lcom/tencent/mm/ui/MoreTabUI;->onCreate(Landroid/os/Bundle;)V')
init=method('base-constructor',3,base+'-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V')
check('invoke-super {v0, v1, v2}, '+base+'->c(Landroid/view/View;I)V' in leaf,'MM leaf callback delegates native offset exactly once')
check(leaf.count('invoke-super')==1 and leaf.count('return-void')==1,'leaf has no substitute touch/draw behavior')
check('->mController:Lcom/tencent/mm/ui/la;' in getter and 'Lcom/tencent/mm/ui/la;->v:Lcv5/k;' in getter,'fragment getter obtains actual controller bounce identity')
check('getLayoutView' not in getter,'bounce identity getter does not demote or requery layout root')
check('return-object v0' in selfview and 'iget' not in selfview,'bounce getView returns this view')
check('new-instance v8, Landroidx/core/widget/NestedScrollView;' in view,'separate fill view is actual NestedScrollView')
check('iput-object v8, v7, '+base+'->G:Landroid/view/View;' in view,'NestedScrollView is stored as native own G')
check('new-instance v0, Landroid/widget/FrameLayout;' in view and 'iput-object v0, v7, '+base+'->I:Landroid/widget/FrameLayout;' in view,'content holder is separate native FrameLayout I')
check('iput-object v8, v7, '+base+'->H:Landroid/view/View;' in view,'original content is stored in native H')
check('invoke-virtual {v1, v8, v4}, Landroid/view/ViewGroup;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V' in view,'original content is inserted into I')
check('iput-object v8, v7, '+base+'->G:' in view and view.rfind('->G:')<view.rfind('->I:') and view.count('invoke-virtual {v7, v8}, Landroid/view/ViewGroup;->addView(Landroid/view/View;)V')==2,'G then I added as direct siblings, not an ancestor chain')
check('new-instance v1, Landroid/widget/LinearLayout;' in view and 'Landroidx/core/widget/NestedScrollView;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V' in view,'G contains a separate empty scroll child, not real list content')
check('const/4 v2, -0x1' in view and 'invoke-direct {v1, v2, v2}, Landroid/view/ViewGroup$LayoutParams;-><init>(II)V' in view,'G is match-parent full-page fallback fill')
check('if-gez v4' in offset and 'if-lez v4' in offset,'native offset callback has negative positive and zero branches')
check(base+'->K:Landroid/graphics/drawable/Drawable;' in offset and base+'->M:Landroid/graphics/drawable/Drawable;' in offset,'negative motion selects K or navigation fallback M')
check(base+'->J:Landroid/graphics/drawable/Drawable;' in offset and base+'->L:Landroid/graphics/drawable/Drawable;' in offset,'positive motion selects J or actionbar fallback L')
check(offset.count('Landroid/view/View;->setBackground(Landroid/graphics/drawable/Drawable;)V')==3,'native G background switches positive negative and zero')
check('const/4 v1, 0x0\n    invoke-virtual {v3, v1}, Landroid/view/View;->setBackground(Landroid/graphics/drawable/Drawable;)V' in offset,'zero offset clears G background to null')
check(base+'->N:I' in offset and 'const/4 v1, -0x1' in offset,'native direction state is preserved separately from fill')
check('->I:Landroid/widget/FrameLayout;' in offset and 'Lcv5/m;->c(Landroid/view/View;I)V' in offset and 'Lcom/tencent/mm/ui/widget/pulldown/NestedBounceView;->j(I)V' in offset,'native content translation and offset publication remain after fill selection')
check('new-instance v0, Landroid/graphics/drawable/ColorDrawable;' in setcolor and base+'->J:Landroid/graphics/drawable/Drawable;' in setcolor,'configured positive fill is a native ColorDrawable field')
check('0x7f06000c' in me and 'Lcv5/k;->setStart2EndBgColor(I)V' in me,'Me explicitly configures opaque white down-bounce fill')
for name in ['L','M']:check(base+'->'+name+':Landroid/graphics/drawable/Drawable;' in init,'constructor has transparent fallback '+name)
fields=query("SELECT file_id,field_descriptor,access_flags FROM class_fields WHERE class_descriptor='"+base+"'");save('base-own-fields.txt',fields)
for name,typ in [('G','Landroid/view/View;'),('H','Landroid/view/View;'),('I','Landroid/widget/FrameLayout;'),('J','Landroid/graphics/drawable/Drawable;'),('K','Landroid/graphics/drawable/Drawable;'),('L','Landroid/graphics/drawable/Drawable;'),('M','Landroid/graphics/drawable/Drawable;'),('N','I')]:
 rr=[x for x in rows(fields) if x[1]==base+'->'+name+':'+typ];check(rr==[['3',base+'->'+name+':'+typ,'1']],'public own field ABI '+name)
for cls in [mm,base,'Lcom/tencent/mm/ui/widget/pulldown/NestedBounceView;']:
 defs=query("SELECT file_id,descriptor FROM methods WHERE access_flags IS NOT NULL AND class_descriptor='"+cls+"' AND name IN ('draw','onDraw','dispatchDraw')")
 check(not rows(defs),'no custom bounce Canvas draw override '+cls);save(cls.split('/')[-1].replace(';','')+'-draw-defs.txt',defs)
print(f'PASS {checks} pinned-official-APK bounce sibling-fill ABI assertions (not device/render tests)')
