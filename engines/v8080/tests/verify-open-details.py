#!/usr/bin/env python3
"""Compile/test the real confirmation dialog using Android/native JVM substitutes.

No Gradle, installation, phone, network or actual clipboard/profile access.
"""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
actual=root/'app/src/main/java/com/luckycry/blackearstud/xposed/OpenDetailsDialog.kt'
def jar(g,n,v):
 found=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'))
 assert len(found)==1,(n,found)
 return str(found[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=jar('org.jetbrains','annotations','13.0')
reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
command=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
stubs={
'android/R.java':'package android;public final class R{public static class style{public static final int Theme_DeviceDefault_Light_Dialog_Alert=1;}}',
'android/content/SharedPreferences.java':'package android.content;public interface SharedPreferences{boolean getBoolean(String k,boolean fallback);}',
'android/util/DisplayMetrics.java':'package android.util;public class DisplayMetrics{public float density=1f;}',
'android/content/res/Resources.java':'package android.content.res;public class Resources{private final android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();public android.util.DisplayMetrics getDisplayMetrics(){return metrics;}}',
'android/content/Context.java':'package android.content;public class Context{private final android.content.res.Resources resources=new android.content.res.Resources();public android.content.res.Resources getResources(){return resources;}}',
'android/content/Intent.java':'''package android.content;import java.util.*;public class Intent{public final Context owner;public final Class<?> page;public final Map<String,String> extras=new HashMap<>();public int flags;public Intent(Context c,Class<?> p){owner=c;page=p;}public Intent putExtra(String k,String v){extras.put(k,v);return this;}}''',
'android/content/DialogInterface.java':'''package android.content;public interface DialogInterface{interface OnDismissListener{void onDismiss(DialogInterface d);}interface OnClickListener{void onClick(DialogInterface d,int w);}}''',
'android/os/Bundle.java':'package android.os;public class Bundle{}',
'android/app/Application.java':'''package android.app;import java.util.*;public class Application extends android.content.Context{public final List<ActivityLifecycleCallbacks> callbacks=new ArrayList<>();public int registered,unregistered;public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){callbacks.add(c);registered++;}public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){callbacks.remove(c);unregistered++;}public void stop(Activity a){for(ActivityLifecycleCallbacks c:new ArrayList<>(callbacks))c.onActivityStopped(a);}public void destroy(Activity a){for(ActivityLifecycleCallbacks c:new ArrayList<>(callbacks))c.onActivityDestroyed(a);}public interface ActivityLifecycleCallbacks{void onActivityStopped(Activity a);void onActivityDestroyed(Activity a);void onActivityCreated(Activity a,android.os.Bundle b);void onActivityStarted(Activity a);void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivitySaveInstanceState(Activity a,android.os.Bundle b);}}''',
'android/app/Activity.java':'''package android.app;import java.util.*;public class Activity extends android.content.Context{public final Application app=new Application();public boolean finishing,destroyed,failStart;public final List<android.content.Intent> launches=new ArrayList<>();public Application getApplication(){return app;}public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public void startActivity(android.content.Intent i){launches.add(i);if(failStart)throw new SecurityException("PRIVATE_ID content://PRIVATE_URI");}}''',
'android/graphics/Color.java':'package android.graphics;public class Color{public static final int WHITE=-1;public static int parseColor(String s){return (int)Long.parseLong(s.substring(1),16);}}',
'android/graphics/Typeface.java':'package android.graphics;public class Typeface{public static final Typeface DEFAULT=new Typeface();public static final int NORMAL=0;public static Typeface create(Typeface t,int style){return new Typeface();}}',
'android/graphics/drawable/Drawable.java':'package android.graphics.drawable;public class Drawable{}',
'android/graphics/drawable/GradientDrawable.java':'''package android.graphics.drawable;public class GradientDrawable extends Drawable{public int color;public float radius;public void setColor(int c){color=c;}public void setCornerRadius(float r){radius=r;}public float getCornerRadius(){return radius;}}''',
'android/text/InputFilter.java':'package android.text;public interface InputFilter{public static class LengthFilter implements InputFilter{public final int max;public LengthFilter(int m){max=m;}}}',
'android/text/InputType.java':'package android.text;public class InputType{public static final int TYPE_CLASS_TEXT=1,TYPE_TEXT_FLAG_NO_SUGGESTIONS=524288;}',
'android/view/View.java':'''package android.view;public class View{public static final int VISIBLE=0,GONE=8;public final android.content.Context context;public int visibility=VISIBLE;public android.graphics.drawable.Drawable background;private OnClickListener click;public View(android.content.Context c){context=c;}public void setPadding(int l,int t,int r,int b){}public void setVisibility(int v){visibility=v;}public int getVisibility(){return visibility;}public void setBackground(android.graphics.drawable.Drawable d){background=d;}public android.graphics.drawable.Drawable getBackground(){return background;}public void setOnClickListener(OnClickListener l){click=l;}public boolean performClick(){if(click!=null)click.onClick(this);return true;}public interface OnClickListener{void onClick(View v);}}''',
'android/view/Window.java':'package android.view;public class Window{public android.graphics.drawable.Drawable background;public void setBackgroundDrawable(android.graphics.drawable.Drawable d){background=d;}}',
'android/widget/TextView.java':'''package android.widget;public class TextView extends android.view.View{public CharSequence text="",hint="";public int textColor,hintColor;public float textSize;public android.graphics.Typeface typeface;public TextView(android.content.Context c){super(c);}public void setText(CharSequence s){text=s;}public CharSequence getText(){return text;}public void setHint(CharSequence s){hint=s;}public CharSequence getHint(){return hint;}public void setTextColor(int c){textColor=c;}public void setHintTextColor(int c){hintColor=c;}public void setTextSize(float s){textSize=s;}public float getTextSize(){return textSize;}public android.graphics.Typeface getTypeface(){return typeface;}public void setTypeface(android.graphics.Typeface t){typeface=t;}}''',
'android/widget/EditText.java':'''package android.widget;public class EditText extends TextView{public boolean singleLine;public int inputType;public android.text.InputFilter[] filters;public EditText(android.content.Context c){super(c);}public void setSingleLine(boolean b){singleLine=b;}public void setInputType(int t){inputType=t;}public int getInputType(){return inputType;}public void setFilters(android.text.InputFilter[] f){filters=f;}public android.text.InputFilter[] getFilters(){return filters;}}''',
'android/widget/Button.java':'package android.widget;public class Button extends TextView{public Button(android.content.Context c){super(c);}}',
'android/widget/LinearLayout.java':'''package android.widget;import java.util.*;public class LinearLayout extends android.view.View{public static final int VERTICAL=1;public int orientation;public final List<android.view.View> children=new ArrayList<>();public LinearLayout(android.content.Context c){super(c);}public int getOrientation(){return orientation;}public void setOrientation(int o){orientation=o;}public void addView(android.view.View v,LayoutParams p){children.add(v);}public static class LayoutParams{public final int w,h;public LayoutParams(int a,int b){w=a;h=b;}}}''',
'android/app/AlertDialog.java':'''package android.app;import android.content.*;import android.widget.*;import android.view.*;public class AlertDialog implements DialogInterface{public static final int BUTTON_POSITIVE=-1,BUTTON_NEGATIVE=-2;public static AlertDialog latest;public static int shows;public final Activity owner;public final Button positive,negative;public android.view.View content;public CharSequence title;private boolean showing;public boolean deferDismiss,pendingDismiss;private DialogInterface.OnDismissListener dismiss;private final Window window=new Window();public AlertDialog(Activity a){owner=a;positive=new Button(a);negative=new Button(a);negative.setOnClickListener(v->dismiss());}public void setOnDismissListener(DialogInterface.OnDismissListener l){dismiss=l;}public void show(){latest=this;shows++;showing=true;}public boolean isShowing(){return showing;}public void dismiss(){boolean old=showing;showing=false;if(old&&dismiss!=null){if(deferDismiss)pendingDismiss=true;else dismiss.onDismiss(this);}}public void flushDismiss(){if(pendingDismiss){pendingDismiss=false;dismiss.onDismiss(this);}}public Window getWindow(){return window;}public Button getButton(int which){return which==BUTTON_POSITIVE?positive:negative;}public static class Builder{private final AlertDialog dialog;public Builder(Activity a,int theme){dialog=new AlertDialog(a);}public Builder setTitle(CharSequence s){dialog.title=s;return this;}public Builder setView(View v){dialog.content=v;return this;}public Builder setPositiveButton(CharSequence s,DialogInterface.OnClickListener l){dialog.positive.setText(s);return this;}public Builder setNegativeButton(CharSequence s,DialogInterface.OnClickListener l){dialog.negative.setText(s);return this;}public AlertDialog create(){return dialog;}}}''',
'com/tencent/mm/plugin/profile/ui/ContactInfoUI.java':'package com.tencent.mm.plugin.profile.ui;public class ContactInfoUI extends android.app.Activity{}',
'com/tencent/mm/chatroom/ui/ChatroomInfoUI.java':'package com.tencent.mm.chatroom.ui;public class ChatroomInfoUI extends android.app.Activity{}'
}
test=r'''package com.luckycry.blackearstud.xposed
import android.app.*
import android.content.*
import android.view.*
import android.widget.*
private var checks=0
private fun verify(ok:Boolean,label:String){check(ok){"details check $checks: $label"};checks++}
private class Prefs:SharedPreferences {var enabled=true;var fail=false;override fun getBoolean(k:String,d:Boolean):Boolean {verify(k=="plus_open_details_enabled"&&!d,"sole independent default-off switch");if(fail)error("PRIVATE_PREFS");return enabled}}
private class Loader(val reject:Boolean=false):ClassLoader(ClassLoader.getSystemClassLoader()){val reads=mutableListOf<String>();override fun loadClass(n:String):Class<*> {reads+=n;return if(reject&&n.startsWith("com.tencent.mm"))String::class.java else super.loadClass(n)}}
private fun input(d:AlertDialog)=(d.content as LinearLayout).children[0] as EditText
private fun positive(d:AlertDialog)=d.getButton(AlertDialog.BUTTON_POSITIVE)
private fun negative(d:AlertDialog)=d.getButton(AlertDialog.BUTTON_NEGATIVE)
fun main(){
 val p=Prefs();val reports=mutableListOf<String>();val sink:(String,Throwable?)->Unit={s,e->reports+=s+":"+(e?.stackTraceToString().orEmpty())}
 val loader=Loader();val a=Activity()
 p.enabled=false;val shows=AlertDialog.shows;OpenDetailsDialog.show(a,loader,p,sink)
 verify(AlertDialog.shows==shows&&a.launches.isEmpty()&&a.app.callbacks.isEmpty(),"disabled no dialog/navigation/lifecycle side effect")
 OpenDetailsDialog.show(a,loader,null,sink);verify(AlertDialog.shows==shows,"null prefs default off")
 p.enabled=true
 for(value in listOf("wxid_a","old-user_1.2","a@openim","a".repeat(512),"  wxid_trim  ")){
  OpenDetailsDialog.show(a,loader,p,sink);val d=AlertDialog.latest
  verify(d.isShowing&&d.title=="打开详情"&&input(d).hint=="输入好友 ID 或群 ID","native normal dialog with ID input")
  verify(input(d).singleLine&&(input(d).filters[0] as android.text.InputFilter.LengthFilter).max==512,"single line bounded input")
  verify(a.app.callbacks.size==1,"one owned lifecycle observer")
  val before=a.launches.size;input(d).setText(value);positive(d).performClick()
  val intent=a.launches.last()
  verify(a.launches.size==before+1&&intent.owner===a&&intent.page.name=="com.tencent.mm.plugin.profile.ui.ContactInfoUI","confirm explicit native friend page/current instance")
  verify(intent.extras==mapOf("Contact_User" to value.trim(' '))&&intent.flags==0,"only real ID extra, no task/cross-user flags")
  verify(!d.isShowing&&a.app.callbacks.isEmpty(),"confirmation dismisses and cleans observer")
  positive(d).performClick();verify(a.launches.size==before+1,"stale confirm does not open twice")
 }
 for(value in listOf("123@chatroom","123@im.chatroom")){
  OpenDetailsDialog.show(a,loader,p,sink);val d=AlertDialog.latest;val before=a.launches.size
  input(d).setText(value);positive(d).performClick();val intent=a.launches.last()
  verify(a.launches.size==before+1&&intent.page.name=="com.tencent.mm.chatroom.ui.ChatroomInfoUI"&&intent.extras==mapOf("RoomInfo_Id" to value),"group suffix routes only native group profile")
 }
 verify(loader.reads.all{it in listOf("com.tencent.mm.plugin.profile.ui.ContactInfoUI","com.tencent.mm.chatroom.ui.ChatroomInfoUI")},"no arbitrary loader or URI routes")
 val bad=listOf(""," ","昵称","nickname space","x\ny","x\ty","x\u0000y","x\u007fy","http://example.test","intent:#Intent;end","a/b","a:b","a%20b","a?b","a#b","@chatroom","@im.chatroom","x".repeat(513))
 OpenDetailsDialog.show(a,loader,p,sink);val invalid=AlertDialog.latest;val before=a.launches.size;val reads=loader.reads.size
 for(value in bad){input(invalid).setText(value);positive(invalid).performClick();verify(invalid.isShowing&&a.launches.size==before,"invalid input never navigates: ${bad.indexOf(value)}")}
 verify(loader.reads.size==reads,"invalid input does not load native page")
 val error=(invalid.content as LinearLayout).children[1] as TextView
 verify(error.visibility==View.VISIBLE&&error.text.toString().startsWith("请输入有效"),"invalid error stays in dialog")
 negative(invalid).performClick();positive(invalid).performClick()
 verify(!invalid.isShowing&&a.launches.size==before&&a.app.callbacks.isEmpty(),"cancel plus stale event never navigates")
 // Android may dispatch onDismiss later than isShowing becomes false.
 OpenDetailsDialog.show(a,loader,p,sink);val deferred=AlertDialog.latest;input(deferred).setText("wxid_valid");deferred.deferDismiss=true
 deferred.dismiss();positive(deferred).performClick()
 verify(a.launches.size==before&&!deferred.isShowing,"dismissed-but-callback-pending cannot launch from stale click")
 deferred.flushDismiss();verify(a.app.callbacks.isEmpty(),"deferred dismiss eventually cleans observer")
 // One foreground dialog; no duplicated windows or lifecycle owners.
 OpenDetailsDialog.show(a,loader,p,sink);val existing=AlertDialog.latest;val count=AlertDialog.shows
 OpenDetailsDialog.show(a,loader,p,sink);verify(AlertDialog.shows==count&&AlertDialog.latest===existing,"duplicate click reuses showing dialog")
 input(existing).setText("wxid_valid");p.enabled=false;positive(existing).performClick()
 verify(!existing.isShowing&&a.launches.size==before&&a.app.callbacks.isEmpty(),"disabled while open fail-closed")
 p.enabled=true
 for(mode in listOf("stop","destroy","finishing","destroyed")){
  val owner=Activity();OpenDetailsDialog.show(owner,loader,p,sink);val d=AlertDialog.latest;input(d).setText("wxid_valid")
  when(mode){"stop"->owner.app.stop(owner);"destroy"->owner.app.destroy(owner);"finishing"->owner.finishing=true;else->owner.destroyed=true}
  positive(d).performClick();verify(owner.launches.isEmpty()&&!d.isShowing&&owner.app.callbacks.isEmpty(),"stale/lost owner cleanup $mode")
 }
 for(owner in listOf(Activity().apply{finishing=true},Activity().apply{destroyed=true})){
  val n=AlertDialog.shows;OpenDetailsDialog.show(owner,loader,p,sink);verify(AlertDialog.shows==n,"cannot show on dead owner")
 }
 p.fail=true;val n=AlertDialog.shows;OpenDetailsDialog.show(a,loader,p,sink);verify(AlertDialog.shows==n,"prefs exception disables dialog")
 p.fail=false
 val wrongOwner=Activity();OpenDetailsDialog.show(wrongOwner,Loader(true),p,sink);val wrong=AlertDialog.latest;input(wrong).setText("wxid_private");positive(wrong).performClick()
 verify(wrongOwner.launches.isEmpty()&&!wrong.isShowing&&wrongOwner.app.callbacks.isEmpty(),"wrong native type no navigation and cleaned")
 val thrown=Activity().apply{failStart=true};OpenDetailsDialog.show(thrown,loader,p,sink);val failed=AlertDialog.latest;input(failed).setText("wxid_private");positive(failed).performClick();positive(failed).performClick()
 verify(thrown.launches.size==1&&!failed.isShowing&&thrown.app.callbacks.isEmpty(),"uncertain native start is not retried")
 verify(reports.size==2&&reports.none{it.contains("PRIVATE_")||it.contains("wxid_private")||it.contains("content://")},"bounded fixed error stages/classes, no ID/raw exception")
 verify(a.app.registered==a.app.unregistered,"no observer leak on success/cancel/disabled")
 println("PASS $checks real OpenDetailsDialog JVM assertions (Android/native UI substitutes, not WeChat)")
}
'''
with tempfile.TemporaryDirectory(prefix='blackearstud-open-details-') as tmp:
 work=Path(tmp);src=work/'src';classes=work/'classes';classes.mkdir()
 for name,text in stubs.items():
  path=src/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text)
 subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 fixture=src/'OpenDetailsTest.kt';fixture.write_text(test)
 runtime=':'.join([str(classes),stdlib,annotations])
 subprocess.run(command+['-classpath',runtime,'-d',str(classes),str(actual),str(fixture)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.OpenDetailsTestKt'],check=True)
 if a.android_jar:
  real=work/'real';real.mkdir()
  subprocess.run(command+['-classpath',':'.join([str(a.android_jar),stdlib,annotations]),'-d',str(real),str(actual)],check=True)
  print('PASS real Android SDK OpenDetailsDialog Kotlin compile')
text=actual.read_text()
for forbidden in ('contentResolver','getSharedPreferences','sendBroadcast','PendingIntent','ClipboardManager','getParcelableExtra','startActivityForResult','setClassName'):
 assert forbidden not in text,forbidden
assert text.count('owner.startActivity(intent)')==1
assert 'Contact_User' in text and 'RoomInfo_Id' in text and 'plus_open_details_enabled' in text
print('BOUNDARY: only explicit confirmation starts same-app native profiles; WeChat enforces permissions/existence.')
print('BOUNDARY: no real Android Dialog rendering, lifecycle dispatch, LSPosed or device verification.')
