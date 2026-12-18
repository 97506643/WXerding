#!/usr/bin/env python3
"""Drive the actual native quick-action dispatcher against fake Android/WeChat classes only."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
r=Path(__file__).resolve().parents[1];w=Path(tempfile.mkdtemp(prefix='blackearstud-quick-actions-'));out=w/'classes';out.mkdir()
def jar(g,n,v):
 hits=list((a.cache/g/n/v).glob(f'*/{n}-{v}.jar'));assert len(hits)==1,(n,hits);return str(hits[0])
def put(n,s):
 f=w/n;f.write_text(s);return str(f)
files=[put('Context.kt',r'''package android.content
open class Context {fun getString(id:Int):String=when(id){0x7f100436->"ALBUM";0x7f100432->"CAMERA";0x7f100448->"VIDEO";0x7f10044a->"VOICE";0x7f100429->"FILE";else->error("unexpected string id")}}
'''),put('Graphics.kt',r'''package android.graphics
class Rect(var left:Int=0,var top:Int=0,var right:Int=0,var bottom:Int=0){fun width()=right-left;fun height()=bottom-top;fun contains(r:Rect)=left<=r.left&&top<=r.top&&right>=r.right&&bottom>=r.bottom}
'''),put('Looper.kt',r'''package android.os
class Looper{companion object{val main=Looper();var current:Looper?=main;fun myLooper()=current;fun getMainLooper()=main}}
'''),put('Views.kt',r'''package android.view
import android.content.Context
import android.graphics.Rect
open class View(val context:Context=Context()){
 var parent:ViewGroup?=null;var id=0;var tag:Any?=null
 var width=60;var height=40;var isAttachedToWindow=true;var isShown=true;var isEnabled=true;var windowVisibility=VISIBLE;var alpha=1f;var windowToken:Any?=TOKEN;var isLayoutRequested=false;var isClickable=true
 var click:(()->Unit)?=null;var clicks=0;var visible=true;var bounds=Rect(0,0,60,40)
 fun hasOnClickListeners()=click!=null
 fun performClick():Boolean{clicks++;click?.invoke();return click!=null}
 open fun <T:View>findViewById(id:Int):T? {if(this.id==id)return this as T;return null}
 fun getGlobalVisibleRect(out:Rect):Boolean {out.left=bounds.left;out.top=bounds.top;out.right=bounds.right;out.bottom=bounds.bottom;return visible}
 companion object{const val VISIBLE=0;val TOKEN=Any()}
}
open class ViewGroup:View(){val children=mutableListOf<View>();val childCount get()=children.size;fun getChildAt(i:Int):View?=children.getOrNull(i);fun add(v:View){children+=v;v.parent=this};override fun <T:View>findViewById(id:Int):T?{super.findViewById<T>(id)?.let{return it};for(v in children)v.findViewById<T>(id)?.let{return it};return null}}
'''),put('Widgets.kt',r'''package android.widget
import android.view.*
interface ListAdapter {val count:Int;fun getItemId(p:Int):Long;fun isEnabled(p:Int):Boolean}
open class AdapterView:ViewGroup(){fun interface OnItemClickListener{fun onItemClick(parent:AdapterView,view:View,position:Int,id:Long)}}
open class GridView:AdapterView(){var adapter:ListAdapter?=null;var onItemClickListener:OnItemClickListener?=null;var firstVisiblePosition=0;var wrongPosition=false;var dispatches=0;var lastChild:View?=null;var lastPosition=-1;var lastId=0L;var dispatchResult=true
 fun getPositionForView(v:View)=if(wrongPosition)-1 else firstVisiblePosition+children.indexOf(v)
 fun performItemClick(v:View,p:Int,id:Long):Boolean {dispatches++;lastChild=v;lastPosition=p;lastId=id;onItemClickListener?.onItemClick(this,v,p,id);return dispatchResult}}
open class ImageButton:View()
class TextView:View(){var text:CharSequence=""}
'''),put('Flipper.kt',r'''package com.tencent.mm.ui.base
class MMFlipper:android.view.ViewGroup(){var screen=0;fun getCurScreen()=screen}
'''),put('NativeTest.kt',r'''package com.tencent.mm.pluginsdk.ui.chat
import android.view.*
import android.widget.*
import android.graphics.Rect
import android.os.Looper
import com.tencent.mm.ui.base.MMFlipper
import com.luckycry.blackearstud.xposed.ChatQuickActions80
open class ChatFooter:ViewGroup(){@JvmField var h:AppPanel?=null;@JvmField var B:ImageButton?=null}
class WrongFooter:ChatFooter()
class AppPanel:ViewGroup(){@JvmField var i=BooleanArray(26){true};@JvmField var r:MMFlipper?=null;@JvmField var q:List<AppGrid> = emptyList();@JvmField var z=8;@JvmField var w=5;@JvmField var x=5;@JvmField var V:Any?=null}
class AppGrid:GridView(){@JvmField var i=0;@JvmField var g=8;@JvmField var m=5;@JvmField var f=5;@JvmField var n:Any?=null;@JvmField var d:Any?=null;@JvmField var r:AdapterView.OnItemClickListener?=null}
// Package-private host classes exercise accessibility, not only all-public fake objects.
private class m(@JvmField var a:AppPanel){var order=listOf(20,4,1,0,2);var calls=0;var callback:(()->Unit)?=null;fun a(p:Int):Int{calls++;callback?.invoke();return order.getOrElse(p){Int.MAX_VALUE}}}
private class c(@JvmField var i:AppGrid):ListAdapter{var size=5;var disabled=-1;var dynamicAt=-1;var idChanges=false;var reads=0;var callback:(()->Unit)?=null;override val count get()=size
 override fun getItemId(p:Int):Long{reads++;callback?.invoke();return 9000L+p+(if(idChanges)reads else 0)}
 override fun isEnabled(p:Int)=p!=disabled
 fun c(p:Int):Any?=if(p==dynamicAt)x() else null}
private class e(@JvmField var d:View,@JvmField var e:TextView,@JvmField var p:String)
private class a(@JvmField var d:AppGrid):AdapterView.OnItemClickListener{var callback:(()->Unit)?=null;override fun onItemClick(parent:AdapterView,view:View,position:Int,id:Long){callback?.invoke()}}
private class x
private var assertions=0
private fun ok(v:Boolean,label:String){assertions++;check(v){"$assertions: $label"}}
private class F(val footer:ChatFooter=ChatFooter()){
 val panel=AppPanel();val flipper=MMFlipper();val grid=AppGrid();val mapper=m(panel);val adapter=c(grid);val listener=a(grid);val plus=ImageButton();val bridge=ChatQuickActions80(ClassLoader.getSystemClassLoader())
 init{
  footer.id=0x7f0a4be6;footer.h=panel;footer.B=plus;footer.add(panel);footer.add(plus);plus.id=0x7f0a0f5f;plus.click={panel.isShown=true}
  panel.r=flipper;panel.q=listOf(grid);panel.V=mapper;panel.add(flipper);flipper.add(grid)
  flipper.width=800;flipper.height=600;flipper.bounds=Rect(0,0,800,600);grid.width=800;grid.height=600;grid.bounds=Rect(0,0,800,600)
  grid.d=mapper;grid.n=adapter;grid.adapter=adapter;grid.r=listener;grid.onItemClickListener=listener
  populate()
 }
 fun populate(){grid.children.forEach{it.parent=null};grid.children.clear();for((j,semantic) in mapper.order.withIndex()){
   val child=ViewGroup();child.bounds=Rect(j*65,0,j*65+60,40)
   val label=TextView();label.id=0x7f0a0535;label.text=label.context.getString(labelId(semantic));child.add(label)
   child.tag=e(child,label,key(semantic));grid.add(child)
  }}
 fun run(semantic:Int)=bridge.activate(footer,semantic)
 fun child(semantic:Int)=grid.children[mapper.order.indexOf(semantic)]
}
private fun key(n:Int)=when(n){0->"album";1->"camera";2->"voip_video";3,4->"voip_voice";20->"file";else->"unknown"}
private fun labelId(n:Int)=when(n){0->0x7f100436;1->0x7f100432;2->0x7f100448;3,4->0x7f10044a;else->0x7f100429}
private fun reject(label:String,alter:(F)->Unit){val f=F();alter(f);ok(!f.run(0),"$label refused");ok(f.grid.dispatches==0&&f.plus.clicks==0,"$label invokes no native click")}
fun main(){
 for(semantic in listOf(0,1,2,4,20)){val f=F();val pos=f.mapper.order.indexOf(semantic)
  ok(f.run(semantic),"requested native semantic $semantic handled")
  ok(f.grid.dispatches==1&&f.grid.lastPosition==pos&&f.grid.lastChild===f.child(semantic)&&f.grid.lastId==9000L+pos,"exact visible child/current id, not semantic as position")
  ok(f.plus.clicks==0,"shown panel does not toggle plus")
 }
 for(semantic in listOf(-1,3,6,26,Int.MAX_VALUE)){val f=F();ok(!f.run(semantic)&&f.grid.dispatches==0&&f.plus.clicks==0,"non-white semantic refused")}
 reject("footer wrong ID"){it.footer.id=42};reject("footer wrong exact class"){ }
 // Above default fixture is ordinary; separately exercise subclass before rejecting wrong class.
 val subclass=F(WrongFooter());ok(!subclass.run(0)&&subclass.grid.dispatches==0,"footer subclass refused")
 reject("footer detached"){it.footer.isAttachedToWindow=false};reject("footer disabled"){it.footer.isEnabled=false}
 reject("null window token"){it.footer.windowToken=null};reject("different label window"){(it.child(0).tag as e).e.windowToken=Any()}
 reject("capability hidden"){it.panel.i[0]=false};reject("missing capability slot"){it.panel.i=BooleanArray(0)}
 reject("wrong current page"){it.flipper.screen=1};reject("wrong grid page"){it.grid.i=1};reject("wrong parent"){it.grid.parent=ViewGroup()}
 reject("layout in progress"){it.grid.isLayoutRequested=true};reject("capacity mismatch"){it.grid.g=9};reject("native total mismatch"){it.grid.m=7}
 reject("service boundary mismatch"){it.grid.f=9};reject("invalid count order"){it.panel.x=0}
 reject("adapter replaced"){it.grid.adapter=object:ListAdapter{override val count=5;override fun isEnabled(p:Int)=true;override fun getItemId(p:Int)=0L}}
 reject("adapter owner stale"){it.adapter.i=AppGrid()};reject("mapper owner stale"){it.mapper.a=AppPanel()};reject("mapper replaced"){it.panel.V=Any()}
 reject("listener replaced"){it.grid.onItemClickListener=AdapterView.OnItemClickListener{_,_,_,_->}}
 reject("listener owner stale"){it.listener.d=AppGrid()};reject("adapter disabled item"){it.adapter.disabled=it.mapper.order.indexOf(0)}
 reject("dynamic entry before semantic switch"){it.adapter.dynamicAt=it.mapper.order.indexOf(0)}
 reject("recycled holder key"){(it.child(0).tag as e).p="camera"};reject("holder child stale"){(it.child(0).tag as e).d=View()}
 reject("holder wrong type"){it.child(0).tag="album"};reject("label text mismatch"){(it.child(0).tag as e).e.text="PRIVATE"}
 reject("label different actual child"){(it.child(0).tag as e).e=TextView()};reject("child disabled"){it.child(0).isEnabled=false}
 reject("child detached"){it.child(0).isAttachedToWindow=false};reject("clipped child"){it.child(0).bounds.right--}
 reject("offscreen current child"){it.child(0).bounds=Rect(900,0,960,40)};reject("invalid position mapping"){it.grid.wrongPosition=true}
 reject("negative first visible index"){it.grid.firstVisiblePosition=-1};reject("changed item identity"){it.adapter.idChanges=true}
 reject("panel replaced during preflight"){it.adapter.callback={it.footer.h=AppPanel()}}
 reject("capability changes during preflight"){it.adapter.callback={it.panel.i[0]=false}}
 reject("current page changes during preflight"){it.adapter.callback={it.flipper.screen=1}}
 val duplicate=F();duplicate.mapper.order=listOf(0,0,1,4,20);duplicate.populate();ok(!duplicate.run(0)&&duplicate.grid.dispatches==0,"duplicate semantic candidates refused")
 val group=F();group.mapper.order=listOf(3,1,0,20);group.adapter.size=4;group.panel.w=4;group.panel.x=4;group.grid.m=4;group.grid.f=4;group.populate();ok(!group.run(4)&&group.grid.dispatches==0,"MultiTalk3 never impersonates voice4")
 val hidden=F();hidden.panel.isShown=false;val plusTag=Any();hidden.plus.tag=plusTag
 ok(!hidden.run(0)&&hidden.plus.clicks==1&&hidden.grid.dispatches==0,"hidden panel opens plus exactly once only")
 ok(hidden.plus.tag===plusTag,"native plus tag left unchanged")
 ok(hidden.run(0)&&hidden.grid.dispatches==1&&hidden.plus.clicks==1,"second user click dispatches actual item")
 val disabledPlus=F();disabledPlus.panel.isShown=false;disabledPlus.plus.isEnabled=false;ok(!disabledPlus.run(0)&&disabledPlus.plus.clicks==0,"disabled plus never forced")
 val otherPage=F();otherPage.flipper.screen=0;otherPage.mapper.order=listOf(1,2,4,20,0);otherPage.grid.children.removeAt(4);ok(!otherPage.run(0)&&otherPage.grid.dispatches==0,"unrendered target never manufactured")
 val reentrant=F();var nested=true;reentrant.listener.callback={nested=reentrant.run(1)}
 ok(reentrant.run(0)&&!nested&&reentrant.grid.dispatches==1,"native callback cannot recursively dispatch")
 val failure=F();val error=IllegalStateException("synthetic dispatch error");failure.listener.callback={throw error}
 try{failure.run(0);error("swallowed dispatch exception")}catch(t:Throwable){ok(t===error&&failure.grid.dispatches==1,"native exception propagated once; no retry")}
 failure.listener.callback=null;ok(failure.run(1)&&failure.grid.dispatches==2,"reentry guard released after exception for next explicit action")
 val plusFailure=F();plusFailure.panel.isShown=false;plusFailure.plus.click={throw error}
 try{plusFailure.run(0);error("swallowed plus error")}catch(t:Throwable){ok(t===error&&plusFailure.plus.clicks==1,"native plus error propagated once")}
 Looper.current=null;val off=F();ok(!off.run(0)&&off.grid.dispatches==0,"off main thread cannot click");Looper.current=Looper.main
 println("PASS $assertions actual action-dispatch assertions; Android/host menus are JVM substitutes, no real media/send/call/device execution")
}
''')]
# Remove one intentionally neutral placeholder; every reject case must actually alter state.
file=Path(files[-1]);text=file.read_text().replace(';reject("footer wrong exact class"){ }','');file.write_text(text)
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0')
compiler=[jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]
subprocess.run(['java','-cp',':'.join(compiler),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-nowarn','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',f'{stdlib}:{ann}','-d',str(out),*files,str(r/'app/src/main/java/com/luckycry/blackearstud/xposed/ChatQuickActions80.kt')],check=True)
subprocess.run(['java','-cp',f'{out}:{stdlib}:{ann}','com.tencent.mm.pluginsdk.ui.chat.NativeTestKt'],check=True)
print('Compiled actual ChatQuickActions80:',w)
