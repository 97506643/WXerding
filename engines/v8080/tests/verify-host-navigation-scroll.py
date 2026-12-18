#!/usr/bin/env python3
"""Run exact HostSettingsScreen scroll-method fragments on inert post-layout View substitutes.
Not whole Activity rendering, Android focus dispatch, font/pixel or device verification.
"""
from pathlib import Path
import argparse, subprocess, tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
r=Path(__file__).resolve().parents[1];source=(r/'app/src/main/java/com/luckycry/blackearstud/ui/HostSettingsScreen.kt').read_text()
start=source.index('        private fun cancelScrollRestore()');end=source.index('        private fun render() {',start)
methods=source[start:end]
start=source.index('            // Save the page actually on screen,');end=source.index('            CapsuleSwitch.moduleTrackColor',start)
preamble=source[start:end]
assert 'pageScroll[previous]' in preamble and 'if (scrollRestore == null)' in preamble
assert 'restorePageScroll(); return' in source and 'Page.GAMES -> games()\n            }\n            restorePageScroll()' in source
assert 'cancelScrollRestore()\n            scrollView = null' in source
assert source.index('val navigating = renderedPage != page')<source.index('root.removeAllViews()')
def jar(g,n,v):
 q=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(q)==1;return str(q[0])
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0');cp=':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')])
fixture='''
class ViewTreeObserver {
 var isAlive=true;val listeners=mutableListOf<OnPreDrawListener>()
 fun interface OnPreDrawListener {fun onPreDraw():Boolean}
 fun addOnPreDrawListener(l:OnPreDrawListener){listeners+=l}
 fun removeOnPreDrawListener(l:OnPreDrawListener){listeners.remove(l)}
 fun draw(){listeners.toList().forEach{check(it.onPreDraw())}}
}
class ScrollView {var scrollY=0;var maxY=1000;var calls=0;val viewTreeObserver=ViewTreeObserver()
 fun scrollTo(x:Int,y:Int){check(x==0);calls++;scrollY=y.coerceIn(0,maxY)}}
class Root {var isFocusableInTouchMode=false;var focused=false;fun requestFocus(){focused=true}}
enum class Page {HOME,CHAT,CHAT_QUICK_ACTIONS,PERSONAL,GROUP}
class Session {
 var page=Page.HOME;var closed=false;var scrollView:ScrollView?=ScrollView();val root=Root()
 val pageScroll=mutableMapOf<Page,Int>();var renderedPage:Page?=null
 var scrollRestore:ViewTreeObserver.OnPreDrawListener?=null;var renderGeneration=0L
'''+methods+'''
 fun render(){
'''+preamble+'''
  // Simulate Android clearing/rebuilding a page: current scroll is temporarily clamped to0.
  scrollView?.scrollY=0
  restorePageScroll()
 }
 fun navigate(p:Page){page=p;render()}
 fun close(){closed=true;cancelScrollRestore();scrollView=null;renderedPage=null;pageScroll.clear()}
}
private var count=0
private fun ok(v:Boolean,s:String){check(v){s};count++}
fun main(){
 val s=Session();val scroll=s.scrollView!!;s.render();scroll.viewTreeObserver.draw()
 ok(scroll.scrollY==0&&scroll.viewTreeObserver.listeners.isEmpty(),"initial page begins top and removes restore")
 s.navigate(Page.CHAT);scroll.viewTreeObserver.draw();scroll.scrollY=820
 s.navigate(Page.CHAT_QUICK_ACTIONS);val stale=scroll.viewTreeObserver.listeners.single();scroll.viewTreeObserver.draw()
 ok(s.pageScroll[Page.CHAT]==820&&scroll.scrollY==0,"source chat bottom saved, first child starts top")
 scroll.scrollY=220;s.navigate(Page.PERSONAL);scroll.viewTreeObserver.draw();scroll.scrollY=450
 s.navigate(Page.CHAT_QUICK_ACTIONS);scroll.viewTreeObserver.draw();ok(scroll.scrollY==220,"nested editor return restores action settings")
 s.navigate(Page.CHAT);scroll.viewTreeObserver.draw();ok(scroll.scrollY==820,"return to chat restores bottom, not0")
 stale.onPreDraw();ok(scroll.scrollY==820,"old callback cannot move later page")
 s.render();s.render();scroll.viewTreeObserver.draw();ok(scroll.scrollY==820,"busy/result rerenders preserve pending offset, not transient0")
 ok(scroll.viewTreeObserver.listeners.isEmpty(),"duplicate rerenders leave no observers")
 s.navigate(Page.CHAT_QUICK_ACTIONS);s.navigate(Page.CHAT);scroll.viewTreeObserver.draw()
 ok(scroll.scrollY==820,"rapid child/back before layout preserves intended page offsets")
 scroll.scrollY=900;s.navigate(Page.GROUP);scroll.viewTreeObserver.draw();s.navigate(Page.CHAT);scroll.maxY=300;scroll.viewTreeObserver.draw()
 ok(scroll.scrollY==300,"changed content clamps only to actual laid out viewport")
 s.render();scroll.viewTreeObserver.draw();ok(scroll.scrollY==300,"actual clamped offset remembered next render")
 ok(s.root.isFocusableInTouchMode&&s.root.focused,"navigation prevents implicit child focus jumping to top")
 s.navigate(Page.PERSONAL);val closing=scroll.viewTreeObserver.listeners.single();val calls=scroll.calls;s.close();closing.onPreDraw()
 ok(scroll.viewTreeObserver.listeners.isEmpty()&&scroll.calls==calls,"close removes observer and stale restore is inert")
 ok(s.scrollView==null&&s.pageScroll.isEmpty(),"session close releases view and memory")
 val t=Session();t.scrollView!!.viewTreeObserver.isAlive=false;t.render();ok(t.scrollRestore==null,"dead tree not registered")
 println("PASS $count exact host navigation-scroll fragment assertions; NOT Android layout/focus/render verification")
}
'''
with tempfile.TemporaryDirectory(prefix='blackear-host-nav-') as tmp:
 w=Path(tmp);f=w/'HostNavTest.kt';f.write_text(fixture);out=w/'classes';out.mkdir()
 subprocess.run(['java','-cp',cp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-nowarn','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',stdlib+':'+ann,'-d',str(out),str(f)],check=True)
 subprocess.run(['java','-cp',str(out)+':'+stdlib,'HostNavTestKt'],check=True)
