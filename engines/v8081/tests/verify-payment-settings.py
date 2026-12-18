#!/usr/bin/env python3
"""Compile real payment data/config sources. Android prefs/context/text APIs are substitutes.
No hooks, WeChat, APK/JNI, transactions or Gradle are executed.
"""
from pathlib import Path
import argparse, subprocess, tempfile, os
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--json-jar',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
assert a.json_jar.is_file(),'A real org.json runtime dependency is required, not android.jar stubs'
work=Path(tempfile.mkdtemp(prefix='blackearstud-payment-models-'));src=work/'src';classes=work/'classes';classes.mkdir()
def put(name,text):
 q=src/name;q.parent.mkdir(parents=True,exist_ok=True);q.write_text(text);return q
def artifact(group,name,version):
 q=list((a.cache/group/name/version).glob(f'*/{name}-{version}.jar'))
 if len(q)!=1:raise RuntimeError(f'Expected one cached {name} {version}')
 return str(q[0])
stubs={
'android/content/Context.java':'package android.content; public class Context {}',
'android/text/TextUtils.java':'package android.text; public class TextUtils { public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;} }',
'android/content/SharedPreferences.java':'''package android.content; import java.util.*;
public interface SharedPreferences {
 Map<String,?> getAll();boolean contains(String k);boolean getBoolean(String k,boolean d);String getString(String k,String d);
 int getInt(String k,int d);long getLong(String k,long d);Editor edit();
 interface Editor {Editor putBoolean(String k,boolean v);Editor putInt(String k,int v);Editor putLong(String k,long v);
 Editor putString(String k,String v);void apply();boolean commit();}
}'''}
java=[put(n,t) for n,t in stubs.items()]
payment=root/'app/src/main/java/com/luckycry/blackearstud/payment'
java += [payment/'XmlValueReader.java',payment/'RedPacketParser.java']
subprocess.run(['javac','-d',str(classes)]+list(map(str,java)),check=True)
compiler=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=artifact('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=artifact('org.jetbrains','annotations','13.0')
reflect=artifact('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
names=['RedPacketRuleConfig.kt','PaymentTemplateTimeFormatter.kt','RedPacketSettings.kt','TransferRuleConfig.kt',
'AutoTransferSettings.kt','TransferMessageParser.kt','GiftSettings.kt','FakeWalletBalanceSettings.kt','RedPacketState.kt',
'PaymentPreferenceSchema.kt','RedPacketFilter.kt','PaymentAttemptJournal.kt','PaymentOwnedMediaFile.kt','PaymentAmrNb.kt','PaymentXmlCardPolicy.kt','PaymentResponsePolicy.kt','PaymentTransferAccounts.kt','PaymentJsonSnapshot.kt','PaymentSettingsSnapshot.kt','PaymentPcmWave.kt','PaymentTransferAccountChoices.kt','PaymentFavoriteCachedMedia.kt']
cp=os.pathsep.join([str(classes),str(a.json_jar),stdlib,annotations])
subprocess.run(['java','-cp',os.pathsep.join([compiler,stdlib,coroutines,annotations,reflect]),
'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(classes)]+
[str(payment/n) for n in names]+[str(root/'tests/payment-settings.test.kt'),str(root/'tests/payment-journal.test.kt'),str(root/'tests/payment-owned-media.test.kt'),str(root/'tests/payment-amr-nb.test.kt'),str(root/'tests/payment-xml-card.test.kt'),str(root/'tests/payment-response-policy.test.kt'),str(root/'tests/payment-transfer-accounts.test.kt'),str(root/'tests/payment-json-snapshot.test.kt'),str(root/'tests/payment-save-token.test.kt'),str(root/'tests/payment-pcm-wave.test.kt'),str(root/'tests/payment-account-choices.test.kt'),str(root/'tests/payment-favorite-cache.test.kt')],check=True)
subprocess.run(['java','-cp',cp,'Payment_settings_testKt'],check=True)
subprocess.run(['java','-cp',cp,'Payment_journal_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_owned_media_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_amr_nb_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_xml_card_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_response_policy_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_transfer_accounts_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_json_snapshot_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_save_token_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_pcm_wave_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_account_choices_testKt'],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_favorite_cache_testKt'],check=True)
print('Compiled real payment models, policies, formats and cached-favorite sources in',work)
