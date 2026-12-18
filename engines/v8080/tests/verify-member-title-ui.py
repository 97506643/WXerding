#!/usr/bin/env python3
"""Compile actual member title form/options against SDK37, test real raw Draft on JVM.
No Android rendering, picker touch, device, preferences, Gradle or WeChat execution.
"""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path,required=True)
a=p.parse_args()
root=Path(__file__).resolve().parents[1]
base=root/'app/src/main/java/com/luckycry/blackearstud'
form=base/'ui/MemberTitleForm.kt'
options=base/'config/MemberTitleOptions.kt'
source=form.read_text()
checks=0
def check(ok,label):
 global checks
 assert ok,label
 checks+=1
for marker in ('class Draft(initial: MemberTitleOptions)','fun options(): MemberTitleOptions?', 'onSave: (Bundle) -> Unit, onBack: () -> Unit',
               'CapsuleSwitch(activity)','setConfirmedChecked(draft.showMembers)','options.writeTo(it)',
               'val options = draft.options()','save.isEnabled = editable && options != null'):
 check(marker in source, 'draft/UI integration '+marker)
for title in ('基础','名称','颜色 · 点击色块选择','布局','自定义','显示普通群员','最多 8 个字符','保存设置'):
 check(title in source,'section/label '+title)
for field in ('ownerName','adminName','memberName','ownerBackground','ownerText','adminBackground','adminText',
              'memberBackground','memberText','customBackground','customText','textSize','cornerRadius','paddingHorizontal','paddingVertical','gap','offsetY','customRules'):
 check('draft.'+field in source,'editable raw field '+field)
check(source.count('colorRow("')==8,'all eight background/text colors expose picker and reset')
for marker in ('arrayOf("单色", "渐变")','first.setOnClickListener','second.setOnClickListener','pickColor(activity,',
               'Color.colorToHSV(first, hsv)','Color.HSVToColor(alpha, hsv)','"色相", "饱和度", "亮度", "不透明度"',
               'setNegativeButton("取消", null)','owner.addOnAttachStateChangeListener(detach)',
               'onViewDetachedFromWindow(view: View) { popup.dismiss() }','owner.removeOnAttachStateChangeListener(detach)',
               'hex.removeTextChangedListener(watcher)','sliders.forEach { it.setOnSeekBarChangeListener(null) }',
               'valid && owner.isAttachedToWindow && !activity.isFinishing && !activity.isDestroyed',
               'confirmed(rendered()); popup.dismiss()', 'LinearGradient(', 'GradientDrawable.Orientation.LEFT_RIGHT'):
 check(marker in source,'native picker/preview boundary '+marker)
for forbidden in ('getSharedPreferences','ContentResolver','FeatureOptions','request("','androidx.','com.luckycry.blackearstud.R','Switch(activity)'):
 check(forbidden not in source.replace('CapsuleSwitch(activity)',''),'no cross-feature side effect '+forbidden)
check('setTextColor(c[0]); super.onDraw' not in source,'preview draw does not invalidate itself by changing color')
print('PASS',checks,'member title UI source contracts (not rendering)',flush=True)
def jar(group,name,version):
 f=list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
 assert len(f)==1,(name,f)
 return str(f[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=jar('org.jetbrains','annotations','13.0')
reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
with tempfile.TemporaryDirectory(prefix='blackearstud-member-title-ui-') as d:
 work=Path(d);classes=work/'classes';classes.mkdir()
 sdkclasses=work/'sdkclasses';sdkclasses.mkdir()
 compilebase=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),
  'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
 real=[form,options,base/'ui/CapsuleSwitch.kt']
 subprocess.run(compilebase+['-classpath',':'.join([str(a.android_jar),stdlib,annotations]),'-d',str(sdkclasses)]+[str(f) for f in real],check=True)
 print('PASS actual MemberTitleForm + MemberTitleOptions + CapsuleSwitch SDK37 compile',flush=True)
 bundle=work/'android/os/Bundle.java';bundle.parent.mkdir(parents=True)
 bundle.write_text('''package android.os;
import java.util.*;
public class Bundle {
 private final Map<String,Object> m=new LinkedHashMap<>();
 public void putBoolean(String k,boolean v){m.put(k,v);} public void putString(String k,String v){m.put(k,v);}
 public void putInt(String k,int v){m.put(k,v);} public void putFloat(String k,float v){m.put(k,v);}
 public boolean containsKey(String k){return m.containsKey(k);}public Object get(String k){return m.get(k);}
 public Set<String> keySet(){return m.keySet();}public int size(){return m.size();}
}''')
 subprocess.run(['javac','-d',str(classes),str(bundle)],check=True)
 test=work/'MemberTitleDraftTest.kt'
 test.write_text('''package com.luckycry.blackearstud.ui
import android.os.Bundle
import com.luckycry.blackearstud.config.MemberTitleOptions
private var checks=0
private fun test(ok:Boolean){check(ok){"member title Draft assertion $checks"};checks++}
fun main(){
 val initial=MemberTitleOptions(showMembers=false,ownerName="拥有者",customBackground="#FF112233,#FF445566",customRules="123@chatroom|wxid_example=朋友")
 val d=MemberTitleForm.Draft(initial)
 test(d.options()==initial)
 test(!d.showMembers);d.showMembers=true;test(d.options()?.showMembers==true)
 for(n in listOf("群主","12345678","😀".repeat(8),"甲😀乙")){d.ownerName=n;test(d.options()?.ownerName==n)}
 for(n in listOf(""," ","123456789","😀".repeat(9),"a\\nb")){d.ownerName=n;test(d.options()==null)}
 d.ownerName=initial.ownerName
 d.adminName="123456789";test(d.options()==null);d.adminName=initial.adminName
 d.memberName="123456789";test(d.options()==null);d.memberName=initial.memberName
 for(c in listOf("#AABBCC","#00AABBCC","#aabbcc,#ffaabbcc")){d.ownerBackground=c;test(d.options()?.ownerBackground==c)}
 for(c in listOf("#ABC","red","#AABBCC,","#AABBCC,#112233,#445566","#AABBCC, #112233")){d.ownerBackground=c;test(d.options()==null)}
 d.ownerBackground=initial.ownerBackground
 for(c in listOf("#FF112233,#00112233","#ffffff")){d.ownerText=c;test(d.options()?.ownerText==c)}
 d.adminBackground="bad";test(d.options()==null);d.adminBackground=initial.adminBackground
 d.adminText="bad";test(d.options()==null);d.adminText=initial.adminText
 d.memberBackground="bad";test(d.options()==null);d.memberBackground=initial.memberBackground
 d.memberText="bad";test(d.options()==null);d.memberText=initial.memberText
 d.customBackground="bad";test(d.options()==null);d.customBackground=initial.customBackground
 d.customText="bad";test(d.options()==null);d.customText=initial.customText
 for(v in listOf("8","10.5","16")){d.textSize=v;test(d.options()!=null)}
 for(v in listOf("7","17","NaN","Infinity","bad","")){d.textSize=v;test(d.options()==null)};d.textSize="10"
 for(v in listOf("0","12")){d.cornerRadius=v;test(d.options()!=null)}
 for(v in listOf("-1","13","1.5","bad")){d.cornerRadius=v;test(d.options()==null)};d.cornerRadius="4"
 d.paddingHorizontal="0";test(d.options()!=null);d.paddingHorizontal="12";test(d.options()!=null)
 d.paddingHorizontal="13";test(d.options()==null);d.paddingHorizontal="4"
 d.paddingVertical="6";test(d.options()!=null);d.paddingVertical="7";test(d.options()==null);d.paddingVertical="1"
 d.gap="16";test(d.options()!=null);d.gap="17";test(d.options()==null);d.gap="4"
 for(v in listOf("-8","0","8")){d.offsetY=v;test(d.options()!=null)}
 for(v in listOf("-9","9","1.5")){d.offsetY=v;test(d.options()==null)};d.offsetY="0"
 for(v in listOf("","123@chatroom|wxid_example=朋友","123@im.chatroom|test=😀")){d.customRules=v;test(d.options()!=null)}
 for(v in listOf("invalid","123@chatroom|test=123456789","123@chatroom|test=x\\n123@chatroom|test=y","x".repeat(16385))){d.customRules=v;test(d.options()==null)}
 d.customRules=initial.customRules
 val options=checkNotNull(d.options());val b=Bundle();options.writeTo(b)
 test(b.keySet()==MemberTitleOptions.allowedKeys);test(b.size()==19)
 test(b.keySet().none{it.endsWith("_enabled")});test(MemberTitleOptions.fromBundle(b)==options)
 test(initial.showMembers==false&&initial.ownerBackground=="#F59E0B")
 test(MemberTitleForm.colorEnds("#112233")==("#112233" to null))
 test(MemberTitleForm.colorEnds("#112233,#445566")==("#112233" to "#445566"))
 test(MemberTitleForm.argbHex(0)=="#00000000");test(MemberTitleForm.argbHex(-1)=="#FFFFFFFF")
 test(MemberTitleForm.argbHex(0x80112233.toInt())=="#80112233")
 println("PASS $checks real MemberTitleForm.Draft/options JVM assertions (Bundle substitute; no Android rendering)")
}''')
 runtime=':'.join([str(classes),str(a.android_jar),stdlib,annotations])
 subprocess.run(compilebase+['-classpath',runtime,'-d',str(classes)]+[str(f) for f in real]+[str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.ui.MemberTitleDraftTestKt'],check=True)
