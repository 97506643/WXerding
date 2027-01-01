#!/usr/bin/env python3
"""Check the scoped Moments listeners in host DEX and execute the generated hooks on JVM doubles."""
import argparse
import os
from pathlib import Path
import runpy
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
HOSTS = {
    '8080': ('rp', 'sp', 'L1', 'dm4', 'V7', 'classes6.dex'),
    '8081': ('wp', 'xp', 'M1', 'lq4', 'q8', 'classes5.dex'),
}


def verify_host(version, folder):
    gesture, touch, detector, controls, exit_name, filename = HOSTS[version]
    scope = runpy.run_path(str(ROOT / 'tests/verify-cf-lists.py'))['Scope'](folder / filename)
    sns = 'Lcom/tencent/mm/plugin/sns/ui/'
    activity = sns + 'SnsOnlineVideoActivity;'
    single, frame = sns + gesture + ';', sns + touch + ';'
    outer = activity[:-1] + '$$g;'
    bar = 'Lcom/tencent/mm/pluginsdk/ui/seekbar/ExpandableHeroSeekBarView;'
    contract, modern, legacy = ('L' + controls + '/' + n + ';' for n in ('f', 'b0', 'c0'))
    motion = 'Landroid/view/MotionEvent;'
    finger = 'onTouch(Landroid/view/View;' + motion + ')Z'
    exit_call = activity + '.' + exit_name + '.()V'

    def check(cls, spec, *refs):
        offsets = [off for n, t, off in scope.members(cls) if n + t == spec]
        assert len(offsets) == 1, (version, cls, spec)
        missing = set(refs) - set(scope.refs(offsets[0]))
        assert not missing, (version, cls, spec, missing)

    for listener in (single, frame, outer):
        check(listener, 'd' + activity)
    check(activity, 'onCreate(Landroid/os/Bundle;)V', single, frame, outer, modern, legacy)
    check(activity, 'iZ')
    check(activity, 'U' + contract)
    check(activity, detector + 'Landroid/view/GestureDetector;')
    check(single, 'onSingleTapConfirmed(' + motion + ')Z', activity + '.i.Z', exit_call)
    check(outer, finger, exit_call)
    check(frame, finger, exit_call, activity + '.' + detector + '.Landroid/view/GestureDetector;',
          'Landroid/view/GestureDetector;.onTouchEvent.(' + motion + ')Z', activity + '.l1.Z')
    check(activity, 'dispatchKeyEvent(Landroid/view/KeyEvent;)Z', exit_call)
    check(contract, 'd(I)V')
    check(modern, 'b' + bar)
    check(modern, 'd(I)V', bar + '.setBarVisible.(Z)V')
    check(legacy, 'd(I)V', 'Lcom/tencent/mm/pluginsdk/ui/seekbar/HeroSeekBarView;.setInitVisible.(Z)V')
    check(bar, 'vZ')
    check(bar, 'uZ')
    check(bar, 'setAccessibilityEnable(Z)V', bar + '.u.Z')
    check(bar, 'e(ZZ)V', bar + '.v.Z', bar + '.b.(Z)V')
    check(bar, 'a()V', bar + '.t.Z')
    print(version, 'PASS host DEX: tap, background, drag, Back, and both native seek bars', flush=True)


# No Android or host code is packaged. Capture only the three registered interceptors.
DOUBLES = {
    'Activity': '''package android.app
open class Activity { var isFinishing = false; var isDestroyed = false }
''',
    'Looper': '''package android.os
object Looper { fun myLooper() = this; fun getMainLooper() = this }
''',
    'Touch': '''package android.view
class View {
    companion object { const val VISIBLE = 0 }
    val context = Any(); var cancels = 0
    fun cancelLongPress() { cancels++ }
}
class MotionEvent(val actionMasked: Int, val x: Float = 0f, val y: Float = 0f,
    val downTime: Long = 10, val eventTime: Long = 70, val pointerCount: Int = 1) {
    companion object { const val ACTION_DOWN = 0; const val ACTION_UP = 1; const val ACTION_MOVE = 2 }
}
object ViewConfiguration {
    fun get(context: Any) = this
    val scaledTouchSlop = 8
    fun getLongPressTimeout() = 500
}
class GestureDetector {
    var moves = 0
    fun onTouchEvent(event: MotionEvent): Boolean { moves++; return event.y > 8f }
}
''',
    'Api': '''package io.github.libxposed.api
import java.lang.reflect.Method
class XposedInterface {
    val hooks = mutableMapOf<Method, (Chain) -> Any?>()
    val ids = mutableSetOf<String>()
    class Chain(val thisObject: Any, val args: List<Any>) {
        var calls = 0
        fun proceed(): Any { check(++calls == 1); return false }
    }
    inner class Builder(val method: Method) {
        fun setId(id: String) = apply { check(ids.add(id)) }
        fun intercept(handler: (Chain) -> Any?) { check(hooks.put(method, handler) == null) }
    }
    fun hook(method: Method) = Builder(method)
}
''',
    'Controllers': '''package @controls@
import com.tencent.mm.pluginsdk.ui.seekbar.ExpandableHeroSeekBarView
interface f { fun d(value: Int) }
open class c0: f {
    var shows = 0
    override fun d(value: Int) { check(value == 0); shows++ }
}
class b0: c0() { @JvmField var b: ExpandableHeroSeekBarView? = ExpandableHeroSeekBarView() }
class Broken: f { override fun d(value: Int) { error("bar not ready") } }
''',
    'Bar': '''package com.tencent.mm.pluginsdk.ui.seekbar
class ExpandableHeroSeekBarView {
    @JvmField var v = false; @JvmField var u = false
    var expansions = 0; var timers = 0
    fun e(expand: Boolean, animate: Boolean) { check(expand && animate); v = true; expansions++ }
    fun a() { timers++ }
}
''',
    'Player': '''package com.tencent.mm.plugin.sns.ui
import android.view.*
class SnsOnlineVideoActivity: android.app.Activity() {
    @JvmField var i = false
    @JvmField var U: @controls@.f? = null
    @JvmField val @detector@ = GestureDetector()
}
class @gesture@(@JvmField val d: SnsOnlineVideoActivity) { fun onSingleTapConfirmed(e: MotionEvent) = true }
class @touch@(@JvmField val d: SnsOnlineVideoActivity) { fun onTouch(v: View, e: MotionEvent) = false }
class `SnsOnlineVideoActivity$$g`(@JvmField val d: SnsOnlineVideoActivity) { fun onTouch(v: View, e: MotionEvent) = true }
''',
    'Check': '''package video
import android.view.*
import io.github.libxposed.api.XposedInterface
import com.tencent.mm.plugin.sns.ui.*
import com.luckycry.blackearstud.v@version@.xposed.MomentsVideoTap
import @controls@.*

fun main() {
    val api = XposedInterface(); val page = SnsOnlineVideoActivity(); val view = View()
    val single = @gesture@(page); val frame = @touch@(page); val bg = `SnsOnlineVideoActivity$$g`(page)
    var enabled = false; val logs = mutableListOf<String>()
    MomentsVideoTap(api, { enabled }) { code, _ -> logs.add(code) }
        .install(page.javaClass.classLoader, "@gesture@", "@touch@", "@detector@", "@controls@")
    check(logs.isEmpty() && api.hooks.size == 3)
    check(api.hooks.keys.map { it.name }.sorted() == listOf("onSingleTapConfirmed", "onTouch", "onTouch"))
    check(api.hooks.keys.map { it.declaringClass }.toSet() == setOf(single.javaClass, frame.javaClass, bg.javaClass))
    var count = 0
    fun dispatch(target: Any, event: MotionEvent, native: Boolean = false) {
        val args = if (target === single) listOf(event) else listOf(view, event)
        val chain = XposedInterface.Chain(target, args)
        val result = api.hooks.entries.single { it.key.declaringClass == target.javaClass }.value(chain)
        check(chain.calls == if (native) 1 else 0)
        check(result == (!native && target !== frame)); count++
    }
    val down = MotionEvent(0); val up = MotionEvent(1); val drag = MotionEvent(2, y = 350f)
    val current = b0(); page.U = current; val bar = current.b!!
    for (target in listOf(single, frame, bg)) dispatch(target, drag, native = true)
    enabled = true; page.i = true
    for (target in listOf(single, frame, bg)) dispatch(target, drag, native = true)
    check(current.shows == 0); page.i = false
    dispatch(single, down); dispatch(single, up)
    check(current.shows == 2 && bar.v && bar.expansions == 1 && bar.timers == 2)
    bar.v = false; bar.u = true; dispatch(single, down); check(bar.v && bar.expansions == 2 && bar.timers == 2)
    bar.u = false; dispatch(bg, down); dispatch(bg, MotionEvent(2, x = 3f)); dispatch(bg, up)
    check(current.shows == 4 && bar.expansions == 2 && bar.timers == 3)
    for (other in listOf(drag, MotionEvent(3), MotionEvent(5, pointerCount = 2),
        MotionEvent(1, eventTime = 600), MotionEvent(1, downTime = 20), MotionEvent(1, x = 25f))) {
        dispatch(bg, down); dispatch(bg, other); dispatch(bg, up)
    }
    check(current.shows == 4)
    dispatch(frame, down, native = true); dispatch(frame, MotionEvent(2, y = 1f)); dispatch(frame, drag)
    dispatch(frame, up, native = true); dispatch(frame, MotionEvent(3), native = true)
    check(current.shows == 4 && page.@detector@.moves == 2 && view.cancels == 1)
    page.isFinishing = true; dispatch(single, up); page.isFinishing = false
    page.isDestroyed = true; dispatch(single, up); page.isDestroyed = false
    check(current.shows == 4)
    val legacy = c0(); page.U = legacy; dispatch(single, down); check(legacy.shows == 1)
    page.U = null; dispatch(single, up); page.U = current; current.b = null; dispatch(single, up)
    check(logs.isEmpty()); page.U = Broken(); repeat(2) { dispatch(single, down) }
    check(logs == listOf("wekit.moments_video.bar_unavailable"))
    enabled = false; dispatch(single, up, native = true); dispatch(bg, down, native = true)
    println("@version@ PASS $count intercepted events: scoped targets, disabled/preview, tap, repeat, accessibility, drag, cancel, legacy and unavailable controls")
}
'''
}


def verify_jvm(version, lib):
    fields = dict(zip(('gesture', 'touch', 'detector', 'controls'), HOSTS[version]))
    fields['version'] = version
    generated = ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / ('v' + version) / 'xposed'
    with tempfile.TemporaryDirectory(prefix='bes-moments-video-') as tmp:
        dest = Path(tmp)
        files = [generated / 'MomentsVideoTap.kt']
        for name, template in DOUBLES.items():
            for key, value in fields.items():
                template = template.replace('@' + key + '@', value)
            files.append(dest / (name + '.kt'))
            files[-1].write_text(template)
        stdlib = lib / 'kotlin-stdlib-2.4.20.jar'
        subprocess.run(['java', '-cp', str(lib / '*'), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                        '-no-stdlib', '-no-reflect', '-nowarn', '-jvm-target', '17', '-classpath', str(stdlib),
                        '-d', str(dest / 'classes'), *map(str, files)], check=True)
        subprocess.run(['java', '-cp', os.pathsep.join([str(dest / 'classes'), str(stdlib)]), 'video.CheckKt'], check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dex80', type=Path)
    parser.add_argument('--dex81', type=Path)
    parser.add_argument('--lib', type=Path, help='Directory containing Kotlin 2.4.20 compiler/runtime JARs')
    parser.add_argument('--apk', type=Path)
    args = parser.parse_args()
    if args.apk:
        Dex = runpy.run_path(str(ROOT / 'engines/v8081/tests/verify-host81-target-apk.py'))['Dex']
        with zipfile.ZipFile(args.apk) as apk:
            dex = Dex(apk.read('classes.dex'))
    mirrored = []
    for version, abi in HOSTS.items():
        root = ROOT / 'overlays' / ('v' + version) / 'app/src/main/java/com/luckycry/blackearstud'
        runtime = (root / 'xposed/WeKitPortRuntime.kt').read_text()
        mirrored.append((root / 'xposed/MomentsVideoTap.kt').read_bytes())
        assert 'MomentsVideoTap(api, { on(WeKitPortKeys.MOMENTS_NO_CLOSE_VIDEO) }, report)' in runtime
        assert '.install(loader, gesture = "%s", touch = "%s", detector = "%s", controls = "%s")' % abi[:4] in runtime
        assert 'performExpandClick' not in runtime
        assert (root / 'ui/HostSettingsScreen.kt').read_text().count('WeKitPortKeys.MOMENTS_NO_CLOSE_VIDEO') == 1
        folder = args.dex80 if version == '8080' else args.dex81
        if folder:
            verify_host(version, folder)
        if args.lib:
            verify_jvm(version, args.lib.resolve())
        if args.apk:
            prefix = 'Lcom/luckycry/blackearstud/v' + version + '/xposed/MomentsVideoTap'
            targets = {prefix + suffix + ';' for suffix in ('', '$Controls', '$Expandable')}
            classes = dict(dex.selected(targets))
            assert set(classes) == targets
            assert {'install', 'backgroundTap'} <= {m['name'] for m in classes[prefix + ';']['methods']}
            print(version, 'PASS APK player hooks and native controller bindings present')
    assert mirrored[0] == mirrored[1]
    print('PASS dual-engine source wiring; not a live WeChat/Android test')


if __name__ == '__main__':
    main()
