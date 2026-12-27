#!/usr/bin/env python3
"""Run actual Host tab-transition methods together with the production glass bar.

This focused JVM regression uses shared Android doubles, not a layout/device test.
Host method bodies are extracted verbatim. Expose the nested transition type to
file-local assertions and replace unrelated Session functionality with fixtures.
"""
from __future__ import annotations
import importlib.util
from pathlib import Path
import subprocess
import sys
import tempfile
from types import SimpleNamespace

ROOT = Path(__file__).resolve().parents[1]
HELPER = ROOT / 'tests/verify-interface-style.py'
HOST = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/ui/HostSettingsScreen.kt'

spec = importlib.util.spec_from_file_location('verify_interface_style', HELPER)
helper = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = helper
spec.loader.exec_module(helper)


def extract_tab_class(source, tokens, words):
    marker = ['private', 'data', 'class', 'TabTransition', '(']
    hits = [i for i in range(len(words)-len(marker)+1) if words[i:i+len(marker)] == marker]
    helper.check(len(hits) == 1, 'One actual TabTransition data class')
    start = hits[0]
    end = helper.matching(tokens, start + 4)
    return source[tokens[start].start:tokens[end].end]


def extract_property(source, tokens, words, name):
    marker = ['private', 'var', name]
    hits = [i for i in range(len(words)-len(marker)+1) if words[i:i+len(marker)] == marker]
    helper.check(len(hits) == 1, 'One actual Host field: ' + name)
    return source[tokens[hits[0]].start:].splitlines()[0]


def main():
    source = HOST.read_text(encoding='utf-8')
    other_host = ROOT / 'overlays/v8081' / helper.UI / HOST.name
    helper.check(source == other_host.read_text(encoding='utf-8'),
                 'Both Host engines execute the identical swipe implementation')
    declarations = helper.methods(source)
    required = ('switchHomeTab', 'beginTabTransition', 'stopTabAnimator',
                'updateNavigationSwipe', 'beginHomeSwipe', 'updateHomeSwipe',
                'moveTabTransition', 'settleHomeSwipe', 'cancelHomeSwipe',
                'settleTabTransition', 'clearTabTransition')
    missing = [name for name in required if name not in declarations]
    helper.check(not missing, 'All actual Host swipe methods found: ' + ', '.join(missing))
    extracted = '\n\n'.join(declarations[name] for name in required)
    # Expose only the fixture's nested data type to file-local assertions.
    tokens = helper.lex(source)
    words = [token.text for token in tokens]
    tab_class = extract_tab_class(source, tokens, words).replace('private data class', 'data class', 1)
    fields = '\n'.join(extract_property(source, tokens, words, name) for name in
                       ('renderingTabPreview', 'tabRenderDeferred', 'swipeStartTab',
                        'swipeOffset', 'swipeWasTakeover', 'page'))
    helper.check('firstDragPending' in words and 'ownsSequence' in words and
                 'dispatchTouchEvent' in words and 'onDrag' in words,
                 'Real HomeSwipeFrame retains the pending first-drag sample contract')
    start = source.index('SettingsHome.setNavigationDragStartListener(homeNavigation)')
    end = source.index('windowDialog.setContentView(frame)', start)
    drag_wiring = source[start:end].strip()

    stubs = dict(helper.STUBS)
    stubs['Widgets.kt'] = stubs['Widgets.kt'].replace(
        'open class ScrollView(c:Context):ViewGroup(c)',
        '''open class ScrollView(c:Context):ViewGroup(c) {
 var isFillViewport=false;var fitsSystemWindows=false;var flingCalls=0
 fun fling(velocity:Int){flingCalls++}
 fun scrollTo(x:Int,y:Int){scrollY=y}
 }''')
    stubs['View.kt'] = stubs['View.kt'].replace(
        'fun addOnScrollChangedListener(listener:OnScrollChangedListener){listeners+=listener}',
        '''fun interface OnPreDrawListener {fun onPreDraw():Boolean}
  val preDrawListeners=linkedSetOf<OnPreDrawListener>()
  fun addOnPreDrawListener(listener:OnPreDrawListener){preDrawListeners+=listener}
  fun removeOnPreDrawListener(listener:OnPreDrawListener){preDrawListeners-=listener}
  fun addOnScrollChangedListener(listener:OnScrollChangedListener){listeners+=listener}''')

    fixture = dict(stubs)
    for folder, paths in [('overlays', [helper.UI / name for name in helper.FILES[:-1]]),
                          ('engines', helper.NAV_DEPS)]:
        for path in paths:
            a, b = [(ROOT / folder / engine / path).read_text(encoding='utf-8')
                    for engine in helper.HOSTS]
            helper.check(a == b, f'Identical navigation input: {path.name}')
            fixture[path.name] = a
    fixture['SwipeHostTest.kt'] = r'''package com.luckycry.blackearstud.ui
import android.animation.*
import android.app.Activity
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.*
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.exp

private enum class Page { HOME, OTHER }
class HomeSwipeFrame(c:Context):FrameLayout(c) { var transitionActive=false }
private fun View.bringToFront(){val p=parent?:return;p.children.remove(this);p.children.add(this)}
private var checks=0
private fun ok(value:Boolean,label:String){check(value){"check ${checks+1}: $label"};checks++}
private fun near(a:Float,b:Float,label:String){ok(abs(a-b)<0.0002f,"$label ($a != $b)")}

private class Session(start:Int=2,style:ModuleUiStyle.PageTransition=ModuleUiStyle.PageTransition.AOSP) {
 private val activity=Activity()
 private val owner=WeakReference(activity)
 private val background=0x123456
 private val swipeFrame:HomeSwipeFrame=HomeSwipeFrame(activity).apply{width=1000;height=2000}
 private var homeTab=start
 private var pageTransition=style
 private var closed=false
 private var content:LinearLayout=LinearLayout(activity)
 private var scrollView:ScrollView=ScrollView(activity).apply{width=1000;height=2000;addView(content,LinearLayout.LayoutParams(-1,-2))}
 private val homeNavigation=SettingsHome.createNavigation(activity,scrollView).apply{width=328;height=64}
 private val pageScroll=mutableMapOf<Page,Int>()
 private var renderedPage:Page?=Page.HOME
 private var scrollRestore:ViewTreeObserver.OnPreDrawListener?=null
 private var activeTabTransition:TabTransition?=null
 private var tabAnimator:ValueAnimator?=null
 private var previewRenders=0
 private var renderCalls=0
 private var restoreCalls=0

 INIT_FIELDS
 TAB_CLASS
 fun initPendingScroll(value:Int){scrollRestore=ViewTreeObserver.OnPreDrawListener{true};pageScroll[Page.HOME]=value}
 init {
  swipeFrame.addView(scrollView,FrameLayout.LayoutParams(-1,-1))
  swipeFrame.addView(homeNavigation,FrameLayout.LayoutParams(-1,-2))
  DRAG_WIRING
  SettingsHome.resetNavigation()
  buildHome()
  homeNavigation.onAttachedToWindow()
 }
 private fun clearPageNavigationTransition(){}
 private fun cancelScrollRestore(){scrollRestore=null}
 private fun restorePageScroll(){restoreCalls++;scrollView.scrollTo(0,pageScroll[Page.HOME]?:0);scrollRestore=null}
 private fun buildHome(){
  SettingsHome.build(activity,content,homeNavigation,"",homeTab,false,emptyList(),emptyList(),
                     {},{},::switchHomeTab,bottomGlass=true)
  scrollView.width=swipeFrame.width;scrollView.height=swipeFrame.height
 }
 private fun render(){renderCalls++;if(renderingTabPreview)previewRenders++;buildHome()}

 METHODS

 fun actualTransition()=activeTabTransition
 fun actualAnimator()=tabAnimator
 fun currentScroll()=scrollView
 fun currentContent()=content
 fun frame()=swipeFrame
 fun nav()=homeNavigation
 fun renders()=renderCalls
 fun previews()=previewRenders
 fun restoreCount()=restoreCalls
 fun tab()=homeTab
 fun navPosition()=SettingsHome.navigationPosition(homeNavigation)!!
}

fun main(){
 ValueAnimator.reset();ValueAnimator.autoFinish=false
 val a=Session(2)
 val originalScroll=a.currentScroll()
 originalScroll.scrollY=143
 a.updateHomeSwipe(-.3f)
 near(a.actualTransition()!!.progress,.3f,"AOSP left swipe page progress")
 near(a.navPosition(),2.3f,"AOSP left swipe pill direction and linear position")
 near(a.currentScroll().translationX,700f,"AOSP incoming starts one viewport right")
 near(originalScroll.translationX,-300f,"AOSP outgoing follows the finger")
 a.settleHomeSwipe(-.3f,false)
 near(a.actualTransition()!!.progress,a.navPosition()-2f,"release starts page/pill at shared progress")
 ValueAnimator.advance(.5f)
 near(a.actualTransition()!!.progress,a.navPosition()-2f,"settle animation keeps page/pill synchronized")
 near(a.currentScroll().translationX,(1f-a.actualTransition()!!.progress)*1000f,"AOSP frame follows settled page progress")
 ValueAnimator.advance(1f)
 ok(a.tab()==3&&a.frame().childCount==2&&a.actualTransition()==null&&originalScroll.parent==null,
    "commit keeps only the destination page and navigation bar")
 near(a.navPosition(),3f,"commit lands at target without a second spring")

  val cancel=Session(2);val keptScroll=cancel.currentScroll();val keptContent=cancel.currentContent()
  keptScroll.scrollY=143
  cancel.updateHomeSwipe(-.35f);cancel.settleHomeSwipe(-.35f,false)
 val oldAnimator=cancel.actualAnimator()!!
 cancel.beginHomeSwipe() // must cancel old callback without clearing its active pair
 ok(cancel.actualAnimator()==null&&cancel.actualTransition()!=null,"takeover cancels stale settle callback but keeps transition")
 cancel.updateHomeSwipe(.1f)
 ok(cancel.actualTransition()!=null,"same-target takeover remains active")
 near(cancel.actualTransition()!!.progress,.25f,"same-target takeover uses actual settle offset")
 near(cancel.navPosition(),2.25f,"takeover pill follows reverse finger motion")
 ok(oldAnimator.isRunning.not(),"old settle animator stopped")
 cancel.cancelHomeSwipe();ValueAnimator.advance(1f)
 ok(cancel.actualTransition()==null&&cancel.currentScroll()===keptScroll&&cancel.currentContent()===keptContent,
    "cancel restores exact outgoing scroll/content identities")
 ok(cancel.renders()==1&&cancel.previews()==1,"cancel does not rerender outgoing page")
 ok(cancel.frame().childCount==2&&!cancel.frame().transitionActive,"cancel leaves one page and bar")
 near(keptScroll.scrollY.toFloat(),143f,"cancel preserves scroll position")
 ok(cancel.nav().children.filter{it.isSelected}==listOf(cancel.nav().children[2])&&
    !cancel.frame().transitionActive&&keptScroll.layoutListeners.size==1&&ValueAnimator.running.isEmpty(),
    "cancel restores the active label and backdrop observer with no stray spring")

 val reverse=Session(2);val reverseOut=reverse.currentScroll();val reverseContent=reverse.currentContent()
 reverse.updateHomeSwipe(-.3f);reverse.settleHomeSwipe(-.3f,false);ValueAnimator.advance(0f)
 reverse.beginHomeSwipe();reverse.updateHomeSwipe(.4f)
 ok(reverse.actualTransition()?.startTab==2&&reverse.actualTransition()?.targetTab==1,
    "new gesture crosses zero and reverses to adjacent tab")
 near(reverse.actualTransition()!!.progress,.1f,"reverse pair retains remainder after crossing zero")
 near(reverse.navPosition(),1.9f,"reverse pair pill follows new direction")
 ok(reverse.frame().childCount<=3&&reverse.frame().transitionActive,"reverse gesture keeps at most two pages plus bar")
 reverse.cancelHomeSwipe();ValueAnimator.advance(1f)
 ok(reverse.currentScroll()===reverseOut&&reverse.currentContent()===reverseContent,"reverse cancel reuses original page identity")

 val multi=Session(0);multi.updateHomeSwipe(-.6f);multi.updateHomeSwipe(-1.3f)
 ok(multi.actualTransition()?.startTab==1&&multi.actualTransition()?.targetTab==2,"fast multi-page swipe carries excess delta to next pair")
 near(multi.actualTransition()!!.progress,.3f,"multi-page remainder is not lost")
 near(multi.navPosition(),1.3f,"multi-page pill position includes remainder")
 ok(multi.frame().childCount<=3,"fast crossing never retains more than two pages and bar")

 val fade=Session(2,ModuleUiStyle.PageTransition.FADE);val fadeOut=fade.currentScroll()
 fade.updateHomeSwipe(-.4f)
 near(fade.currentScroll().alpha,.4f,"FADE incoming alpha follows progress")
 near(fadeOut.alpha,1f,"FADE outgoing remains opaque beneath incoming")
 near(fade.currentScroll().translationX,0f,"FADE does not translate page")
 near(fade.navPosition(),2.4f,"FADE pill remains linear")

 val bar=Session(2)
 for((position,progress) in listOf(.3f to .3f,.6f to .6f,1f to 1f)){
   bar.updateNavigationSwipe(2f+position)
   near(bar.actualTransition()!!.progress,progress,"navigation bar route $position page progress")
   near(bar.navPosition(),2f+position,"navigation bar route $position pill progress")
 }
 bar.updateNavigationSwipe(3.7f)
 ok(bar.actualTransition()?.startTab==3&&bar.actualTransition()?.targetTab==4,"bar drag crosses to next tab pair")
 near(bar.actualTransition()!!.progress,.7f,"bar drag next pair keeps fractional progress")
 ok(bar.frame().childCount<=3,"bar drag does not stack stale frames")
  val barOut=bar.actualTransition()!!.outgoing;bar.beginHomeSwipe();bar.updateHomeSwipe(.5f);bar.cancelHomeSwipe()
 ValueAnimator.advance(1f)
 ok(bar.currentScroll()===barOut&&bar.actualTransition()==null,"bar drag takeover cancels to same outgoing frame")
 near(bar.navPosition(),3f,"bar drag cancel returns pill to selected tab")

 // Drive the real navigation listeners into Host, including an intercepted first MOVE.
 val touch=Session(2);val b=touch.nav();val children=b.children.toList()
 fun event(action:Int,x:Float)=MotionEvent(action,x,32f)
 ok(!b.onInterceptTouchEvent(event(MotionEvent.ACTION_DOWN,164f)),"real bar starts with child ownership")
 ok(b.onInterceptTouchEvent(event(MotionEvent.ACTION_MOVE,188f)),"real bar intercepts past slop")
 near(touch.actualTransition()!!.progress,.25f,"intercepting move updates the page immediately")
 b.onTouchEvent(event(MotionEvent.ACTION_MOVE,212f))
 near(touch.navPosition(),2.625f,"bar and page agree before release")
 near(touch.currentScroll().translationX,375f,"bar moves the actual Host page")
 b.onTouchEvent(event(MotionEvent.ACTION_UP,220f))
 near(touch.navPosition(),2.75f,"release retains final sample")
 ValueAnimator.advance(.1f)
 near(touch.navPosition(),2f+touch.actualTransition()!!.progress,"bar and page settle together")
 ValueAnimator.advance(1f)
 ok(touch.tab()==3&&b.children==children&&touch.frame().childCount==2,"bar children and final page retained")
 near(touch.navPosition(),3f,"actual bar gesture commits exactly")
 b.onInterceptTouchEvent(event(MotionEvent.ACTION_DOWN,228f))
 b.onInterceptTouchEvent(event(MotionEvent.ACTION_MOVE,180f))
 b.onTouchEvent(event(MotionEvent.ACTION_CANCEL,180f));ValueAnimator.advance(1f)
 ok(touch.tab()==3&&touch.actualTransition()==null&&touch.frame().childCount==2,"bar CANCEL restores origin")
 near(touch.navPosition(),3f,"bar CANCEL leaves no fractional offset")

 // Retarget between slots, then take over with a page drag in either direction.
 val retarget=Session(0);retarget.nav().children[4].performClick();ValueAnimator.advance(.1f)
 val mid=retarget.navPosition()
 ok(mid>0f&&mid<2f,"first tap is still between slots")
 retarget.nav().children[2].performClick()
 near(retarget.navPosition(),mid,"third target does not snap back to the old selection")
 ValueAnimator.advance(.1f)
 val anchor=retarget.navPosition();val progress=retarget.actualTransition()!!.progress
 retarget.beginHomeSwipe();retarget.updateHomeSwipe(0f)
 near(retarget.navPosition(),anchor,"takeover holds the retargeted pill")
 retarget.updateHomeSwipe(progress*.5f)
 near(retarget.navPosition(),anchor*.5f,"retargeted pill rewinds continuously")
 retarget.updateHomeSwipe(-(1f-progress)*.5f)
 near(retarget.navPosition(),anchor+(2f-anchor)*.5f,"retargeted pill advances continuously")
 retarget.settleHomeSwipe(-(1f-progress)*.5f,false);ValueAnimator.advance(1f)
 near(retarget.navPosition(),2f,"retargeted pill lands on the third selection")
 ok(retarget.tab()==2&&ValueAnimator.running.isEmpty(),"no stale animator after a quick retarget")

 val pending=Session(2);pending.initPendingScroll(432);val pendingOut=pending.currentScroll()
 pending.updateHomeSwipe(-.3f);pending.cancelHomeSwipe();ValueAnimator.advance(1f)
 ok(pending.currentScroll()===pendingOut&&pending.restoreCount()==1,"cancel restores pending pre-draw scroll snapshot")
 near(pendingOut.scrollY.toFloat(),432f,"pending scroll value restored")
 ok(pendingOut.flingCalls==1,"outgoing inertial fling stopped on transition start")

 val none=Session(2,ModuleUiStyle.PageTransition.NONE)
 none.switchHomeTab(4)
 ok(none.tab()==4&&none.actualTransition()==null&&none.actualAnimator()==null&&none.renders()==1,
    "NONE direct tab switch renders once without animator")
 val noneCancel=Session(2,ModuleUiStyle.PageTransition.NONE)
 noneCancel.updateHomeSwipe(-.3f);noneCancel.cancelHomeSwipe()
 ok(noneCancel.tab()==2&&noneCancel.actualTransition()==null&&noneCancel.frame().childCount==2,
    "NONE cancelled gesture retains current tab")
 val noneCommit=Session(2,ModuleUiStyle.PageTransition.NONE)
 noneCommit.settleHomeSwipe(-.3f,false)
 ok(noneCommit.tab()==3&&noneCommit.actualTransition()==null&&noneCommit.actualAnimator()==null,
    "NONE committed swipe switches tab without animation")

 println("PASS $checks actual Host home-swipe JVM assertions")
 ValueAnimator.reset()
}
'''
    fixture['SwipeHostTest.kt'] = fixture['SwipeHostTest.kt'].replace('DRAG_WIRING', drag_wiring)
    fixture['SwipeHostTest.kt'] = fixture['SwipeHostTest.kt'].replace('INIT_FIELDS', fields)
    fixture['SwipeHostTest.kt'] = fixture['SwipeHostTest.kt'].replace('TAB_CLASS', tab_class)
    fixture['SwipeHostTest.kt'] = fixture['SwipeHostTest.kt'].replace('METHODS', extracted)
    args = SimpleNamespace(java='java', kotlin_lib=helper.ENV/'lib',
                           kotlin_cache=helper.ENV/'gradle-user-home/caches/modules-2/files-2.1')
    compiler, runtime = helper.compiler_inputs(args)
    with tempfile.TemporaryDirectory(prefix='blackear-home-swipe-') as temp_name:
        temp=Path(temp_name);files=[]
        for name,value in fixture.items():
            path=temp/name;path.write_text(value,encoding='utf-8');files.append(path)
        out=temp/'classes'
        helper.run([args.java,'-cp',':'.join(map(str,compiler)),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-nowarn','-no-stdlib','-no-reflect',
                    '-jvm-target','21','-classpath',':'.join(map(str,runtime)),'-d',out,*files])
        output=helper.run([args.java,'-cp',':'.join(map(str,[out,*runtime])),
                           'com.luckycry.blackearstud.ui.SwipeHostTestKt'])
        helper.check('PASS ' in output and 'actual Host home-swipe JVM assertions' in output,
                     'Focused Host swipe harness success marker')
    print(f'PASS {helper.CHECKS} focused extraction/tool checks')
    print('LIMIT: Android raster/layout, real touch dispatch, timing and device behavior are not tested.')


if __name__=='__main__':
    try:
        sys.exit(main())
    except (AssertionError,OSError,subprocess.SubprocessError) as error:
        print('FAIL: '+str(error),file=sys.stderr,flush=True)
        sys.exit(1)
