#!/usr/bin/env python3
"""Compile actual feedback and red-packet rules against synthetic Android services.
Real org.json runtime required. No phone, host, account, message, network or financial operations.
Desktop org.json does NOT certify Android libcore JSONObject behavior; this suite records that limitation.
"""
from pathlib import Path
import argparse,hashlib,os,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[1]
STUBS={
'Prefs.kt':'''package android.content
interface SharedPreferences {
 fun getBoolean(k:String,d:Boolean):Boolean;fun getInt(k:String,d:Int):Int;fun getLong(k:String,d:Long):Long;fun getString(k:String,d:String?):String?;fun contains(k:String):Boolean
 fun edit():Editor;fun registerOnSharedPreferenceChangeListener(l:OnSharedPreferenceChangeListener);fun unregisterOnSharedPreferenceChangeListener(l:OnSharedPreferenceChangeListener)
 fun interface OnSharedPreferenceChangeListener {fun onSharedPreferenceChanged(p:SharedPreferences,k:String?)}
 interface Editor {fun putString(k:String,v:String?):Editor;fun commit():Boolean}
}
class FakePreferences:SharedPreferences {
 val data=linkedMapOf<String,Any>();val listeners=mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>();var fail=false;var readFail=false;var commits=0
 override fun getBoolean(k:String,d:Boolean)=data[k] as? Boolean?:d
 override fun getInt(k:String,d:Int)=data[k] as? Int?:d
 override fun getLong(k:String,d:Long)=data[k] as? Long?:d
 override fun getString(k:String,d:String?):String? {if(readFail)error("synthetic private read failure");return data[k] as? String?:d}
 override fun contains(k:String)=data.containsKey(k)
 override fun edit()=object:SharedPreferences.Editor {val pending=linkedMapOf<String,String?>();override fun putString(k:String,v:String?)=apply{pending[k]=v};override fun commit():Boolean{commits++;if(fail)return false;pending.forEach{(k,v)->if(v==null)data.remove(k)else data[k]=v};return true}}
 override fun registerOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listeners+=l}
 override fun unregisterOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listeners-=l}
 fun change(k:String,v:Any){data[k]=v;listeners.toList().forEach{it.onSharedPreferenceChanged(this,k)}}
}
open class Context {
 companion object {const val MODE_PRIVATE=0}
 val stats=FakePreferences();val nm=android.app.NotificationManager();val packageName="synthetic.wechat";val applicationInfo=android.content.pm.ApplicationInfo();val packageManager=android.content.pm.PackageManager()
 var notificationsAllowed=true;var vibrationAllowed=true;var statsOpenFailure=false
 fun getSharedPreferences(n:String,m:Int):SharedPreferences {check(n=="blackearstud_payment_feedback_stats_v1");if(statsOpenFailure)error("synthetic stats file open failure");return stats}
 fun checkSelfPermission(p:String)=if(p==android.Manifest.permission.POST_NOTIFICATIONS&&!notificationsAllowed||p==android.Manifest.permission.VIBRATE&&!vibrationAllowed)-1 else 0
 fun checkUriPermission(u:android.net.Uri,p:Int,id:Int,f:Int)=0
 fun <T> getSystemService(c:Class<T>):T?=if(c==android.app.NotificationManager::class.java)c.cast(nm)else null
}
class Intent {fun addFlags(flags:Int)=this;companion object {const val FLAG_ACTIVITY_NEW_TASK=1;const val FLAG_GRANT_READ_URI_PERMISSION=2}}
''',
'App.kt':'''package android.app
class Application:android.content.Context()
class Notification(val title:String,val text:String) {
 companion object {const val VISIBILITY_PRIVATE=0}
 class BigTextStyle {fun bigText(t:String)=this}
 class Builder(c:android.content.Context,id:String) {var title="";var text=""
 fun setSmallIcon(i:Int)=this;fun setContentTitle(t:String)=apply{title=t};fun setContentText(t:String)=apply{text=t};fun setStyle(s:BigTextStyle)=this;fun setAutoCancel(b:Boolean)=this;fun setVisibility(i:Int)=this;fun setContentIntent(p:PendingIntent)=this;fun build()=Notification(title,text)}
}
class NotificationChannel(val id:String,val name:String,var importance:Int) {var vibrationPattern:LongArray?=null;fun setSound(u:android.net.Uri?,a:android.media.AudioAttributes?){};fun enableVibration(b:Boolean){}}
class NotificationManager {companion object {const val IMPORTANCE_HIGH=4;const val IMPORTANCE_NONE=0};val posted=mutableListOf<Notification>();val channels=mutableMapOf<String,NotificationChannel>();var enabled=true
 fun areNotificationsEnabled()=enabled;fun createNotificationChannel(c:NotificationChannel){channels.putIfAbsent(c.id,c)};fun getNotificationChannel(id:String)=channels[id];fun notify(tag:String,id:Int,n:Notification){posted+=n}}
class PendingIntent {companion object {const val FLAG_UPDATE_CURRENT=1;const val FLAG_IMMUTABLE=2;fun getActivity(c:android.content.Context,i:Int,x:android.content.Intent,f:Int)=PendingIntent()}}
''',
'Os.kt':'''package android.os
class Looper {companion object {val main=Looper();@JvmStatic fun getMainLooper()=main}}
object SystemClock {var now=10000L;@JvmStatic fun elapsedRealtime()=now}
object Build {object VERSION {@JvmField var SDK_INT=35}}
object Process {@JvmStatic fun myPid()=1;@JvmStatic fun myUid()=1}
class VibrationEffect
class Vibrator
class Handler(val looper:Looper) {
 private data class Entry(val owner:Handler,val at:Long,val order:Long,val r:Runnable)
 fun post(r:Runnable)=postDelayed(r,0)
 fun postDelayed(r:Runnable,d:Long):Boolean {queue.add(Entry(this,SystemClock.now+d,sequence++,r));return true}
 fun removeCallbacksAndMessages(t:Any?){queue.removeAll{it.owner===this}}
 companion object {private val queue=mutableListOf<Entry>();private var sequence=0L
 fun drain(){var count=0;while(true){val e=queue.filter{it.at<=SystemClock.now}.minWithOrNull(compareBy<Entry>{it.at}.thenBy{it.order})?:return;queue.remove(e);check(++count<10000);e.r.run()}}
 fun advance(ms:Long){SystemClock.now+=ms;drain()};fun reset(){queue.clear();sequence=0;SystemClock.now=10000}}
}
''',
'Media.kt':'''package android.media
class AudioAttributes {companion object {const val USAGE_NOTIFICATION=1;const val CONTENT_TYPE_SONIFICATION=2;const val USAGE_MEDIA=3;const val CONTENT_TYPE_SPEECH=4};class Builder {fun setUsage(i:Int)=this;fun setContentType(i:Int)=this;fun build()=AudioAttributes()}}
class Ringtone {var audioAttributes:AudioAttributes?=null;fun play(){fake.Env.sounds++};fun stop(){}}
object RingtoneManager {const val TYPE_NOTIFICATION=1;@JvmStatic fun getDefaultUri(i:Int)=android.net.Uri.parse("content://tone");@JvmStatic fun getRingtone(c:android.content.Context,u:android.net.Uri):Ringtone?=Ringtone()}
''',
'Tts.kt':'''package android.speech.tts
class Voice(val locale:java.util.Locale,val isNetworkConnectionRequired:Boolean)
class TextToSpeech(c:android.content.Context,cb:(Int)->Unit) {val voices:Set<Voice>?=setOf(Voice(java.util.Locale.CHINESE,false));init{android.os.Handler(android.os.Looper.getMainLooper()).post{cb(SUCCESS)}}
 fun setVoice(v:Voice)=SUCCESS;fun setAudioAttributes(a:android.media.AudioAttributes){};fun speak(t:String,q:Int,b:Any?,id:String):Int{fake.Env.speeches+=t;return SUCCESS};fun stop(){};fun shutdown(){}
 companion object {const val SUCCESS=0;const val ERROR=-1;const val QUEUE_ADD=1}}
''',
'Other.kt':'''package android
object Manifest {object permission {const val POST_NOTIFICATIONS="notify";const val VIBRATE="vibrate"}}
object R {object drawable {const val ic_dialog_info=1}}
''',
'Pm.kt':'''package android.content.pm
class ApplicationInfo {val icon=1}
class PackageManager {companion object {const val PERMISSION_GRANTED=0};fun getLaunchIntentForPackage(p:String):android.content.Intent?=null}
''',
'Uri.kt':'''package android.net
class Uri(val value:String) {val scheme get()=value.substringBefore(':');val authority get()=value.substringAfter("://").substringBefore('/');companion object {@JvmStatic fun parse(s:String)=Uri(s)}}
''',
'Text.kt':'''package android.text
object TextUtils {@JvmStatic fun isEmpty(s:CharSequence?)=s==null||s.isEmpty()}
''',
'Toast.kt':'''package android.widget
class Toast(val text:String) {fun show(){fake.Env.toasts+=text};companion object {const val LENGTH_SHORT=0;@JvmStatic fun makeText(c:android.content.Context,t:String,l:Int)=Toast(t)}}
''',
'Env.kt':'''package fake
object Env {var account="account";val toasts=mutableListOf<String>();val speeches=mutableListOf<String>();var sounds=0;fun reset(){account="account";toasts.clear();speeches.clear();sounds=0;android.os.Handler.reset()}}
''',
'Wrappers.kt':'''package com.luckycry.blackearstud.payment
internal class PaymentServices80(l:ClassLoader){fun account()=fake.Env.account}
internal class PaymentDisplayNames80(l:ClassLoader){fun display(t:String,s:String)="label:$s"}
internal object RedPacketParser {@JvmStatic fun normalizeUsername(s:String?)=s?.trim().orEmpty()}
internal class PaymentMediaReply80 {enum class Outcome {ACCEPTED,SUBMITTED_UNKNOWN,NOT_SUBMITTED}}
internal class PaymentPacketRuntime {data class PacketResult(val talker:String,val sender:String,val sendId:String,val nativeUrl:String,val amount:String,val success:Boolean,val error:String,val rule:RedPacketEffectiveRule,val response:org.json.JSONObject?=null,val account:String="account",val outcomeUnknown:Boolean=false)}
internal class PaymentGiftRuntime {data class GiftResult(val orderId:String,val success:Boolean?,val account:String)}
internal class PaymentTransferRuntime {data class TransferResult(val talker:String,val sender:String,val info:TransferInfo,val rule:TransferRule,val refunded:Boolean,val success:Boolean,val error:String,val account:String,val outcomeUnknown:Boolean=false)}
internal data class TransferInfo(val transactionId:String="",val transId:String="",val totalFee:Int=0)
internal class TransferRule {val enabled=true;val notifySystemEnabled=false;val notifyToastEnabled=false;val notifySoundEnabled=false;val notifySoundMode=0;val notifyVibrateEnabled=false;val notifySoundUri="";val notifyText="";val notifyToastText="";val announceEnabled=false;val announceText="";fun replyStepsFor(g:Boolean)=emptyList<RedPacketReplyStep>()}
internal object AutoTransferSettings {const val KEY_ENABLE="transfer_auto_enable";const val KEY_TIME_FORMAT="transfer_time_format"}
'''
}
def artifact(cache,g,n,v):
 hits=list((cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(hits)==1,(n,hits)
 return str(hits[0])
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);p.add_argument('--json-jar',type=Path,required=True);a=p.parse_args()
 assert a.json_jar.is_file()
 pay=ROOT/'app/src/main/java/com/luckycry/blackearstud/payment';names=['PaymentFeedbackRuntime.kt','RedPacketRuleConfig.kt','RedPacketSettings.kt','PaymentTemplateTimeFormatter.kt','PaymentResponsePolicy.kt'];sources=[pay/n for n in names]
 before={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sources}
 std=artifact(a.cache,'org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=artifact(a.cache,'org.jetbrains','annotations','13.0')
 compiler=os.pathsep.join([artifact(a.cache,'org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,artifact(a.cache,'org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),artifact(a.cache,'org.jetbrains.kotlin','kotlin-reflect','1.6.10')])
 with tempfile.TemporaryDirectory(prefix='blackearstud-feedback-') as tmp:
  w=Path(tmp);stubs=[]
  for n,s in STUBS.items():f=w/n;f.write_text(s);stubs.append(str(f))
  classes=w/'classes';classes.mkdir();cp=os.pathsep.join([str(classes),std,ann,str(a.json_jar)])
  subprocess.run(['java','-Xmx512m','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(classes),*[str(p) for p in sources],*stubs,str(ROOT/'tests/payment-feedback.test.kt')],check=True,timeout=120)
  subprocess.run(['java','-Xmx256m','-cp',cp,'com.luckycry.blackearstud.payment.Payment_feedback_testKt'],check=True,timeout=45)
 assert before=={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sources},'Production changed during compilation/test; rerun current snapshot'
 print('Actual feedback + red rules/settings/time formatter compiled; real org.json runtime, synthetic Android/services/result wrappers. NOT Android JSONObject parity, host callbacks, device or financial verification.')
if __name__=='__main__':main()
