#!/usr/bin/env python3
"""Read-only exact 8081/3240 chat/settings/module ABI checks. Never loads or runs WeChat."""
from pathlib import Path
import argparse, hashlib, json, re, sqlite3
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--mapping',type=Path,default=Path('/root/workspace/wechat8081-adaptation/mapping'))
p.add_argument('--apk',type=Path,default=Path('/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk'))
p.add_argument('--report',type=Path)
a=p.parse_args();r=Path(__file__).resolve().parents[1];src=r/'app/src/main/java/com/luckycry/blackearstud'
snapshot=r/'tests/host81/parent-metadata.json'
metadata=json.loads(snapshot.read_text())['classes'] if snapshot.is_file() else None
db=None if metadata is not None else sqlite3.connect('file:'+str(a.mapping/'classes/new.sqlite')+'?mode=ro',uri=True);memo={};checks=[];bindings=[]
def ck(v,label):
 assert v,label
 checks.append(label)
def cls(owner):
 if owner not in memo:
  value=metadata.get(owner) if metadata is not None else None
  row=db.execute('select data from classes where descriptor=?',(owner,)).fetchone() if db is not None else None
  if value is None and row is not None:value=json.loads(row[0])
  ck(value is not None,'class exists: '+owner);memo[owner]=value
 return memo[owner]
def method(owner,sig,static=False):
 matches=[x for x in cls(owner)['methods'] if x['name']+x['proto']==sig]
 ck(len(matches)==1,'exact method: '+owner+'->'+sig)
 ck(bool(matches[0]['access']&8)==static,'static contract: '+owner+'->'+sig)
 bindings.append({'owner':owner,'kind':'method','signature':sig,'access':matches[0]['access']})
 return matches[0]
def field(owner,name,t,static=False):
 matches=[x for x in cls(owner)['fields'] if x['name']==name and x['type']==t]
 ck(len(matches)==1,'exact field: '+owner+'->'+name+':'+t)
 ck(bool(matches[0]['access']&8)==static,'field static contract: '+owner+'->'+name)
 bindings.append({'owner':owner,'kind':'field','signature':name+':'+t,'access':matches[0]['access']})
 return matches[0]
chat='Lcom/tencent/mm/pluginsdk/ui/chat/'
methods={
 'Lte4/i;':['Z7()Ljava/lang/String;','a8()Lte4/u;','b8()Ljava/lang/String;','c8()I','d8()Ljava/lang/Class;','k8()I','p8(Landroid/content/Context;Landroid/view/View;I)V'],
 'Llf4/f;':['<init>(Landroidx/appcompat/app/AppCompatActivity;)V','Y7()I'],
 'Lte4/u;':['<init>(Ljava/lang/Class;Ljava/lang/Class;)V'],
 'Lcom/tencent/mm/plugin/setting/ui/setting_new/settings/SettingGroupPersonalInfo;':['a8()Lte4/u;'],
 chat+'ChatFooter;':['onAttachedToWindow()V','onDetachedFromWindow()V','setUserName(Ljava/lang/String;)V','getToSendEt()Llz5/i;','getVoiceRcdBtn()Landroid/view/View;'],
 'Llz5/i;':['p()Landroid/view/View;'],
 'Lcom/tencent/mm/ui/widget/cedit/api/MMFlexEditText;':['p()Landroid/view/View;'],
 'Lcom/tencent/mm/ui/widget/MMEditText;':['p()Landroid/view/View;'],
 'Lcom/tencent/mm/ui/widget/cedit/api/MMCustomEditText;':['p()Landroid/view/View;'],
 chat+'AppPanel;':['F()V'],chat+'x5;':['a()Lsp5/d;','c()Ljava/lang/String;'],chat+'n;':['a(I)I'],
 chat+'c;':['c(I)Lcom/tencent/mm/pluginsdk/model/app/m;','getView(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;'],
 'Lcom/tencent/mm/ui/base/MMFlipper;':['getCurScreen()I'],
 'Lcom/tencent/mm/plugin/zero/a;':['a()Lzp/e;','b()Lzp/j;'],
 'Lzp/e;':['i()I'],'Lzp/j;':['c(Ljava/lang/String;I)I'],
 'Lcom/tencent/neattextview/textview/view/NeatTextView;':['a()Ljava/lang/CharSequence;'],
 'Lcom/tencent/mm/ui/widget/MMNeat7extView;':['c(Ljava/lang/CharSequence;Landroid/widget/TextView$BufferType;Ljava/lang/Boolean;)V']}
statics={
 'Lnf4/g;':['b(Landroidx/appcompat/app/AppCompatActivity;)Ljava/util/HashMap;','d(Lte4/i;Ljava/util/List;)Leg6/l;'],
 'Lo61/z1;':['u()Ljava/lang/String;'],'Ljr0/i1;':['v(Ljava/lang/Class;)Lor0/a;'],
 chat+'AppPanel;':['r('+chat+'AppPanel;)V'],
 'Lcom/tencent/mm/ui/chatting/viewitems/b0;':['t(ILjava/lang/CharSequence;Lcom/tencent/mm/ui/widget/MMNeat7extView;ZLcom/tencent/mm/storage/i9;Lcom/tencent/mm/ui/chatting/viewitems/j0;)V']}
for owner,values in methods.items():
 for v in values:method(owner,v)
for owner,values in statics.items():
 for v in values:method(owner,v,owner!='Lnf4/g;')
fields={
 chat+'ChatFooter;':{'d':'Ljava/lang/String;','h':chat+'AppPanel;'},
 chat+'AppPanel;':{'i':'[Z','q':'Ljava/util/List;','r':'Lcom/tencent/mm/ui/base/MMFlipper;','V':chat+'f;','o':chat+'x5;','m':chat+'v;','s':'Lcom/tencent/mm/ui/base/MMDotView;','C':chat+'b0;',**{n:'I' for n in ['A','B','D','t','u','z','w','x']}},
 chat+'b0;':{n:chat+'a0;' for n in ['l','m','f','g']},chat+'a0;':{'a':'Z'},
 chat+'n;':{'a':chat+'AppPanel;'},chat+'h;':{'a':chat+'AppPanel;'},
 chat+'AppGrid;':{'d':chat+'f;','n':chat+'c;','r':'Landroid/widget/AdapterView$OnItemClickListener;',**{n:'I' for n in ['i','g','m','f']}},
 chat+'c;':{'i':chat+'AppGrid;'},chat+'a;':{'d':chat+'AppGrid;'},
 chat+'e;':{'d':'Landroid/view/View;','e':'Landroid/widget/TextView;','p':'Ljava/lang/String;'},
 'Lcom/tencent/mm/ui/base/MMFlipper;':{'s':'Lcom/tencent/mm/ui/base/m4;'},
 'Lcom/tencent/mm/ui/chatting/s4;':{'b':'Lcom/tencent/mm/ui/chatting/h4;'},
 'Lcom/tencent/mm/ui/chatting/h4;':{'j':'Lsp5/d;'},'Lte4/u;':{'a':'Ljava/lang/Class;','b':'Ljava/lang/Class;'}}
# MMFlipper listener type is checked separately from runtime subtype h.
flipper=cls('Lcom/tencent/mm/ui/base/MMFlipper;');actual=[f['type'] for f in flipper['fields'] if f['name']=='s']
ck(len(actual)==1,'one flipper measure listener');fields['Lcom/tencent/mm/ui/base/MMFlipper;']['s']=actual[0]
for owner,values in fields.items():
 for name,t in values.items():field(owner,name,t)
field(chat+'AppPanel;','p1','[I',True)
ck(cls(chat+'ChatFooter;')['super']=='Landroid/widget/FrameLayout;','footer keeps native FrameLayout superclass')
ck(cls(chat+'ChattingScrollLayout;')['super']=='Landroid/widget/LinearLayout;','composer keeps native LinearLayout superclass')
# Owner types implement the original callback interfaces; concrete instance identities remain strict.
ck(actual[0] in cls(chat+'h;')['interfaces'],'native h implements exact flipper measurement interface')
ck(chat+'f;' in cls(chat+'n;')['interfaces'],'native n implements exact semantic mapper interface')
rt=(src/'xposed/ChatQuickBarRuntime.kt').read_text();bridge=(src/'xposed/ChatQuickActions80.kt').read_text();module=(src/'xposed/BlackEarStudModule.kt').read_text()
for token in ['"lz5.i"','getDeclaredMethod("p")','FOOTER_ID=0x7f0a4cbb','COMPOSER_INPUT_ID=0x7f0a0f9b','COMPOSER_SURFACE_ID=0x7f0a1c6b','VOICE_INPUT_ID=0x7f0a71e4','CHAT_LAYOUT_ID=0x7f0a10ba','CHAT_ROOT_ID=0x7f0a0f8c']:
 ck(token in rt,'composer source: '+token)
for token in ['exact(capability,"b0")','exact(value,"a0")','PREFIX+"x5"','exact(mapper,"n")','exact(measureListener,"h")','getDeclaredMethod("F")','PREFIX+"y"','field(holder,"p")','listener.onItemClick(','adapter.getView(target.position,null,target.page.grid)']:
 ck(token in bridge,'bridge source: '+token)
for forbidden in ['performItemClick(','performClick(','VoipEvent','startActivity(']:ck(forbidden not in bridge,'bridge excludes synthetic bypass: '+forbidden)
ck('code != 3240L' in module and 'info.versionName != "8.0.81"' in module,'strict 8081 gate')
ck('method.name == "t"' in module,'long text uses exact new entry t')
ck('"$WECHAT_PACKAGE:tools"' in module and 'if (processName == "$WECHAT_PACKAGE:tools")' in module,'main/tools process isolation remains')
entry=(r/'tools/wechat-entry/src/com/luckycry/blackearstud/host/BlackEarStudEntry.java').read_text()
for token in ['extends lf4.f','String Z7()','te4.u a8()','int c8()','String b8()','Class<?> d8()','int k8()','void p8(']:ck(token in entry,'embedded settings entry: '+token)
ck('personal.getDeclaredMethod("a8")' in (src/'xposed/WechatSettingsEntry.kt').read_text(),'native settings anchor updated')
ck(hashlib.sha256(a.apk.read_bytes()).hexdigest()=='60d653e1ab015a9f7a186771fcde6f9dfaccb20ef0de7f38bc7a917d157d83db','original target APK hash unchanged')
result={'passed':True,'checks':len(checks),'deviceVerified':False,'hostVersion':'8.0.81/3240/ARM64','bindings':bindings,'checksList':checks}
if a.report:a.report.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print('PASS',len(checks),'exact 8081 settings/chat/module ABI and source contracts; static only')
