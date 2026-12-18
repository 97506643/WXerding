#!/usr/bin/env python3
"""Compile the actual RC22 direct-action bridge against isolated Android/native-menu substitutes.

No Android device, WeChat operation, message sending, camera, permission or call is executed.
Only this test fixture creates fake native adapter rows and records fake listener calls.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, required=True)
a = p.parse_args()
r = Path(__file__).resolve().parents[1]
w = Path(tempfile.mkdtemp(prefix='blackearstud-chat-direct-actions-'))
out = w / 'classes'
out.mkdir()

def jar(group, name, version):
    found = list((a.cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    if len(found) != 1:
        raise RuntimeError(f'Expected one cached artifact {name}: {found}')
    return str(found[0])

def put(name, text):
    path = w / name
    path.write_text(text)
    return str(path)

files = [put('ConfigRegistry.kt', '''package jr0
class i1 {companion object{@JvmField var plugin:Any?=com.tencent.mm.plugin.zero.a();@JvmStatic fun v(type:Class<*>):Any?=plugin}}
'''),put('ConfigApi.kt','package lf5\ninterface e'),put('ConfigValues.kt','''package zp
class e {fun i():Int{if(fail)error("PRIVATE_CONFIG");return mode};companion object{var mode=0;var fail=false}}
class j {fun c(key:String,default:Int):Int{check(key=="EnableVoiceVoipFromPlugin"&&default==1);if(fail)error("PRIVATE_CONFIG");return voiceMenu};companion object{var voiceMenu=1;var fail=false}}
'''),put('Zero.kt','''package com.tencent.mm.plugin.zero
class a:lf5.e {fun a()=zp.e();fun b()=zp.j()}
'''),put('Wk.kt', 'package sp5\nclass d'), put('Chatting.kt', r'''package com.tencent.mm.ui.chatting
class h4(@JvmField var j:sp5.d)
class s4(@JvmField var b:h4):com.tencent.mm.pluginsdk.ui.chat.v()
'''), put('Context.kt', r'''package android.content
open class Context {
 fun getString(id:Int):String=when(id){
  0x7f100436->"ALBUM";0x7f100432->"CAMERA";0x7f100448->"VIDEO";
  0x7f10044a->"VOICE";0x7f100430->"LOCATION";0x7f100428->"FAVORITE";
  0x7f100423->"CONTACT";0x7f100429->"FILE";0x7f100435->"MUSIC";
  else->error("unexpected string resource $id")
 }
}
'''), put('Graphics.kt', r'''package android.graphics
class Rect(var left:Int=0,var top:Int=0,var right:Int=0,var bottom:Int=0){
 fun width()=right-left;fun height()=bottom-top
 fun contains(r:Rect)=left<=r.left&&top<=r.top&&right>=r.right&&bottom>=r.bottom
}
'''), put('Os.kt', r'''package android.os
class Looper {companion object{val main=Looper();var current:Looper?=main;fun myLooper()=current;fun getMainLooper()=main}}
'''), put('Views.kt', r'''package android.view
import android.content.Context
import android.graphics.Rect
open class View(val context:Context=Context()){
 var parent:ViewGroup?=null;var id=0;var tag:Any?=null;var layoutParams:ViewGroup.LayoutParams?=null
 var width=0;var height=0;var isAttachedToWindow=false;var isShown=false
 var isEnabled=true;var windowVisibility=VISIBLE;var visibility=VISIBLE;var alpha=1f
 var windowToken:Any?=null;var isLayoutRequested=true;var isClickable=true
 var click:(()->Unit)?=null;var clicks=0;var bounds=Rect();var visible=false
 open fun measure(widthSpec:Int,heightSpec:Int){}
 object MeasureSpec {const val EXACTLY=1073741824;fun makeMeasureSpec(size:Int,mode:Int)=size or mode;fun getSize(spec:Int)=spec and 0x3fffffff;fun getMode(spec:Int)=spec and -1073741824}
 fun hasOnClickListeners()=click!=null
 fun performClick():Boolean {clicks++;click?.invoke();return click!=null}
 open fun <T:View> findViewById(id:Int):T? {if(this.id==id)return this as T;return null}
 fun getGlobalVisibleRect(out:Rect):Boolean {out.left=bounds.left;out.top=bounds.top;out.right=bounds.right;out.bottom=bounds.bottom;return visible}
 companion object {const val VISIBLE=0;const val INVISIBLE=4;const val GONE=8}
}
open class ViewGroup(context:Context=Context()):View(context){
 class LayoutParams(var width:Int,var height:Int)
 val children=mutableListOf<View>();val childCount get()=children.size
 fun getChildAt(i:Int):View?=children.getOrNull(i)
 fun add(v:View){children+=v;v.parent=this}
 fun remove(v:View){children.remove(v);if(v.parent===this)v.parent=null}
 override fun <T:View> findViewById(id:Int):T? {
  super.findViewById<T>(id)?.let{return it}
  for(v in children)v.findViewById<T>(id)?.let{return it}
  return null
 }
}
'''), put('Widgets.kt', r'''package android.widget
import android.content.Context
import android.view.*
interface ListAdapter {
 val count:Int
 fun getItemId(position:Int):Long
 fun isEnabled(position:Int):Boolean
 fun getView(position:Int,convertView:View?,parent:ViewGroup):View
}
open class AdapterView(context:Context=Context()):ViewGroup(context){
 fun interface OnItemClickListener {fun onItemClick(parent:AdapterView,view:View,position:Int,id:Long)}
}
open class GridView(context:Context=Context()):AdapterView(context){
 var adapter:ListAdapter?=null;var onItemClickListener:OnItemClickListener?=null
 var firstVisiblePosition=0;var wrongPosition=false;var performItemClicks=0
 fun getPositionForView(v:View)=if(wrongPosition)-1 else firstVisiblePosition+children.indexOf(v)
 fun performItemClick(v:View,p:Int,id:Long):Boolean {performItemClicks++;onItemClickListener?.onItemClick(this,v,p,id);return onItemClickListener!=null}
}
open class ImageButton:View()
class TextView:View(){var text:CharSequence=""}
'''), put('Flipper.kt', r'''package com.tencent.mm.ui.base
class MMFlipper:android.view.ViewGroup(){
 fun interface OnMeasureListener {fun measured(width:Int,height:Int)}
 var screen=0;var reads=0;var setScreens=0;@JvmField var s:Any?=null
 var measures=0;var lastWidthSpec=0;var lastHeightSpec=0;var beforeMeasure:(()->Unit)?=null
 fun getCurScreen():Int{reads++;return screen}
 fun setToScreen(index:Int){setScreens++;screen=index}
 override fun measure(widthSpec:Int,heightSpec:Int){measures++;lastWidthSpec=widthSpec;lastHeightSpec=heightSpec;beforeMeasure?.invoke();(s as? OnMeasureListener)?.measured(android.view.View.MeasureSpec.getSize(widthSpec),android.view.View.MeasureSpec.getSize(heightSpec))}
}
'''), put('NativeTest.kt', r'''package com.tencent.mm.pluginsdk.ui.chat
import android.content.Context
import android.os.Looper
import android.view.*
import android.widget.*
import com.tencent.mm.ui.base.MMFlipper
import com.luckycry.blackearstud.xposed.ChatQuickActions80
import com.luckycry.blackearstud.config.ChatQuickActionOptions

open class ChatFooter:ViewGroup(){
 @JvmField var d:String="alice"
 @JvmField var h:AppPanel?=null
 @JvmField var B:ImageButton?=null
}
class WrongFooter:ChatFooter()
open class v
class x5(val chat:sp5.d){var talker:String="alice";fun c()=talker;fun a()=chat}
class a0(@JvmField var a:Boolean=true)
class b0 {
 @JvmField var l=a0();@JvmField var m=a0();@JvmField var f=a0();@JvmField var g=a0()
 var album=true;var camera=true;var video=true;var voice=true;fun a()=album;fun b()=camera;fun c()=video;fun d()=voice
}
class AppPanel:ViewGroup(){
 @JvmField var i=BooleanArray(26){true}
 @JvmField var q:List<AppGrid> = emptyList()
 @JvmField var r:MMFlipper?=null
 @JvmField var s:Any?=Any()
 @JvmField var z=3
 @JvmField var w=5
 @JvmField var x=5
 @JvmField var V:Any?=null
 @JvmField var B=-1
 @JvmField var A=0
 @JvmField var D=0
 @JvmField var t=400
 @JvmField var u=200
 private val chatContext=sp5.d()
 @JvmField var m:com.tencent.mm.pluginsdk.ui.chat.v?=com.tencent.mm.ui.chatting.s4(com.tencent.mm.ui.chatting.h4(chatContext))
 @JvmField var o:com.tencent.mm.pluginsdk.ui.chat.x5?=com.tencent.mm.pluginsdk.ui.chat.x5(chatContext)
 @JvmField var C:com.tencent.mm.pluginsdk.ui.chat.b0?=com.tencent.mm.pluginsdk.ui.chat.b0()
 var initCalls=0;var initModel:(()->Unit)?=null
 var arrangeCalls=0;var nativeHeight=200;var beforeArrange:(()->Unit)?=null
 fun F(){arrangeCalls++;beforeArrange?.invoke();findViewById<View>(0x7f0a055e)?.layoutParams?.height=nativeHeight}
 companion object {@JvmStatic fun r(panel:AppPanel){panel.initCalls++;panel.initModel?.invoke()}}
}
class h(@JvmField var a:AppPanel):MMFlipper.OnMeasureListener{
 override fun measured(width:Int,height:Int){a.t=width;a.u=height;AppPanel.r(a)}
}
class AppGrid:GridView(){
 @JvmField var i=0;@JvmField var g=3;@JvmField var m=5;@JvmField var f=5
 @JvmField var n:Any?=null;@JvmField var d:Any?=null
 @JvmField var r:AdapterView.OnItemClickListener?=null
}
private class n(@JvmField var a:AppPanel){
 var order=listOf(4,1,2,0,20)
 var reads=0;var callback:(()->Unit)?=null
 fun a(global:Int):Int {reads++;callback?.invoke();return order.getOrElse(global){Int.MAX_VALUE}}
}
private class e(@JvmField var d:View,@JvmField var e:TextView,@JvmField var p:String)
private class y
private class c(@JvmField var i:AppGrid):ListAdapter{
 var size=0;var disabled=mutableSetOf<Int>();var dynamic=mutableSetOf<Int>()
 var renderCount=0;var infoReads=0;var idReads=0
 var renderChange:((View)->Unit)?=null;var onRender:(()->Unit)?=null
 var onId:(()->Unit)?=null;var idChanges=false
 var lastPosition=-1;var lastParent:ViewGroup?=null;var lastConvert:View?=null
 var lastCreated:View?=null
 override val count get()=size
 override fun getItemId(position:Int):Long {idReads++;onId?.invoke();return 7000L+i.i*100+position+(if(idChanges)idReads else 0)}
 override fun isEnabled(position:Int)=position !in disabled
 fun c(position:Int):Any? {infoReads++;return if(position in dynamic)y() else null}
 override fun getView(position:Int,convertView:View?,parent:ViewGroup):View {
  renderCount++;lastPosition=position;lastParent=parent;lastConvert=convertView
  onRender?.invoke()
  val mapper=i.d as n
  val semantic=mapper.a(i.i*i.g+position)
  val child=ViewGroup();child.width=60;child.height=40;child.isLayoutRequested=false
  // It is a real row produced by the native fake adapter, intentionally UNATTACHED,
  // NOT SHOWN, not in grid.children, and without a window token.
  val label=TextView();label.id=0x7f0a0543;label.text=child.context.getString(labelId(semantic))
  child.add(label);child.tag=e(child,label,key(semantic))
  renderChange?.invoke(child)
  lastCreated=child
  return child
 }
}
private class a(@JvmField var d:AppGrid):AdapterView.OnItemClickListener{
 var calls=0;var lastChild:View?=null;var lastParent:AdapterView?=null
 var lastPosition=-1;var lastId=0L;var lastSemantic=-1
 var callback:(()->Unit)?=null
 override fun onItemClick(parent:AdapterView,view:View,position:Int,id:Long){
  calls++;lastParent=parent;lastChild=view;lastPosition=position;lastId=id
  lastSemantic=(d.d as n).a(d.i*d.g+position)
  callback?.invoke()
 }
}
private var assertions=0
private fun ok(value:Boolean,message:String){assertions++;check(value){"$assertions: $message"}}
private fun key(semantic:Int)=when(semantic){0->"album";1->"camera";2->"voip_video";3,4->"voip_voice";6->"location";12->"favorite";16->"contact_card";20->"file";22->"music";else->"unknown"}
private fun labelId(semantic:Int)=when(semantic){0->0x7f100436;1->0x7f100432;2->0x7f100448;3,4->0x7f10044a;6->0x7f100430;12->0x7f100428;16->0x7f100423;20->0x7f100429;22->0x7f100435;else->error("unsupported test semantic $semantic")}
private val supported=listOf(0,1,2,3,4,6,12,16,20,22)
private val personalOrder=listOf(22,4,12,1,6,2,16,0,20)
private val groupOrder=listOf(20,3,0,16,2,6,1,22,12)
private class F(val footer:ChatFooter=ChatFooter(),order:List<Int> = listOf(4,1,2,0,20),capacity:Int=3){
 val panel=AppPanel();val flipper=MMFlipper();val mapper=n(panel);val nativeFrame=View()
 val grids=mutableListOf<AppGrid>();val adapters=mutableListOf<c>();val listeners=mutableListOf<a>()
 val plus=ImageButton();val bridge=ChatQuickActions80(ClassLoader.getSystemClassLoader())
 init{
  footer.id=0x7f0a4cbb;footer.isAttachedToWindow=true;footer.isShown=true
  footer.width=400;footer.height=60;footer.isLayoutRequested=false;footer.windowToken=Any()
  footer.h=panel;footer.B=plus;footer.add(plus)
  plus.id=0x7f0a0f5f;plus.isAttachedToWindow=true;plus.isShown=true;plus.windowToken=footer.windowToken
  panel.o!!.talker=footer.d
   plus.click={error("DIRECT implementation must never click native plus")}
  // Panel is attached to the logical footer tree but its entire menu subtree is
  // unmeasured/unattached/GONE. Direct dispatch must not need screen visibility.
  footer.add(panel);panel.visibility=View.GONE;panel.isShown=false;panel.isAttachedToWindow=false
  panel.z=capacity;panel.w=order.size;panel.x=order.size;panel.r=flipper
  mapper.order=order;panel.V=mapper;panel.add(flipper);flipper.s=h(panel)
  nativeFrame.id=0x7f0a055e;nativeFrame.layoutParams=ViewGroup.LayoutParams(-1,200);panel.add(nativeFrame)
  val pages=if(order.isEmpty())0 else (order.size+capacity-1)/capacity
  for(page in 0 until pages){
   val grid=AppGrid();grid.i=page;grid.g=capacity;grid.m=order.size;grid.f=order.size
   val adapter=c(grid);adapter.size=minOf(capacity,order.size-page*capacity)
   val listener=a(grid)
   grid.d=mapper;grid.n=adapter;grid.adapter=adapter;grid.r=listener;grid.onItemClickListener=listener
   flipper.add(grid);grids+=grid;adapters+=adapter;listeners+=listener
  }
  panel.q=grids.toList()
 }
 fun run(semantic:Int)=bridge.activate(footer,semantic)
 fun asGroup(){footer.d="room@chatroom";panel.o!!.talker=footer.d}
 fun location(semantic:Int):Pair<Int,Int>{val global=mapper.order.indexOf(semantic);check(global>=0);return global/panel.z to global%panel.z}
 fun calls()=listeners.sumOf{it.calls}
 fun renders()=adapters.sumOf{it.renderCount}
 fun frameworkClicks()=grids.sumOf{it.performItemClicks}+plus.clicks
 fun assertNoClicks(label:String){ok(calls()==0&&frameworkClicks()==0,"$label invokes no native listener/plus/performItemClick")}
}
private fun reject(label:String,change:(F)->Unit){
 val f=F();change(f);ok(!f.run(0),"$label is rejected")
 f.assertNoClicks(label)
 ok(f.renders()==0,"$label fails BEFORE native getView")
}
private fun rejectRendered(label:String,change:(F,View)->Unit){
 val f=F();val (page,_)=f.location(0);f.adapters[page].renderChange={change(f,it)}
 ok(!f.run(0),"$label native-row validation rejects")
 f.assertNoClicks(label)
 ok(f.renders()==1,"$label materializes only one native row and does not retry")
}
fun main(){
 for(semantic in supported){
  // Both voice IDs are intentionally in the fixture to prove kind, not label/order, selects them.
  val order=listOf(22,4,12,1,6,2,16,0,3,20)
  val f=F(order=order);if(semantic==3)f.asGroup()
  val (page,position)=f.location(semantic);val originalScreen=f.flipper.screen
  ok(f.run(semantic),"closed/unattached menu directly dispatches semantic $semantic")
  val listener=f.listeners[page];val adapter=f.adapters[page]
  ok(f.calls()==1&&listener.calls==1&&listener.lastSemantic==semantic,"exact original native listener branch $semantic")
  ok(listener.lastParent===f.grids[page]&&listener.lastPosition==position,"page-local position, not semantic/global index")
  ok(listener.lastId==7000L+page*100+position,"item ID comes from native adapter")
  ok(listener.lastChild===adapter.lastCreated&&adapter.lastParent===f.grids[page]&&adapter.lastConvert==null,"native adapter getView is sole row constructor")
  ok(f.renders()==1&&f.grids[page].children.isEmpty()&&listener.lastChild?.parent==null,"unattached native-produced row need not be rendered on screen")
  ok(f.frameworkClicks()==0&&f.flipper.screen==originalScreen&&!f.panel.isShown,"no plus click, no grid performItemClick, no page change or expansion")
 }
 // Native merge mode: semantic4 is hidden but voice remains in the original2 chooser.
  fun merged()=F(order=listOf(0,1,2,20)).apply{panel.i[4]=false;panel.C!!.m.a=false}
  val mergedVoice=merged();ok(mergedVoice.run(4)&&mergedVoice.calls()==1&&mergedVoice.listeners.single{it.calls==1}.lastSemantic==2,"merged voice opens actual native call chooser2 once instead of rejecting hidden4")
  ok(mergedVoice.renders()==1&&mergedVoice.frameworkClicks()==0&&!mergedVoice.panel.i[4]&&!mergedVoice.panel.C!!.m.a,"merge routing leaves native flags/menu unchanged; no fabricated row or plus tap")
  for(mode in listOf(0,1,3)){
   zp.e.mode=mode;val f=merged();ok(f.run(4)&&f.calls()==1,"merged native mode $mode permits existing chooser entry")
  };zp.e.mode=0
  fun rejectMerge(label:String,change:(F)->Unit){val f=merged();change(f);ok(!f.run(4),label);f.assertNoClicks(label);ok(f.renders()==0,"$label before getView")}
  rejectMerge("actual voice denied l=false"){it.panel.C!!.l.a=false}
  rejectMerge("not merged m=true"){it.panel.C!!.m.a=true}
  rejectMerge("native video entry capability false"){it.panel.i[2]=false}
  rejectMerge("video itself disabled f=false"){it.panel.C!!.f.a=false}
  rejectMerge("video display disabled g=false"){it.panel.C!!.g.a=false}
  rejectMerge("no capabilities object"){it.panel.C=null}
  rejectMerge("group cannot use merged single voice"){it.asGroup()}
  zp.e.mode=2;rejectMerge("mode2 cannot guarantee a chooser"){ };zp.e.mode=0
  zp.j.voiceMenu=0;rejectMerge("disabled native voice chooser never calls video instead"){ };zp.j.voiceMenu=1
  zp.e.fail=true;rejectMerge("mode config error fails closed"){ };zp.e.fail=false
  zp.j.fail=true;rejectMerge("voice config error fails closed"){ };zp.j.fail=false
  val savedZero=jr0.i1.plugin;jr0.i1.plugin=null;rejectMerge("absent zero plugin fails closed"){ };jr0.i1.plugin=savedZero
  val noChooser=F(order=listOf(0,1,20));noChooser.panel.i[4]=false;noChooser.panel.C!!.m.a=false
  ok(!noChooser.run(4)&&noChooser.renders()==0&&noChooser.calls()==0,"no native2 target never guesses index")
  for(change in listOf<(F)->Unit>({it.panel.C!!.l.a=false},{it.panel.C!!.m.a=true},{zp.j.voiceMenu=0},{zp.e.mode=2})){
   val f=merged();val(p,_)=f.location(2);f.adapters[p].onRender={change(f)}
   ok(!f.run(4)&&f.renders()==1&&f.calls()==0,"merge conditions changed during rendering revoke action without retry");zp.j.voiceMenu=1;zp.e.mode=0
  }
  val directVoice=F(order=listOf(0,1,4,20));zp.j.voiceMenu=0
  ok(directVoice.run(4)&&directVoice.listeners.single{it.calls==1}.lastSemantic==4,"existing independent voice4 stays4 without chooser dependency");zp.j.voiceMenu=1
  val detachedPanel=F();detachedPanel.footer.remove(detachedPanel.panel)
 ok(detachedPanel.run(20)&&detachedPanel.calls()==1&&detachedPanel.frameworkClicks()==0,"exact footer.h may be detached while native menu model exists")
 val offPage=F(order=listOf(1,2,4,0,3,20),capacity=2);offPage.flipper.screen=0
 ok(offPage.run(20)&&offPage.listeners[2].lastPosition==1&&offPage.flipper.screen==0,"file on page 2 directly dispatches without selecting that page")
 val open=F();open.panel.visibility=View.VISIBLE;open.panel.isShown=true
 ok(open.run(0)&&open.calls()==1&&open.frameworkClicks()==0,"open menu uses same direct listener route")
 val cold=F();val coldPages=cold.panel.q;cold.panel.q=emptyList();cold.panel.initModel={cold.panel.q=coldPages}
 ok(cold.run(0)&&cold.panel.initCalls==1&&cold.calls()==1,"cold closed panel initializes its native model once then dispatches")
 ok(cold.frameworkClicks()==0&&!cold.panel.isShown&&cold.flipper.screen==0,"cold initialization does not open plus or select another screen")
 val initNoModel=F();initNoModel.panel.q=emptyList()
 ok(!initNoModel.run(0)&&initNoModel.panel.initCalls==1&&initNoModel.calls()==0&&initNoModel.renders()==0,"unsuccessful model initialization is not retried or dispatched")
 val initThrow=F();initThrow.panel.q=emptyList();val coldError=IllegalStateException("synthetic native init failure");initThrow.panel.initModel={throw coldError}
 val initOutcome=runCatching{initThrow.run(0)}
 ok(initOutcome.isFailure&&initThrow.panel.initCalls==1&&initThrow.calls()==0&&initThrow.renders()==0,"native init failure propagates with no retry/getView/listener")
 for(nativeHeight in listOf(200,158)){
  val measured=F();val saved=measured.panel.q;measured.panel.q=emptyList();measured.panel.t=0;measured.panel.u=0
  measured.panel.nativeHeight=nativeHeight;measured.panel.initModel={measured.panel.q=saved}
  ok(measured.run(20)&&measured.calls()==1,"cold first file click uses original measure/init, height $nativeHeight")
  ok(measured.panel.arrangeCalls==1&&measured.flipper.measures==1&&measured.panel.initCalls==1,"one native C/measure/g-init for $nativeHeight")
  ok(measured.panel.t==measured.footer.width&&measured.panel.u==nativeHeight,"native g writes its actual dimensions")
  ok(View.MeasureSpec.getMode(measured.flipper.lastWidthSpec)==View.MeasureSpec.EXACTLY&&View.MeasureSpec.getMode(measured.flipper.lastHeightSpec)==View.MeasureSpec.EXACTLY,"exactly measured native dimensions")
  ok(View.MeasureSpec.getSize(measured.flipper.lastWidthSpec)==400&&View.MeasureSpec.getSize(measured.flipper.lastHeightSpec)==nativeHeight,"native orientation height is not hardcoded")
  ok(!measured.panel.isShown&&measured.flipper.screen==0&&measured.frameworkClicks()==0&&measured.flipper.setScreens==0,"first cold dispatch leaves menu closed/no plus/no page selection")
 }
 val badModeCold=F();badModeCold.panel.q=emptyList();badModeCold.panel.t=0;badModeCold.panel.u=0;badModeCold.panel.D=1
  ok(!badModeCold.run(0)&&badModeCold.panel.initCalls==0&&badModeCold.panel.arrangeCalls==0&&badModeCold.flipper.measures==0&&badModeCold.renders()==0,"nonzero native mode D refuses C/measure/init")
  val midC=F();midC.panel.q=emptyList();midC.panel.t=0;midC.panel.u=0;var currentDuringC=true
  midC.panel.beforeArrange={currentDuringC=false}
  ok(!midC.bridge.activate(midC.footer,0){currentDuringC}&&midC.panel.arrangeCalls==1&&midC.flipper.measures==0&&midC.panel.initCalls==0&&midC.renders()==0&&midC.calls()==0,"owner invalidated during native C aborts before measure, init or dispatch")
  val initOwnerChanged=F();initOwnerChanged.panel.q=emptyList();initOwnerChanged.panel.t=0;initOwnerChanged.panel.u=0
  initOwnerChanged.panel.initModel={initOwnerChanged.panel.o!!.talker="new-talker"}
  ok(!initOwnerChanged.run(0)&&initOwnerChanged.panel.arrangeCalls==1&&initOwnerChanged.flipper.measures==1&&initOwnerChanged.panel.initCalls==1&&initOwnerChanged.renders()==0&&initOwnerChanged.calls()==0,"owner changed by native init rejects once without duplicate init or dispatch")
  val zeroWidth=F();zeroWidth.panel.q=emptyList();zeroWidth.panel.t=0;zeroWidth.footer.width=0
 ok(!zeroWidth.run(0)&&zeroWidth.panel.initCalls==0&&zeroWidth.flipper.measures==0&&zeroWidth.renders()==0,"zero live footer width refuses native measurement")
 val zeroHeight=F();zeroHeight.panel.q=emptyList();zeroHeight.panel.u=0;zeroHeight.panel.nativeHeight=0
 ok(!zeroHeight.run(0)&&zeroHeight.panel.initCalls==0&&zeroHeight.flipper.measures==0&&zeroHeight.renders()==0,"zero actual native frame height refuses measurement")
 val wrongMeasure=F();wrongMeasure.panel.q=emptyList();wrongMeasure.panel.t=0;wrongMeasure.flipper.s=h(AppPanel())
 ok(!wrongMeasure.run(0)&&wrongMeasure.panel.arrangeCalls==0&&wrongMeasure.flipper.measures==0,"native measure listener must own same panel")
 val arrangeThrow=F();arrangeThrow.panel.q=emptyList();arrangeThrow.panel.t=0;arrangeThrow.panel.beforeArrange={throw coldError}
 ok(runCatching{arrangeThrow.run(0)}.exceptionOrNull()===coldError&&arrangeThrow.panel.arrangeCalls==1&&arrangeThrow.flipper.measures==0&&arrangeThrow.calls()==0,"native C exception propagates once/no measure/dispatch")
 val measureThrow=F();measureThrow.panel.q=emptyList();measureThrow.panel.t=0;measureThrow.flipper.beforeMeasure={throw coldError}
 ok(runCatching{measureThrow.run(0)}.exceptionOrNull()===coldError&&measureThrow.flipper.measures==1&&measureThrow.panel.initCalls==0&&measureThrow.calls()==0,"native measure exception propagates once/no dispatch")
 val pendingPage=F();pendingPage.panel.q=emptyList();pendingPage.panel.B=2
 ok(!pendingPage.run(0)&&pendingPage.panel.initCalls==0,"pending native service page is not initialized")
 val noListener=F();noListener.panel.q=emptyList();noListener.panel.m=null
 ok(!noListener.run(0)&&noListener.panel.initCalls==0,"missing cold native listener fails before init")
 val noCapability=F();noCapability.panel.q=emptyList();noCapability.panel.C=null
 ok(!noCapability.run(0)&&noCapability.panel.initCalls==0,"missing cold capability owner fails before init")
 val shownCold=F();shownCold.panel.q=emptyList();shownCold.panel.isShown=true
 ok(!shownCold.run(0)&&shownCold.panel.initCalls==0,"visible empty native model is not reinitialized")
 val initiallyStale=F()
 ok(!initiallyStale.bridge.activate(initiallyStale.footer,0){false}&&initiallyStale.renders()==0&&initiallyStale.calls()==0,"stale owner predicate fails before model access/render")
 val renderedStale=F();var ownerCurrent=true;val (ownerPage,_)=renderedStale.location(0)
 renderedStale.adapters[ownerPage].onRender={ownerCurrent=false}
 ok(!renderedStale.bridge.activate(renderedStale.footer,0){ownerCurrent}&&renderedStale.renders()==1&&renderedStale.calls()==0,"session predicate changed during native getView prevents dispatch")
 val initializedStale=F();var initializedCurrent=true;val savedPages=initializedStale.panel.q
 initializedStale.panel.q=emptyList();initializedStale.panel.initModel={initializedStale.panel.q=savedPages;initializedCurrent=false}
 ok(!initializedStale.bridge.activate(initializedStale.footer,0){initializedCurrent}&&initializedStale.panel.initCalls==1&&initializedStale.renders()==0&&initializedStale.calls()==0,"session predicate changed during native init prevents render/dispatch")
 val reordered=F(order=listOf(20,2,0,1,4),capacity=2);reordered.flipper.screen=2
 ok(reordered.run(0)&&reordered.listeners[1].lastPosition==0&&reordered.listeners[1].lastSemantic==0,"reordered semantics independent of display position/current page")
 for(semantic in listOf(-1,Int.MAX_VALUE,26)+(0..25).filter{it !in supported}){
  for(group in listOf(false,true)){
   val f=F(order=personalOrder+listOf(semantic));if(group)f.asGroup()
   ok(!f.run(semantic),"excluded semantic $semantic rejected in group=$group")
   f.assertNoClicks("excluded semantic $semantic");ok(f.renders()==0,"excluded semantic fails before getView")
  }
 }
 for(group in listOf(false,true)){
  val semantic=if(group)4 else 3
  val f=F(order=listOf(0,1,2,3,4,20));if(group)f.asGroup()
  ok(!f.run(semantic)&&f.renders()==0,"wrong-kind voice $semantic rejected before render even with exact target")
  f.assertNoClicks("wrong-kind voice")
 }
 for(group in listOf(false,true))for(semantic in if(group)groupOrder else personalOrder){
  fun fixture()=F(order=if(group)groupOrder else personalOrder).apply{if(group)asGroup()}
  fun before(label:String,change:(F)->Unit){
   val f=fixture();change(f)
   ok(!f.run(semantic),"$label semantic=$semantic group=$group rejected")
   f.assertNoClicks(label);ok(f.renders()==0,"$label refuses render")
  }
  fun during(label:String,change:(F,View)->Unit){
   val f=fixture();val (page,_)=f.location(semantic);f.adapters[page].renderChange={change(f,it)}
   ok(!f.run(semantic),"$label semantic=$semantic group=$group rejected")
   f.assertNoClicks(label);ok(f.renders()==1,"$label never retries native getView")
  }
  before("missing capability"){it.panel.i=BooleanArray(semantic)}
  before("disabled capability"){it.panel.i[semantic]=false}
  before("missing native target"){it.mapper.order=it.mapper.order.map{if(it==semantic)25 else it}}
  before("disabled target"){val (p,i)=it.location(semantic);it.adapters[p].disabled+=i}
  before("dynamic native target"){val (p,i)=it.location(semantic);it.adapters[p].dynamic+=i}
  before("standard target outside native boundary"){val (p,i)=it.location(semantic);val boundary=p*it.panel.z+i;it.panel.w=boundary;it.grids.forEach{g->g.m=boundary}}
  during("changed capability"){f,_->f.panel.i[semantic]=false}
  during("changed target kind"){f,_->val (p,i)=f.location(semantic);f.adapters[p].dynamic+=i}
  during("wrong holder key"){_,v->(v.tag as e).p="NOT_"+key(semantic)}
  during("wrong native resource label"){_,v->(v.tag as e).e.text="NOT_"+v.context.getString(labelId(semantic))}
  during("disabled native resource label"){_,v->(v.tag as e).e.isEnabled=false}
  during("footer talker flip"){f,_->f.footer.d=if(group)"alice" else "next@chatroom"}
  during("delegate talker flip"){f,_->f.panel.o!!.talker="different"}
  val guarded=fixture();val original=guarded.footer.d;val (gp,_)=guarded.location(semantic)
  guarded.adapters[gp].onRender={guarded.footer.d="other@chatroom";guarded.panel.o!!.talker=guarded.footer.d}
  ok(!guarded.bridge.activate(guarded.footer,semantic){guarded.footer.d==original},"runtime identity predicate rejects simultaneous footer/delegate flip for $semantic")
  guarded.assertNoClicks("current owner predicate");ok(guarded.renders()==1,"current-owner failure does not retry")
 }
 for(semantic in listOf(3,4)){
  val f=F(order=listOf(0,1,2,3,4,20));if(semantic==3)f.asGroup()
  val (page,_)=f.location(semantic)
  f.adapters[page].onRender={f.footer.d=if(semantic==3)"alice" else "room@chatroom";f.panel.o!!.talker=f.footer.d}
  ok(!f.run(semantic),"voice $semantic cannot cross allowed kind during native rendering")
  f.assertNoClicks("voice kind flip");ok(f.renders()==1,"voice kind flip never retries")
 }
 for(semantic in listOf(3,4)){
  val f=F(order=listOf(0,1,2,3,4,20));if(semantic==3)f.asGroup()
  val originalKind=f.footer.d.endsWith("@chatroom");val (page,_)=f.location(semantic)
  f.adapters[page].onRender={
   f.footer.d=if(originalKind)"alice" else "room@chatroom"
   f.panel.o!!.talker=f.footer.d
  }
  ok(!f.run(semantic),"paired current talker/context flip invalidates semantic $semantic after native getView")
  f.assertNoClicks("paired talker/context flip semantic $semantic")
  ok(f.renders()==1,"paired current-kind flip semantic $semantic does not retry getView")
 }
 reject("wrong footer ID"){it.footer.id=1}
 val subclass=F(WrongFooter());ok(!subclass.run(0)&&subclass.calls()==0&&subclass.renders()==0,"footer subclass fails exact identity")
 reject("footer detached"){it.footer.isAttachedToWindow=false};reject("footer hidden"){it.footer.isShown=false}
 reject("footer disabled"){it.footer.isEnabled=false};reject("footer token absent"){it.footer.windowToken=null}
 reject("panel delegate belongs to another talker"){it.panel.o!!.talker="bob"}
 reject("blank footer talker"){it.footer.d=" "}
 reject("no native conversation delegate"){it.panel.o=null}
 reject("no native app callback"){it.panel.m=null}
 reject("wrong callback owner type"){it.panel.m=v()}
 reject("callback owner is a different conversation"){it.panel.m=com.tencent.mm.ui.chatting.s4(com.tencent.mm.ui.chatting.h4(sp5.d()))}
 reject("menu delegate has a different native chat context"){it.panel.o=com.tencent.mm.pluginsdk.ui.chat.x5(sp5.d())}
 reject("capability false"){it.panel.i[0]=false};reject("capability missing"){it.panel.i=BooleanArray(0)}
 reject("menu pages missing and live width invalid"){it.panel.q=emptyList();it.panel.t=0;it.footer.width=0};reject("native count negative"){it.panel.w=-1}
 reject("native count overflow"){it.panel.w=Int.MAX_VALUE};reject("service boundary invalid"){it.panel.x=0}
 reject("zero page capacity"){it.panel.z=0};reject("huge page capacity"){it.panel.z=Int.MAX_VALUE}
 reject("page capacity inconsistent"){it.grids[1].g=4};reject("page index inconsistent"){it.grids[1].i=0}
 reject("page native count mismatch"){it.grids[1].m=9};reject("service item bound mismatch"){it.grids[1].f=9}
 reject("grid adapter replaced"){it.grids[1].adapter=it.adapters[0]}
 reject("adapter native owner replaced"){it.adapters[1].i=AppGrid()}
 reject("mapper panel owner replaced"){it.mapper.a=AppPanel()}
 reject("mapper identity replaced"){it.panel.V=Any()}
 reject("grid mapper identity replaced"){it.grids[1].d=Any()}
 reject("listener owner replaced"){it.listeners[1].d=AppGrid()}
 reject("native registered listener replaced"){it.grids[1].onItemClickListener=AdapterView.OnItemClickListener{_,_,_,_->}}
 reject("target disabled"){val (page,pos)=it.location(0);it.adapters[page].disabled+=pos}
 reject("dynamic target instead of standard item"){val (page,pos)=it.location(0);it.adapters[page].dynamic+=pos}
 val duplicate=F(order=listOf(0,1,2,4,0,20));ok(!duplicate.run(0),"same semantic on multiple pages rejected");duplicate.assertNoClicks("duplicate semantic");ok(duplicate.renders()==0,"duplicate target checked before getView")
 val multitalk=F(order=listOf(0,1,2,3,20));ok(!multitalk.run(4)&&multitalk.calls()==0&&multitalk.renders()==0,"MultiTalk3 cannot masquerade as voice4")
 val onlyVoice=F(order=listOf(0,1,2,4,20));onlyVoice.asGroup();ok(!onlyVoice.run(3)&&onlyVoice.calls()==0&&onlyVoice.renders()==0,"voice4 cannot masquerade as MultiTalk3")
 rejectRendered("wrong holder type"){_,view->view.tag="album"}
 rejectRendered("wrong holder root"){_,view->(view.tag as e).d=View()}
 rejectRendered("wrong holder semantic key"){_,view->(view.tag as e).p="camera"}
 rejectRendered("wrong native label text"){_,view->(view.tag as e).e.text="WRONG"}
 rejectRendered("label identity replaced"){_,view->(view.tag as e).e=TextView()}
 rejectRendered("generated row disabled"){_,view->view.isEnabled=false}
 rejectRendered("generated row already parented"){_,view->ViewGroup().add(view)}
 rejectRendered("capability changed while native rendering"){f,_->f.panel.i[0]=false}
 rejectRendered("footer panel replaced while native rendering"){f,_->f.footer.h=AppPanel()}
 rejectRendered("listener replaced while native rendering"){f,_->f.grids[1].onItemClickListener=AdapterView.OnItemClickListener{_,_,_,_->}}
 rejectRendered("adapter owner replaced while native rendering"){f,_->f.adapters[1].i=AppGrid()}
 rejectRendered("mapper changed while native rendering"){f,_->f.mapper.order=listOf(4,1,2,20,0)}
 rejectRendered("footer detached while native rendering"){f,_->f.footer.isAttachedToWindow=false}
 rejectRendered("delegate changed talker while native rendering"){f,_->f.panel.o!!.talker="bob"}
 rejectRendered("footer changed talker while native rendering"){f,_->f.footer.d="bob"}
 val ids=F();ids.adapters[1].idChanges=true
 ok(!ids.run(0)&&ids.calls()==0,"native item ID change is rejected without dispatch")
 val failure=F();val nativeError=IllegalStateException("synthetic native dispatch failure")
 val (fp,_)=failure.location(0);failure.listeners[fp].callback={throw nativeError}
 try{failure.run(0);error("expected native listener exception")}catch(t:Throwable){ok(t===nativeError&&failure.calls()==1&&failure.renders()==1,"native listener exception propagates unchanged once with no retry")}
 ok(failure.frameworkClicks()==0,"throwing listener never falls back to plus/framework click")
 failure.listeners[fp].callback=null
 ok(failure.run(1)&&failure.calls()==2,"guard releases only for next explicit user action")
 val renderFailure=F();val (rp,_)=renderFailure.location(0);renderFailure.adapters[rp].onRender={throw nativeError}
 runCatching{renderFailure.run(0)}
 ok(renderFailure.renders()==1&&renderFailure.calls()==0&&renderFailure.frameworkClicks()==0,"throwing native getView is not retried or dispatched")
 val reentrant=F();var nested=true;val (lp,_)=reentrant.location(0)
 reentrant.listeners[lp].callback={nested=reentrant.run(1)}
 ok(reentrant.run(0)&&!nested&&reentrant.calls()==1&&reentrant.renders()==1,"listener recursion cannot dispatch another action")
 val renderReentrant=F();var renderNested=true;val (gp,_)=renderReentrant.location(0)
 renderReentrant.adapters[gp].onRender={renderNested=renderReentrant.run(1)}
 ok(renderReentrant.run(0)&&!renderNested&&renderReentrant.calls()==1,"native getView recursion guarded")
 val offMain=F();Looper.current=null
 ok(!offMain.run(0)&&offMain.calls()==0&&offMain.renders()==0,"off-main action never touches native renderer/listener")
 Looper.current=Looper.main
 println("PASS $assertions actual direct-action bridge assertions; Android/native adapters/listeners are JVM substitutes only")
 println("NOT VERIFIED: ART hooks, actual panel initialization/getView side effects, permissions, rendering, camera/media selection, file sending or real calls; no phone/WeChat/Gradle execution")
}
''')]
stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
annotations = jar('org.jetbrains', 'annotations', '13.0')
compiler = [jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib, annotations,
            jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
            jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]
actual = r / 'app/src/main/java/com/luckycry/blackearstud/xposed/ChatQuickActions80.kt'
options = r / 'app/src/main/java/com/luckycry/blackearstud/config/ChatQuickActionOptions.kt'
subprocess.run(['java', '-cp', ':'.join(compiler), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                '-nowarn', '-no-stdlib', '-no-reflect', '-jvm-target', '21',
                '-classpath', f'{stdlib}:{annotations}', '-d', str(out), *files, str(options), str(actual)], check=True)
subprocess.run(['java', '-cp', f'{out}:{stdlib}:{annotations}',
                'com.tencent.mm.pluginsdk.ui.chat.NativeTestKt'], check=True)
print('Compiled actual ChatQuickActions80 with direct-menu fixtures:', w)
