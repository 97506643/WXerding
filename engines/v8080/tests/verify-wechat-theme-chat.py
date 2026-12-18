#!/usr/bin/env python3
"""Real theme chat runtime callbacks with Android/native substitutes; no device/DB/network."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);p.add_argument('--api-jar',type=Path,required=True);p.add_argument('--android-jar',type=Path,required=True);a=p.parse_args();root=Path(__file__).resolve().parents[1];base=root/'app/src/main/java/com/luckycry/blackearstud/xposed';actual=[base/'WechatThemeChatRuntime.kt',base/'WechatThemeSnapshot.kt']
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1;return str(f[0])
std=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0');cmd=['java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
stubs={
'android/content/res/ColorStateList.java':'package android.content.res;public class ColorStateList{public final int color;public ColorStateList(int c){color=c;}public static ColorStateList valueOf(int c){return new ColorStateList(c);}}',
'android/content/res/Resources.java':'package android.content.res;public class Resources{}',
'android/graphics/Bitmap.java':'package android.graphics;public class Bitmap{public boolean recycled;public boolean isRecycled(){return recycled;}}',
'android/graphics/Rect.java':'package android.graphics;public class Rect{}',
'android/graphics/NinePatch.java':'package android.graphics;public class NinePatch{public static boolean isNinePatchChunk(byte[] b){return b.length>0&&b[0]==1;}}',
'android/graphics/drawable/Drawable.java':'package android.graphics.drawable;public class Drawable{public static class ConstantState{public Drawable newDrawable(android.content.res.Resources r){return new Drawable();}}public ConstantState getConstantState(){return new ConstantState();}}',
'android/graphics/drawable/NinePatchDrawable.java':'package android.graphics.drawable;public class NinePatchDrawable extends Drawable{public final android.graphics.Bitmap image;public final byte[] bytes;public NinePatchDrawable(android.content.res.Resources r,android.graphics.Bitmap b,byte[] c,android.graphics.Rect p,String n){image=b;bytes=c;}}',
'android/os/Looper.java':'package android.os;public class Looper{static final Looper MAIN=new Looper();public static boolean main=true;public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return main?MAIN:null;}}',
'android/os/Handler.java':'package android.os;import java.util.*;public class Handler{public static final Queue<Runnable>q=new ArrayDeque<>();public static boolean reject,fail;public Handler(Looper l){}public boolean post(Runnable r){if(fail)throw new IllegalStateException("PRIVATE-POST");if(reject)return false;q.add(r);return true;}public static void drain(){while(!q.isEmpty())q.remove().run();}}',
'android/view/View.java':'package android.view;public class View{public Object tag;public Object getTag(){return tag;}public android.content.res.Resources getResources(){return new android.content.res.Resources();}public boolean attached=true;public boolean isAttachedToWindow(){return attached;}public int paddingLeft=2,paddingTop=3,paddingRight=4,paddingBottom=5;public int getPaddingLeft(){return paddingLeft;}public int getPaddingTop(){return paddingTop;}public int getPaddingRight(){return paddingRight;}public int getPaddingBottom(){return paddingBottom;}public void setPadding(int a,int b,int c,int d){paddingLeft=a;paddingTop=b;paddingRight=c;paddingBottom=d;}public android.graphics.drawable.Drawable bg=new android.graphics.drawable.Drawable(),foreground=new android.graphics.drawable.Drawable();public android.graphics.drawable.Drawable getBackground(){return bg;}public void setBackground(android.graphics.drawable.Drawable d){bg=d;setPadding(99,99,99,99);}}',
'android/widget/TextView.java':'package android.widget;public class TextView extends android.view.View{public CharSequence text="native";public android.content.res.ColorStateList colors=android.content.res.ColorStateList.valueOf(15);public android.content.res.ColorStateList getTextColors(){return colors;}public void setTextColor(android.content.res.ColorStateList c){colors=c;}}',
'io/github/libxposed/api/XposedInterface.java':'package io.github.libxposed.api;import java.lang.reflect.*;import java.util.*;public interface XposedInterface{HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String s);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object>getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[]a)throws Throwable;}}',
'com/tencent/neattextview/textview/view/NeatTextView.java':'package com.tencent.neattextview.textview.view;public class NeatTextView extends android.view.View{public android.content.res.ColorStateList i=android.content.res.ColorStateList.valueOf(15);public int current=15;public final android.widget.TextView wrapped=new android.widget.TextView();public int getCurrentTextColor(){return current;}public void setTextColor(int c){i=android.content.res.ColorStateList.valueOf(c);wrapped.setTextColor(i);m();}public android.widget.TextView getWrappedTextView(){return wrapped;}public void m(){current=i.color;}}',
'com/tencent/mm/ui/widget/MMNeat7extView.java':'package com.tencent.mm.ui.widget;public class MMNeat7extView extends com.tencent.neattextview.textview.view.NeatTextView{public String text="native main body";}',
'com/tencent/mm/storage/f9.java':'package com.tencent.mm.storage;public class f9{public int type=1,dir;public long id=7;public String talker="friend",content="unchanged DB";public int getType(){return type;}public long getMsgId(){return id;}public String O0(){return talker;}public int A0(){return dir;}}',
'com/tencent/mm/ui/chatting/viewitems/h0.java':'package com.tencent.mm.ui.chatting.viewitems;public class h0{}',
'com/tencent/mm/ui/chatting/viewitems/be.java':'package com.tencent.mm.ui.chatting.viewitems;public class be extends h0{public com.tencent.mm.ui.widget.MMNeat7extView b=new com.tencent.mm.ui.widget.MMNeat7extView();}',
'com/tencent/mm/ui/chatting/viewitems/ws.java':'package com.tencent.mm.ui.chatting.viewitems;public class ws{public com.tencent.mm.storage.f9 msg;public ws(com.tencent.mm.storage.f9 m){msg=m;}public com.tencent.mm.storage.f9 c(){return msg;}}',
'xn5/a.java':'package xn5;public class a{public com.tencent.mm.storage.f9 b;public a(com.tencent.mm.storage.f9 m){b=m;}}',
'qm5/d.java':'package qm5;public class d{public xn5.a d;public d(com.tencent.mm.storage.f9 m){d=new xn5.a(m);}}',
'wk5/d.java':'package wk5;public class d{}',
'w41/z1.java':'package w41;public class z1{public static String account="self";public static String u(){return account;}}'}
for c in ('ce','ne'):stubs['com/tencent/mm/ui/chatting/viewitems/'+c+'.java']='package com.tencent.mm.ui.chatting.viewitems;public class '+c+'{public void n(h0 h,wk5.d c,qm5.d d,String s){}}'
with tempfile.TemporaryDirectory(prefix='blackearstud-theme-chat-') as td:
 w=Path(td);src=w/'src';out=w/'classes';out.mkdir()
 def put(n,t):
  f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(t);return f
 fs=[put(n,t)for n,t in stubs.items()];subprocess.run(['javac','-d',str(out)]+list(map(str,fs)),check=True)
 t=put('ChatThemeTest.kt',r'''package com.luckycry.blackearstud.xposed
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import android.graphics.Bitmap
import android.graphics.drawable.NinePatchDrawable
import android.graphics.drawable.Drawable
import com.tencent.mm.storage.f9
import com.tencent.mm.ui.chatting.viewitems.be
import com.tencent.mm.ui.chatting.viewitems.ws
private var checks=0
private fun ck(ok:Boolean,why:String){check(ok){"$checks: $why"};checks++}
private class Engine:X{val hooks=linkedMapOf<Executable,X.Hooker>();var attempts=0;var failAt=0
 override fun hook(e:Executable):X.HookBuilder=object:X.HookBuilder{override fun setId(s:String)=this;override fun intercept(h:X.Hooker):X.HookHandle{attempts++;if(attempts==failAt)error("PRIVATE-INSTALL");hooks[e]=h;return object:X.HookHandle{override fun unhook(){hooks.remove(e)}}}}
 fun call(dir:Int,h:be,m:f9,native:()->Unit={}):Int{var count=0;val a=listOf(h,wk5.d(),qm5.d(m),"unchanged");val c=object:X.Chain{override fun getArgs()=a;override fun getThisObject():Any=if(dir==0)com.tencent.mm.ui.chatting.viewitems.ce()else com.tencent.mm.ui.chatting.viewitems.ne();override fun proceed():Any?{count++;native();return null};override fun proceed(v:Array<Any?>):Any?=error("must not replace native args")};hooks.entries.single{it.key.declaringClass.simpleName==if(dir==0)"ce"else"ne"}.value.intercept(c);return count}
}
private fun mainSnapshot(rev:Long=1)=WechatThemeSnapshot(rev,"test",emptyMap(),Bitmap(),Bitmap(),101,202,byteArrayOf(1),byteArrayOf(1))
fun main(){val e=Engine();var theme:WechatThemeSnapshot?=mainSnapshot();val logs=mutableListOf<String>();val r=WechatThemeChatRuntime(e,{theme}){s,t->logs+=s+":"+t?.message};r.install(ClassLoader.getSystemClassLoader());r.install(ClassLoader.getSystemClassLoader());ck(e.hooks.size==2&&e.attempts==2,"only exact two native text binders, idempotent")
 val h=be();val m=f9();h.b.tag=ws(m);val original=h.b.background;val foreground=h.b.foreground;val originalColors=h.b.i;val wrapped=h.b.wrapped.textColors
 ck(e.call(0,h,m)==1,"native once");ck((h.b.background as NinePatchDrawable).image===theme!!.leftBubble,"received bubble chosen")
 ck(h.b.current==101&&h.b.paddingLeft==2&&h.b.paddingBottom==5,"text color but native padding retained")
 ck(h.b.foreground===foreground&&h.b.text=="native main body"&&m.content=="unchanged DB","foreground, modified text and DB payload untouched")
 ck(e.call(0,h,m){ck(h.b.background===original&&h.b.i===originalColors,"restore precedes native rebind")}==1,"repeated bind once")
 theme=mainSnapshot(2);r.refreshVisible();android.os.Handler.drain();ck(h.b.current==101,"replacement theme refreshes current valid row")
 theme=null;r.refreshVisible();android.os.Handler.drain();ck(h.b.background===original&&h.b.i===originalColors&&h.b.wrapped.textColors===wrapped,"off restores native background and full color states")
 ck(h.b.paddingLeft==2&&h.b.paddingTop==3&&h.b.paddingRight==4&&h.b.paddingBottom==5,"disable preserves padding")
 theme=mainSnapshot();m.dir=1;h.b.tag=ws(m);ck(e.call(1,h,m)==1&&h.b.current==202,"outgoing direction selects right asset")
 for(type in listOf(49,57,3,34,43,2000,436207665,10000)){m.type=type;ck(e.call(1,h,m)==1&&h.b.background===original&&h.b.current==15,"nontext/payment type $type stays native")};m.type=1
 ck(e.call(0,h,m)==1&&h.b.background===original,"direction mismatch fails closed")
 m.dir=0;h.b.tag=ws(f9().apply{id=999});ck(e.call(0,h,m)==1&&h.b.background===original,"live text tag crosscheck rejects stale label")
 h.b.tag=ws(m);e.call(0,h,m);val other=Drawable();h.b.background=other;h.b.setTextColor(909);theme=null;r.refreshVisible();android.os.Handler.drain();ck(h.b.background===other&&h.b.current==909,"native later changes not overwritten by off restore")
 theme=mainSnapshot();h.b.background=original;h.b.i=originalColors;h.b.wrapped.setTextColor(wrapped);h.b.m();h.b.setPadding(2,3,4,5);e.call(0,h,m);w41.z1.account="other";r.refreshVisible();android.os.Handler.drain();ck(h.b.background===original&&h.b.current==15,"account switch restores rather than applies stale row");w41.z1.account="self"
 e.call(0,h,m);val f=IllegalStateException("PRIVATE-NATIVE");var n=0;try{e.call(0,h,m){n++;throw f};error("must throw")}catch(t:Throwable){ck(t===f&&n==1&&h.b.background===original,"native exception unchanged once and old theme removed")}
 val unknown=object:Drawable(){override fun getConstantState():Drawable.ConstantState?=null};h.b.background=unknown;theme=mainSnapshot();e.call(0,h,m);ck(h.b.background===unknown,"non-recreatable native background stays untouched");theme=null;r.refreshVisible();android.os.Handler.drain();h.b.background=original
 theme=mainSnapshot().copy(leftBubbleChunk=null,leftTextColor=null);e.call(0,h,m);ck(h.b.background===original&&h.b.current==15,"no chunk never stretches raw bitmap")
 theme=mainSnapshot().copy(leftBubbleChunk=byteArrayOf(0),leftTextColor=null);e.call(0,h,m);ck(h.b.background===original,"invalid chunk skipped")
 theme=mainSnapshot();android.os.Looper.main=false;ck(e.call(0,h,m)==1&&h.b.background===original,"off-main native only");android.os.Looper.main=true
 e.call(0,h,m);m.type=2000;r.refreshVisible();android.os.Handler.drain();ck(h.b.background===original,"visible recycled payment identity not styled");m.type=1
 e.call(0,h,m);h.b.attached=false;theme=mainSnapshot(4);r.refreshVisible();android.os.Handler.drain();ck(h.b.background===original,"detached row restored, not restyled");h.b.attached=true
 android.os.Handler.fail=true;r.refreshVisible();android.os.Handler.fail=false;ck(logs.none{it.contains("PRIVATE")},"diagnostics sanitize native text")
 val failed=Engine().apply{failAt=2};WechatThemeChatRuntime(failed,{theme}){_,_->}.install(ClassLoader.getSystemClassLoader());ck(failed.hooks.isEmpty(),"partial install rollback")
 println("PASS $checks real WechatThemeChatRuntime callback assertions (Android/native/graphics substitutes, not device)")
}
''')
 cp=':'.join([str(out),std,ann]);subprocess.run(cmd+['-classpath',cp,'-d',str(out)]+list(map(str,actual+[t])),check=True);subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.ChatThemeTestKt'],check=True)
 real=w/'real';real.mkdir();subprocess.run(cmd+['-classpath',':'.join(map(str,[a.api_jar,a.android_jar,std,ann])),'-d',str(real)]+list(map(str,actual)),check=True);print('PASS actual API102/SDK theme-chat compilation')
s=(base/'WechatThemeChatRuntime.kt').read_text()
for bad in ['getSharedPreferences','java.io','java.net','setText(','foreground =','setOnLongClickListener','getDeclaredMethod("getDrawable"','ContentValues','execSQL']:
 assert bad not in s,bad
print('PASS chat skin source boundary: exact type1 display properties only, no text/foreground/record/IO mutation')
