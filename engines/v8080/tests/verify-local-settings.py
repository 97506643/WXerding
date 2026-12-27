#!/usr/bin/env python3
"""Compile the REAL HostSettingsStore, FeatureOptions and GameEmojiRules on JVM.

Android Context/Bundle/SharedPreferences are substitutes (including optimistic
commit-failure caches). This is NOT Android disk, device, LSPosed or UI testing.
No Gradle, network or phone required. --cache points at an existing modules cache.
"""
from pathlib import Path
import argparse
import re
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--cache', required=True, type=Path)
parser.add_argument('--json-jar', type=Path, default=Path('/root/workspace/blackearstud-build-env/payment-test/json-20250517.jar'))
args = parser.parse_args()
if not args.json_jar.is_file():
    raise RuntimeError('A real org.json runtime JAR is required; Android SDK stubs are not tests')
root = Path(__file__).resolve().parents[1]
work = Path(tempfile.mkdtemp(prefix='blackearstud-local-settings-'))
src, classes = work / 'src', work / 'classes'
classes.mkdir()


def put(name, content):
    path = src / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content)
    return path


def artifact(group, name, version):
    matches = list((args.cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    if len(matches) != 1:
        raise RuntimeError(f'Expected one cached artifact: {name} {version}')
    return str(matches[0])


stubs = {
'android/content/SharedPreferences.java': '''package android.content; import java.util.*;
public interface SharedPreferences {
 Map<String,?> getAll(); boolean contains(String k);
 boolean getBoolean(String k,boolean d); String getString(String k,String d);
 int getInt(String k,int d); long getLong(String k,long d); float getFloat(String k,float d);
 Set<String> getStringSet(String k,Set<String> d); Editor edit();
 void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);
 void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);
 interface OnSharedPreferenceChangeListener {void onSharedPreferenceChanged(SharedPreferences p,String k);}
 interface Editor {Editor putBoolean(String k,boolean v);Editor putInt(String k,int v);
 Editor putLong(String k,long v);Editor putFloat(String k,float v);Editor putString(String k,String v);
 Editor putStringSet(String k,Set<String> v);Editor remove(String k);Editor clear();boolean commit();void apply();}
}''',
'android/content/Context.java': '''package android.content;
public class Context {
 public static final int MODE_PRIVATE=0; public final FakePreferences prefs;
 public boolean failOpen; public String name; public int mode=-1;
 public Context(){this(new FakePreferences());} public Context(FakePreferences p){prefs=p;}
 public SharedPreferences getSharedPreferences(String n,int m){
  name=n;mode=m;if(failOpen)throw new IllegalStateException("private-sensitive-open");return prefs;}
}''',
'android/content/FakePreferences.java': '''package android.content; import java.util.*;
public class FakePreferences implements SharedPreferences {
 public final Map<String,Object> memory=new HashMap<>(), disk=new HashMap<>();
 public boolean fail, throwAll, throwCommit; public int writes, reads, registrations, clears, removes;
 public void seed(String k,Object v){memory.put(k,v);disk.put(k,v);}
 public FakePreferences restart(){FakePreferences p=new FakePreferences();p.memory.putAll(disk);p.disk.putAll(disk);return p;}
 public Map<String,?> getAll(){reads++;if(throwAll)throw new IllegalStateException("private-sensitive-read");return new HashMap<>(memory);}
 public boolean contains(String k){return memory.containsKey(k);}
 public boolean getBoolean(String k,boolean d){return memory.containsKey(k)?(Boolean)memory.get(k):d;}
 public int getInt(String k,int d){return memory.containsKey(k)?(Integer)memory.get(k):d;}
 public long getLong(String k,long d){return memory.containsKey(k)?(Long)memory.get(k):d;}
 public float getFloat(String k,float d){return memory.containsKey(k)?(Float)memory.get(k):d;}
 public String getString(String k,String d){return memory.containsKey(k)?(String)memory.get(k):d;}
 @SuppressWarnings("unchecked") public Set<String> getStringSet(String k,Set<String> d){return memory.containsKey(k)?(Set<String>)memory.get(k):d;}
 public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){registrations++;}
 public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){}
 public Editor edit(){return new Editor(){Map<String,Object> updates=new HashMap<>();Set<String> deleted=new HashSet<>();boolean clear;
 public Editor putBoolean(String k,boolean v){updates.put(k,v);return this;}
 public Editor putInt(String k,int v){updates.put(k,v);return this;}
 public Editor putLong(String k,long v){updates.put(k,v);return this;}
 public Editor putFloat(String k,float v){updates.put(k,v);return this;}
 public Editor putString(String k,String v){updates.put(k,v);return this;}
 public Editor putStringSet(String k,Set<String> v){updates.put(k,v);return this;}
 public Editor remove(String k){deleted.add(k);removes++;return this;}
 public Editor clear(){clear=true;clears++;return this;}
 public void apply(){throw new AssertionError("Only commit allowed");}
 public boolean commit(){writes++;if(clear)memory.clear();for(String k:deleted)memory.remove(k);memory.putAll(updates);
  if(throwCommit)throw new IllegalStateException("private-sensitive-commit");if(fail)return false;
  disk.clear();disk.putAll(memory);return true;}
 };}
}''',
'android/text/TextUtils.java': '''package android.text; public final class TextUtils {
 public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}
}''',
'android/os/Bundle.java': '''package android.os; import java.util.*; public class Bundle {
 private final Map<String,Object> m=new HashMap<>();
 public boolean isEmpty(){return m.isEmpty();} public Set<String> keySet(){return m.keySet();}
 public boolean containsKey(String k){return m.containsKey(k);} public void remove(String k){m.remove(k);}
 public Object get(String k){return m.get(k);} public void putBoolean(String k,boolean v){m.put(k,v);}
 public void putFloat(String k,float v){m.put(k,v);} public float getFloat(String k){return (Float)m.get(k);}
 public void putDouble(String k,double v){m.put(k,v);} public void putString(String k,String v){m.put(k,v);}
 public void putInt(String k,int v){m.put(k,v);} public void putLong(String k,long v){m.put(k,v);}
 public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}
 public int getInt(String k){return (Integer)m.get(k);}public long getLong(String k){return (Long)m.get(k);}
 public String getString(String k){return (String)m.get(k);}
}'''
}
for name, text in stubs.items():
    put(name, text)
java_rules = root / 'app/src/main/java/com/luckycry/blackearstud/core/GameEmojiRules.java'
payment_dir = root / 'app/src/main/java/com/luckycry/blackearstud/payment'
payment_java = [payment_dir / n for n in ['XmlValueReader.java', 'RedPacketParser.java']]
subprocess.run(['javac', '-d', str(classes)] + [str(src / p) for p in stubs] + [str(java_rules)] + [str(p) for p in payment_java], check=True)
# Only constants are substituted; no store, validation, rules or FeatureOptions behavior is mocked.
settings = root / 'app/src/main/java/com/luckycry/blackearstud/config/BlackEarStudSettings.kt'
constants = re.findall(r'^    const val .+$', settings.read_text(), re.M)
mock = put('com/luckycry/blackearstud/config/BlackEarStudSettings.kt',
           'package com.luckycry.blackearstud.config\nobject BlackEarStudSettings {\n' + '\n'.join(constants) + '\n}\n')
test = put('LocalSettingsTest.kt', r'''import android.content.Context
import android.content.FakePreferences
import android.content.SharedPreferences
import android.os.Bundle
import com.luckycry.blackearstud.config.HostSettingsStore
import com.luckycry.blackearstud.config.FeatureOptions as F
import com.luckycry.blackearstud.config.MemberTitleOptions as M
import com.luckycry.blackearstud.config.MomentsOptions as O
import com.luckycry.blackearstud.config.RecallStyleOptions as R
import com.luckycry.blackearstud.config.BlackEarStudSettings as S
import com.luckycry.blackearstud.config.ModuleTheme as T
import com.luckycry.blackearstud.config.ChatQuickActionOptions
import java.util.Collections
private var checks=0
private fun case(ok:Boolean){check(ok){"Case $checks"};checks++}
private fun denied(block:()->Unit){try{block();error("Expected IllegalArgumentException")}catch(e:IllegalArgumentException){
 case(!e.toString().contains("SENSITIVE")&&!e.toString().contains("private-sensitive"))}}
private fun data(vararg pairs:Pair<String,Any?>)=Bundle().apply {for((k,v)in pairs)when(v){
 is String->putString(k,v);is Int->putInt(k,v);is Long->putLong(k,v);is Float->putFloat(k,v);
 is Double->putDouble(k,v);is Boolean->putBoolean(k,v);null->putString(k,null);else->error("fixture")}}
private fun bit(store:HostSettingsStore,key:String,value:Boolean)=store.call("setBoolean",extras=data("key" to key,"value" to value))
private fun snap(store:HostSettingsStore)=store.call("getSnapshot")
private fun paymentCases(){
 val schema=com.luckycry.blackearstud.payment.PaymentPreferenceSchema
 val raw=FakePreferences();val store=HostSettingsStore(Context(raw))
 fun save(feature:String,vararg patch:Pair<String,Any?>)=store.call("setPaymentOptions",feature,data(*patch))
 case(schema.featureIds.size==5 && raw.writes==0)
 for(feature in schema.featureIds){
  val defaults=schema.defaults(feature)
  for((key,value)in defaults){
   val before=store.preferences.all.toMap()
   raw.fail=true;case(!save(feature,key to value).getBoolean("ok"));case(store.preferences.all==before)
   raw.fail=false;case(save(feature,key to value).getBoolean("ok"));case(store.preferences.all[key]==value)
  }
 }
 val bindingsKey=com.luckycry.blackearstud.payment.RedPacketRuleConfig.KEY_BINDINGS
 val blocked="""[{"id":"group-a","targetId":"example@chatroom","label":"Example","enabled":false,"templateId":"","customRules":false}]"""
 val blockedSaved=store.call("blockPaymentGroup",extras=data("expected" to "","bindings" to blocked))
 case(blockedSaved.getBoolean("ok")&&store.preferences.getString(bindingsKey,"")==blocked)
 val afterCas=raw.writes
 denied{store.call("blockPaymentGroup",extras=data("expected" to "","bindings" to "[]"))}
 case(raw.writes==afterCas&&store.preferences.getString(bindingsKey,"")==blocked)
 raw.fail=true
 case(!store.call("blockPaymentGroup",extras=data("expected" to blocked,"bindings" to "[]")).getBoolean("ok"))
 case(store.preferences.getString(bindingsKey,"")==blocked)
 raw.fail=false
 case(store.call("blockPaymentGroup",extras=data("expected" to blocked,"bindings" to "[]")).getBoolean("ok"))
 val enabled="hb_auto_enable"
 case(save(schema.RED_PACKET,enabled to true).getBoolean("ok"))
 val good=store.preferences.all.toMap();val writes=raw.writes
 denied{save(schema.RED_PACKET,"unknown" to true)}
 denied{save(schema.RED_PACKET,"hb_auto_enable" to "SENSITIVE")}
 denied{save(schema.RED_PACKET,"transfer_auto_enable" to true)}
 denied{store.call("setPaymentOptions","unknown",data(enabled to true))}
 denied{store.call("setPaymentOptions",schema.RED_PACKET,data())}
 case(raw.writes==writes && store.preferences.all==good)
 case(HostSettingsStore(Context(raw.restart())).preferences.getBoolean(enabled,false))
 case(save(schema.RED_PACKET,"hb_auto_delay_random_max" to 10,"hb_auto_delay_random_min" to 5).getBoolean("ok"))
 denied{save(schema.RED_PACKET,"hb_auto_delay_random_min" to 11)}
 val polluted=FakePreferences().apply{seed(enabled,true);seed("hb_grab_mode",99);seed(F.KEY_PROFILE_ID,true)}
 val repaired=HostSettingsStore(Context(polluted))
 case(!repaired.preferences.getBoolean(enabled,false)&&repaired.preferences.getBoolean(F.KEY_PROFILE_ID,false))
 // Actual serialized optimistic save path; no Android or account calls in this fixture.
 val tokens=com.luckycry.blackearstud.payment.PaymentSettingsSnapshot
 val cr=FakePreferences();val cs=HostSettingsStore(Context(cr))
 fun token(feature:String)=tokens.fingerprint(feature,cs.preferences.all)
 fun compared(feature:String,expected:String,vararg patch:Pair<String,Any?>)=cs.call("setPaymentOptionsIfUnchanged",feature,
     data(tokens.EXPECTED_KEY to expected,*patch))
 val emptyToken=token(schema.RED_PACKET)
 case(compared(schema.RED_PACKET,emptyToken,enabled to true).getBoolean("ok"))
 val oldWrites=cr.writes
 denied{compared(schema.RED_PACKET,emptyToken,enabled to false)}
 case(cr.writes==oldWrites && cs.preferences.getBoolean(enabled,false))
 val latest=token(schema.RED_PACKET)
 case(cs.call("setPaymentOptions",schema.GIFT,data("gift_auto_enable" to false)).getBoolean("ok"))
 case(token(schema.RED_PACKET)==latest)
 cr.fail=true;case(!compared(schema.RED_PACKET,latest,enabled to false).getBoolean("ok"))
 case(token(schema.RED_PACKET)==latest && cs.preferences.getBoolean(enabled,false))
 cr.fail=false;case(compared(schema.RED_PACKET,latest,enabled to false).getBoolean("ok"))
 val beforeConflict=token(schema.RED_PACKET)
 case(cs.call("blockPaymentGroup",extras=data("expected" to "","bindings" to blocked)).getBoolean("ok"))
 val afterGroup=cr.writes
 denied{compared(schema.RED_PACKET,beforeConflict,bindingsKey to "[]")}
 case(cr.writes==afterGroup && cs.preferences.getString(bindingsKey,"")==blocked)
 denied{compared(schema.RED_PACKET,"bad-token",enabled to true)}
 denied{cs.call("setPaymentOptionsIfUnchanged",schema.RED_PACKET,data(enabled to true))}
 denied{cs.call("setPaymentOptionsIfUnchanged",schema.RED_PACKET,data(tokens.EXPECTED_KEY to token(schema.RED_PACKET)))}
 val noWrites=cr.writes
 val refused=cs.call("setPaymentOptionsIfUnchanged",schema.RED_PACKET,
     data(tokens.EXPECTED_KEY to token(schema.RED_PACKET),enabled to true),stillCurrent={false})
 case(!refused.getBoolean("ok")&&refused.getString("errorCode")=="LOCAL_CONTEXT_CHANGED"&&cr.writes==noWrites)
 var guards=0
 val expired=cs.call("setPaymentOptionsIfUnchanged",schema.RED_PACKET,
     data(tokens.EXPECTED_KEY to token(schema.RED_PACKET),enabled to true),stillCurrent={++guards==1})
 case(!expired.getBoolean("ok")&&guards==2&&cr.writes==noWrites)
 case(!cs.call("setPaymentOptionsIfUnchanged",schema.RED_PACKET,
     data(tokens.EXPECTED_KEY to token(schema.RED_PACKET),enabled to true),stillCurrent={error("private-sensitive-context")}).getBoolean("ok"))
 case(cr.writes==noWrites && !cs.preferences.getBoolean(enabled,false))
 // Defaults participate in merged validation even if omitted from physical storage.
 denied{cs.call("setPaymentOptions",schema.TRANSFER,data("transfer_delay_random_min" to 4000L))}
}
private fun themeCases(){
 fun save(store:HostSettingsStore,id:String)=store.call("setModuleTheme",extras=data("value" to id))
 fun value(store:HostSettingsStore)=snap(store).getString(T.KEY)
 case(T.KEY=="module_theme_id"&&T.DEFAULT=="blue"&&T.KEY !in F.booleanKeys)
 case(T.options.map{it.id}==listOf("blue","purple","green","orange")&&T.options.map{it.id}.toSet().size==4)
 case(T.options.map{it.label}.toSet().size==4&&T.options.all{it.label.isNotBlank()})
 case(T.option("invalid")==T.option(T.DEFAULT)&&!T.isValid("invalid")&&T.options.all{T.isValid(it.id)})
 val blank=FakePreferences();val defaults=HostSettingsStore(Context(blank))
 case(value(defaults)==T.DEFAULT&&blank.writes==0&&blank.disk.isEmpty()&&defaults.preferences.all.isEmpty())
 case(!defaults.preferences.contains(T.KEY)&&defaults.preferences.getString(T.KEY,T.DEFAULT)==T.DEFAULT)
 repeat(3){snap(defaults)}
 case(blank.writes==0&&blank.disk.isEmpty())
 for(option in T.options){
  val raw=FakePreferences();val store=HostSettingsStore(Context(raw));val events=mutableListOf<String>()
  val listener=SharedPreferences.OnSharedPreferenceChangeListener{prefs,key->
   case(prefs===store.preferences&&key==T.KEY&&prefs.getString(key,null)==option.id)
   case(value(store)==option.id) // Confirmed snapshot is queryable outside the transaction lock.
   events.add(key)
  }
  store.preferences.registerOnSharedPreferenceChangeListener(listener)
  val result=save(store,option.id)
  case(result.getBoolean("ok")&&result.getString(T.KEY)==option.id&&value(store)==option.id)
  case(store.preferences.all==mapOf(T.KEY to option.id)&&raw.disk[T.KEY]==option.id)
  case(events==listOf(T.KEY)&&raw.writes==1&&raw.registrations==0)
  case(HostSettingsStore(Context(raw.restart())).let{value(it)==option.id&&it.preferences.getString(T.KEY,null)==option.id})
  val facadeCopy=store.preferences.all;facadeCopy.clear()
  case(value(store)==option.id&&raw.disk[T.KEY]==option.id)
  save(store,option.id)
  case(events==listOf(T.KEY)) // An idempotent successful save has no changed-key notification.
  store.preferences.unregisterOnSharedPreferenceChangeListener(listener)
  save(store,if(option.id=="blue")"purple" else "blue")
  case(events==listOf(T.KEY))
 }
 // Each WeChat profile/clone uses its own supplied Context and dedicated file.
 val profileRaws=T.options.map{FakePreferences()};val profiles=profileRaws.map{HostSettingsStore(Context(it))}
 for((index,store)in profiles.withIndex())save(store,T.options[index].id)
 for((index,store)in profiles.withIndex()){
  case(value(store)==T.options[index].id&&value(HostSettingsStore(Context(profileRaws[index].restart())))==T.options[index].id)
  case(profileRaws[index].disk==mapOf(T.KEY to T.options[index].id))
 }
 case(value(HostSettingsStore(Context()))==T.DEFAULT)
 val raw=FakePreferences();val store=HostSettingsStore(Context(raw));save(store,"blue")
 val events=mutableListOf<String>()
 val listener=SharedPreferences.OnSharedPreferenceChangeListener{prefs,key->
  if(key==T.KEY){case(prefs===store.preferences&&prefs.getString(key,null)==value(store));events.add(checkNotNull(prefs.getString(key,null)))}
 }
 store.preferences.registerOnSharedPreferenceChangeListener(listener)
 val original=store.preferences.all.toMap();val beforeBad=raw.writes
 for(wrong in listOf<Any?>(null,true,false,1,1L,1f,1.0,"","Blue","BLUE","purple "," blue","red","SENSITIVE","green\u0000")){
  denied{store.call("setModuleTheme",extras=data("value" to wrong))}
  case(raw.writes==beforeBad&&store.preferences.all==original&&events.isEmpty())
 }
 denied{store.call("setModuleTheme")};denied{store.call("setModuleTheme",extras=Bundle())}
 denied{store.call("setModuleTheme",arg="SENSITIVE",extras=data("value" to "purple"))}
 denied{store.call("setModuleTheme",extras=data(T.KEY to "purple"))}
 denied{store.call("setModuleTheme",extras=data("value" to "purple","extra" to true))}
 denied{store.call("setModuleTheme",extras=data("value" to "purple",F.KEY_ANTI_RECALL to false))}
 denied{store.call("setBoolean",extras=data("key" to T.KEY,"value" to true))}
 case(raw.writes==beforeBad&&raw.disk[T.KEY]=="blue"&&events.isEmpty())
 raw.fail=true
 val failed=save(store,"purple")
 case(!failed.getBoolean("ok")&&failed.getString("errorCode")=="LOCAL_COMMIT_FAILED"&&failed.getString(T.KEY)=="blue")
 case(raw.getString(T.KEY,null)=="purple"&&raw.disk[T.KEY]=="blue") // Deliberately model optimistic Android cache.
 case(store.preferences.getString(T.KEY,null)=="blue"&&value(store)=="blue"&&store.preferences.all==original&&events.isEmpty())
 raw.fail=false
 bit(store,F.KEY_MESSAGE_TIME,true)
 case(raw.getString(T.KEY,null)=="blue"&&raw.disk[T.KEY]=="blue"&&value(HostSettingsStore(Context(raw.restart())))=="blue")
 case(events.isEmpty())
 raw.throwCommit=true;val thrown=save(store,"orange")
 case(!thrown.getBoolean("ok")&&thrown.getString(T.KEY)=="blue"&&value(store)=="blue"&&events.isEmpty())
 raw.throwCommit=false;val success=save(store,"green")
 case(success.getBoolean("ok")&&success.getString(T.KEY)=="green"&&events==listOf("green"))
 case(value(HostSettingsStore(Context(raw.restart())))=="green")
 store.preferences.unregisterOnSharedPreferenceChangeListener(listener)
 // A first failed theme save must not become durable through a different later operation.
 val initialRaw=FakePreferences().apply{fail=true};val initial=HostSettingsStore(Context(initialRaw))
 case(!save(initial,"purple").getBoolean("ok")&&value(initial)==T.DEFAULT&&!initial.preferences.contains(T.KEY))
 case(initialRaw.memory[T.KEY]=="purple"&&!initialRaw.disk.containsKey(T.KEY))
 initialRaw.fail=false;bit(initial,F.KEY_ROUND_AVATAR,true)
 case(!initialRaw.memory.containsKey(T.KEY)&&!initialRaw.disk.containsKey(T.KEY)&&value(HostSettingsStore(Context(initialRaw.restart())))==T.DEFAULT)
 // All existing transaction groups preserve this one independent theme key.
 val operations=listOf(
  "setBoolean" to data("key" to F.KEY_ANTI_RECALL,"value" to true),
  "setDiceResult" to data("value" to 4),"setRpsResult" to data("value" to 2),"setGameMode" to data("value" to "manual"),
  "setSequences" to data("dice" to "61","rps" to "23"),
  "setTimeOptions" to Bundle().also(F(timeSize=13f)::writeTimeOptionsTo),
  "setMemberTitleOptions" to Bundle().also(M(textSize=12f)::writeTo),
  "setMomentsOptions" to Bundle().also(O(fakeAutoCount=19)::writeTo),
  "setMomentsNotifyOptions" to Bundle().also(O(notifyTitle="short")::writeTo).apply{keySet().toList().filter{it !in O.notifyKeys}.forEach(::remove)},
  "setRecallStyle" to Bundle().also(R(14f,"#123456","#ABCDEF")::writeTo))
 for((method,payload)in operations){
  val result=store.call(method,extras=payload)
  case(result.getBoolean("ok")&&result.getString(T.KEY)=="green"&&raw.disk[T.KEY]=="green")
 }
 case(store.call("resetMomentsFakeOptions").getString(T.KEY)=="green")
 val settingsBeforeTheme=store.preferences.all.filterKeys{it!=T.KEY}.toMap()
 case(save(store,"orange").getBoolean("ok")&&store.preferences.all.filterKeys{it!=T.KEY}==settingsBeforeTheme)
 case(value(HostSettingsStore(Context(raw.restart())))=="orange")
 // Optional legacy seed is read-only, missing-only and independently sanitized.
 val legacy=FakePreferences().apply{seed(T.KEY,"purple");seed(F.KEY_MESSAGE_TIME,true)}
 val seededRaw=FakePreferences();val seeded=HostSettingsStore(Context(seededRaw),legacy)
 case(value(seeded)=="purple"&&seeded.preferences.getBoolean(F.KEY_MESSAGE_TIME,false)&&seededRaw.writes==1)
 case(legacy.writes==0&&legacy.clears==0&&legacy.removes==0)
 val legacyReads=legacy.reads;HostSettingsStore(Context(seededRaw.restart()),legacy)
 case(legacy.reads==legacyReads)
 for(local in listOf<Any>("blue","orange",7,true,"invalid")){
  val occupied=FakePreferences().apply{seed(T.KEY,local);seed(F.KEY_ANTI_RECALL,true)}
  val migrated=HostSettingsStore(Context(occupied),legacy)
  val expected=(local as? String)?.takeIf(T::isValid)?:T.DEFAULT
  case(value(migrated)==expected&&migrated.preferences.getBoolean(F.KEY_ANTI_RECALL,false)&&migrated.preferences.getBoolean(F.KEY_MESSAGE_TIME,false))
  case(occupied.disk[T.KEY]==local) // Occupied malformed key is not replaced from legacy.
 }
 val lateRaw=FakePreferences();save(HostSettingsStore(Context(lateRaw)),"green")
 case(value(HostSettingsStore(Context(lateRaw.restart()),legacy))=="green")
 for(invalid in listOf<Any>(5,5L,5f,true,"invalid","purple ")){
  val badLegacy=FakePreferences().apply{seed(T.KEY,invalid);seed(F.KEY_MESSAGE_TIME,true)}
  val seededBad=HostSettingsStore(Context(),badLegacy)
  case(value(seededBad)==T.DEFAULT&&!seededBad.preferences.contains(T.KEY)&&seededBad.preferences.getBoolean(F.KEY_MESSAGE_TIME,false))
  case(badLegacy.writes==0)
  val malformed=FakePreferences().apply{seed(T.KEY,invalid);seed(F.KEY_ANTI_RECALL,true);seed(S.KEY_DICE_RESULT,5)}
  val sanitized=HostSettingsStore(Context(malformed))
  case(value(sanitized)==T.DEFAULT&&!sanitized.preferences.contains(T.KEY)&&sanitized.preferences.getBoolean(F.KEY_ANTI_RECALL,false)&&snap(sanitized).getInt("diceResult")==5)
  case(malformed.writes==0&&malformed.disk[T.KEY]==invalid)
 }
 val failedSeedRaw=FakePreferences().apply{fail=true};val failedSeed=HostSettingsStore(Context(failedSeedRaw),legacy)
 case(value(failedSeed)==T.DEFAULT&&!failedSeed.preferences.contains(T.KEY)&&failedSeedRaw.memory[T.KEY]=="purple"&&failedSeedRaw.disk.isEmpty())
 failedSeedRaw.fail=false
 case(value(failedSeed)=="purple"&&value(HostSettingsStore(Context(failedSeedRaw.restart())))=="purple"&&legacy.writes==0)
 // Palette math only: ensure opaque valid colors and readable accent/selection pairs.
 fun luminance(hex:String):Double{
  val rgb=hex.removePrefix("#").toInt(16)
  fun channel(shift:Int):Double{val s=((rgb shr shift) and 255)/255.0;return if(s<=0.04045)s/12.92 else Math.pow((s+0.055)/1.055,2.4)}
  return 0.2126*channel(16)+0.7152*channel(8)+0.0722*channel(0)
 }
 fun contrast(a:String,b:String):Double{val x=luminance(a);val y=luminance(b);return (maxOf(x,y)+0.05)/(minOf(x,y)+0.05)}
 for(option in T.options){
  val colors=listOf(option.lightAccent,option.darkAccent,option.lightSelected,option.darkSelected)
  case(colors.all{it.matches(Regex("#[0-9A-Fa-f]{6}"))})
  case(option.lightAccent!=option.darkAccent&&option.lightSelected!=option.darkSelected)
  case(contrast(option.lightAccent,"#FFFFFF")>=3.0&&contrast(option.lightAccent,option.lightSelected)>=3.0)
  case(contrast(option.darkAccent,"#191A1C")>=4.5&&contrast(option.darkAccent,option.darkSelected)>=3.0)
 }
 case(T.options.map{it.lightAccent}.toSet().size==4&&T.options.map{it.darkAccent}.toSet().size==4)
}
fun main(){
 val c=Context();val p=HostSettingsStore(c);val defaults=snap(p)
 case(c.name=="blackearstud.host.settings.v1"&&c.mode==Context.MODE_PRIVATE)
 case(defaults.getBoolean("ok")&&defaults.getBoolean("serviceReady")&&!defaults.getBoolean("saving"))
 case(defaults.getString("errorCode")=="")
 case(!defaults.getBoolean("unfoldLongText")&&!defaults.getBoolean("gameEmojiEnabled"))
 case(defaults.getInt("diceResult")==1&&defaults.getInt("rpsResult")==1)
 case(defaults.getString("gameMode")=="fixed"&&defaults.getString("diceSequence")=="123456"&&defaults.getString("rpsSequence")=="123")
 case(defaults.getLong("sequenceRevision")==0L&&F.fromBundle(defaults)==F())
 case(c.prefs.writes==0&&p.preferences.all.isEmpty()) // Do NOT persist enabled defaults or a seed marker.
 case(F.KEY_PROFILE_ID in F.booleanKeys&&F.KEY_PROFILE_ID=="profile_id_enabled"&&!defaults.getBoolean(F.KEY_PROFILE_ID))
 val profileRaw=FakePreferences();val profileStore=HostSettingsStore(Context(profileRaw))
 case(bit(profileStore,F.KEY_PROFILE_ID,true).getBoolean(F.KEY_PROFILE_ID))
 case(F.booleanKeys.filter{it!=F.KEY_PROFILE_ID}.none{profileStore.preferences.getBoolean(it,false)})
 case(HostSettingsStore(Context(profileRaw.restart())).preferences.getBoolean(F.KEY_PROFILE_ID,false))
 denied{profileStore.call("setBoolean",extras=data("key" to F.KEY_PROFILE_ID,"value" to "SENSITIVE"))}
 profileRaw.fail=true
 case(!bit(profileStore,F.KEY_PROFILE_ID,false).getBoolean("ok")&&profileStore.preferences.getBoolean(F.KEY_PROFILE_ID,false))
 profileRaw.fail=false
 case(!bit(profileStore,F.KEY_PROFILE_ID,false).getBoolean(F.KEY_PROFILE_ID))
 case(!HostSettingsStore(Context(profileRaw.restart())).preferences.getBoolean(F.KEY_PROFILE_ID,true))
 case(F.KEY_GROUP_MONITOR=="group_member_monitor_enabled"&&!defaults.getBoolean(F.KEY_GROUP_MONITOR))
 val monitorRaw=FakePreferences();val monitorStore=HostSettingsStore(Context(monitorRaw))
 case(bit(monitorStore,F.KEY_GROUP_MONITOR,true).getBoolean(F.KEY_GROUP_MONITOR))
 case(F.booleanKeys.filter{it!=F.KEY_GROUP_MONITOR}.none{monitorStore.preferences.getBoolean(it,false)})
 case(HostSettingsStore(Context(monitorRaw.restart())).preferences.getBoolean(F.KEY_GROUP_MONITOR,false))
 for(wrong in listOf<Any>("SENSITIVE",1,1L,1f))
  denied{monitorStore.call("setBoolean",extras=data("key" to F.KEY_GROUP_MONITOR,"value" to wrong))}
 monitorRaw.fail=true
 val monitorFailed=bit(monitorStore,F.KEY_GROUP_MONITOR,false)
 case(!monitorFailed.getBoolean("ok")&&monitorFailed.getBoolean(F.KEY_GROUP_MONITOR))
 case(!monitorRaw.getBoolean(F.KEY_GROUP_MONITOR,true)&&monitorStore.preferences.getBoolean(F.KEY_GROUP_MONITOR,false))
 monitorRaw.fail=false
 case(!bit(monitorStore,F.KEY_GROUP_MONITOR,false).getBoolean(F.KEY_GROUP_MONITOR))
 case(!HostSettingsStore(Context(monitorRaw.restart())).preferences.getBoolean(F.KEY_GROUP_MONITOR,true))
 case(F.KEY_DISABLE_PAT=="disable_pat_enabled"&&!defaults.getBoolean(F.KEY_DISABLE_PAT))
 val patRaw=FakePreferences();val patStore=HostSettingsStore(Context(patRaw))
 case(bit(patStore,F.KEY_DISABLE_PAT,true).getBoolean(F.KEY_DISABLE_PAT))
 case(F.booleanKeys.filter{it!=F.KEY_DISABLE_PAT}.none{patStore.preferences.getBoolean(it,false)})
 case(HostSettingsStore(Context(patRaw.restart())).preferences.getBoolean(F.KEY_DISABLE_PAT,false))
 for(wrong in listOf<Any>("SENSITIVE",1,1L,1f))
  denied{patStore.call("setBoolean",extras=data("key" to F.KEY_DISABLE_PAT,"value" to wrong))}
 patRaw.fail=true
 val patFailed=bit(patStore,F.KEY_DISABLE_PAT,false)
 case(!patFailed.getBoolean("ok")&&patFailed.getBoolean(F.KEY_DISABLE_PAT))
 case(!patRaw.getBoolean(F.KEY_DISABLE_PAT,true)&&patStore.preferences.getBoolean(F.KEY_DISABLE_PAT,false))
 patRaw.fail=false
 case(!bit(patStore,F.KEY_DISABLE_PAT,false).getBoolean(F.KEY_DISABLE_PAT))
 case(!HostSettingsStore(Context(patRaw.restart())).preferences.getBoolean(F.KEY_DISABLE_PAT,true))
 case(!snap(HostSettingsStore(Context())).getBoolean(F.KEY_DISABLE_PAT)) // No process-global singleton leakage.
 case(F.KEY_INVITE_DETAILS=="group_invite_details_enabled"&&!defaults.getBoolean(F.KEY_INVITE_DETAILS))
 val inviteRaw=FakePreferences();val inviteStore=HostSettingsStore(Context(inviteRaw))
 case(bit(inviteStore,F.KEY_INVITE_DETAILS,true).getBoolean(F.KEY_INVITE_DETAILS))
 case(F.booleanKeys.filter{it!=F.KEY_INVITE_DETAILS}.none{inviteStore.preferences.getBoolean(it,false)})
 case(HostSettingsStore(Context(inviteRaw.restart())).preferences.getBoolean(F.KEY_INVITE_DETAILS,false))
 for(wrong in listOf<Any>("SENSITIVE",1,1L,1f))
  denied{inviteStore.call("setBoolean",extras=data("key" to F.KEY_INVITE_DETAILS,"value" to wrong))}
 inviteRaw.fail=true
 val inviteFailed=bit(inviteStore,F.KEY_INVITE_DETAILS,false)
 case(!inviteFailed.getBoolean("ok")&&inviteFailed.getBoolean(F.KEY_INVITE_DETAILS))
 case(!inviteRaw.getBoolean(F.KEY_INVITE_DETAILS,true)&&inviteStore.preferences.getBoolean(F.KEY_INVITE_DETAILS,false))
 inviteRaw.fail=false
 case(!bit(inviteStore,F.KEY_INVITE_DETAILS,false).getBoolean(F.KEY_INVITE_DETAILS))
 case(!HostSettingsStore(Context(inviteRaw.restart())).preferences.getBoolean(F.KEY_INVITE_DETAILS,true))
 case(F.KEY_MEMBER_TITLE=="group_member_title_enabled"&&!defaults.getBoolean(F.KEY_MEMBER_TITLE))
 val titleRaw=FakePreferences();val titleStore=HostSettingsStore(Context(titleRaw))
 case(bit(titleStore,F.KEY_MEMBER_TITLE,true).getBoolean(F.KEY_MEMBER_TITLE))
 case(F.booleanKeys.filter{it!=F.KEY_MEMBER_TITLE}.none{titleStore.preferences.getBoolean(it,false)})
 case(HostSettingsStore(Context(titleRaw.restart())).preferences.getBoolean(F.KEY_MEMBER_TITLE,false))
 for(wrong in listOf<Any>("SENSITIVE",1,1L,1f))
  denied{titleStore.call("setBoolean",extras=data("key" to F.KEY_MEMBER_TITLE,"value" to wrong))}
 titleRaw.fail=true
 case(!bit(titleStore,F.KEY_MEMBER_TITLE,false).getBoolean("ok")&&titleStore.preferences.getBoolean(F.KEY_MEMBER_TITLE,false))
 titleRaw.fail=false
 case(!bit(titleStore,F.KEY_MEMBER_TITLE,false).getBoolean(F.KEY_MEMBER_TITLE))
 case(!HostSettingsStore(Context(titleRaw.restart())).preferences.getBoolean(F.KEY_MEMBER_TITLE,true))
 val newMasters=listOf(F.KEY_MOMENTS_NOTIFY to "moments_post_notify_enabled",
  F.KEY_MOMENTS_RETENTION to "moments_anti_recall_enabled",F.KEY_MOMENTS_FAKE_LIKE to "moments_fake_like_enabled",
  F.KEY_MOMENTS_ADS to "moments_remove_ads_enabled",F.KEY_LOCAL_MESSAGE_EDIT to "local_message_edit_enabled",
  F.KEY_LOCAL_MESSAGE_TIME to "local_message_time_enabled",
  F.KEY_OPEN_DETAILS to "plus_open_details_enabled",F.KEY_ARTICLE_ADS to "article_ads_block_enabled",
  F.KEY_AUTO_VOICE_TEXT to "auto_voice_text_enabled",F.KEY_AUTO_ORIGINAL_IMAGE to "auto_original_image_enabled",
  F.KEY_NO_TYPING_STATUS to "no_typing_status_enabled")
 for((key,literal) in newMasters){
  case(key==literal&&key in F.booleanKeys&&!defaults.getBoolean(key))
  val raw=FakePreferences();val store=HostSettingsStore(Context(raw))
  case(bit(store,key,true).getBoolean(key))
  case(F.booleanKeys.filter{it!=key}.none{store.preferences.getBoolean(it,false)})
  case(HostSettingsStore(Context(raw.restart())).preferences.getBoolean(key,false))
  for(wrong in listOf<Any>("SENSITIVE",1,1L,1f)) denied{store.call("setBoolean",extras=data("key" to key,"value" to wrong))}
  raw.fail=true
  val failedMaster=bit(store,key,false)
  case(!failedMaster.getBoolean("ok")&&failedMaster.getBoolean(key)&&store.preferences.getBoolean(key,false))
  case(!raw.getBoolean(key,true)) // Fake raw memory is optimistic; runtime facade remains confirmed.
  raw.fail=false
  case(!bit(store,key,false).getBoolean(key))
  case(!HostSettingsStore(Context(raw.restart())).preferences.getBoolean(key,true))
  case(!HostSettingsStore(Context()).preferences.getBoolean(key,false))
 }
 for(key in F.booleanKeys){case(!p.preferences.getBoolean(key,false));case(bit(p,key,true).getBoolean(key))}
 case(bit(p,S.KEY_UNFOLD_LONG_TEXT,true).getBoolean("unfoldLongText"))
 case(bit(p,S.KEY_GAME_EMOJI_ENABLED,true).getBoolean("gameEmojiEnabled"))
 val reopened=HostSettingsStore(Context(c.prefs.restart()))
 for(key in F.booleanKeys)case(reopened.preferences.getBoolean(key,false))
 case(snap(reopened).getBoolean("unfoldLongText")&&snap(reopened).getBoolean("gameEmojiEnabled"))
 val style=F(timePattern="yyyy/MM/dd HH:mm:ss",timePosition="above_avatar",timeSize=12.5f,
  timeLightColor="#123456",timeDarkColor="#FFabcdef",timeLightBackground="#00112233",timeDarkBackground="#102030",
  marginLeft=-6,marginTop=12,marginRight=4,marginBottom=-1)
 fun payload()=Bundle().also(style::writeTimeOptionsTo)
 case(payload().keySet()==F.allowedTimeKeys&&payload().keySet().size==11)
 val styled=p.call("setTimeOptions",extras=payload())
 case(styled.getBoolean("ok"))
 val enabledStyle=Bundle().also(style::writeTimeOptionsTo).apply{F.booleanKeys.forEach{putBoolean(it,true)}}
 case(F.fromBundle(styled)==F.fromBundle(enabledStyle))
 for(key in F.booleanKeys)case(p.preferences.getBoolean(key,false))
 // Only cross-group isolation here; detailed 19-field title validation has its own suite.
 fun titlePayload()=Bundle().also(M(textSize=12f)::writeTo)
 val savedTitle=p.call("setMemberTitleOptions",extras=titlePayload())
 case(savedTitle.getBoolean("ok")&&F.booleanKeys.all{savedTitle.getBoolean(it)&&p.preferences.getBoolean(it,false)})
 case(M.fromBundle(savedTitle).textSize==12f)
 denied{p.call("setMemberTitleOptions",extras=titlePayload().apply{putString(M.KEY_TEXT_SIZE,"SENSITIVE")})}
 c.prefs.fail=true
 val failedTitle=p.call("setMemberTitleOptions",extras=Bundle().also(M(textSize=13f)::writeTo))
 case(!failedTitle.getBoolean("ok")&&M.fromBundle(failedTitle).textSize==12f&&F.booleanKeys.all{failedTitle.getBoolean(it)})
 c.prefs.fail=false
 bit(titleStore,F.KEY_MEMBER_TITLE,false)
 titleStore.call("setTimeOptions",extras=payload())
 titleStore.call("setMemberTitleOptions",extras=titlePayload())
 case(!titleStore.preferences.getBoolean(F.KEY_MEMBER_TITLE,true)&&!snap(titleStore).getBoolean(F.KEY_MEMBER_TITLE))
 // Minimal Moments 18-option cross-save: master bits must never be inferred or replaced by sub-options.
 val momentPayload=Bundle().also(O(fakeAutoCount=23)::writeTo)
 val savedMoments=p.call("setMomentsOptions",extras=momentPayload)
 case(savedMoments.getBoolean("ok")&&F.booleanKeys.all{savedMoments.getBoolean(it)&&p.preferences.getBoolean(it,false)})
 val isolated=HostSettingsStore(Context())
 newMasters.forEach{bit(isolated,it.first,false)}
 isolated.call("setTimeOptions",extras=payload())
 isolated.call("setMemberTitleOptions",extras=titlePayload())
 isolated.call("setMomentsOptions",extras=momentPayload)
 case(newMasters.all{!isolated.preferences.getBoolean(it.first,true)&&!snap(isolated).getBoolean(it.first)})
 // Scoped notify save and fake reset must never replace another page's confirmed draft or any master bit.
 val scoped=O(notifyTitle="before",retainComments=false,retainPostText="retained",fakeAutoCount=41,fakeRandomOrder=true)
 p.call("setMomentsOptions",extras=Bundle().also(scoped::writeTo))
 val notifyOnly=Bundle().also(scoped.copy(notifyTitle="after",notifySystem=false)::writeTo).apply{
  keySet().toList().filter{it !in O.notifyKeys}.forEach(::remove)
 }
 val notified=p.call("setMomentsNotifyOptions",extras=notifyOnly)
 val notifiedMap=O.fromBundle(notified).preferenceMap()
 case(notified.getBoolean("ok")&&O.allowedKeys.filter{it !in O.notifyKeys}.all{notifiedMap[it]==scoped.preferenceMap()[it]}&&
  O.fromBundle(notified).notifyTitle=="after"&&F.booleanKeys.all{notified.getBoolean(it)&&p.preferences.getBoolean(it,false)})
 val reset=p.call("resetMomentsFakeOptions")
 val resetMap=O.fromBundle(reset).preferenceMap()
 case(reset.getBoolean("ok")&&O.allowedKeys.filter{it !in O.fakeKeys}.all{resetMap[it]==notifiedMap[it]}&&
  O.fakeKeys.all{resetMap[it]==O().preferenceMap()[it]}&&F.booleanKeys.all{reset.getBoolean(it)&&p.preferences.getBoolean(it,false)})
 val beforeInvalid=c.prefs.writes
 denied{p.call("getSnapshot","SENSITIVE")};denied{p.call("getSnapshot",extras=data("x" to true))}
 denied{p.call("SENSITIVE-operation")};denied{p.call("setBoolean",extras=data("key" to "SENSITIVE","value" to true))}
 denied{p.call("setBoolean",extras=data("key" to S.KEY_UNFOLD_LONG_TEXT,"value" to "SENSITIVE"))}
 denied{p.call("setBoolean",extras=data("key" to S.KEY_UNFOLD_LONG_TEXT,"value" to 1))}
 for(method in listOf("setDiceResult","setRpsResult")){
  for(v in listOf<Any>("SENSITIVE",1L,1f,1.0,true,0,-1,7))denied{p.call(method,extras=data("value" to v))}
  denied{p.call(method,"SENSITIVE",data("value" to 1))};denied{p.call(method,extras=data("value" to 1,"x" to 1))}
  denied{p.call(method,extras=Bundle())};denied{p.call(method,extras=data("value" to null))}
 }
 denied{p.call("setRpsResult",extras=data("value" to 4))}
 denied{p.call("setGameMode",extras=data("value" to "SENSITIVE"))}
 denied{p.call("setGameMode",extras=data("value" to 1))}
 for((d,r)in listOf("" to "1","7" to "1","1" to "4","1 " to "1","１" to "1","1" to ""))
  denied{p.call("setSequences",extras=data("dice" to d,"rps" to r))}
 denied{p.call("setSequences",extras=data("dice" to 1,"rps" to "1"))}
 denied{p.call("setSequences",extras=data("dice" to "1","rps" to "1","x" to 1))}
 for(key in F.allowedTimeKeys)denied{p.call("setTimeOptions",extras=payload().apply{remove(key)})}
 for(key in F.booleanKeys)denied{p.call("setTimeOptions",extras=payload().apply{putBoolean(key,false)})}
 denied{p.call("setTimeOptions",extras=payload().apply{putString("SENSITIVE","SENSITIVE")})}
 denied{p.call("setTimeOptions","SENSITIVE",payload())};denied{p.call("setTimeOptions")}
 for(v in listOf(Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,7.9f,16.1f))
  denied{p.call("setTimeOptions",extras=payload().apply{putFloat(F.KEY_TIME_SIZE,v)})}
 for(key in F.timeMarginKeys){
  for(v in listOf(-7,13,-1000,1000,Int.MIN_VALUE,Int.MAX_VALUE)){
    val marginRaw=FakePreferences();val marginStore=HostSettingsStore(Context(marginRaw))
    val response=marginStore.call("setTimeOptions",extras=payload().apply{putInt(key,v)})
    case(response.getBoolean("ok")&&marginStore.preferences.getInt(key,0)==v&&HostSettingsStore(Context(marginRaw.restart())).preferences.getInt(key,0)==v)
   }
  denied{p.call("setTimeOptions",extras=payload().apply{putLong(key,1)})}
  denied{p.call("setTimeOptions",extras=payload().apply{putString(key,"SENSITIVE")})}
 }
 for(key in F.timeStringKeys){
  denied{p.call("setTimeOptions",extras=payload().apply{putBoolean(key,true)})}
  denied{p.call("setTimeOptions",extras=payload().apply{putString(key,null)})}
 }
 denied{p.call("setTimeOptions",extras=payload().apply{putDouble(F.KEY_TIME_SIZE,12.5)})}
 denied{p.call("setTimeOptions",extras=payload().apply{putInt(F.KEY_TIME_SIZE,12)})}
 for((key,v)in listOf(F.KEY_TIME_PATTERN to "yyyy Q",F.KEY_TIME_PATTERN to "y".repeat(101),
  F.KEY_TIME_POSITION to "SENSITIVE",F.KEY_TIME_LIGHT_COLOR to "SENSITIVE",F.KEY_TIME_DARK_BACKGROUND to "#000"))
  denied{p.call("setTimeOptions",extras=payload().apply{putString(key,v)})}
 case(c.prefs.writes==beforeInvalid)
 for(v in 1..6)case(p.call("setDiceResult",extras=data("value" to v)).getInt("diceResult")==v)
 for(v in 1..3)case(p.call("setRpsResult",extras=data("value" to v)).getInt("rpsResult")==v)
 for(mode in listOf("fixed","sequence","manual"))case(p.call("setGameMode",extras=data("value" to mode)).getString("gameMode")==mode)
 val confirmed=p.preferences.all.toMap();val oldStyle=F.fromBundle(snap(p));c.prefs.fail=true
 val failed=p.call("setDiceResult",extras=data("value" to 1))
 case(!failed.getBoolean("ok")&&failed.getString("errorCode")=="LOCAL_COMMIT_FAILED"&&failed.getInt("diceResult")==6)
 case(c.prefs.getInt(S.KEY_DICE_RESULT,0)==1) // Prove the fake models Android optimistic memory mutation.
 case(p.preferences.all==confirmed&&p.preferences.getInt(S.KEY_DICE_RESULT,0)==6)
 for(key in F.booleanKeys){val f=bit(p,key,false);case(!f.getBoolean("ok")&&f.getBoolean(key));case(p.preferences.getBoolean(key,false))}
 val failedStyle=p.call("setTimeOptions",extras=Bundle().also(F(timeSize=8f)::writeTimeOptionsTo))
 case(!failedStyle.getBoolean("ok")&&F.fromBundle(failedStyle)==oldStyle&&p.preferences.all==confirmed)
 c.prefs.fail=false;c.prefs.throwCommit=true
 case(!bit(p,S.KEY_GAME_EMOJI_ENABLED,false).getBoolean("ok")&&p.preferences.all==confirmed)
 c.prefs.throwCommit=false
 case(bit(p,S.KEY_UNFOLD_LONG_TEXT,false).getBoolean("ok"))
 val repaired=HostSettingsStore(Context(c.prefs.restart()))
 case(repaired.preferences.getInt(S.KEY_DICE_RESULT,0)==6&&repaired.preferences.getBoolean(S.KEY_GAME_EMOJI_ENABLED,false))
 case(F.fromBundle(snap(repaired))==oldStyle)
 val s1=p.call("setSequences",extras=data("dice" to "61","rps" to "23"))
 val s2=p.call("setSequences",extras=data("dice" to "12","rps" to "31"))
 case(s1.getLong("sequenceRevision")>0&&s2.getLong("sequenceRevision")>s1.getLong("sequenceRevision"))
 c.prefs.fail=true
 val sf=p.call("setSequences",extras=data("dice" to "6","rps" to "1"))
 case(!sf.getBoolean("ok")&&sf.getLong("sequenceRevision")==s2.getLong("sequenceRevision")&&sf.getString("diceSequence")=="12")
 case(p.preferences.getString(S.KEY_DICE_SEQUENCE,null)=="12");c.prefs.fail=false
 val revisions=Collections.synchronizedList(mutableListOf<Long>())
 val threads=(1..20).map{Thread{revisions.add(p.call("setSequences",extras=data("dice" to "1","rps" to "1")).getLong("sequenceRevision"))}}
 threads.forEach{it.start()};threads.forEach{it.join()}
 case(revisions.size==20&&revisions.toSet().size==20&&revisions.min()>s2.getLong("sequenceRevision"))
 val max=FakePreferences().apply{seed(S.KEY_SEQUENCE_REVISION,Long.MAX_VALUE)};val exhausted=HostSettingsStore(Context(max))
 val ex=exhausted.call("setSequences",extras=data("dice" to "1","rps" to "1"))
 case(!ex.getBoolean("ok")&&ex.getString("errorCode")=="LOCAL_REVISION_EXHAUSTED"&&max.writes==0)
 // Optional seed, no service binding, no write/clear/delete of the old remote preferences.
 val old=FakePreferences().apply{seed(S.KEY_UNFOLD_LONG_TEXT,true);for(k in F.booleanKeys)seed(k,true)
  seed(S.KEY_DICE_RESULT,5);seed(S.KEY_RPS_RESULT,2);seed(S.KEY_GAME_MODE,"manual")
  seed(S.KEY_DICE_SEQUENCE,"65");seed(S.KEY_RPS_SEQUENCE,"32");seed(S.KEY_SEQUENCE_REVISION,17L)
  seed(F.KEY_TIME_PATTERN,"yyyy-MM-dd");seed(F.KEY_TIME_SIZE,13f);seed("unknown_SENSITIVE","SENSITIVE")}
 val seededRaw=FakePreferences().apply{seed(S.KEY_UNFOLD_LONG_TEXT,false);seed(F.KEY_ANTI_RECALL,false)}
 val seeded=HostSettingsStore(Context(seededRaw),old)
 case(!seeded.preferences.getBoolean(S.KEY_UNFOLD_LONG_TEXT,true)&&!seeded.preferences.getBoolean(F.KEY_ANTI_RECALL,true))
 case(seeded.preferences.getBoolean(F.KEY_GROUP_HISTORY,false)&&seeded.preferences.getInt(S.KEY_DICE_RESULT,1)==5)
 case(seeded.preferences.getString(S.KEY_GAME_MODE,null)=="manual"&&seeded.preferences.getLong(S.KEY_SEQUENCE_REVISION,0)==17L)
 case(seeded.preferences.getFloat(F.KEY_TIME_SIZE,0f)==13f&&!seeded.preferences.contains("unknown_SENSITIVE"))
 case(seededRaw.writes==1&&old.writes==0&&old.clears==0&&old.removes==0)
 val oldReads=old.reads;HostSettingsStore(Context(seededRaw.restart()),old)
 case(old.reads==oldReads)
 // No legacy at first open: saved false must survive a later optional seed.
 val laterRaw=FakePreferences();val early=HostSettingsStore(Context(laterRaw))
 bit(early,F.KEY_ROUND_AVATAR,false)
 val later=HostSettingsStore(Context(laterRaw.restart()),old)
 case(!later.preferences.getBoolean(F.KEY_ROUND_AVATAR,true)&&later.preferences.getBoolean(F.KEY_GROUP_HISTORY,false))
 val throwing=FakePreferences().apply{throwAll=true};val retryRaw=FakePreferences()
 val retry=HostSettingsStore(Context(retryRaw),throwing)
 case(snap(retry).getBoolean("serviceReady")&&retryRaw.writes==0)
 case(bit(retry,S.KEY_UNFOLD_LONG_TEXT,false).getBoolean("ok"))
 throwing.throwAll=false;throwing.seed(S.KEY_UNFOLD_LONG_TEXT,true);throwing.seed(F.KEY_MESSAGE_TIME,true)
 case(snap(retry).getBoolean(F.KEY_MESSAGE_TIME)&&!retry.preferences.getBoolean(S.KEY_UNFOLD_LONG_TEXT,true))
 case(throwing.writes==0&&retryRaw.writes==2)
 val mfRaw=FakePreferences().apply{fail=true};val mf=HostSettingsStore(Context(mfRaw),old)
 case(mfRaw.getBoolean(F.KEY_GROUP_HISTORY,false)) // failed migration did mutate raw optimistic cache
 case(!mf.preferences.getBoolean(F.KEY_GROUP_HISTORY,false)&&!snap(mf).getBoolean(F.KEY_GROUP_HISTORY))
 case(snap(mf).getString("errorCode")=="LOCAL_SEED_COMMIT_FAILED")
 case(mf.preferences.all.isEmpty()&&mfRaw.disk.isEmpty())
 mfRaw.fail=false;case(snap(mf).getBoolean(F.KEY_GROUP_HISTORY));case(mf.preferences.getBoolean(F.KEY_GROUP_HISTORY,false))
 case(old.writes==0&&mfRaw.clears==0)
 val profileLegacy=FakePreferences().apply{seed(F.KEY_PROFILE_ID,true)}
 val profileMigrated=HostSettingsStore(Context(),profileLegacy)
 case(profileMigrated.preferences.getBoolean(F.KEY_PROFILE_ID,false)&&snap(profileMigrated).getBoolean(F.KEY_PROFILE_ID))
 val profileFalse=FakePreferences().apply{seed(F.KEY_PROFILE_ID,false)}
 case(!HostSettingsStore(Context(profileFalse),profileLegacy).preferences.getBoolean(F.KEY_PROFILE_ID,true))
 val profileWrong=FakePreferences().apply{seed(F.KEY_PROFILE_ID,"true")}
 case(!HostSettingsStore(Context(),profileWrong).preferences.contains(F.KEY_PROFILE_ID))
 case(profileLegacy.writes==0&&profileWrong.writes==0)
 val monitorLegacy=FakePreferences().apply{seed(F.KEY_GROUP_MONITOR,true);seed(F.KEY_TIME_SIZE,99f)}
 val monitorMigrated=HostSettingsStore(Context(),monitorLegacy)
 case(monitorMigrated.preferences.getBoolean(F.KEY_GROUP_MONITOR,false)&&snap(monitorMigrated).getBoolean(F.KEY_GROUP_MONITOR))
 case(!monitorMigrated.preferences.contains(F.KEY_TIME_SIZE)) // Invalid style cannot discard the migration Boolean.
 val monitorFalse=FakePreferences().apply{seed(F.KEY_GROUP_MONITOR,false)}
 case(!HostSettingsStore(Context(monitorFalse),monitorLegacy).preferences.getBoolean(F.KEY_GROUP_MONITOR,true))
 val monitorWrong=FakePreferences().apply{seed(F.KEY_GROUP_MONITOR,"true")}
 case(!HostSettingsStore(Context(),monitorWrong).preferences.contains(F.KEY_GROUP_MONITOR))
 case(monitorLegacy.writes==0&&monitorWrong.writes==0)
 for(key in listOf(F.KEY_DISABLE_PAT,F.KEY_INVITE_DETAILS,F.KEY_MEMBER_TITLE)+newMasters.map{it.first}){
  val legacyBit=FakePreferences().apply{seed(key,true);seed(F.KEY_TIME_SIZE,99f)}
  val migrated=HostSettingsStore(Context(),legacyBit)
  case(migrated.preferences.getBoolean(key,false)&&snap(migrated).getBoolean(key))
  case(F.booleanKeys.filter{it!=key}.none{migrated.preferences.getBoolean(it,false)})
  case(!migrated.preferences.contains(F.KEY_TIME_SIZE))
  val localFalse=FakePreferences().apply{seed(key,false)}
  case(!HostSettingsStore(Context(localFalse),legacyBit).preferences.getBoolean(key,true))
  val wrongLegacy=FakePreferences().apply{seed(key,"true")}
  case(!HostSettingsStore(Context(),wrongLegacy).preferences.contains(key))
  case(!HostSettingsStore(Context()).preferences.getBoolean(key,false))
  case(legacyBit.writes==0&&wrongLegacy.writes==0)
 }
 // A failed optimistic seed must not leak onto disk through an unrelated later save.
 val dirtySeed=FakePreferences().apply{seed(F.KEY_GROUP_HISTORY,true);seed(S.KEY_UNFOLD_LONG_TEXT,true)}
 val dirtyRaw=FakePreferences().apply{fail=true};val dirtyStore=HostSettingsStore(Context(dirtyRaw),dirtySeed)
 dirtySeed.throwAll=true;dirtyRaw.fail=false
 case(bit(dirtyStore,S.KEY_UNFOLD_LONG_TEXT,false).getBoolean("ok"))
 case(!dirtyStore.preferences.getBoolean(F.KEY_GROUP_HISTORY,false)&&!dirtyRaw.disk.containsKey(F.KEY_GROUP_HISTORY))
 case(!dirtyRaw.disk.containsKey("host_settings_legacy_seeded_v1"))
 dirtySeed.throwAll=false
 case(snap(dirtyStore).getBoolean(F.KEY_GROUP_HISTORY)&&!dirtyStore.preferences.getBoolean(S.KEY_UNFOLD_LONG_TEXT,true))
 case(dirtySeed.writes==0&&dirtyRaw.clears==0)
 // Invalid seed types/ranges ignored, malformed style does not erase valid booleans.
 val bad=FakePreferences().apply{for(k in F.booleanKeys)seed(k,true)
  seed(S.KEY_UNFOLD_LONG_TEXT,"true");seed(S.KEY_GAME_EMOJI_ENABLED,1);seed(S.KEY_DICE_RESULT,7)
  seed(S.KEY_RPS_RESULT,2L);seed(S.KEY_GAME_MODE,"SENSITIVE");seed(S.KEY_DICE_SEQUENCE,"7")
  seed(S.KEY_RPS_SEQUENCE,"4");seed(S.KEY_SEQUENCE_REVISION,-1L);seed(F.KEY_TIME_SIZE,99f)
  seed(F.KEY_TIME_PATTERN,"yyyy-MM-dd");seed("unknown_SENSITIVE",true)}
 val clean=HostSettingsStore(Context(),bad)
 for(k in F.booleanKeys)case(clean.preferences.getBoolean(k,false))
 for(k in listOf(S.KEY_UNFOLD_LONG_TEXT,S.KEY_GAME_EMOJI_ENABLED,S.KEY_DICE_RESULT,S.KEY_RPS_RESULT,
  S.KEY_GAME_MODE,S.KEY_DICE_SEQUENCE,S.KEY_RPS_SEQUENCE,S.KEY_SEQUENCE_REVISION,F.KEY_TIME_SIZE,F.KEY_TIME_PATTERN,"unknown_SENSITIVE"))
  case(!clean.preferences.contains(k))
 case(F.fromBundle(snap(clean)).timePattern==F().timePattern)
 val typed=FakePreferences().apply{seed(F.KEY_TIME_SIZE,12);seed(F.KEY_TIME_MARGIN_TOP,1L);seed(F.KEY_TIME_LIGHT_COLOR,true)
  seed(F.KEY_TIME_MARGIN_LEFT,3);seed(S.KEY_DICE_RESULT,3);seed(S.KEY_SEQUENCE_REVISION,9)}
 val typedStore=HostSettingsStore(Context(),typed)
 for(k in listOf(F.KEY_TIME_SIZE,F.KEY_TIME_MARGIN_TOP,F.KEY_TIME_LIGHT_COLOR,S.KEY_SEQUENCE_REVISION))case(!typedStore.preferences.contains(k))
 case(typedStore.preferences.getInt(F.KEY_TIME_MARGIN_LEFT,0)==3&&typedStore.preferences.getInt(S.KEY_DICE_RESULT,0)==3)
 val malformedLocal=FakePreferences().apply{seed(S.KEY_DICE_RESULT,"bad");seed(F.KEY_TIME_SIZE,99f);seed(F.KEY_MESSAGE_TIME,true)}
 val sanitized=HostSettingsStore(Context(malformedLocal),old)
 case(snap(sanitized).getInt("diceResult")==1&&sanitized.preferences.getBoolean(F.KEY_MESSAGE_TIME,false))
 case(!sanitized.preferences.contains(S.KEY_DICE_RESULT)&&!sanitized.preferences.contains(F.KEY_TIME_SIZE))
 // Local read failure is not a fake connection-ready state and cannot accept writes.
 for(ctx in listOf(Context().apply{failOpen=true},Context(FakePreferences().apply{throwAll=true}))){
  val broken=HostSettingsStore(ctx,old);val brokenSnap=snap(broken)
  case(!brokenSnap.getBoolean("ok")&&!brokenSnap.getBoolean("serviceReady")&&brokenSnap.getString("errorCode")=="LOCAL_READ_FAILED")
  case(!bit(broken,F.KEY_ANTI_RECALL,true).getBoolean("ok")&&ctx.prefs.writes==0)
  case(!broken.preferences.getBoolean(F.KEY_ANTI_RECALL,false)&&broken.preferences.all.isEmpty())
 }
 // Facade getters follow the interface contract, protect copies and reject bypass writes.
 case(!p.preferences.contains("absent")&&p.preferences.getLong("absent",7L)==7L)
 case(p.preferences.getString("absent",null)==null&&p.preferences.getString("absent","fallback")=="fallback")
 val copy=p.preferences.all;copy.clear();case(p.preferences.all.isNotEmpty())
 val defaultsSet=mutableSetOf("a");val setCopy=p.preferences.getStringSet("absent",defaultsSet)!!;setCopy.add("b")
 case(defaultsSet==setOf("a")&&p.preferences.getStringSet("absent",null)==null)
 try{p.preferences.edit();error("Expected read-only")}catch(_:UnsupportedOperationException){case(true)}
 try{p.preferences.getString(S.KEY_DICE_RESULT,null);error("Expected type failure")}catch(_:ClassCastException){case(true)}
 val notices=mutableListOf<String>();val listener=SharedPreferences.OnSharedPreferenceChangeListener{prefs,key->
  // Callback can query/store without deadlock. It receives only confirmed state.
  case(prefs===p.preferences&&prefs.getBoolean(key,false));notices.add(key);snap(p)}
 p.preferences.registerOnSharedPreferenceChangeListener(listener)
 bit(p,S.KEY_UNFOLD_LONG_TEXT,true);case(notices==listOf(S.KEY_UNFOLD_LONG_TEXT))
 c.prefs.fail=true;bit(p,S.KEY_GAME_EMOJI_ENABLED,false);case(notices.size==1);c.prefs.fail=false
 p.preferences.unregisterOnSharedPreferenceChangeListener(listener)
 bit(p,S.KEY_UNFOLD_LONG_TEXT,false);case(notices.size==1&&c.prefs.registrations==0)
 case(checks>=50)
  check(checks==709){"Store baseline with added Boolean iterations changed: $checks"}
 // Recall style is a separate transaction: no master, time, title or Moments overwrite.
 val rr=FakePreferences();val rs=HostSettingsStore(Context(rr))
 case(R.fromBundle(snap(rs))==R()&&R.fromPreferences(rs.preferences)==R())
 for(k in F.booleanKeys)bit(rs,k,true)
 bit(rs,S.KEY_UNFOLD_LONG_TEXT,true);bit(rs,S.KEY_GAME_EMOJI_ENABLED,true)
 rs.call("setTimeOptions",extras=payload());rs.call("setMemberTitleOptions",extras=titlePayload())
 rs.call("setMomentsOptions",extras=Bundle().also(scoped::writeTo))
 val beforeRecall=rs.preferences.all.toMap()
 fun recallPayload(value:R=R(14.5f,"#FF123456","#80112233"))=Bundle().also(value::writeTo)
 val recall=R(14.5f,"#FF123456","#80112233")
 val recalled=rs.call("setRecallStyle",extras=recallPayload())
 case(recalled.getBoolean("ok")&&R.fromBundle(recalled)==recall&&R.fromPreferences(rs.preferences)==recall)
 case(rs.preferences.all.filterKeys{it !in R.allowedKeys}==beforeRecall)
 case(F.booleanKeys.all{recalled.getBoolean(it)}&&recalled.getBoolean("unfoldLongText")&&recalled.getBoolean("gameEmojiEnabled"))
 case(M.fromBundle(recalled)==M(textSize=12f)&&O.fromBundle(recalled)==scoped&&F.fromBundle(recalled)==F.fromBundle(snap(rs)))
 case(HostSettingsStore(Context(rr.restart())).let{R.fromBundle(snap(it))==recall&&R.fromPreferences(it.preferences)==recall})
 val beforeBadRecall=rr.writes
 for(k in R.allowedKeys)denied{rs.call("setRecallStyle",extras=recallPayload().apply{remove(k)})}
 denied{rs.call("setRecallStyle",extras=recallPayload().apply{putBoolean(F.KEY_ANTI_RECALL,false)})}
 denied{rs.call("setRecallStyle",extras=recallPayload().apply{putString("SENSITIVE","SENSITIVE")})}
 denied{rs.call("setRecallStyle","SENSITIVE",recallPayload())};denied{rs.call("setRecallStyle")}
 for(v in listOf<Any>(10,10L,10.0,true,"SENSITIVE"))denied{rs.call("setRecallStyle",extras=data(R.KEY_SIZE to v,R.KEY_LIGHT to "#123456",R.KEY_DARK to "#abcdef"))}
 for(k in listOf(R.KEY_LIGHT,R.KEY_DARK))for(v in listOf<Any>(10,10f,true))
  denied{rs.call("setRecallStyle",extras=recallPayload().apply{when(v){is Int->putInt(k,v);is Float->putFloat(k,v);is Boolean->putBoolean(k,v)}})}
 for(v in listOf(7.9f,20.1f,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY))
  denied{rs.call("setRecallStyle",extras=recallPayload(R(v)))}
 for(v in listOf("red","#FFF","SENSITIVE","#GG1234","#123456789"))
  denied{rs.call("setRecallStyle",extras=recallPayload().apply{putString(R.KEY_LIGHT,v)})}
 case(rr.writes==beforeBadRecall&&R.fromPreferences(rs.preferences)==recall)
 val confirmedRecall=rs.preferences.all.toMap();rr.fail=true
 val failedRecall=rs.call("setRecallStyle",extras=recallPayload(R(18f,"#ABCDEF","#000000")))
 case(!failedRecall.getBoolean("ok")&&failedRecall.getString("errorCode")=="LOCAL_COMMIT_FAILED")
 case(R.fromBundle(failedRecall)==recall&&R.fromPreferences(rs.preferences)==recall&&rs.preferences.all==confirmedRecall)
 case(rr.getFloat(R.KEY_SIZE,0f)==18f&&rr.disk[R.KEY_SIZE]==14.5f)
 rr.fail=false;rs.call("setDiceResult",extras=data("value" to 4))
 case(R.fromPreferences(HostSettingsStore(Context(rr.restart())).preferences)==recall)
 bit(rs,F.KEY_ANTI_RECALL,false)
 rs.call("setTimeOptions",extras=payload());rs.call("setMemberTitleOptions",extras=titlePayload())
 rs.call("setMomentsOptions",extras=Bundle().also(scoped::writeTo))
 case(R.fromPreferences(rs.preferences)==recall&&!snap(rs).getBoolean(F.KEY_ANTI_RECALL))
 rs.call("setRecallStyle",extras=recallPayload(R(20f,"#112233","#AA123456")))
 case(!snap(rs).getBoolean(F.KEY_ANTI_RECALL)&&R.fromPreferences(rs.preferences).textSize==20f)
 for(invalid in listOf<Any>(22f,12,"SENSITIVE",Float.NaN)) {
  val raw=FakePreferences().apply{seed(F.KEY_ANTI_RECALL,true);seed(R.KEY_SIZE,invalid);seed(R.KEY_LIGHT,"#123456");seed(R.KEY_DARK,"#ABCDEF")}
  val sane=HostSettingsStore(Context(raw))
  case(sane.preferences.getBoolean(F.KEY_ANTI_RECALL,false)&&R.fromPreferences(sane.preferences)==R()&&R.allowedKeys.none{sane.preferences.contains(it)})
 }
 val seededRecall=HostSettingsStore(Context(),FakePreferences().apply{seed(R.KEY_SIZE,16f);seed(R.KEY_LIGHT,"#123456");seed(R.KEY_DARK,"#ABCDEF");seed(F.KEY_ANTI_RECALL,false)})
 case(R.fromPreferences(seededRecall.preferences)==R(16f,"#123456","#ABCDEF")&&!seededRecall.preferences.getBoolean(F.KEY_ANTI_RECALL,true))
  check(checks==755){"Store/recall baseline with added Boolean iterations changed: $checks"}
 paymentCases()
 themeCases()
 val fk=F.KEY_FRIEND_ADDED_TIME
 case(fk=="friend_added_time_enabled"&&fk in F.booleanKeys)
 val ftRaw=FakePreferences();val ft=HostSettingsStore(Context(ftRaw))
 case(!snap(ft).getBoolean(fk)&&ftRaw.writes==0)
 ft.call("setModuleTheme",extras=data("value" to "purple"))
 case(bit(ft,fk,true).getBoolean(fk)&&ft.preferences.getBoolean(fk,false))
 case(HostSettingsStore(Context(ftRaw.restart())).preferences.getBoolean(fk,false))
 case(snap(ft).getString(T.KEY)=="purple"&&F.fromBundle(snap(ft)).friendAddedTime)
 case(F.booleanKeys.filter{it!=fk}.none{ft.preferences.getBoolean(it,false)})
 for(v in listOf<Any>("SENSITIVE",1,1L,1f))denied{ft.call("setBoolean",extras=data("key" to fk,"value" to v))}
 ftRaw.fail=true;val ftFailed=bit(ft,fk,false)
 case(!ftFailed.getBoolean("ok")&&ftFailed.getBoolean(fk)&&ft.preferences.getBoolean(fk,false))
 case(!ftRaw.getBoolean(fk,true)&&ftRaw.disk[fk]==true)
 ftRaw.fail=false;case(!bit(ft,fk,false).getBoolean(fk))
 case(!HostSettingsStore(Context(ftRaw.restart())).preferences.getBoolean(fk,true))
 case(!HostSettingsStore(Context()).preferences.getBoolean(fk,false))
 val ftBad=FakePreferences().apply{seed(fk,"SENSITIVE");seed(F.KEY_PROFILE_ID,true)}
 val ftSanitized=HostSettingsStore(Context(ftBad))
 case(!ftSanitized.preferences.getBoolean(fk,false)&&ftSanitized.preferences.getBoolean(F.KEY_PROFILE_ID,false))
 val ftLegacy=FakePreferences().apply{seed(fk,true)}
 case(HostSettingsStore(Context(),ftLegacy).preferences.getBoolean(fk,false))
 case(!HostSettingsStore(Context(FakePreferences().apply{seed(fk,false)}),ftLegacy).preferences.getBoolean(fk,true))
 val ck=com.luckycry.blackearstud.config.ModuleColorOptions
 val colorRaw=FakePreferences().apply{seed(T.KEY,"green")};val colorStore=HostSettingsStore(Context(colorRaw))
 val oldAccent=T.option("green").lightAccent
 case(snap(colorStore).getString(ck.KEY_ACCENT)==oldAccent&&snap(colorStore).getString(ck.KEY_TRACK)==oldAccent&&colorRaw.writes==0)
 val colors=data(ck.KEY_ACCENT to "#AbCdEf",ck.KEY_TRACK to "#FF123456")
 val colored=colorStore.call("setModuleColors",extras=colors)
 case(colored.getBoolean("ok")&&colored.getString(ck.KEY_ACCENT)=="#ABCDEF"&&colored.getString(ck.KEY_TRACK)=="#123456")
 case(HostSettingsStore(Context(colorRaw.restart())).let{snap(it).getString(ck.KEY_ACCENT)=="#ABCDEF"&&snap(it).getString(ck.KEY_TRACK)=="#123456"})
 for(v in listOf<Any?>(null,true,1,1L,"#80ABCDEF","#GGGGGG","red","SENSITIVE")){
  denied{colorStore.call("setModuleColors",extras=data(ck.KEY_ACCENT to v,ck.KEY_TRACK to "#123456"))}
 }
 denied{colorStore.call("setModuleColors",extras=data(ck.KEY_ACCENT to "#123456"))}
 denied{colorStore.call("setModuleColors",extras=data(ck.KEY_ACCENT to "#123456",ck.KEY_TRACK to "#234567","extra" to true))}
 colorRaw.fail=true
 case(!colorStore.call("setModuleColors",extras=data(ck.KEY_ACCENT to "#010203",ck.KEY_TRACK to "#040506")).getBoolean("ok"))
 case(snap(colorStore).getString(ck.KEY_ACCENT)=="#ABCDEF"&&snap(colorStore).getString(ck.KEY_TRACK)=="#123456")
 colorRaw.fail=false;bit(colorStore,F.KEY_PROFILE_ID,true)
 case(HostSettingsStore(Context(colorRaw.restart())).let{snap(it).getString(ck.KEY_ACCENT)=="#ABCDEF"&&snap(it).getString(ck.KEY_TRACK)=="#123456"})
 val badColorRaw=FakePreferences().apply{seed(ck.KEY_ACCENT,"#00ABCDEF");seed(ck.KEY_TRACK,24);seed(T.KEY,"purple")}
 val badColorStore=HostSettingsStore(Context(badColorRaw))
 case(snap(badColorStore).getString(ck.KEY_ACCENT)==T.option("purple").lightAccent&&snap(badColorStore).getString(ck.KEY_TRACK)==T.option("purple").lightAccent)
 val tk="moments_detailed_time_enabled";val tl="moments_time_light_color";val td="moments_time_dark_color"
 val timeRaw=FakePreferences();val timeStore=HostSettingsStore(Context(timeRaw))
 case(!snap(timeStore).getBoolean(tk)&&snap(timeStore).getString(tl)=="#737373"&&snap(timeStore).getString(td)=="#AAAAAA")
 case(bit(timeStore,tk,true).getBoolean(tk))
 val timeColors=timeStore.call("setMomentsTimeColors",extras=data(tl to "#112233",td to "#aAbBcC"))
 case(timeColors.getBoolean("ok")&&timeColors.getString(tl)=="#112233"&&timeColors.getString(td)=="#AABBCC")
 case(snap(timeStore).getString(ck.KEY_ACCENT)=="#3480FF"&&snap(timeStore).getBoolean(tk))
 for(v in listOf<Any?>(null,true,1,"red","#AA112233"))denied{timeStore.call("setMomentsTimeColors",extras=data(tl to v,td to "#000000"))}
 denied{timeStore.call("setMomentsTimeColors",extras=data(tl to "#123456"))}
 timeRaw.fail=true;case(!timeStore.call("setMomentsTimeColors",extras=data(tl to "#000000",td to "#FFFFFF")).getBoolean("ok"))
 case(snap(timeStore).getString(tl)=="#112233"&&snap(timeStore).getString(td)=="#AABBCC")
 timeRaw.fail=false;bit(timeStore,tk,false)
 case(HostSettingsStore(Context(timeRaw.restart())).let{!snap(it).getBoolean(tk)&&snap(it).getString(tl)=="#112233"&&snap(it).getString(td)=="#AABBCC"})
 val jk=com.luckycry.blackearstud.config.WebMenuOptions.KEY_JD_FIRST
 val jr=FakePreferences();val js=HostSettingsStore(Context(jr))
 case(!snap(js).getBoolean(jk)&&jr.writes==0)
 case(bit(js,jk,true).getBoolean(jk)&&com.luckycry.blackearstud.config.WebMenuOptions.jdFirst(js.preferences))
 case(HostSettingsStore(Context(jr.restart())).preferences.getBoolean(jk,false))
 for(v in listOf<Any>("SENSITIVE",1,1L,1f))denied{js.call("setBoolean",extras=data("key" to jk,"value" to v))}
 jr.fail=true;case(!bit(js,jk,false).getBoolean("ok")&&snap(js).getBoolean(jk)&&js.preferences.getBoolean(jk,false))
 jr.fail=false;case(!bit(js,jk,false).getBoolean(jk))
 case(!HostSettingsStore(Context(jr.restart())).preferences.getBoolean(jk,true))
 val badJd=FakePreferences().apply{seed(jk,"SENSITIVE");seed(F.KEY_PROFILE_ID,true)}
 val goodJd=HostSettingsStore(Context(badJd));case(!snap(goodJd).getBoolean(jk)&&goodJd.preferences.getBoolean(F.KEY_PROFILE_ID,false))
 case(!com.luckycry.blackearstud.config.WebMenuOptions.jdFirst(badJd))
 val separateJd=HostSettingsStore(Context());bit(js,jk,true);case(!snap(separateJd).getBoolean(jk))
 val copyKey=com.luckycry.blackearstud.config.WebMenuOptions.KEY_COPY_FIRST
 val copyRaw=FakePreferences();val copyStore=HostSettingsStore(Context(copyRaw))
 case(!snap(copyStore).getBoolean(copyKey)&&copyRaw.writes==0)
 case(bit(copyStore,copyKey,true).let{it.getBoolean("ok")&&it.getBoolean(copyKey)&&!it.getBoolean(jk)})
 case(com.luckycry.blackearstud.config.WebMenuOptions.copyFirst(copyStore.preferences))
 case(HostSettingsStore(Context(copyRaw.restart())).let{snap(it).getBoolean(copyKey)&&!snap(it).getBoolean(jk)})
 case(bit(copyStore,jk,true).let{it.getBoolean(jk)&&it.getBoolean(copyKey)})
 for(v in listOf<Any>("SENSITIVE",1,1L,1f))denied{copyStore.call("setBoolean",extras=data("key" to copyKey,"value" to v))}
 copyRaw.fail=true
 case(!bit(copyStore,copyKey,false).getBoolean("ok")&&snap(copyStore).getBoolean(copyKey)&&snap(copyStore).getBoolean(jk))
 case(com.luckycry.blackearstud.config.WebMenuOptions.copyFirst(copyStore.preferences))
 copyRaw.fail=false
 case(bit(copyStore,copyKey,false).let{it.getBoolean("ok")&&!it.getBoolean(copyKey)&&it.getBoolean(jk)})
 case(HostSettingsStore(Context(copyRaw.restart())).let{!snap(it).getBoolean(copyKey)&&snap(it).getBoolean(jk)})
 val corruptCopy=FakePreferences().apply{seed(copyKey,"SENSITIVE");seed(jk,true)}
 case(HostSettingsStore(Context(corruptCopy)).let{!snap(it).getBoolean(copyKey)&&snap(it).getBoolean(jk)})
 case(!com.luckycry.blackearstud.config.WebMenuOptions.copyFirst(corruptCopy))
 val separateCopy=HostSettingsStore(Context());bit(copyStore,copyKey,true);case(!snap(separateCopy).getBoolean(copyKey))
 val badCopySeed=FakePreferences().apply{seed(com.luckycry.blackearstud.config.WebMenuOptions.KEY_COPY_FIRST,true)}
 val afterLegacyCopy=HostSettingsStore(Context(),badCopySeed)
 case(!snap(afterLegacyCopy).getBoolean(com.luckycry.blackearstud.config.WebMenuOptions.KEY_COPY_FIRST)&&badCopySeed.writes==0)
 val wk=com.luckycry.blackearstud.config.WechatThemeOptions.KEY_ENABLED
 case(wk=="wechat_theme_enabled"&&wk !in F.booleanKeys)
 val wr=FakePreferences();val ws=HostSettingsStore(Context(wr))
 case(!snap(ws).getBoolean(wk)&&wr.writes==0)
 ws.call("setModuleTheme",extras=data("value" to "green"))
 case(bit(ws,wk,true).getBoolean(wk)&&ws.preferences.getBoolean(wk,false))
 case(HostSettingsStore(Context(wr.restart())).preferences.getBoolean(wk,false))
 case(snap(ws).getString(T.KEY)=="green"&&F.booleanKeys.none{ws.preferences.getBoolean(it,false)})
 for(v in listOf<Any>("SENSITIVE",1,1L))denied{ws.call("setBoolean",extras=data("key" to wk,"value" to v))}
 wr.fail=true;case(!bit(ws,wk,false).getBoolean("ok")&&ws.preferences.getBoolean(wk,false))
 wr.fail=false;case(!bit(ws,wk,false).getBoolean(wk))
 case(!HostSettingsStore(Context(wr.restart())).preferences.getBoolean(wk,true))
 val lk=com.luckycry.blackearstud.config.WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR
  case(lk=="wechat_liquid_bottom_bar_enabled"&&lk!=wk&&lk !in F.booleanKeys)
  val lr=FakePreferences();val ls=HostSettingsStore(Context(lr))
  case(!snap(ls).getBoolean(lk)&&lr.writes==0)
  case(bit(ls,lk,true).getBoolean(lk)&&ls.preferences.getBoolean(lk,false))
  case(HostSettingsStore(Context(lr.restart())).let{it.preferences.getBoolean(lk,false)&&snap(it).getBoolean(wk)==false})
  for(v in listOf<Any>("SENSITIVE",1,1L,1f))denied{ls.call("setBoolean",extras=data("key" to lk,"value" to v))}
  lr.fail=true;case(!bit(ls,lk,false).getBoolean("ok")&&ls.preferences.getBoolean(lk,false))
  lr.fail=false;case(!bit(ls,lk,false).getBoolean(lk))
  case(!HostSettingsStore(Context(lr.restart())).preferences.getBoolean(lk,true))
  case(HostSettingsStore(Context(),FakePreferences().apply{seed(wk,true)}).preferences.getBoolean(wk,false))
 case(!HostSettingsStore(Context(FakePreferences().apply{seed(wk,false)}),FakePreferences().apply{seed(wk,true)}).preferences.getBoolean(wk,true))
  val rk=com.luckycry.blackearstud.config.WechatThemeOptions.KEY_LIQUID_REFRACTION
  val refRaw=FakePreferences();val refStore=HostSettingsStore(Context(refRaw))
  case(!snap(refStore).getBoolean(rk)&&refRaw.writes==0)
  case(bit(refStore,lk,true).getBoolean(lk)&&!snap(refStore).getBoolean(rk))
  case(bit(refStore,rk,true).getBoolean(rk)&&refStore.preferences.getBoolean(lk,false))
  case(HostSettingsStore(Context(refRaw.restart())).preferences.getBoolean(rk,false))
  refRaw.fail=true;case(!bit(refStore,rk,false).getBoolean("ok")&&snap(refStore).getBoolean(rk))
  refRaw.fail=false;case(!bit(refStore,rk,false).getBoolean(rk)&&refStore.preferences.getBoolean(lk,false))
  for(v in listOf<Any>("text",1,1L,1f))denied{refStore.call("setBoolean",extras=data("key" to rk,"value" to v))}
  val quickKey=com.luckycry.blackearstud.config.WechatThemeOptions.KEY_CHAT_QUICK_BAR
  val personalActions=com.luckycry.blackearstud.config.ChatQuickActionOptions.KEY_PERSONAL
  val groupActions=com.luckycry.blackearstud.config.ChatQuickActionOptions.KEY_GROUP
  val actionsRaw=FakePreferences();val actionsStore=HostSettingsStore(Context(actionsRaw))
  case(snap(actionsStore).getString(personalActions)=="0,1,2,20"&&snap(actionsStore).getString(groupActions)=="0,1,2,20"&&actionsRaw.writes==0)
  val initialPersonal="0,1,2,20";val initialGroup="0,1,2,20"
  val personalOrder="20,0,6,12,16,22";val groupOrder="3,20,0,6"
  val ps=actionsStore.call("setChatQuickActionOptions",extras=data("kind" to "personal","order" to personalOrder,"expected" to initialPersonal))
  case(ps.getBoolean("ok")&&snap(actionsStore).getString(personalActions)==personalOrder&&snap(actionsStore).getString(groupActions)==initialGroup)
  val gs=actionsStore.call("setChatQuickActionOptions",extras=data("kind" to "group","order" to groupOrder,"expected" to initialGroup))
  case(gs.getBoolean("ok")&&snap(actionsStore).getString(groupActions)==groupOrder&&snap(actionsStore).getString(personalActions)==personalOrder)
  case(HostSettingsStore(Context(actionsRaw.restart())).let{snap(it).getString(personalActions)==personalOrder&&snap(it).getString(groupActions)==groupOrder})
  val actionWrites=actionsRaw.writes
  for((kind,order,expected) in listOf(Triple("personal","3",personalOrder),Triple("group","4",groupOrder),Triple("personal","7",personalOrder),Triple("personal","0,0",personalOrder),Triple("personal","99",personalOrder),Triple("personal","",personalOrder)))
   denied{actionsStore.call("setChatQuickActionOptions",extras=data("kind" to kind,"order" to order,"expected" to expected))}
  denied{actionsStore.call("setChatQuickActionOptions",extras=data("kind" to "personal","order" to "0","expected" to "stale"))}
  denied{actionsStore.call("setChatQuickActionOptions",extras=data("kind" to "personal","order" to "0","expected" to personalOrder,"extra" to true))}
  case(actionsRaw.writes==actionWrites&&snap(actionsStore).getString(personalActions)==personalOrder)
  actionsRaw.fail=true
  val failedOrder=actionsStore.call("setChatQuickActionOptions",extras=data("kind" to "personal","order" to "0,20","expected" to personalOrder))
  case(!failedOrder.getBoolean("ok")&&snap(actionsStore).getString(personalActions)==personalOrder)
  actionsRaw.fail=false
  val changedOrder=actionsStore.call("setChatQuickActionOptions",extras=data("kind" to "personal","order" to "0,20","expected" to personalOrder))
  case(changedOrder.getBoolean("ok")&&HostSettingsStore(Context(actionsRaw.restart())).preferences.getString(personalActions,null)=="0,20")
  val malformedActions=FakePreferences().apply{seed(personalActions,"7,9,20");seed(groupActions,17)}
  val malformedActionStore=HostSettingsStore(Context(malformedActions))
  case(snap(malformedActionStore).getString(personalActions)=="-"&&snap(malformedActionStore).getString(groupActions)=="-")
  case(ChatQuickActionOptions.selectableActions.map{it.semantic}.toSet()==setOf(0,1,2,3,6,12,16,20,22))
  case(!ChatQuickActionOptions.allowed(ChatQuickActionOptions.Kind.PERSONAL,3)&&!ChatQuickActionOptions.allowed(ChatQuickActionOptions.Kind.GROUP,4))
  val orderDraft=ChatQuickActionOptions.Draft(ChatQuickActionOptions.Kind.PERSONAL,initialPersonal)
  case(orderDraft.move(20,-1)&&orderDraft.value()=="0,1,20,2"&&orderDraft.toggle(6)&&orderDraft.value()=="0,1,20,2,6")
  orderDraft.restore();case(orderDraft.value()==initialPersonal)
  for((key,oldOrder,canonical)in listOf(Triple(personalActions,"20,4,6,2,0","20,2,6,0"),Triple(groupActions,"20,2,6,3,0","20,2,6,3,0"))){
    val migratedRaw=FakePreferences().apply{seed(key,oldOrder)};val migrated=HostSettingsStore(Context(migratedRaw))
    case(snap(migrated).getString(key)==canonical)
    val kind=if(key==personalActions)"personal" else "group"
    val result=migrated.call("setChatQuickActionOptions",extras=data("kind" to kind,"order" to "0,20","expected" to canonical))
    case(result.getBoolean("ok")&&snap(migrated).getString(key)=="0,20")
    case(HostSettingsStore(Context(migratedRaw.restart())).preferences.getString(key,null)=="0,20")
   }
   val quickRaw=FakePreferences();val quickStore=HostSettingsStore(Context(quickRaw))
  case(!snap(quickStore).getBoolean(quickKey)&&quickRaw.writes==0)
  case(bit(quickStore,quickKey,true).getBoolean(quickKey))
  case(!snap(quickStore).getBoolean(lk)&&!snap(quickStore).getBoolean(rk)&&!snap(quickStore).getBoolean(wk))
  case(HostSettingsStore(Context(quickRaw.restart())).preferences.getBoolean(quickKey,false))
  quickRaw.fail=true;case(!bit(quickStore,quickKey,false).getBoolean("ok")&&snap(quickStore).getBoolean(quickKey))
  quickRaw.fail=false;case(!bit(quickStore,quickKey,false).getBoolean(quickKey))
  for(v in listOf<Any>("text",1,1L,1f))denied{quickStore.call("setBoolean",extras=data("key" to quickKey,"value" to v))}
  println("PASS $checks real HostSettingsStore + ModuleTheme + WechatThemeOptions + FeatureOptions + GameEmojiRules JVM assertions (Android substitutes; not device/disk/LSPosed tests)")
}''')
compiler = artifact('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
stdlib = artifact('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
coroutines = artifact('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
annotations = artifact('org.jetbrains', 'annotations', '13.0')
reflect = artifact('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
runtime = ':'.join([str(classes), stdlib, annotations, str(args.json_jar)])
payment_sources = [payment_dir / n for n in ['RedPacketSettings.kt', 'RedPacketRuleConfig.kt',
    'PaymentTemplateTimeFormatter.kt', 'AutoTransferSettings.kt', 'TransferRuleConfig.kt',
    'PaymentPreferenceSchema.kt','PaymentSettingsSnapshot.kt']]
subprocess.run(['java', '-cp', ':'.join([compiler, stdlib, coroutines, annotations, reflect]),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21',
                '-classpath', runtime, '-d', str(classes), str(mock), str(test),
                str(root / 'app/src/main/java/com/luckycry/blackearstud/config/HostSettingsStore.kt'),
                str(root / 'app/src/main/java/com/luckycry/blackearstud/config/FeatureOptions.kt'),
                 str(root / 'app/src/main/java/com/luckycry/blackearstud/config/MemberTitleOptions.kt'),
                 str(root / 'app/src/main/java/com/luckycry/blackearstud/config/MomentsOptions.kt'),
                  str(root / 'app/src/main/java/com/luckycry/blackearstud/config/RecallStyleOptions.kt'),
                   str(root / 'app/src/main/java/com/luckycry/blackearstud/config/ModuleTheme.kt'),
                    str(root / 'app/src/main/java/com/luckycry/blackearstud/config/WechatThemeOptions.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/ChatQuickActionOptions.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/WebMenuOptions.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/ModuleColorOptions.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/MomentsTimeOptions.kt')] + [str(p) for p in payment_sources], check=True)
subprocess.run(['java', '-cp', runtime, 'LocalSettingsTestKt'], check=True)
print('Temporary JVM substitute test output:', work)
