#!/usr/bin/env python3
"""Compile the actual idle selector against SDK37 and run it on recording JVM substitutes.
No phone, Android rendering, native ripple animation, WeChat, database or network is exercised.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, required=True)
p.add_argument('--android-jar', type=Path, required=True)
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
actual = root / 'app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeIdleDrawable.kt'


def jar(group, name, version):
    matches = list((a.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
    assert len(matches) == 1, (name, matches)
    return str(matches[0])


std = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
ann = jar('org.jetbrains', 'annotations', '13.0')
compiler = ['java', '-cp', ':'.join([
    jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), std, ann,
    jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
    jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10'),
]), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']

stubs = {
    'android/R.java': '''package android; public class R { public static class attr {
        public static final int state_pressed=16842919,state_focused=16842908,
        state_selected=16842913,state_activated=16843518,state_hovered=16843623,
        state_enabled=16842910,state_window_focused=16842909;
    }}''',
    'android/content/res/Resources.java': 'package android.content.res; public class Resources {}',
    'android/graphics/Canvas.java': 'package android.graphics; public class Canvas {}',
    'android/graphics/ColorFilter.java': 'package android.graphics; public class ColorFilter {}',
    'android/graphics/PixelFormat.java': 'package android.graphics; public class PixelFormat { public static final int TRANSLUCENT=-3; }',
    'android/graphics/Rect.java': '''package android.graphics; public class Rect {
        public int left,top,right,bottom; public Rect() {} public Rect(int l,int t,int r,int b){set(l,t,r,b);}
        public void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}
        public void set(Rect r){set(r.left,r.top,r.right,r.bottom);}
        public boolean equals(Object o){if(!(o instanceof Rect))return false;Rect r=(Rect)o;return left==r.left&&top==r.top&&right==r.right&&bottom==r.bottom;}
    }''',
    'android/graphics/drawable/Drawable.java': '''package android.graphics.drawable;
        import android.content.res.Resources; import android.graphics.*; import java.util.Arrays;
        public abstract class Drawable {
            public interface Callback {void invalidateDrawable(Drawable who);void scheduleDrawable(Drawable who,Runnable what,long when);void unscheduleDrawable(Drawable who,Runnable what);}
            public abstract static class ConstantState {public abstract Drawable newDrawable(Resources resources);}
            private Callback callback; private final Rect bounds=new Rect(); private int level,layoutDirection;
            private int[] state=new int[0]; private boolean visible=true;
            public abstract void draw(Canvas c); public abstract void setAlpha(int a); public int getAlpha(){return 255;}
            public abstract void setColorFilter(ColorFilter f); public ColorFilter getColorFilter(){return null;}
            public void clearColorFilter(){setColorFilter(null);} public abstract int getOpacity();
            public ConstantState getConstantState(){return null;} public Drawable mutate(){return this;}
            public final void setCallback(Callback c){callback=c;} public Callback getCallback(){return callback;}
            public void invalidateSelf(){if(callback!=null)callback.invalidateDrawable(this);}
            public void scheduleSelf(Runnable r,long t){if(callback!=null)callback.scheduleDrawable(this,r,t);}
            public void unscheduleSelf(Runnable r){if(callback!=null)callback.unscheduleDrawable(this,r);}
            public final Rect getBounds(){return bounds;} public void setBounds(Rect r){setBounds(r.left,r.top,r.right,r.bottom);}
            public void setBounds(int l,int t,int r,int b){Rect n=new Rect(l,t,r,b);if(!bounds.equals(n)){bounds.set(n);onBoundsChange(bounds);}}
            protected void onBoundsChange(Rect r){} public final int getLevel(){return level;}
            public final boolean setLevel(int l){if(level==l)return false;level=l;return onLevelChange(l);}
            protected boolean onLevelChange(int l){return false;} public int[] getState(){return state;}
            public boolean setState(int[] s){if(Arrays.equals(state,s))return false;state=s;return onStateChange(s);}
            protected boolean onStateChange(int[] s){return false;} public boolean isStateful(){return false;}
            public final boolean isVisible(){return visible;} public boolean setVisible(boolean v,boolean restart){boolean c=visible!=v;visible=v;return c;}
            public void setHotspot(float x,float y){} public void setHotspotBounds(int l,int t,int r,int b){}
            public void getHotspotBounds(Rect r){r.set(bounds);} public boolean getPadding(Rect r){r.set(0,0,0,0);return false;}
            public int getIntrinsicWidth(){return -1;} public int getIntrinsicHeight(){return -1;}
            public int getMinimumWidth(){return 0;} public int getMinimumHeight(){return 0;}
            public final boolean setLayoutDirection(int d){if(layoutDirection==d)return false;layoutDirection=d;return onLayoutDirectionChanged(d);}
            public int getLayoutDirection(){return layoutDirection;} public boolean onLayoutDirectionChanged(int d){return false;}
            public void setAutoMirrored(boolean b){} public boolean isAutoMirrored(){return false;}
            public void jumpToCurrentState(){}
        }''',
    'android/graphics/drawable/FeedbackDrawable.java': '''package android.graphics.drawable;
        import android.content.res.Resources; import android.graphics.*;
        public abstract class FeedbackDrawable extends Drawable {
            public int drawCalls,mutateCalls,nativeStateCalls,boundsCalls,levelCalls,visibilityCalls,jumps,alpha=255,cloneCalls;
            public boolean hasConstantState=true,returnOriginal,throwClone,stateResult,mirrored,lastRestart;
            public int[] lastNativeState; public ColorFilter filter; public float hotspotX,hotspotY;
            public Rect hotspotBounds=new Rect(); public Resources cloneResources;
            protected abstract FeedbackDrawable fresh();
            public ConstantState getConstantState(){if(!hasConstantState)return null;return new ConstantState(){public Drawable newDrawable(Resources r){
                cloneCalls++;cloneResources=r;if(throwClone)throw new IllegalStateException("clone failure");return returnOriginal?FeedbackDrawable.this:fresh();
            }};}
            public Drawable mutate(){mutateCalls++;return this;} public void draw(Canvas c){drawCalls++;}
            protected boolean onStateChange(int[] s){nativeStateCalls++;lastNativeState=s.clone();return stateResult;}
            protected void onBoundsChange(Rect r){boundsCalls++;} protected boolean onLevelChange(int l){levelCalls++;return true;}
            public void setAlpha(int a){alpha=a;} public int getAlpha(){return alpha;}
            public void setColorFilter(ColorFilter f){filter=f;} public ColorFilter getColorFilter(){return filter;}
            public int getOpacity(){return -1;} public boolean setVisible(boolean v,boolean restart){visibilityCalls++;lastRestart=restart;return super.setVisible(v,restart);}
            public void setHotspot(float x,float y){hotspotX=x;hotspotY=y;}
            public void setHotspotBounds(int l,int t,int r,int b){hotspotBounds.set(l,t,r,b);}
            public void getHotspotBounds(Rect r){r.set(hotspotBounds);}
            public boolean getPadding(Rect r){r.set(2,3,5,7);return true;}
            public int getIntrinsicWidth(){return 51;} public int getIntrinsicHeight(){return 53;}
            public int getMinimumWidth(){return 11;} public int getMinimumHeight(){return 13;}
            public boolean onLayoutDirectionChanged(int d){return true;}
            public void setAutoMirrored(boolean b){mirrored=b;} public boolean isAutoMirrored(){return mirrored;}
            public void jumpToCurrentState(){jumps++;}
        }''',
    'android/graphics/drawable/StateListDrawable.java': '''package android.graphics.drawable; public class StateListDrawable extends FeedbackDrawable {
        protected FeedbackDrawable fresh(){return new StateListDrawable();}
    }''',
    'android/graphics/drawable/RippleDrawable.java': '''package android.graphics.drawable; public class RippleDrawable extends FeedbackDrawable {
        protected FeedbackDrawable fresh(){return new RippleDrawable();}
    }''',
}

test = r'''package com.luckycry.blackearstud.xposed
import android.R
import android.content.res.Resources
import android.graphics.*
import android.graphics.drawable.*
import java.lang.reflect.Modifier
private var checks = 0
private fun ok(value: Boolean, why: String) { check(value) { "$checks: $why" }; checks++ }
private class Callback : Drawable.Callback {
    var invalidations = 0; var schedules = 0; var unschedules = 0
    var who: Drawable? = null; var task: Runnable? = null; var at = 0L
    override fun invalidateDrawable(who: Drawable) { invalidations++; this.who = who }
    override fun scheduleDrawable(who: Drawable, task: Runnable, at: Long) { schedules++; this.who = who; this.task = task; this.at = at }
    override fun unscheduleDrawable(who: Drawable, task: Runnable) { unschedules++; this.who = who; this.task = task }
}
private fun native(wrapper: Drawable): FeedbackDrawable = wrapper.javaClass.getDeclaredField("delegate").apply { isAccessible = true }.get(wrapper) as FeedbackDrawable
fun main() {
    val resources = Resources(); val canvas = Canvas()
    val plain = object : FeedbackDrawable() { override fun fresh(): FeedbackDrawable = StateListDrawable() }
    ok(WechatThemeIdleDrawable.create(plain, resources) == null && plain.cloneCalls == 0, "recreatable non-selector rejected before cloning")
    for (original in listOf(StateListDrawable(), RippleDrawable())) {
        val originalCallback = Callback(); original.callback = originalCallback
        original.setBounds(1, 2, 101, 202); original.level = 23
        original.state = intArrayOf(R.attr.state_enabled, R.attr.state_window_focused, 913)
        original.alpha = 171; val filter = ColorFilter(); original.colorFilter = filter
        original.setLayoutDirection(1); original.isAutoMirrored = true
        original.setHotspotBounds(3, 4, 77, 88)
        val beforeState = original.state.clone(); val stateCalls = original.nativeStateCalls
        val boundsCalls = original.boundsCalls; val levels = original.levelCalls; val visibility = original.visibilityCalls
        val w = WechatThemeIdleDrawable.create(original, resources)!!
        val d = native(w)
        ok(w is WechatThemeIdleDrawable && w !== original && d !== original && d.javaClass == original.javaClass, "separate selector wrapper and clone")
        ok(original.cloneCalls == 1 && original.cloneResources === resources && original.mutateCalls == 0 && d.mutateCalls == 1, "newDrawable(resources).mutate only private clone")
        ok(d.callback === w && original.callback === originalCallback, "clone callback belongs to wrapper, original callback unchanged")
        ok(w.state.contentEquals(beforeState) && d.state.contentEquals(beforeState) && w.state !== original.state, "complete initial state copied without shared array")
        ok(w.bounds == original.bounds && d.bounds == original.bounds && w.level == 23 && d.level == 23, "initial bounds and level copied")
        ok(w.alpha == 171 && w.colorFilter === filter && w.layoutDirection == 1 && d.layoutDirection == 1 && w.isAutoMirrored, "initial instance properties copied")
        val hotspot = Rect(); w.getHotspotBounds(hotspot)
        ok(hotspot == Rect(3, 4, 77, 88), "initial hotspot bounds copied")
        w.draw(canvas); w.draw(canvas)
        ok(d.drawCalls == 0 && original.drawCalls == 0 && w.isStateful && w.opacity == PixelFormat.TRANSLUCENT, "enabled/window-focused idle never draws opaque delegate")
        val callback = Callback(); w.callback = callback
        for (active in listOf(R.attr.state_pressed, R.attr.state_focused, R.attr.state_selected, R.attr.state_activated, R.attr.state_hovered)) {
            val full = intArrayOf(R.attr.state_enabled, 991, active, -R.attr.state_selected)
            val oldCalls = d.nativeStateCalls; val oldInvalidations = callback.invalidations
            ok(w.setState(full), "feedback transition reports change even if native reports false")
            ok(d.lastNativeState.contentEquals(full) && d.nativeStateCalls == oldCalls + 1, "complete native state forwarded, including unknown/negative attributes")
            ok(callback.invalidations > oldInvalidations && callback.who === w, "state transition invalidates wrapper")
            val draws = d.drawCalls; w.draw(canvas)
            ok(d.drawCalls == draws + 1 && original.drawCalls == 0, "active state draws native clone feedback")
            w.state = intArrayOf(R.attr.state_enabled, -active, 992)
            val idleDraws = d.drawCalls; w.draw(canvas)
            ok(d.drawCalls == idleDraws && d.lastNativeState.contentEquals(w.state), "off/released state forwarded and immediately transparent")
        }
        w.state = intArrayOf(R.attr.state_pressed, R.attr.state_selected)
        w.state = intArrayOf(R.attr.state_selected)
        val selectedDraws = d.drawCalls; w.draw(canvas)
        ok(d.drawCalls == selectedDraws + 1, "release pressed while selected keeps selected feedback")
        val oldInvalidations = callback.invalidations
        w.state = intArrayOf(R.attr.state_selected, 555)
        ok(callback.invalidations > oldInvalidations && d.lastNativeState.contentEquals(w.state), "native-state update invalidates even if feedback predicate unchanged")
        w.setBounds(5, 6, 205, 306); w.level = 71
        ok(d.bounds == Rect(5, 6, 205, 306) && d.level == 71, "later bounds and level forwarded")
        w.alpha = 29; val nextFilter = ColorFilter(); w.colorFilter = nextFilter
        ok(d.alpha == 29 && w.alpha == 29 && d.colorFilter === nextFilter && w.colorFilter === nextFilter, "alpha and color filter setters/getters forward")
        w.clearColorFilter(); ok(d.colorFilter == null && w.colorFilter == null, "clear color filter forwarded")
        w.setHotspot(1.5f, 9.25f); w.setHotspotBounds(9, 8, 40, 50); w.getHotspotBounds(hotspot)
        ok(d.hotspotX == 1.5f && d.hotspotY == 9.25f && hotspot == Rect(9, 8, 40, 50), "hotspot and bounds forwarding")
        val padding = Rect()
        ok(w.getPadding(padding) && padding == Rect(2, 3, 5, 7), "native padding preserved")
        ok(w.intrinsicWidth == 51 && w.intrinsicHeight == 53 && w.minimumWidth == 11 && w.minimumHeight == 13, "native dimensions preserved")
        w.setLayoutDirection(0); w.isAutoMirrored = false; w.jumpToCurrentState()
        ok(d.layoutDirection == 0 && !d.isAutoMirrored && d.jumps == 1, "layout direction, auto mirror and jump forwarded")
        val beforeHiddenDraw = d.drawCalls; val visibilityCalls = d.visibilityCalls
        ok(w.setVisible(false, true) && !w.isVisible && !d.isVisible && d.lastRestart, "visibility forwarded to both wrapper and delegate")
        w.draw(canvas); ok(d.drawCalls == beforeHiddenDraw, "hidden active wrapper does not draw")
        ok(!w.setVisible(false, false) && d.visibilityCalls == visibilityCalls + 2 && !d.lastRestart, "same visibility still forwards restart flag without false change")
        ok(w.setVisible(true, false) && d.isVisible, "show restores native visibility")
        w.draw(canvas); ok(d.drawCalls == beforeHiddenDraw + 1, "shown active wrapper resumes feedback")
        val task = Runnable {}; val invalidations = callback.invalidations
        d.invalidateSelf(); ok(callback.invalidations == invalidations + 1 && callback.who === w, "delegate invalidation routes through wrapper")
        d.scheduleSelf(task, 987654321L)
        ok(callback.schedules == 1 && callback.who === w && callback.task === task && callback.at == 987654321L, "schedule preserves task and time with wrapper identity")
        d.unscheduleSelf(task)
        ok(callback.unschedules == 1 && callback.who === w && callback.task === task, "unschedule preserves task with wrapper identity")
        w.callback = null; d.invalidateSelf(); d.scheduleSelf(task, 1L); d.unscheduleSelf(task)
        ok(callback.schedules == 1 && callback.unschedules == 1, "detached callback cannot schedule or retain an external scheduler")
        ok(original.callback === originalCallback && original.state.contentEquals(beforeState) && original.nativeStateCalls == stateCalls, "original callback and state unchanged throughout")
        ok(original.bounds == Rect(1, 2, 101, 202) && original.boundsCalls == boundsCalls && original.level == 23 && original.levelCalls == levels, "original geometry unchanged throughout")
        ok(original.alpha == 171 && original.colorFilter === filter && original.isVisible && original.visibilityCalls == visibility && original.isAutoMirrored, "original drawing properties unchanged")
        ok(originalCallback.invalidations == 0 && originalCallback.schedules == 0 && originalCallback.unschedules == 0, "original callback never invoked")
        val other = WechatThemeIdleDrawable.create(original, resources)!!
        ok(native(other) !== d && other.callback == null && other.constantState == null, "each create owns independent clone; wrapper exposes no shared constant state")
    }
    for (noState in listOf(StateListDrawable(), RippleDrawable())) {
        noState.hasConstantState = false; val callback = Callback(); noState.callback = callback
        ok(WechatThemeIdleDrawable.create(noState, resources) == null && noState.cloneCalls == 0 && noState.callback === callback, "null constant state rejects without touching selector")
    }
    val same = StateListDrawable().apply { returnOriginal = true }; val sameCallback = Callback(); same.callback = sameCallback
    ok(WechatThemeIdleDrawable.create(same, resources) == null && same.mutateCalls == 0 && same.callback === sameCallback, "broken factory returning original rejected before mutation")
    val bad = RippleDrawable().apply { throwClone = true }
    ok(WechatThemeIdleDrawable.create(bad, resources) == null && bad.mutateCalls == 0, "clone exception fails closed")
    val hidden = RippleDrawable().apply { setVisible(false, false); state = intArrayOf(R.attr.state_pressed) }
    val h = WechatThemeIdleDrawable.create(hidden, resources)!!; h.draw(canvas)
    ok(!h.isVisible && !native(h).isVisible && native(h).drawCalls == 0, "initial invisible pressed selector remains invisible")
    h.setVisible(true, false); h.draw(canvas)
    ok(native(h).drawCalls == 1 && native(h).state.contentEquals(hidden.state), "initial pressed state retained for later visible feedback")
    val fields = WechatThemeIdleDrawable::class.java.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
    ok(fields.all { it.type == Drawable::class.java || it.type == Boolean::class.javaPrimitiveType }, "wrapper stores only private drawable and predicate, no view/context/handler")
    ok(WechatThemeIdleDrawable::class.java.getDeclaredField("delegate").let { Modifier.isPrivate(it.modifiers) && Modifier.isFinal(it.modifiers) }, "delegate is private final")
    println("PASS $checks actual WechatThemeIdleDrawable JVM assertions (recording substitutes; not Android rendering)")
}
'''

with tempfile.TemporaryDirectory(prefix='blackearstud-theme-idle-drawable-') as tmp:
    work = Path(tmp)
    real = work / 'sdk37'
    real.mkdir()
    subprocess.run(compiler + ['-classpath', ':'.join([str(a.android_jar), std, ann]),
                              '-d', str(real), str(actual)], check=True)
    print('PASS actual WechatThemeIdleDrawable Kotlin 2.4.20 / real SDK37 compile', flush=True)
    src = work / 'src'
    classes = work / 'classes'
    classes.mkdir()

    def put(name, text):
        target = src / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text)
        return str(target)

    java = [put(name, text) for name, text in stubs.items()]
    subprocess.run(['javac', '-d', str(classes)] + java, check=True)
    test_file = put('IdleDrawableTest.kt', test)
    cp = ':'.join([str(classes), std, ann])
    subprocess.run(compiler + ['-classpath', cp, '-d', str(classes), str(actual), test_file], check=True)
    subprocess.run(['java', '-cp', cp, 'com.luckycry.blackearstud.xposed.IdleDrawableTestKt'], check=True)

source = actual.read_text()
for forbidden in ('android.view', 'View', 'Context', 'Handler', 'java.io', 'java.net', 'ContentResolver',
                  'SharedPreferences', 'Xposed', 'hook(', 'com.tencent', 'Thread', 'Timer'):
    assert forbidden not in source, forbidden
assert 'delegate.callback = this' in source
assert 'original.callback =' not in source and 'original.mutate(' not in source
assert 'scheduleSelf(what, `when`)' in source and 'unscheduleSelf(what)' in source
print('PASS no View/Context/Handler/IO/network/native API/global hook; private clone callback ownership')
