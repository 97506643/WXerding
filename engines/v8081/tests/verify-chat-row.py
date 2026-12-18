#!/usr/bin/env python3
"""Compile/test real ChatRowRuntime with minimal JVM Android/host substitutes; not Android layout."""
from pathlib import Path
import argparse
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--cache', required=True, type=Path)
parser.add_argument('--android-jar', type=Path)
parser.add_argument('--api-jar', type=Path)
args = parser.parse_args()
if bool(args.android_jar) != bool(args.api_jar): parser.error('Supply --android-jar and --api-jar together')
root = Path(__file__).resolve().parents[1]
work = Path(tempfile.mkdtemp(prefix='blackearstud-chatrow-test-'))
src, classes = work/'src', work/'classes'
classes.mkdir()

def put(name, content):
    target = src/name
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content)
    return target

def artifact(group, name, version):
    found = list((args.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
    if len(found) != 1: raise RuntimeError('Expected cached '+name+' '+version)
    return str(found[0])

stubs = {
'android/os/Bundle.java': '''package android.os; import java.util.*; public class Bundle {private final Map<String,Object> m=new HashMap<>();public boolean containsKey(String k){return m.containsKey(k);}public Object get(String k){return m.get(k);}public void putString(String k,String v){m.put(k,v);}public void putFloat(String k,float v){m.put(k,v);}}''',
'android/content/SharedPreferences.java': '''package android.content; public interface SharedPreferences { boolean getBoolean(String k,boolean d); String getString(String k,String d); int getInt(String k,int d); float getFloat(String k,float d); }''',
'android/content/res/Configuration.java': '''package android.content.res; public class Configuration { public static final int UI_MODE_NIGHT_MASK=0x30,UI_MODE_NIGHT_YES=0x20; public int uiMode=0; }''',
'android/util/DisplayMetrics.java': '''package android.util; public class DisplayMetrics { public float density=1f; public int widthPixels=400; }''',
'android/content/res/Resources.java': '''package android.content.res; public class Resources { public final Configuration configuration=new Configuration(); public final android.util.DisplayMetrics metrics=new android.util.DisplayMetrics(); public Configuration getConfiguration(){return configuration;} public android.util.DisplayMetrics getDisplayMetrics(){return metrics;} }''',
'android/content/Context.java': '''package android.content; public class Context { private final android.content.res.Resources r=new android.content.res.Resources(); public android.content.res.Resources getResources(){return r;} }''',
'android/app/Application.java': '''package android.app; public class Application extends android.content.Context {}''',
'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api;
import java.lang.reflect.Executable;import java.util.List;
public interface XposedInterface {HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object> getArgs();Object proceed()throws Throwable;Object proceed(Object[] args)throws Throwable;}}
''',
'android/os/Looper.java': '''package android.os; public class Looper { private static final Looper L=new Looper(); public static Looper getMainLooper(){return L;} public static Looper myLooper(){return L;} }''',
'android/os/Handler.java': '''package android.os; public class Handler { public Handler(Looper l){} public boolean post(Runnable r){r.run();return true;} }''',
'android/util/TypedValue.java':'package android.util; public class TypedValue {public static final int COMPLEX_UNIT_PX=0;}',
 'android/content/res/ColorStateList.java':'package android.content.res; public class ColorStateList {public int color;public ColorStateList(int c){color=c;}public static ColorStateList valueOf(int c){return new ColorStateList(c);}}',
 'android/graphics/Color.java': '''package android.graphics; public final class Color { public static int parseColor(String s){String x=s.substring(1);long n=Long.parseLong(x,16);if(x.length()==6)n|=0xff000000L;return (int)n;} }''',
'android/graphics/Rect.java': '''package android.graphics; public class Rect { public int left,top,right,bottom; public Rect(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;} public int centerX(){return(left+right)/2;} public int width(){return right-left;} }''',
'android/graphics/drawable/Drawable.java': '''package android.graphics.drawable; public class Drawable {}''',
'android/graphics/drawable/GradientDrawable.java': '''package android.graphics.drawable; public class GradientDrawable extends Drawable {private float radius; public void setColor(int c){} public void setStroke(int w,int c){} public void setCornerRadius(float r){radius=r;} public float getCornerRadius(){return radius;} }''',
'android/graphics/drawable/LayerDrawable.java': '''package android.graphics.drawable; public class LayerDrawable extends Drawable { public LayerDrawable(Drawable[] d){} }''',
'android/view/ViewParent.java': '''package android.view; public interface ViewParent {}''',
'android/view/Gravity.java': '''package android.view; public final class Gravity { public static final int LEFT=3,RIGHT=5,START=0x800003,END=0x800005,CENTER_HORIZONTAL=1,CENTER_VERTICAL=16,CENTER=17; }''',
'android/view/View.java': '''package android.view;
import android.content.Context;import android.content.res.Resources;import android.graphics.Rect;import android.graphics.drawable.Drawable;
public class View implements ViewParent {
 public static final int NO_ID=-1,VISIBLE=0,INVISIBLE=4,GONE=8,IMPORTANT_FOR_ACCESSIBILITY_YES=1,LAYOUT_DIRECTION_LTR=0,LAYOUT_DIRECTION_RTL=1;
 public final Context context; public ViewParent parent; public Object tag; public int id=NO_ID,visibility=VISIBLE,width=80,height=24,left,top,layoutDirection=LAYOUT_DIRECTION_LTR; public int getLayoutDirection(){return layoutDirection;} public void setLayoutDirection(int v){layoutDirection=v;}
 public int paddingLeft,paddingTop,paddingRight,paddingBottom,backgroundColor,maxLines=1; public float textSize=14f;
 public boolean clickable,focusable,isAttachedToWindow=true,includeFontPadding; public Drawable foreground,background; public ViewGroup.LayoutParams layoutParams;
 public boolean isClickable(){return clickable;} public boolean isFocusable(){return focusable;} public int getImportantForAccessibility(){return 0;}
 public View(Context c){context=c;} public Context getContext(){return context;} public Resources getResources(){return context.getResources();}
 public ViewParent getParent(){return parent;} public Object getTag(){return tag;} public void setTag(Object v){tag=v;}
 public int getId(){return id;} public void setId(int v){id=v;} private static int nextGeneratedId=100; public static synchronized int generateViewId(){return nextGeneratedId++;}
 public int getVisibility(){return visibility;} public void setVisibility(int v){visibility=v;}
 public int getWidth(){return width;} public int getHeight(){return height;} public ViewGroup.LayoutParams getLayoutParams(){return layoutParams;}
 public void setPadding(int l,int t,int r,int b){paddingLeft=l;paddingTop=t;paddingRight=r;paddingBottom=b;}
 public int getPaddingLeft(){return paddingLeft;} public int getPaddingTop(){return paddingTop;} public int getPaddingRight(){return paddingRight;} public int getPaddingBottom(){return paddingBottom;}
 public Drawable getForeground(){return foreground;} public void setForeground(Drawable d){foreground=d;}
 public Drawable getBackground(){return background;}public void setBackground(Drawable d){background=d;}public <T extends View>T findViewById(int n){if(id==n)return(T)this;if(this instanceof ViewGroup){ViewGroup g=(ViewGroup)this;for(int i=0;i<g.getChildCount();i++){T v=g.getChildAt(i).findViewById(n);if(v!=null)return v;}}return null;}public void setBackgroundColor(int c){backgroundColor=c;background=new Drawable();} public void setClickable(boolean v){clickable=v;} public void setFocusable(boolean v){focusable=v;}
 public void setImportantForAccessibility(int v){} public void setTextSize(float v){textSize=v;} public void setMaxLines(int v){maxLines=v;} public void setIncludeFontPadding(boolean v){includeFontPadding=v;}
 public void measure(int widthSpec,int heightSpec){int mode=MeasureSpec.getMode(widthSpec),size=MeasureSpec.getSize(widthSpec);if(mode==MeasureSpec.AT_MOST)width=Math.min(width,size);if(mode==MeasureSpec.EXACTLY)width=size;if(height==0)height=24;}
 public int getMeasuredWidth(){return width;} public int getMeasuredHeight(){return height;}
 public static final class MeasureSpec { public static final int UNSPECIFIED=0,EXACTLY=0x40000000,AT_MOST=0x80000000; public static int makeMeasureSpec(int s,int m){return(m&0xc0000000)|s;}public static int getMode(int s){return s&0xc0000000;}public static int getSize(int s){return s&0x3fffffff;} }
 public void offsetDescendantRectToMyCoords(View d,Rect r){int x=0,y=0;View v=d;while(v!=this){x+=v.left;y+=v.top;ViewParent p=v.parent;if(!(p instanceof View))throw new IllegalArgumentException();v=(View)p;}r.left+=x;r.right+=x;r.top+=y;r.bottom+=y;}
}
''',
'android/view/ViewGroup.java': '''package android.view;
import android.content.Context;import java.util.*;
public class ViewGroup extends View {
 public static class LayoutParams {public static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;public int width,height;public LayoutParams(int w,int h){width=w;height=h;}}
 protected final List<View> children=new ArrayList<>();
 public ViewGroup(Context c){super(c);} public void addView(View v){addView(v,new LayoutParams(-2,-2));}
 public void addView(View v,LayoutParams p){if(v.parent!=null)throw new IllegalStateException("View already has parent");v.parent=this;v.layoutParams=p;v.left=p instanceof android.widget.RelativeLayout.LayoutParams?((android.widget.RelativeLayout.LayoutParams)p).leftMargin:0;v.top=p instanceof android.widget.RelativeLayout.LayoutParams?((android.widget.RelativeLayout.LayoutParams)p).topMargin:0;children.add(v);}
 public void removeView(View v){if(children.remove(v))v.parent=null;} public int getChildCount(){return children.size();} public View getChildAt(int i){return children.get(i);}
 public boolean contains(View v){return children.contains(v);}
}
''',
'android/widget/FrameLayout.java': 'package android.widget; public class FrameLayout extends android.view.ViewGroup {public FrameLayout(android.content.Context c){super(c);} public static class LayoutParams extends android.view.ViewGroup.LayoutParams {public LayoutParams(int w,int h){super(w,h);}}}',
'android/widget/RelativeLayout.java': '''package android.widget; import android.content.Context;import android.view.ViewGroup;
public class RelativeLayout extends ViewGroup {
 public static final int LEFT_OF=0,RIGHT_OF=1,ABOVE=2,BELOW=3,ALIGN_BASELINE=4,ALIGN_LEFT=5,ALIGN_TOP=6,ALIGN_RIGHT=7,ALIGN_BOTTOM=8,ALIGN_PARENT_LEFT=9,ALIGN_PARENT_TOP=10,ALIGN_PARENT_RIGHT=11,ALIGN_PARENT_BOTTOM=12,CENTER_IN_PARENT=13,CENTER_HORIZONTAL=14,CENTER_VERTICAL=15,START_OF=16,END_OF=17,ALIGN_START=18,ALIGN_END=19,ALIGN_PARENT_START=20,ALIGN_PARENT_END=21;
 public RelativeLayout(Context c){super(c);}
 public static class LayoutParams extends ViewGroup.LayoutParams{
  public int leftMargin,rightMargin,topMargin,bottomMargin; public int marginStart=Integer.MIN_VALUE,marginEnd=Integer.MIN_VALUE;
  public final java.util.Map<Integer,Integer> rules=new java.util.HashMap<>();
  public LayoutParams(int w,int h){super(w,h);}
  public LayoutParams(LayoutParams p){super(p.width,p.height);leftMargin=p.leftMargin;rightMargin=p.rightMargin;topMargin=p.topMargin;bottomMargin=p.bottomMargin;marginStart=p.marginStart;marginEnd=p.marginEnd;rules.putAll(p.rules);}
  public void addRule(int r){rules.put(r,-1);}public void addRule(int r,int id){if(id==0)rules.remove(r);else rules.put(r,id);}
  public void removeRule(int r){rules.remove(r);}public int getRule(int r){Integer v=rules.get(r);return v==null?0:v;}public int[] getRules(){int[] values=new int[22];rules.forEach((r,v)->values[r]=v);return values;}
  public void setMargins(int l,int t,int r,int b){leftMargin=l;topMargin=t;rightMargin=r;bottomMargin=b;}
  public void setMarginStart(int v){marginStart=v;}public void setMarginEnd(int v){marginEnd=v;}public int getMarginStart(){return marginStart==Integer.MIN_VALUE?leftMargin:marginStart;}public int getMarginEnd(){return marginEnd==Integer.MIN_VALUE?rightMargin:marginEnd;}
 }
}''',
'android/widget/LinearLayout.java': '''package android.widget; import android.content.Context;import android.view.View;import android.view.ViewGroup;
public class LinearLayout extends ViewGroup {
 public static final int VERTICAL=1,HORIZONTAL=0; public int orientation,gravity;
 public LinearLayout(Context c){super(c);}public void setOrientation(int v){orientation=v;}public int getGravity(){return gravity;}public void setGravity(int v){gravity=v;}
 // Schematic measurement only: honor EXACT parent width and child MATCH_PARENT;
 // do not claim Android RelativeLayout placement, text wrapping or baseline behavior.
 public void measure(int ws,int hs){
  int mode=MeasureSpec.getMode(ws),size=MeasureSpec.getSize(ws),max=0,sum=paddingTop+paddingBottom;
  for(View v:children){
   ViewGroup.LayoutParams p=v.getLayoutParams(); int margins=0,vertical=0;
   if(p instanceof LayoutParams){LayoutParams lp=(LayoutParams)p;margins=lp.leftMargin+lp.rightMargin;vertical=lp.topMargin+lp.bottomMargin;}
   int available=Math.max(0,size-paddingLeft-paddingRight-margins);
   int childMode=(p!=null&&p.width==LayoutParams.MATCH_PARENT&&mode==MeasureSpec.EXACTLY)?MeasureSpec.EXACTLY:(mode==MeasureSpec.UNSPECIFIED?MeasureSpec.UNSPECIFIED:MeasureSpec.AT_MOST);
   int childSize=p!=null&&p.width>=0?p.width:available;
   if(p!=null&&p.width>=0)childMode=MeasureSpec.EXACTLY;
   v.measure(MeasureSpec.makeMeasureSpec(childSize,childMode),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
   max=Math.max(max,v.width+margins);sum+=v.height+vertical;
  }
  width=mode==MeasureSpec.EXACTLY?size:Math.max(1,max+paddingLeft+paddingRight);
  if(mode==MeasureSpec.AT_MOST)width=Math.min(width,size);height=Math.max(1,sum);
 }
 public static class LayoutParams extends ViewGroup.LayoutParams{public int topMargin,bottomMargin,leftMargin,rightMargin;public LayoutParams(int w,int h){super(w,h);}}
}''',
'android/widget/TextView.java': '''package android.widget;import android.content.Context;import android.view.View;
public class TextView extends View {public CharSequence text="";public int textColor,gravity;public android.content.res.ColorStateList colors=android.content.res.ColorStateList.valueOf(0);public int getGravity(){return gravity;}public void setGravity(int g){gravity=g;}public float getTextSize(){return textSize;}public void setTextSize(int unit,float v){textSize=v;}public android.content.res.ColorStateList getTextColors(){return colors;}public void setTextColor(android.content.res.ColorStateList c){colors=c;textColor=c.color;}public TextView(Context c){super(c);}public void setText(CharSequence v){text=v;}public CharSequence getText(){return text;}public void setTextColor(int c){textColor=c;colors=android.content.res.ColorStateList.valueOf(c);}public void measure(int ws,int hs){width=Math.max(8,(int)(text.length()*textSize*.55f));height=(int)textSize+8;int mode=MeasureSpec.getMode(ws),size=MeasureSpec.getSize(ws);if(mode==MeasureSpec.AT_MOST)width=Math.min(width,size);if(mode==MeasureSpec.EXACTLY)width=size;}}''',
}
stubs['android/content/res/Resources.java'] = '''package android.content.res; public class Resources {public final Configuration configuration=new Configuration();public final android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();public Configuration getConfiguration(){return configuration;}public android.util.DisplayMetrics getDisplayMetrics(){return metrics;}}'''
# Android and WeChat ABI support classes required by the real runtime/reflection.
stubs.update({
 'android/util/Log.java':'package android.util; public class Log {public static int e(String t,String m,Throwable x){return 0;}public static int i(String t,String m){return 0;}}',
 'androidx/recyclerview/widget/k3.java':'package androidx.recyclerview.widget; public class k3 {public android.view.View itemView;public k3(android.view.View v){itemView=v;}}',
 'com/tencent/mm/ui/chatting/viewitems/h0.java':'package com.tencent.mm.ui.chatting.viewitems; public class h0 {public android.view.View convertView,avatarIV,avatarMask,clickArea;public android.widget.TextView timeTV;}',
 'com/tencent/mm/ui/chatting/viewitems/kh.java':'package com.tencent.mm.ui.chatting.viewitems; public class kh extends android.widget.RelativeLayout {public kh(android.content.Context c){super(c);}}',
 'com/tencent/mm/ui/chatting/viewitems/be.java':'package com.tencent.mm.ui.chatting.viewitems; public class be extends h0 {}',
 'p16/s0.java':'package p16; public class s0 extends androidx.recyclerview.widget.k3 {public s0(android.view.View v){super(v);}}', 'p16/c.java':'package p16; public class c {}',
 'us5/a.java':'package us5; public class a {public com.tencent.mm.storage.i9 b;}',
 'nr5/d.java':'package nr5; public class d extends p16.c {public us5.a d;}',
 'kr5/g.java':'''package kr5; public class g {public void h(p16.s0 h,p16.c c,int a,int b,boolean d,java.util.List<?> e){}}''',
 'tm/d8.java':'''package tm; public class d8 {
 public long field_msgId,field_msgSvrId,field_createTime; public String field_talker,field_content; public int field_isSend,field_type;
 public long getMsgId(){return field_msgId;}public long G0(){return field_msgSvrId;}public String N0(){return field_talker;}public int C0(){return field_isSend;}public int getType(){return field_type;}
 }''',
 'com/tencent/mm/storage/i9.java':'package com.tencent.mm.storage; public class i9 extends tm.d8 {}'
})
for name,text in stubs.items(): put(name,text)
subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)

# FeatureOptions is a fake configuration dependency by design: this test is for
# view bind/restore invariants, not for the separate preferences/config test suite.
feature=put('com/luckycry/blackearstud/config/FeatureOptions.kt', '''package com.luckycry.blackearstud.config
import android.content.SharedPreferences
object FeatureOptions {
 data class Value(val antiRecall:Boolean=false,val messageTime:Boolean=false,val timePattern:String="yyyy年MM月dd日HH:mm:ss",
  val timePosition:String="below_message",val timeSize:Float=10f,val timeDarkColor:String="#FFAAAAAA",val timeLightColor:String="#FF777777",
  val timeDarkBackground:String="#00000000",val timeLightBackground:String="#00000000",val marginLeft:Int=0,val marginRight:Int=0,val marginTop:Int=0,val marginBottom:Int=0,val timeEveryMessage:Boolean=false)
 @JvmField var current=Value()
 @JvmStatic fun fromPreferences(p:SharedPreferences?)=current
 const val MAX_SAFE_LAYOUT_PX=Int.MAX_VALUE/4
 @JvmStatic fun marginDpToLayoutPx(v:Int,density:Float):Int {if(!density.isFinite()||density<=0f)return 0;return (v.toDouble()*density.toDouble()).coerceIn(-MAX_SAFE_LAYOUT_PX.toDouble(),MAX_SAFE_LAYOUT_PX.toDouble()).toInt()}
 @JvmStatic fun safeLayoutDifference(a:Int,b:Int):Int=(a.toLong()-b).coerceIn(-MAX_SAFE_LAYOUT_PX.toLong(),MAX_SAFE_LAYOUT_PX.toLong()).toInt()
 @JvmStatic fun safeLayoutSum(vararg x:Int):Int=x.fold(0L){s,v->s+v.toLong()}.coerceIn(-MAX_SAFE_LAYOUT_PX.toLong(),MAX_SAFE_LAYOUT_PX.toLong()).toInt()
}''')

test=put('ChatRowRuntimeTest.kt', r'''package com.luckycry.blackearstud.xposed
import android.app.Application
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.*
import androidx.recyclerview.widget.k3
import android.view.ViewGroup
import com.luckycry.blackearstud.config.FeatureOptions
import com.luckycry.blackearstud.config.RecallStyleOptions as R
import com.tencent.mm.storage.i9
import com.tencent.mm.ui.chatting.viewitems.be
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import p16.c
import p16.s0

private var checks=0
private fun checkCase(ok:Boolean,label:String){if(!ok)error("chat-row check $checks failed: $label");checks++}
private val recallPrefs=mutableMapOf<String,Any>()
private class Prefs:SharedPreferences {override fun getBoolean(k:String,d:Boolean)=false;override fun getString(k:String,d:String)=if(recallPrefs.containsKey(k))recallPrefs[k] as String else d;override fun getInt(k:String,d:Int)=d;override fun getFloat(k:String,d:Float)=if(recallPrefs.containsKey(k))recallPrefs[k] as Float else d}
private class Engine:X {var hooks=0;var target:Executable?=null;var callback:X.Hooker?=null;var id=""
 override fun hook(e:Executable):X.HookBuilder {target=e;return object:X.HookBuilder{override fun setId(v:String):X.HookBuilder{id=v;return this} override fun intercept(h:X.Hooker):X.HookHandle{hooks++;callback=h;return object:X.HookHandle{}}}}
}
private class Call(private val args:List<Any?>,private val bind:()->Unit):X.Chain {var proceed=0;val marker=Any();override fun getArgs()=args;override fun proceed():Any{proceed++;bind();return marker};override fun proceed(args:Array<Any?>):Any=proceed()}
private data class Row(val outer:FrameLayout,val root:RelativeLayout,val holder:be,val message:i9,val body:View,val avatar:View,val originalForeground:Drawable)
private fun row(id:Long=1,server:Long=99,bodyText:String="body",nativeRoot:Boolean=false):Row {
 val context=android.content.Context();val root=if(nativeRoot) com.tencent.mm.ui.chatting.viewitems.kh(context) else RelativeLayout(context);root.width=400;root.height=90
 root.layoutParams=RelativeLayout.LayoutParams(400,ViewGroup.LayoutParams.WRAP_CONTENT)
 val avatar=View(context);avatar.width=40;avatar.height=40;root.addView(avatar,RelativeLayout.LayoutParams(40,40))
 val mask=View(context);mask.width=40;mask.height=40;mask.visibility=View.GONE;root.addView(mask,RelativeLayout.LayoutParams(40,40))
 val body=View(context);body.width=240;body.height=42;body.left=64;val originalForeground=Drawable();body.foreground=originalForeground;root.addView(body,RelativeLayout.LayoutParams(240,42).apply{leftMargin=64})
 val holder=be().apply{convertView=root;avatarIV=avatar;avatarMask=mask;clickArea=body;timeTV=TextView(context)}
 val outer=FrameLayout(context).apply{tag=holder;addView(root,FrameLayout.LayoutParams(400,ViewGroup.LayoutParams.WRAP_CONTENT))}
 val msg=i9().apply{field_msgId=id;field_msgSvrId=server;field_createTime=1700000000000L;field_talker="room@chatroom";field_isSend=0;field_type=1;field_content=bodyText}
 return Row(outer,root,holder,msg,body,avatar,originalForeground)
}
private val actions=mutableMapOf<Any,String>()
private fun bind(engine:Engine,r:Row,nativeBind:()->Unit={}):Call {
 val holder=s0(r.outer) // Recycler holder s0 and native holder h0 are intentionally distinct.
 val wrapper=nr5.d().apply{d=us5.a().apply{b=r.message}}
 val call=Call(listOf(holder,wrapper,0,0,false, emptyList<Any>())){ nativeBind() }
 val result=engine.callback!!.intercept(call)
 
 checkCase(result===call.marker && call.proceed==1,"native converter called once")
 checkCase(r.outer.tag===r.holder && r.holder.convertView===r.root,"native h0 remains on outer holder and convertView is the inner row")
 return call
}
fun main(){
 val engine=Engine();val reports=mutableListOf<String>()
 val runtime=ChatRowRuntime(engine,Application(),Prefs(),ChatMessageAccess(ClassLoader.getSystemClassLoader()),{actions[it]},{m,e->reports+=m+":"+(e?.stackTraceToString()?:"")})
 runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader())
 checkCase(ChatMessageAccess(ClassLoader.getSystemClassLoader()).snapshot(row().message)!=null,"message accessor supports fake i9")
 checkCase(engine.hooks==1 && engine.target!!.name=="h" && engine.id=="blackearstud.chat.shared_row_bind","exact one bind hook")
 val r=row();FeatureOptions.current=FeatureOptions.Value(false,false);bind(engine,r)
 
 checkCase(r.root.childCount==3,"bind with options off adds no decoration")
 checkCase(r.body.foreground===r.originalForeground,"options off preserves original foreground")
 // Off rows must be tracked: a recall marker can arrive later then refreshVisible reapplies it.
 actions[r.message]="张三";FeatureOptions.current=FeatureOptions.Value(true,false)
 runtime.refreshVisible()
 
 checkCase(r.root.childCount==4,"visible tracked row gains one recall strip after callback")
 val marker=(r.root.getChildAt(3) as LinearLayout).getChildAt(0) as TextView
 checkCase(marker.text=="张三撤回了这条消息" && marker.textColor==0xff999999.toInt(),"gray recall text below message")
 checkCase(r.body.foreground is android.graphics.drawable.LayerDrawable,"original body gets recall outline layer")
 runtime.refreshVisible()
 checkCase(r.root.childCount==4,"refresh replaces child; no duplicate or already-parented View")
 // Time below body and recall warning must have independent full-width parents.
 FeatureOptions.current=FeatureOptions.Value(true,true,timePosition="below_message")
 runtime.refreshVisible()
 checkCase(r.root.childCount==5,"timestamp and notice use independent bottom strips")
 val bottom=r.root.getChildAt(3) as LinearLayout
 val separateRecall=r.root.getChildAt(4) as LinearLayout
 checkCase(bottom.childCount==1 && separateRecall.childCount==1,"one label in each independent parent")
 checkCase((separateRecall.getChildAt(0) as TextView).text=="张三撤回了这条消息","recall notice remains last and independent")
 val bottomChildren=bottom.childCount
 runtime.refreshVisible();checkCase(r.root.childCount==5 && bottomChildren==1,"repeat refresh has stable parent and child count")
 // Above-avatar time reserves natural row padding while recall notice stays below.
 FeatureOptions.current=FeatureOptions.Value(true,true,timePosition="above_avatar")
 runtime.refreshVisible()
 checkCase(r.root.childCount==5,"above time and bottom recall use two distinct strips")
 val top=r.root.getChildAt(3) as LinearLayout
 val below=r.root.getChildAt(4) as LinearLayout
 checkCase(top.parent===r.root && below.parent===r.root,"strips each have exactly one root parent")
 checkCase(top.getChildCount()==1 && below.getChildCount()==1,"one time and one recall label")
 val padded=r.root.paddingTop;checkCase(padded>0,"above strip reserves row top padding")
 runtime.refreshVisible();checkCase(r.root.childCount==5 && r.root.paddingTop==padded,"refresh does not duplicate or accumulate padding")
 // Turning off features on the next bind restores foreground/padding/children.
 FeatureOptions.current=FeatureOptions.Value(false,false)
 bind(engine,r)
 checkCase(r.root.childCount==3,"native bind removes old strips exactly once")
 checkCase(r.root.paddingTop==0,"top padding restored after style is removed")
 checkCase(r.holder.timeTV.visibility==View.VISIBLE,"native timestamp restored when custom time is disabled")
 checkCase(r.body.foreground===r.originalForeground,"foreground restored after recall feature turns off")
 // A second row uses concrete be with h0-declared holder fields; avatarMask is GONE,
 // so clickArea/Avatar identify the valid direct-chat row without reflection failure.
 val second=row(id=2,server=100,bodyText="second")
 actions[second.message]="李四";FeatureOptions.current=FeatureOptions.Value(false,true)
 bind(engine,second)
 checkCase(second.root.childCount==4,"subclass holder inherits h0 fields successfully")
 val short=row(id=3,server=101);short.body.width=24;short.body.left=64
 FeatureOptions.current=FeatureOptions.Value(false,true)
 bind(engine,short)
 val shortStamp=short.root.getChildAt(3) as LinearLayout
 val shortParams=shortStamp.layoutParams as RelativeLayout.LayoutParams
 checkCase(shortParams.width==ViewGroup.LayoutParams.MATCH_PARENT,"short bubble does not constrain the full timestamp to its tiny width")
 checkCase(short.root.width-shortParams.leftMargin-shortParams.rightMargin==336,"short-bubble timestamp uses available row width")
 val outgoing=row(id=4,server=102);outgoing.message.field_isSend=1;outgoing.body.left=310;outgoing.body.width=24
 bind(engine,outgoing)
 val outgoingParams=outgoing.root.getChildAt(3).layoutParams as RelativeLayout.LayoutParams
 checkCase(outgoingParams.width==ViewGroup.LayoutParams.MATCH_PARENT && outgoing.root.width-outgoingParams.rightMargin==334,"outgoing timestamp aligns with bubble right edge")
 checkCase(reports.none{it.contains("chat_row.bind_failed") || it.contains("chat_row.refresh_failed")},"no injected runtime exceptions")
 // First bind creates the h0 tag during proceed; actual inner convertView has no tag.
 val fresh=row(id=10,server=110);fresh.outer.tag=null;fresh.root.tag=null;fresh.body.width=0;fresh.body.height=0
 FeatureOptions.current=FeatureOptions.Value(false,true,timePosition="above_avatar",timeEveryMessage=true)
 bind(engine,fresh){fresh.outer.tag=fresh.holder}
 checkCase(fresh.root.tag==null && fresh.outer.childCount==1,"inner row needs no tag; outer wrapper unchanged")
 checkCase(fresh.root.childCount==4,"first native bind populating initially-null tag applies time")
 checkCase(fresh.holder.timeTV.visibility==View.GONE,"successfully mounted custom time replaces native timestamp")
 val freshTop=fresh.root.getChildAt(3) as LinearLayout
 val freshParams=freshTop.layoutParams as RelativeLayout.LayoutParams
 checkCase(freshParams.width==ViewGroup.LayoutParams.MATCH_PARENT && freshParams.leftMargin==0,"above time full-width and left aligned")
 checkCase(fresh.root.paddingTop>=freshTop.measuredHeight,"first-bind zero-size body still reserves measured time height")
 // Default mode follows native time visibility; every-message is an independent opt-in.
 val gating=row(id=11,server=111);gating.holder.timeTV.visibility=View.GONE
 FeatureOptions.current=FeatureOptions.Value(false,true,timeEveryMessage=false)
 bind(engine,gating);checkCase(gating.root.childCount==3,"default mode skips native hidden timestamps")
 FeatureOptions.current=FeatureOptions.Value(false,true,timeEveryMessage=true)
 bind(engine,gating);checkCase(gating.root.childCount==4,"every-message mode includes native hidden timestamps")
 gating.holder.timeTV.visibility=View.VISIBLE;FeatureOptions.current=FeatureOptions.Value(false,true,timeEveryMessage=false)
 bind(engine,gating){gating.holder.timeTV.visibility=View.VISIBLE};checkCase(gating.root.childCount==4,"default mode includes native visible timestamp")
 // A holder changed behind the tracked row cannot paint the old message on a recycled view.
 val replaced=row(id=12,server=112);bind(engine,replaced)
 replaced.outer.tag=be().apply{convertView=replaced.root;timeTV=TextView(replaced.root.context)}
 runtime.refreshVisible();checkCase(replaced.root.childCount==3,"changed outer holder cleans stale decoration")
 val moved=row(id=13,server=113);bind(engine,moved);moved.holder.convertView=RelativeLayout(moved.root.context)
 runtime.refreshVisible();checkCase(moved.root.childCount==3,"changed holder convertView cleans stale decoration")
 // Native errors must preserve identity and proceed count, not become decoration errors.
 val failing=row(id=14,server=114);val nativeError=IllegalStateException("native sentinel")
 val failingWrapper=nr5.d().apply{d=us5.a().apply{b=failing.message}}
 val failingCall=Call(listOf(s0(failing.outer),failingWrapper,0,0,false,emptyList<Any>())){throw nativeError}
 var caught:Throwable?=null;try{engine.callback!!.intercept(failingCall)}catch(error:Throwable){caught=error}
 checkCase(caught===nativeError && failingCall.proceed==1,"native error propagates unchanged after one proceed")
 checkCase(RuntimeDiagnostics.count("row.bound")>0 && RuntimeDiagnostics.count("time.applied")>0,"content-free bind and time counters hit actual paths")
 checkCase(RuntimeDiagnostics.count("recall.rendered")>0,"recall render counter follows view add")
 // Decoded kh constructor (classes12/file3): native time direct child; vg
  // content id0f7b BELOW native time. Unlike the old fixture clickArea is absent.
  fun actual(kind:Int,send:Int=0):Row {
    val r=row(id=100+kind.toLong(),server=1000+kind.toLong(),nativeRoot=true)
    r.outer.removeView(r.root)
    val time=r.holder.timeTV;time.id=0x7f0a10b2;time.text="native time";time.textSize=13f;time.setTextColor(0xff135724.toInt())
    time.gravity=17;time.setPadding(1,11,2,6);time.background=Drawable()
    r.root.addView(time,RelativeLayout.LayoutParams(-2,-2).apply{addRule(RelativeLayout.BELOW,0x7f0a0fc9);addRule(RelativeLayout.CENTER_HORIZONTAL);leftMargin=3;rightMargin=5;topMargin=7;bottomMargin=9;setMarginStart(3);setMarginEnd(5)})
    val content=RelativeLayout(r.root.context).apply{id=0x7f0a0f99}
    r.root.removeView(r.body);r.body.id=0x7f0a0f9c;content.addView(r.body);r.body.left=64
    r.root.addView(content,RelativeLayout.LayoutParams(-1,-2).apply{addRule(RelativeLayout.BELOW,time.id)})
    r.root.tag=r.holder;r.message.field_isSend=send
    r.holder.clickArea=when(kind){0->null;1->r.root;else->View(r.root.context)}
    return r
  }
  fun bindActual(r:Row,native:()->Unit={}):Call {
    val wrapper=nr5.d().apply{d=us5.a().apply{b=r.message}}
    val call=Call(listOf(s0(r.root),wrapper,0,0,false,emptyList<Any>())){native()}
    checkCase(engine.callback!!.intercept(call)===call.marker && call.proceed==1,"decoded kh native bind proceeds once")
    return call
  }
  for(kind in 0..2){
    val a=actual(kind,send=1);val native=a.holder.timeTV;val beforeChildren=a.root.childCount
    val originalParams=native.layoutParams as RelativeLayout.LayoutParams;val originalBg=native.background;val originalColors=native.textColors
    FeatureOptions.current=FeatureOptions.Value(false,true,timePosition="above_avatar",timeEveryMessage=true,marginLeft=2,marginTop=1)
    bindActual(a){native.visibility=View.GONE;native.text="native time"}
    checkCase(native.visibility==View.VISIBLE && native.text.toString().contains("2023"),"null/root/outside clickArea cannot prevent native time")
    checkCase(a.root.childCount==beforeChildren && a.root.paddingTop==0,"native kh measurement, no overlay/top-strip/padding")
    checkCase(native.gravity==android.view.Gravity.RIGHT,"outgoing above time aligns physical right")
    checkCase((native.layoutParams as RelativeLayout.LayoutParams).rules[RelativeLayout.BELOW]==0x7f0a0fc9,"native history-tip BELOW rule retained")
    checkCase((native.layoutParams as RelativeLayout.LayoutParams).width==-1,"native timestamp uses row width")
    FeatureOptions.current=FeatureOptions.Value(false,false)
    bindActual(a)
    checkCase(native.text=="native time" && native.visibility==View.GONE,"disabled restores native text and hidden visibility")
    checkCase(native.background===originalBg && native.textColors===originalColors && native.textSize==13f,"native colors/background/pixel size restored")
    checkCase(native.gravity==17 && native.paddingTop==11 && native.paddingBottom==6,"native gravity and padding restored")
    checkCase((native.layoutParams as RelativeLayout.LayoutParams).width==originalParams.width,"native layout width/rules restored")
    FeatureOptions.current=FeatureOptions.Value(false,true,timePosition="below_message",timeEveryMessage=true)
    bindActual(a){native.visibility=View.VISIBLE}
    val strip=a.root.getChildAt(a.root.childCount-1) as LinearLayout
    checkCase((strip.layoutParams as RelativeLayout.LayoutParams).rules[RelativeLayout.BELOW]==0x7f0a0f99,"below time anchors real vg when clickArea unusable")
    checkCase(native.visibility==View.GONE,"below replaces rather than duplicates native time")
    FeatureOptions.current=FeatureOptions.Value(false,false);bindActual(a)
    checkCase(a.root.childCount==beforeChildren && native.visibility==View.VISIBLE,"below cleanup restores native row")
  }
  val coexist=actual(0);actions[coexist.message]="张三"
  FeatureOptions.current=FeatureOptions.Value(true,true,timePosition="above_avatar",timeEveryMessage=true)
  bindActual(coexist)
  val recallStrip=coexist.root.getChildAt(coexist.root.childCount-1) as LinearLayout
  checkCase(coexist.holder.timeTV.visibility==View.VISIBLE && recallStrip.childCount==1,"above native time and below recall coexist")
  checkCase((recallStrip.getChildAt(0) as TextView).text=="张三撤回了这条消息","recall preserved with missing clickArea")
  val coexistChildren=coexist.root.childCount
  runtime.refreshVisible();checkCase(coexist.root.childCount==coexistChildren,"refresh native time plus recall has no duplicate")
  val interval=actual(0)
  FeatureOptions.current=FeatureOptions.Value(false,true,timePosition="above_avatar",timeEveryMessage=false)
  bindActual(interval){interval.holder.timeTV.visibility=View.GONE}
  checkCase(interval.holder.timeTV.visibility==View.GONE && interval.holder.timeTV.text=="native time","native interval hidden remains native with every-message off")
  bindActual(interval){interval.holder.timeTV.visibility=View.VISIBLE}
  checkCase(interval.holder.timeTV.visibility==View.VISIBLE && interval.holder.timeTV.text.toString().contains("2023"),"native interval visible receives custom timestamp")
  val oldTime=interval.holder.timeTV
  bindActual(interval){oldTime.visibility=View.GONE;oldTime.text="next native"}
  checkCase(oldTime.visibility==View.GONE && oldTime.text=="next native","next native bind overrides restored state, not stale custom visibility")
  FeatureOptions.current=FeatureOptions.Value(false,false)
  bindActual(interval)
  checkCase(oldTime.text=="next native","disabling cannot resurrect an older formatted timestamp")
  val onlyNative=actual(0);val content=onlyNative.root.findViewById<View>(0x7f0a0f99);onlyNative.root.removeView(content)
  FeatureOptions.current=FeatureOptions.Value(false,true,timePosition="above_avatar",timeEveryMessage=true)
  bindActual(onlyNative)
  checkCase(onlyNative.holder.timeTV.visibility==View.VISIBLE,"native above time does not require body")
  FeatureOptions.current=FeatureOptions.Value(false,true,timePosition="below_message",timeEveryMessage=true)
  bindActual(onlyNative)
  checkCase(RuntimeDiagnostics.count("row.body_missing")>0,"body failure diagnostic distinct")
  val beforeEntered=RuntimeDiagnostics.count("row.hook_entered")
  engine.callback!!.intercept(Call(listOf(s0(View(android.content.Context())),p16.c(),0,0,false,emptyList<Any>())){})
  checkCase(RuntimeDiagnostics.count("row.holder_missing")>0 && RuntimeDiagnostics.count("row.hook_entered")==beforeEntered+1,"hook and missing holder observable")
  engine.callback!!.intercept(Call(listOf(s0(coexist.root),p16.c(),0,0,false,emptyList<Any>())){})
  checkCase(RuntimeDiagnostics.count("row.data_nomatch")>0,"data shape failure diagnostic")
  checkCase(RuntimeDiagnostics.count("time.native_applied")>=5,"native time branch separately counted")
  val unknownRoot=FrameLayout(android.content.Context())
  val unknownBody=View(unknownRoot.context).apply{id=0x7f0a0f99}
  unknownRoot.addView(unknownBody)
  val unknownHolder=be().apply{convertView=unknownRoot;timeTV=TextView(unknownRoot.context);clickArea=null}
  unknownRoot.tag=unknownHolder
  val unknownData=nr5.d().apply{d=us5.a().apply{b=onlyNative.message}}
  val unknownCall=Call(listOf(s0(unknownRoot),unknownData,0,0,false,emptyList<Any>())){}
  FeatureOptions.current=FeatureOptions.Value(false,true,timePosition="below_message",timeEveryMessage=true)
  engine.callback!!.intercept(unknownCall)
  checkCase(unknownCall.proceed==1 && RuntimeDiagnostics.count("row.unsupported_layout")>0,"unsupported root counted and original bind preserved")
  checkCase(unknownRoot.childCount==1,"unsupported shape cannot add overlay or speculative children")
  // Parameter-level regression only: derive a schematic physical box from the
   // real runtime LayoutParams. This is not a RelativeLayout pixel/layout emulator.
   fun physicalBox(root:ViewGroup,p:RelativeLayout.LayoutParams)=
     (root.paddingLeft+p.leftMargin) to (root.width-root.paddingRight-p.rightMargin)
   fun marginOptions(position:String,field:String,value:Int)=FeatureOptions.Value(true,true,
     timePosition=position,timeEveryMessage=true,timeLightColor="#FF123456",
     marginLeft=if(field=="left")value else 0,marginRight=if(field=="right")value else 0,
     marginTop=if(field=="top")value else 0,marginBottom=if(field=="bottom")value else 0)
   for(position in listOf("above_avatar","below_message")) for(direction in 0..1) {
     val a=actual(0,send=direction);actions[a.message]="张三"
     val native=a.holder.timeTV;val original=(native.layoutParams as RelativeLayout.LayoutParams)
     val originalRules=original.rules.toMap();val originalColors=native.textColors;val originalBg=native.background
     val initialChildren=a.root.childCount
     FeatureOptions.current=marginOptions(position,"left",0);bindActual(a)
     fun timeParams()=(if(position=="above_avatar") native.layoutParams else a.root.getChildAt(initialChildren).layoutParams) as RelativeLayout.LayoutParams
     val zero=physicalBox(a.root,timeParams())
     for(field in listOf("left","top","right","bottom")) for(value in listOf(12,-6)) {
       FeatureOptions.current=marginOptions(position,field,value);runtime.refreshVisible()
       val p=timeParams();val baseLeft=if(position=="below_message"&&direction==0)64 else 0
       val baseRight=if(position=="below_message"&&direction==1)96 else 0
       val wantedLeft=baseLeft+if(field=="left")value else 0
       val wantedRight=baseRight+if(field=="right")value else 0
       checkCase(p.width==ViewGroup.LayoutParams.MATCH_PARENT && p.leftMargin==wantedLeft && p.rightMargin==wantedRight,"$position/$direction $field=$value uses independent physical insets")
       checkCase(p.topMargin==(if(field=="top")value else 0) && p.bottomMargin==(if(field=="bottom")value else 0),"$position/$direction top and bottom preserve signed values")
       checkCase(p.marginStart==wantedLeft && p.marginEnd==wantedRight,"LTR start/end resolve to the same physical margins")
       checkCase(p.rules[RelativeLayout.ALIGN_PARENT_LEFT]==-1 && p.rules[RelativeLayout.ALIGN_PARENT_RIGHT]==-1,"time box uses both parent edges")
       val box=physicalBox(a.root,p)
       checkCase(box.first==zero.first+(if(field=="left")value else 0) && box.second==zero.second-(if(field=="right")value else 0),"$position/$direction $field changes only its physical box edge")
       if(field=="left"&&direction==0)checkCase(box.first!=zero.first,"receiving time's active left edge actually moves")
       if(field=="right"&&direction==1)checkCase(box.second!=zero.second,"sent time's active right edge actually moves")
       val noticeStrip=a.root.getChildAt(a.root.childCount-1) as LinearLayout
       val notice=noticeStrip.getChildAt(0) as TextView;val np=noticeStrip.layoutParams as RelativeLayout.LayoutParams
       checkCase(np.width==-1 && np.leftMargin==8 && np.rightMargin==8 && np.topMargin==4 && np.bottomMargin==4,"recall spacing is fixed, independent of all time margins")
       checkCase(noticeStrip.gravity==android.view.Gravity.CENTER_HORIZONTAL && notice.gravity==android.view.Gravity.CENTER_HORIZONTAL && notice.layoutParams.width==-1,"recall label and own full-row parent are centered")
       checkCase(notice.textColor==0xff999999.toInt() && notice.text=="张三撤回了这条消息","light recall notice is gray without rewriting actor text")
       checkCase(a.body.foreground is android.graphics.drawable.LayerDrawable,"red bubble distinction survives gray notice contract")
       if(position=="above_avatar") {
         checkCase(native.paddingLeft==0&&native.paddingTop==0&&native.paddingRight==0&&native.paddingBottom==0,"native padding cleared so configured vertical margins are effective")
         checkCase(p.rules[RelativeLayout.CENTER_HORIZONTAL]==null&&p.rules[RelativeLayout.CENTER_IN_PARENT]==null&&p.rules[RelativeLayout.BELOW]==0x7f0a0fc9,"native horizontal centering removed, history-tip BELOW retained")
         checkCase(native.textColor==0xff123456.toInt() && native.gravity==(if(direction==1)android.view.Gravity.RIGHT else android.view.Gravity.LEFT),"timestamp retains configured color and physical direction, not recall style")
         checkCase(np.rules[RelativeLayout.BELOW]==0x7f0a0f99,"above timestamp does not move recall above content")
       } else {
         val ts=a.root.getChildAt(initialChildren) as LinearLayout;val label=ts.getChildAt(0) as TextView
         checkCase(ts!==noticeStrip&&ts.id!=View.NO_ID&&np.rules[RelativeLayout.BELOW]==ts.id,"recall is independently anchored below generated time strip")
         checkCase(label.layoutParams.width==-1&&label.gravity==(if(direction==1)android.view.Gravity.RIGHT else android.view.Gravity.LEFT)&&label.textColor==0xff123456.toInt(),"below time label fills box with independent direction and color")
         ts.measure(View.MeasureSpec.makeMeasureSpec(box.second-box.first,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
         checkCase(ts.measuredWidth==box.second-box.first&&label.measuredWidth==ts.measuredWidth,"schematic MATCH_PARENT measurement follows available margin width")
       }
       checkCase(a.root.childCount==initialChildren+(if(position=="above_avatar")1 else 2),"refresh keeps distinct parents without duplicates")
     }
     FeatureOptions.current=FeatureOptions.Value(false,false);bindActual(a)
     val restored=native.layoutParams as RelativeLayout.LayoutParams
     checkCase(a.root.childCount==initialChildren && a.root.paddingTop==0,"turn-off removes every time/recall strip without cumulative padding")
     checkCase(restored.rules==originalRules&&restored.width==original.width&&restored.height==original.height&&restored.leftMargin==3&&restored.rightMargin==5&&restored.topMargin==7&&restored.bottomMargin==9,"cleanup restores exact native positioning rules and all margins")
     checkCase(native.paddingLeft==1&&native.paddingTop==11&&native.paddingRight==2&&native.paddingBottom==6&&native.textColors===originalColors&&native.background===originalBg,"cleanup restores native padding/colors/background")
     checkCase(a.body.foreground===a.originalForeground,"cleanup restores original bubble foreground")
   }
   // Physical L/R stay physical even if Android resolves relative margins in RTL.
   for(position in listOf("above_avatar","below_message")) {
     val a=actual(0,send=1);a.root.layoutDirection=View.LAYOUT_DIRECTION_RTL
     FeatureOptions.current=FeatureOptions.Value(false,true,timePosition=position,timeEveryMessage=true,marginLeft=12,marginRight=-6,marginTop=-6,marginBottom=12)
     bindActual(a)
     val p=(if(position=="above_avatar")a.holder.timeTV.layoutParams else a.root.getChildAt(a.root.childCount-1).layoutParams) as RelativeLayout.LayoutParams
     checkCase(p.marginStart==p.rightMargin&&p.marginEnd==p.leftMargin,"$position RTL resolved margins preserve physical requested sides")
     checkCase(p.topMargin==-6&&p.bottomMargin==12,"$position RTL preserves signed vertical margins")
   }
   val dark=actual(0);dark.root.resources.configuration.uiMode=android.content.res.Configuration.UI_MODE_NIGHT_YES;actions[dark.message]="张三"
   FeatureOptions.current=FeatureOptions.Value(true,true,timePosition="below_message",timeEveryMessage=true,timeDarkColor="#FF135724")
   bindActual(dark)
   val darkNotice=dark.root.getChildAt(dark.root.childCount-1) as LinearLayout
   checkCase((darkNotice.getChildAt(0) as TextView).textColor==0xffaaaaaa.toInt(),"dark recall notice uses gray theme color")
   checkCase(((dark.root.getChildAt(dark.root.childCount-2) as LinearLayout).getChildAt(0) as TextView).textColor==0xff135724.toInt(),"dark time color remains independently configurable")
   val uniqueA=actual(0);val uniqueB=actual(0)
   FeatureOptions.current=FeatureOptions.Value(false,true,timePosition="below_message",timeEveryMessage=true)
   bindActual(uniqueA);bindActual(uniqueB)
   val idA=uniqueA.root.getChildAt(uniqueA.root.childCount-1).id;val idB=uniqueB.root.getChildAt(uniqueB.root.childCount-1).id
   checkCase(idA!=View.NO_ID&&idB!=View.NO_ID&&idA!=idB,"generated time anchors are unique across distinct rows")
   checkCase(reports.none{it.contains("chat_row.bind_failed")||it.contains("chat_row.refresh_failed")},"all new margin and recall paths complete without injected runtime failures")
   check(checks==607){"Original row coverage changed: $checks"}
    for(position in listOf("above_avatar","below_message"))for(direction in 0..1){
      val extreme=actual(direction)
      FeatureOptions.current=FeatureOptions.Value(false,true,timePosition=position,timeEveryMessage=true,
        marginLeft=Int.MAX_VALUE,marginTop=Int.MIN_VALUE,marginRight=Int.MIN_VALUE,marginBottom=Int.MAX_VALUE)
      bindActual(extreme)
      val native=extreme.holder.timeTV
      val p=(if(position=="above_avatar")native.layoutParams else extreme.root.getChildAt(extreme.root.childCount-1).layoutParams) as RelativeLayout.LayoutParams
      checkCase(listOf(p.leftMargin,p.rightMargin,p.topMargin,p.bottomMargin).all{it in -FeatureOptions.MAX_SAFE_LAYOUT_PX..FeatureOptions.MAX_SAFE_LAYOUT_PX},"$position/$direction full-range spacing saturates before layout arithmetic")
      checkCase(FeatureOptions.safeLayoutSum(Int.MAX_VALUE,Int.MAX_VALUE)==FeatureOptions.MAX_SAFE_LAYOUT_PX&&FeatureOptions.safeLayoutDifference(Int.MAX_VALUE,Int.MIN_VALUE)==FeatureOptions.MAX_SAFE_LAYOUT_PX,"Long-backed geometry avoids integer wrap")
    }
    for(night in listOf(false,true)) {
      val styled=actual(0);actions[styled.message]="张三"
      if(night) styled.root.resources.configuration.uiMode=android.content.res.Configuration.UI_MODE_NIGHT_YES
      val nativeChildren=styled.root.childCount
      FeatureOptions.current=FeatureOptions.Value(true,false)
      recallPrefs[R.KEY_SIZE]=17.5f;recallPrefs[R.KEY_LIGHT]="#FF2468AC";recallPrefs[R.KEY_DARK]="#8013579B"
      bindActual(styled)
      fun notice()=(styled.root.getChildAt(styled.root.childCount-1) as LinearLayout).getChildAt(0) as TextView
      checkCase(notice().textSize==17.5f && notice().textColor==(if(night)0x8013579b.toInt() else 0xff2468ac.toInt()),"real recall model applies configured light/dark color and size")
      checkCase(notice().gravity==android.view.Gravity.CENTER_HORIZONTAL && notice().layoutParams.width==-1,"custom recall style retains centered independent full-row label")
      checkCase(styled.root.childCount==nativeChildren+1&&styled.holder.timeTV.visibility==View.VISIBLE,"recall style does not enable time or duplicate its row")
      recallPrefs[R.KEY_SIZE]=8f;runtime.refreshVisible()
      checkCase(notice().textSize==8f&&styled.root.childCount==nativeChildren+1,"changed size applied on refresh without duplicate")
      recallPrefs[R.KEY_SIZE]="bad primitive";runtime.refreshVisible()
      checkCase(notice().textSize==10f&&notice().textColor==(if(night)0xffaaaaaa.toInt() else 0xff999999.toInt()),"malformed recall style falls back to actual model defaults")
      FeatureOptions.current=FeatureOptions.Value(false,false);bindActual(styled)
      checkCase(styled.root.childCount==nativeChildren&&styled.body.foreground===styled.originalForeground,"turning recall off cleans styled notice and restores body")
      recallPrefs.clear()
    }
    println("PASS $checks real ChatRowRuntime JVM assertions (decoded kh/native-time parameters; Android substitutes, not device rendering)")
}
''')

compiler=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=artifact('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=artifact('org.jetbrains','annotations','13.0')
reflect=artifact('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
runtime=':'.join([str(classes),stdlib,coroutines,annotations])
actual=[root/'app/src/main/java/com/luckycry/blackearstud/core/RecallNoticeRules.java',
 root/'app/src/main/java/com/luckycry/blackearstud/xposed/ChatMessageAccess.kt',
 root/'app/src/main/java/com/luckycry/blackearstud/xposed/ChatRowRuntime.kt',
  root/'app/src/main/java/com/luckycry/blackearstud/xposed/RuntimeDiagnostics.kt',
   root/'app/src/main/java/com/luckycry/blackearstud/config/RecallStyleOptions.kt',feature,test]
subprocess.run(['javac','-cp',str(classes),'-d',str(classes),str(actual[0])],check=True)
subprocess.run(['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),
 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21',
 '-classpath',runtime,'-d',str(classes)]+[str(f) for f in actual[1:]],check=True)
subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.ChatRowRuntimeTestKt'],check=True)
if args.android_jar:
    real = work/'real-sdk'; real.mkdir()
    real_runtime=':'.join([str(args.android_jar),str(args.api_jar),stdlib,annotations])
    sources=[root/'app/src/main/java/com/luckycry/blackearstud/xposed'/n for n in ('ChatRowRuntime.kt','ChatMessageAccess.kt','RuntimeDiagnostics.kt')]
    sources += [feature,root/'app/src/main/java/com/luckycry/blackearstud/config/RecallStyleOptions.kt']
    subprocess.run(['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),
      'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21',
      '-classpath',real_runtime,'-d',str(real)]+[str(f) for f in sources],check=True)
    print('PASS actual ChatRowRuntime compile against real Android SDK and API102 (not device execution)')
print('Temporary JVM substitute test output:',work)
