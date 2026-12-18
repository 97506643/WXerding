#!/usr/bin/env python3
"""Real MomentsOptions/Draft behavior and real SDK UI compilation, never Android rendering/phone."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
base=root/'app/src/main/java/com/luckycry/blackearstud'
model=base/'config/MomentsOptions.kt';form=base/'ui/MomentsForm.kt'
text=form.read_text();source=model.read_text();checks=0
def check(ok,label):
 global checks
 assert ok,label
 checks+=1
for forbidden in ('getSharedPreferences','ContentResolver','startActivity','ClipboardManager','java.net','HttpURLConnection','androidx.compose','import com.luckycry.blackearstud.R'):
 check(forbidden not in text+source,'no hidden side effect/dependency '+forbidden)
for master in ('moments_post_notify_enabled','moments_anti_recall_enabled','moments_fake_like_enabled','moments_remove_ads_enabled'):
 check(master not in source,'master switch absent from sub-options '+master)
for token in ('{发布者}','{发布者ID}','{类型}','{内容}','{时间}'):
 check(token in source,'literal template token '+token)
for section in ('NOTIFY','RETENTION','FAKE_LIKE','ADS'):
 check('Section.'+section+' ->' in text,'real section '+section)
check('CapsuleSwitch(activity)' in text and 'Switch(activity)' not in text.replace('CapsuleSwitch(activity)',''),'shared native capsule, no themed fallback')
check('input.text.replace(start, end, token)' in text,'chips insert at current cursor/selection')
check('onPickUsers(MomentsOptions.users(value()), includeNonFriends())' in text,'caller supplies actual contacts')
check('if (live(row)' in text,'late contact selection guarded by originating row')
check('setNegativeButton("取消", null)' in text and 'setPositiveButton("确认")' in text,'destructive operation requires explicit confirmation')
check('anchor.addOnAttachStateChangeListener' in text and 'anchor.removeOnAttachStateChangeListener' in text and 'dialog.dismiss()' in text,'confirmation ends with owner detach')
check('onSave(Bundle().also(it::writeTo))' in text,'save only typed sub-option payload')
check('ScrollView(activity)' not in text.replace('HorizontalScrollView(activity)',''),'parent owns vertical scrolling')
check('Typeface.NORMAL' in text and 'Typeface.BOLD' not in text,'normal system typeface')
check('section != Section.ADS' in text,'ads has no needless settings save')
print('PASS',checks,'Moments UI/privacy/source contracts (not rendering)',flush=True)
def jar(g,n,v):
 matches=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(matches)==1,(n,matches);return str(matches[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
cmd=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
with tempfile.TemporaryDirectory(prefix='blackearstud-moments-options-') as d:
 work=Path(d);real=work/'real';real.mkdir()
 contract=work/'Integration.kt';contract.write_text('''package com.luckycry.blackearstud.ui
import android.app.Activity
import android.widget.LinearLayout
import com.luckycry.blackearstud.config.MomentsOptions
private fun integration(a:Activity,r:LinearLayout){
 MomentsForm.build(a,r,MomentsForm.Draft(MomentsOptions()),MomentsForm.Section.NOTIFY,true,0,0,0,0,
  onSave={_ ->},onPickUsers={_:Set<String>,_:Boolean,onSelected:(Set<String>)->Unit -> onSelected(emptySet())},
  onClearFake={},onResetFake={},onBack={})
}
''')
 sdkcp=':'.join([str(a.android_jar),stdlib,annotations])
 files=[model,form,base/'ui/CapsuleSwitch.kt']
 subprocess.run(cmd+['-classpath',sdkcp,'-d',str(real)]+[str(f) for f in files]+[str(contract)],check=True)
 print('PASS actual SDK37 MomentsForm/MomentsOptions/CapsuleSwitch Kotlin compile',flush=True)
 classes=work/'classes';classes.mkdir();stub=work/'Bundle.java'
 stub.write_text('''package android.os;import java.util.*;public class Bundle {
 private final Map<String,Object> map=new HashMap<>();public Bundle(){}public void putString(String k,String v){map.put(k,v);}
 public void putInt(String k,int v){map.put(k,v);}public void putBoolean(String k,boolean v){map.put(k,v);}public Object get(String k){return map.get(k);}
 public boolean containsKey(String k){return map.containsKey(k);}public Set<String> keySet(){return map.keySet();}public int size(){return map.size();}
 public void putRaw(String k,Object v){map.put(k,v);}public String getString(String k){return(String)map.get(k);}
 public boolean getBoolean(String k){Object v=map.get(k);return v==null?false:(Boolean)v;}
 public int getInt(String k){Object v=map.get(k);return v==null?0:(Integer)v;}}
''')
 subprocess.run(['javac','-d',str(classes),str(stub)],check=True)
 test=work/'MomentsTest.kt';test.write_text('''package com.luckycry.blackearstud.ui
import android.os.Bundle
import android.content.SharedPreferences
import com.luckycry.blackearstud.config.MomentsOptions as O
import java.lang.reflect.Proxy
private var checks=0
private fun expect(ok:Boolean){check(ok){"case $checks"};checks++}
private fun rejected(block:()->Unit){try{block();error("expected invalid")}catch(e:IllegalArgumentException){expect(!e.message.orEmpty().contains("secret"))}}
private fun prefs(values:Map<String,Any>,fail:Boolean=false):SharedPreferences=Proxy.newProxyInstance(SharedPreferences::class.java.classLoader,arrayOf(SharedPreferences::class.java)){_,m,args ->
 if(fail)throw IllegalStateException("secret")
 val key=args?.getOrNull(0) as? String
 when(m.name){"contains"->values.containsKey(key);"getAll"->values
 "getString","getBoolean","getInt","getLong","getFloat"->if(values.containsKey(key))values[key] else args?.getOrNull(1)
 "toString"->"fake";"hashCode"->1;"equals"->false;else->error("unexpected method")}
} as SharedPreferences
fun main(){
 val d=O();expect(d.validated());expect(O.allowedKeys.size==18);expect(O.stringKeys.size==8);expect(O.booleanKeys.size==9);expect(O.intKeys==setOf(O.KEY_FAKE_AUTO_COUNT))
 expect(O.notifyKeys.size==6&&O.retentionKeys.size==5&&O.fakeKeys.size==7)
 expect(d.notifySystem&&d.notifyToast&&d.retainComments&&d.retainPostNotice&&d.retainCommentNotice)
 expect(!d.fakeUseNonfriends&&!d.fakeRandomOrder&&!d.fakeAutoSelect&&!d.fakeHideMenu&&d.fakeAutoCount==10)
 expect(d.fakeMenuTitle=="伪集赞[黑耳钉]"&&d.retainPostText=="[已删除]")
 expect(O.fromBundle(Bundle())==d);expect(O.fromPreferences(null)==d);expect(O.fromPreferences(prefs(emptyMap()))==d)
 val sample=d.copy(notifyUsers="wxid_foo\\naccount.bar",notifySystem=false,notifyToast=false,notifyTitle="{发布者}\\n{发布者ID}",notifyContent="{类型}{内容}",notifyToastText="{时间}",
  retainComments=false,retainPostNotice=false,retainPostText="删除😀",retainCommentNotice=false,retainCommentText="撤回",fakeUseNonfriends=true,fakeRandomOrder=true,fakeAutoSelect=true,fakeAutoCount=500,fakeExcluded="wxid_x\\nservice@account",fakeHideMenu=true,fakeMenuTitle="本地模拟")
 expect(sample.validated());val bundle=Bundle();sample.writeTo(bundle);expect(bundle.keySet()==O.allowedKeys);expect(O.fromBundle(bundle)==sample);expect(O.fromPreferences(prefs(sample.preferenceMap()))==sample)
 expect(sample.preferenceMap().keys==O.allowedKeys);expect(O.allowedKeys.none{it.endsWith("_enabled")});expect(O.allowedKeys.none{it.startsWith("time_")})
 for(k in O.stringKeys){val b=Bundle();b.putInt(k,3);rejected{O.fromBundle(b)}}
 for(k in O.booleanKeys){val b=Bundle();b.putString(k,"secret");rejected{O.fromBundle(b)}}
 for(v in listOf("3",3L,3f,true)){val b=Bundle();b.putRaw(O.KEY_FAKE_AUTO_COUNT,v);rejected{O.fromBundle(b)}}
 for(n in listOf(1,10,500))expect(d.copy(fakeAutoCount=n).validated())
 for(n in listOf(0,-1,501,Int.MAX_VALUE))expect(!d.copy(fakeAutoCount=n).validated())
 for(id in listOf("wxid_a","abc-123","service@openim","a.b"))expect(O.validId(id))
 for(id in listOf(""," ","昵称","wxid a","evil<xml>","a\\nb","a@chatroom","a@im.chatroom","x".repeat(257)))expect(!O.validId(id))
 expect(O.users(" wxid_a \\n\\nwxid_b\\nwxid_a")==setOf("wxid_a","wxid_b"))
 expect(d.copy(notifyUsers=(1..512).joinToString("\\n"){"u$it"}).validated());expect(!d.copy(notifyUsers=(1..513).joinToString("\\n"){"u$it"}).validated())
 expect(!d.copy(notifyUsers=(1..512).joinToString("\\n"){"x".repeat(128)}).validated())
 expect(!d.copy(fakeExcluded="a@chatroom").validated());expect(!d.copy(notifyUsers="a\\tb").validated())
 expect(d.copy(notifyTitle="😀".repeat(2048)).validated());expect(!d.copy(notifyTitle="😀".repeat(2049)).validated())
 expect(d.copy(notifyContent="x".repeat(2048)).validated());expect(!d.copy(notifyToastText="x".repeat(2049)).validated())
 expect(d.copy(retainPostText="😀".repeat(80)).validated());expect(!d.copy(retainCommentText="x".repeat(81)).validated())
 expect(!d.copy(fakeMenuTitle="").validated());expect(!d.copy(fakeMenuTitle=" ").validated());expect(!d.copy(fakeMenuTitle="a\\nb").validated());expect(!d.copy(fakeMenuTitle="x".repeat(41)).validated())
 expect(!d.copy(notifyTitle="\\uD800").validated());expect(!d.copy(notifyTitle="\\uDC00").validated());expect(!d.copy(retainPostText="a\\u0000b").validated())
 for(token in O.templateTokens)expect(d.copy(notifyTitle=token).notifyTitle==token)
 val corrupted=sample.preferenceMap().toMutableMap();corrupted[O.KEY_NOTIFY_USERS]="bad room@chatroom"
 val sanitized=O.fromPreferences(prefs(corrupted));expect(sanitized.notifyUsers==d.notifyUsers&&sanitized.notifySystem==d.notifySystem);expect(sanitized.fakeMenuTitle==sample.fakeMenuTitle);expect(sanitized.retainPostText==sample.retainPostText)
 corrupted.clear();corrupted.putAll(sample.preferenceMap());corrupted[O.KEY_RETAIN_POST_TEXT]=3
 val san2=O.fromPreferences(prefs(corrupted));expect(san2.retainPostText==d.retainPostText);expect(san2.fakeAutoCount==500);expect(san2.notifyTitle==sample.notifyTitle)
 corrupted.clear();corrupted.putAll(sample.preferenceMap());corrupted[O.KEY_FAKE_AUTO_COUNT]=501
 val san3=O.fromPreferences(prefs(corrupted));expect(san3.fakeAutoCount==10&&san3.fakeMenuTitle==d.fakeMenuTitle);expect(san3.notifyTitle==sample.notifyTitle);expect(san3.retainPostText==sample.retainPostText)
 expect(O.fromPreferences(prefs(emptyMap(),true))==d)
 val draft=MomentsForm.Draft(sample);expect(draft.options()==sample)
 for(raw in listOf("","x","1.5","501","0","99999999999999999")){draft.fakeAutoCount=raw;expect(draft.options()==null);expect(draft.fakeAutoCount==raw)}
 draft.fakeAutoCount="10";draft.notifyTitle="'literal {发布者}'";expect(draft.options()?.notifyTitle==draft.notifyTitle)
 draft.notifyUsers="invalid room@chatroom";expect(draft.options()==null);expect(draft.notifyUsers=="invalid room@chatroom")
 draft.notifyUsers="wxid_valid";expect(draft.options()!=null)
 val saved=Bundle();draft.options()!!.writeTo(saved);expect(saved.keySet()==O.allowedKeys);expect(saved.size()==18)
 println("PASS $checks real MomentsOptions/Draft JVM assertions (Bundle/prefs substitutes; no Android rendering)")
}
''')
 runtime=':'.join([str(classes),str(a.android_jar),stdlib,annotations])
 subprocess.run(cmd+['-classpath',runtime,'-d',str(classes)]+[str(f) for f in files]+[str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.ui.MomentsTestKt'],check=True)
