#!/usr/bin/env python3
"""Pinned official WebView open-app operation-row ABI evidence, not device/render tests."""
from pathlib import Path
import argparse, hashlib, subprocess, re
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse',type=Path,required=True)
p.add_argument('--evidence-dir',type=Path)
a=p.parse_args();r=a.reverse.resolve();apk=r/'weixin8080android3220_arm64.apk';checks=0
folder=a.evidence_dir.resolve() if a.evidence_dir else None
if folder:
 assert folder.parent==Path('/tmp') and folder.name.startswith('blackearstud-069-')
 folder.mkdir(exist_ok=True)
def check(v,label):
 global checks
 assert v,label
 checks+=1
def save(n,t):
 if folder:
  f=folder/n
  if f.exists():assert f.read_text()==t,('immutable evidence differs',n)
  else:f.write_text(t)
def run(args):
 x=subprocess.run(args,cwd=r,capture_output=True,text=True)
 if x.returncode:raise RuntimeError('tool exit='+str(x.returncode)+': '+x.stderr[-1500:])
 return x.stdout
def query(s):return run([str(r/'dexsql'),'query-cache','--cache-file',str(r/'cache/cache.dxc2'),'--sql',s])
def rows(t):return [[c.strip() for c in l.split('|')[1:-1]] for l in t.splitlines() if l.startswith('|')][1:]
def method(label,desc):
 defs=query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
 items=rows(defs);check(len(items)==1 and items[0][0]=='16','unique file16 method '+label);check(int(items[0][2])&1,'public native method '+label)
 text=run([str(r/'dexsql'),'decode','--input',str(apk),'--file-id','16','--method',desc]);check('descriptor="'+desc+'"' in text,'exact native decode '+label)
 save(label+'.definition.txt',defs);save(label+'.smali',text);return text
check(hashlib.sha256(apk.read_bytes()).hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','pinned official 8.0.80/3220 ARM64')
v='Lcom/tencent/mm/pluginsdk/ui/otherway/v;';w='Lcom/tencent/mm/pluginsdk/ui/otherway/w;';x='Lcom/tencent/mm/pluginsdk/ui/otherway/x;';sheet='Lcom/tencent/mm/ui/widget/dialog/k0;';adapter='Lcom/tencent/mm/ui/widget/dialog/l1;';item='Lak5/i4;';menu='Lak5/h4;';group='Lcom/tencent/mm/pluginsdk/ui/otherway/g;'
fill=method('external-menu-build',v+'->f('+sheet+')V')
merge=method('sheet-extra-menu',sheet+'->a('+menu+'Lak5/u4;Lak5/m4;)V')
kind=method('display-model-kind',w+'->h()I')
select=method('open-app-click',group+'->onMMMenuItemSelected(Landroid/view/MenuItem;I)V')
type_=method('adapter-type',adapter+'->getItemViewType(I)I')
bind=method('adapter-bind',adapter+'->onBindViewHolder(Landroidx/recyclerview/widget/k3;I)V')
click=method('partition-click','Lcom/tencent/mm/ui/widget/dialog/u0;->onItemClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)V')
long=method('partition-long','Lcom/tencent/mm/ui/widget/dialog/v0;->onItemLongClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)Z')
holderclick=method('holder-click','Lcom/tencent/mm/ui/widget/dialog/k1;->onClick(Landroid/view/View;)V')
holderlong=method('holder-long','Lcom/tencent/mm/ui/widget/dialog/k1;->onLongClick(Landroid/view/View;)Z')
init=method('sheet-init',sheet+'->g(Landroid/content/Context;)V')
attach=method('webview-attach','Lcom/tencent/mm/plugin/webview/ui/tools/e6;->q(Lcom/tencent/mm/plugin/appbrand/service/r5;)V')
factory=method('webview-factory','Lcom/tencent/mm/plugin/webview/ui/tools/e6;->w(Lcom/tencent/mm/plugin/webview/ui/tools/WebViewUI;Lcom/tencent/mm/pluginsdk/model/n2;)Lcom/tencent/mm/pluginsdk/model/t2;')
check('new-instance v0, Ljava/lang/ref/WeakReference;' in fill and v+'->g:Ljava/lang/ref/WeakReference;' in fill,'external helper weakly associates current sheet')
check('new-instance v3, '+menu in fill and v+'->m:Ljava/util/HashMap;' in fill and '->clear()V' in fill,'external menu and click map rebuilt per fill')
check('const/16 v0, 0x6f' in fill and item+'-><init>(Landroid/content/Context;II)V' in fill,'generated external item uses group111, ID is generated not package stable')
check('->put(Ljava/lang/Object;Ljava/lang/Object;)' in fill and '->v(Landroid/view/MenuItem;)' in fill,'original item ID maps to original display model')
check(w+'->d:'+x in fill and x+'->d:Landroid/content/pm/ResolveInfo;' in fill,'native app model supplies ResolveInfo not a translated-title identity')
check('Landroid/content/pm/ResolveInfo;->activityInfo:Landroid/content/pm/ActivityInfo;' in kind and 'const/4 v0, 0x2\n    return v0' in kind,'kind2 means installed activity ResolveInfo')
check('->getItemId()I' in select and '->get(Ljava/lang/Object;)Ljava/lang/Object;' in select and 'check-cast v12, '+w in select,'native open-app click retrieves by original item ID, not adapter position')
check('->onMMMenuItemSelected(Landroid/view/MenuItem;I)V' in select and v+'->l:Lak5/u4;' in select,'optional native pre-callback position must remain native')
check('->a('+menu+'Lak5/u4;Lak5/m4;)V' in fill and 'new-instance v0, '+group in fill,'external menu installs its original callback')
check(sheet+'->M:'+menu in merge and sheet+'->t:Lak5/u4;' in merge,'external menu M and callback t are separate from base L/s')
for text,label in [(type_,'type'),(bind,'bind')]:
 check(adapter+'->g:'+menu in text and sheet+'->M:'+menu in text,'adapter '+label+' partitions base and external menu')
check('const/4 v5, 0x2\n    return v5' in type_,'external partition has distinct native holder type2')
check('Lak5/w5;' in type_ and 'const/4 v5, 0x4' in type_,'base partition may have distinct special holder type4')
check('->getItemViewType(' not in bind,'bind does not call type hook, avoiding mapping twice')
check('sub-int v6, v1, v6' in bind and '->get(I)' in bind,'external binding uses position minus base size')
for text,label in [(click,'click'),(long,'long')]:
 check(sheet+'->L:'+menu in text and sheet+'->M:'+menu in text,'native '+label+' is partition-sensitive')
check(sheet+'->s:Lak5/u4;' in click and sheet+'->t:Lak5/u4;' in click,'native tap selects callback by partition')
check(sheet+'->u:Lak5/t4;' in long,'native long-press has its own external route and requires same mapping')
for text,label in [(holderclick,'tap'),(holderlong,'long')]:
 check(text.count('->getPosition()I')==2,'holder '+label+' emits actual display layout position for int and long')
 check('->getItemId(' not in text,'holder '+label+' does not already convert to native item position')
check(sheet+'->G1:'+adapter in init and sheet+'->L:'+menu in init and 'new-instance v0, Lcom/tencent/mm/ui/widget/dialog/u0;' in init,'G1/R1 is native operation adapter bound to base L and native click')
check(sheet+'->H1:'+adapter in init and sheet+'->N:'+menu in init and 'Lcom/tencent/mm/ui/widget/dialog/w0;' in init,'H1/S1 is independent lower H5 custom adapter; must not map it')
check('->getItemId()J' not in query("SELECT descriptor FROM methods WHERE access_flags IS NOT NULL AND class_descriptor='"+adapter+"'"),'adapter has no own stable-item-ID override')
check('setHasStableIds' not in init,'sheet does not opt adapter into stable IDs')
check('Lcom/tencent/mm/plugin/webview/ui/tools/e6;->B:Lcom/tencent/mm/pluginsdk/model/t2;' in attach and '->J:'+sheet in attach and v+'->e('+sheet+')V' in attach,'WebView e6 owns helper B and sheet J before enhancer attachment')
check('->Ej(Landroid/app/Activity;Lcom/tencent/mm/pluginsdk/model/n2;)' in factory,'WebView passes its activity when creating native enhancer')
fields=query("SELECT file_id,field_descriptor,access_flags FROM class_fields WHERE class_descriptor IN ('"+v+"','"+w+"','"+x+"','"+sheet+"','"+adapter+"','Lcom/tencent/mm/ui/widget/dialog/u0;','Lcom/tencent/mm/ui/widget/dialog/v0;','"+group+"','"+menu+"')")
save('own-fields.txt',fields);rr=rows(fields)
for owner,name,typ in [(v,'a','Landroid/content/Context;'),(v,'g','Ljava/lang/ref/WeakReference;'),(v,'m','Ljava/util/HashMap;'),(w,'d',x),(x,'d','Landroid/content/pm/ResolveInfo;'),(sheet,'L',menu),(sheet,'M',menu),(sheet,'N',menu),(sheet,'G1',adapter),(sheet,'H1',adapter),(sheet,'R1','Landroidx/recyclerview/widget/RecyclerView;'),(sheet,'t','Lak5/u4;'),(adapter,'g',menu),(adapter,'h',sheet),('Lcom/tencent/mm/ui/widget/dialog/u0;','d',sheet),('Lcom/tencent/mm/ui/widget/dialog/v0;','d',sheet),(group,'d',v),(menu,'d','Ljava/util/List;')]:
 matches=[z for z in rr if z[0]=='16' and z[1]==owner+'->'+name+':'+typ];check(len(matches)==1 and int(matches[0][2])&1,'public own field ABI '+owner+name)
manifest=run(['/root/workspace/blackearstud-build-env/arm64-tools/aapt2','dump','xmltree',str(apk),'--file','AndroidManifest.xml'])
activities=[];current=None
for line in manifest.splitlines():
 if 'E: activity ' in line:
  current={'indent':len(line)-len(line.lstrip()),'lines':[line]};activities.append(current)
 elif current:
  indent=len(line)-len(line.lstrip())
  if line.strip() and indent<=current['indent']:current=None
  else:current['lines'].append(line)
def activity(name):
 matches=[q for q in activities if any(':name(' in l and '="'+name+'"' in l for l in q['lines'])];check(len(matches)==1,'unique Manifest activity '+name);return '\n'.join(matches[0]['lines'])
web=activity('com.tencent.mm.plugin.webview.ui.tools.WebViewUI');main=activity('com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI')
check(':process(' in web and '=":tools"' in web,'WebViewUI explicitly runs in tools process')
check(':process(' not in main,'MMWebViewUI has no process override, not inherited from Java parent activity')
save('manifest-webview-activities.txt',web+'\n'+main)
print(f'PASS {checks} pinned-official-APK WebView open-app menu mapping ABI assertions (not device/render tests)')
