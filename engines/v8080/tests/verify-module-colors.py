#!/usr/bin/env python3
"""Real opaque module-color model/draft tests and real SDK UI compile; not device rendering."""
from pathlib import Path
import argparse, subprocess, tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1];base=root/'app/src/main/java/com/luckycry/blackearstud'
def jar(g,n,v):
 fs=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(fs)==1,(n,fs);return str(fs[0])
std=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0')
compiler=['java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
files=[base/'config/ModuleColorOptions.kt',base/'config/ModuleTheme.kt',base/'config/FeatureOptions.kt',base/'ui/ModuleColorForm.kt',base/'ui/TimeOptionsForm.kt',base/'ui/CapsuleSwitch.kt']
with tempfile.TemporaryDirectory(prefix='blackearstud-module-colors-') as temp:
 w=Path(temp);classes=w/'classes';classes.mkdir();stub=w/'stub';stub.mkdir()
 def put(path,text):
  f=w/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);return f
 subprocess.run(compiler+['-classpath',':'.join([str(a.android_jar),std,ann]),'-d',str(classes)]+list(map(str,files)),check=True)
 print('PASS actual SDK37 ModuleColorOptions + ModuleColorForm + shared picker/CapsuleSwitch compile')
 bundle=put('android/os/Bundle.java','''package android.os;public class Bundle{public java.util.Map<String,Object>m=new java.util.HashMap<>();public boolean containsKey(String k){return m.containsKey(k);}public Object get(String k){return m.get(k);}public void putString(String k,String v){m.put(k,v);}public void putInt(String k,int v){m.put(k,v);}public String getString(String k){return(String)m.get(k);}}''')
 prefs=put('android/content/SharedPreferences.java','package android.content;public interface SharedPreferences{String getString(String key,String def);} ')
 subprocess.run(['javac','-d',str(stub),str(bundle),str(prefs)],check=True)
 test=put('ColorTest.kt',r'''package com.luckycry.blackearstud.ui
import com.luckycry.blackearstud.config.*
import android.os.Bundle
import android.content.SharedPreferences
private var checks=0
private fun ok(v:Boolean,s:String){check(v){s};checks++}
fun main(){
 val defaults=ModuleColorOptions();ok(defaults.accent=="#3480FF"&&defaults.track=="#3480FF","default opaque blue pair")
 for((input,expected)in listOf("#aabbcc" to "#AABBCC"," #FF123abc " to "#123ABC","#FF000000" to "#000000","#FFFFFF" to "#FFFFFF"))ok(ModuleColorOptions.normalizeColor(input)==expected,"canonical opaque HEX")
 for(bad in listOf("red","123456","#FFF","#80123456","#00123456","#1234567","#GGGGGG","", "#FFFFFFFFF"))ok(ModuleColorOptions.normalizeColor(bad)==null,"reject named malformed or transparent colors")
 val pair=ModuleColorOptions("#ff112233","#aabbcc");ok(pair.validated()&&pair.normalized()==ModuleColorOptions("#112233","#AABBCC"),"both colors normalize independently")
 ok(pair.preferenceMap()==mapOf(ModuleColorOptions.KEY_ACCENT to "#112233",ModuleColorOptions.KEY_TRACK to "#AABBCC"),"atomic map contains exactly two canonical values")
 val output=Bundle();pair.writeTo(output);ok(output.m.size==2&&output.getString(ModuleColorOptions.KEY_TRACK)=="#AABBCC","snapshot canonical pair only")
 for(option in ModuleTheme.options){val b=Bundle().apply{putString(ModuleTheme.KEY,option.id)};ok(ModuleColorOptions.fromBundle(b).normalized()==ModuleColorOptions(option.lightAccent,option.lightAccent),"legacy palette fallback without writing")}
 val b=Bundle().apply{putString(ModuleTheme.KEY,"green");putString(ModuleColorOptions.KEY_ACCENT,"#123456")};ok(ModuleColorOptions.fromBundle(b).normalized()==ModuleColorOptions("#123456","#21856F"),"missing track falls back to legacy palette")
 b.putInt(ModuleColorOptions.KEY_TRACK,5);try{ModuleColorOptions.fromBundle(b);error("expected")}catch(_:IllegalArgumentException){ok(true,"wrong primitive rejected")}
 b.putString(ModuleColorOptions.KEY_TRACK,"#00123456");ok(!ModuleColorOptions.fromBundle(b).validated(),"invalid input is not silently accepted for atomic save")
 val prefs=SharedPreferences{k,d->when(k){ModuleTheme.KEY->"purple";ModuleColorOptions.KEY_ACCENT->"#ff010203";ModuleColorOptions.KEY_TRACK->"bad";else->d}};ok(ModuleColorOptions.fromPreferences(prefs)==ModuleColorOptions("#010203","#7956C5"),"stored custom color retained, invalid track legacy fallback")
 ok(ModuleColorOptions.fromPreferences(SharedPreferences{_,_->throw IllegalStateException()})==defaults,"read failure safely uses defaults")
 val draft=ModuleColorForm.Draft(pair.normalized()!!);draft.accent="#80123456";ok(draft.options()==null&&pair.track=="#aabbcc","raw invalid draft does not mutate confirmed initial pair")
 draft.accent="#abcdef";draft.track="#FF987654";ok(draft.options()==ModuleColorOptions("#ABCDEF","#987654"),"manual draft produces separate canonical accent/track")
 ok(ModuleColorOptions.allowedKeys==setOf("module_accent_color","module_switch_track_color"),"narrow color key contract")
 println("PASS $checks real module-color model/draft JVM assertions (Android substitutes; not rendering)")
}
''')
 cp=':'.join([str(stub),str(classes),std,ann]);subprocess.run(compiler+['-Xfriend-paths='+str(classes),'-classpath',cp,'-d',str(classes),str(test)],check=True)
 subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.ui.ColorTestKt'],check=True)
ui=(base/'ui/HostSettingsScreen.kt').read_text();form=(base/'ui/ModuleColorForm.kt').read_text();switch=(base/'ui/CapsuleSwitch.kt').read_text()
assert 'choose("模块主题色"' not in ui and 'Page.MODULE_COLORS ->' in ui
assert 'request("setModuleColors", it)' in ui and 'ModuleColorOptions.fromBundle(bundle)' in ui
assert 'CapsuleSwitch.moduleTrackColor = switchTrack' in ui and 'onColor = switchTrack' in ui
assert 'TimeOptionsForm.showColorPicker' in form and 'EditText(activity)' in form and 'useModuleTrackColor = false' in form
assert 'moduleTrackColor ?: onColor' in switch
assert '满额导入新主题时自动移除最早导入的未使用主题' in ui
print('PASS manual picker/HEX, confirmed UI colors, independent module switch track and FIFO text source boundaries')
