#!/usr/bin/env python3
"""Verify the taskbar shade is gated by the exact full-open progress endpoint."""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OVERLAYS = ROOT / "overlays"
HOSTS = {"v8080": "n", "v8081": "o"}
COLOR_CALLBACKS = {"v8080": "v", "v8081": "u"}
BACKGROUND_CALLBACKS = {"v8080": "y", "v8081": "x"}
PANEL_PROGRESS_CALLBACKS = {"v8080": "f", "v8081": "e"}
CURRENT_OFFSET_GETTERS = {"v8080": "h", "v8081": "g"}
HOST_APKS = {
    "v8080": (Path("/sdcard/Download/Nagram/weixin8080android3220_0x28005032_arm64.apk"),
              "9d9b6c516e8e07e437c81485fde21fe13ce4f61b37d19e793fff40c71be39c0e"),
    "v8081": (Path("/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk"),
              "60d653e1ab015a9f7a186771fcde6f9dfaccb20ef0de7f38bc7a917d157d83db"),
}
checks = 0

def ok(condition, label):
    global checks
    assert condition, label
    checks += 1

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--cache", type=Path, default=Path("/root/workspace/blackearstud-build-env/gradle-user-home/caches/modules-2/files-2.1"))
parser.add_argument("--report", type=Path)
parser.add_argument("--apk8080", type=Path, default=HOST_APKS["v8080"][0])
parser.add_argument("--apk8081", type=Path, default=HOST_APKS["v8081"][0])
args = parser.parse_args()

for host, progress_callback in HOSTS.items():
    color_callback = COLOR_CALLBACKS[host]
    background_callback = BACKGROUND_CALLBACKS[host]
    panel_progress_callback = PANEL_PROGRESS_CALLBACKS[host]
    current_offset_getter = CURRENT_OFFSET_GETTERS[host]
    runtime = (OVERLAYS / host / "app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeBackgroundRuntime.kt").read_text()
    helper = (OVERLAYS / host / "app/src/main/java/com/luckycry/blackearstud/core/TaskbarShadeGate.kt").read_text()
    ok(f'getDeclaredMethod("{progress_callback}"' in runtime,
       host + " uses the APK-verified TaskBarContainer progress callback")
    ok(f'private const val SHADE_COLOR_CALLBACK = "{color_callback}"' in runtime and 'taskbar_shade_color' in runtime and
       'private const val CURRENT_OFFSET_METHOD = "' + current_offset_getter + '"' in runtime and
       'controller.getDeclaredMethod(CURRENT_OFFSET_METHOD)' in runtime and
       "proceedWith(chain.thisObject, arrayOf<Any>(0f" in runtime,
        host + " gates the actual b0 color callback during partial drag")
    ok(f'private const val SHADE_BACKGROUND_CALLBACK = "{background_callback}"' in runtime and
       f'getDeclaredMethod(SHADE_BACKGROUND_CALLBACK' in runtime and
       'taskbar_shade_background' in runtime and
       'signal("taskbar_shade_background_call")' in runtime and
       'signal("taskbar_shade_background_held")' in runtime and
       'proceedWith(chain.thisObject, arrayOf<Any>(0f))' in runtime,
       host + " gates the native single-float dark-background alpha callback during partial drag")
    background_hook = runtime.split('installHook("taskbar_shade_background"', 1)[1].split(
         "taskbarShadeApi =", 1)[0]
    ok('val knownMain = onMainThread && taskbar?.let { hasKnownTaskbarShade(it) } == true' in background_hook and
        'val onMainThread = mainThread()' in background_hook and
        'val hold = onMainThread && (owner != null || knownMain) && snapshot("main") != null' in background_hook and
        background_hook.index('val onMainThread = mainThread()') < background_hook.index('mainTaskbarOwner(') and
        background_hook.index('val onMainThread = mainThread()') < background_hook.index('hasKnownTaskbarShade(') and
        'shouldSuppressUntilFullyExpanded' not in background_hook and
        'chain.proceedWith(chain.thisObject, arrayOf<Any>(0f))' in background_hook,
        host + " suppresses the native dark background at every drag offset, including the closed start")
    color_hook = runtime.split('installHook("taskbar_shade_color"', 1)[1].split(
         'installHook("taskbar_shade_progress"', 1)[0]
    ok('val onMainThread = mainThread()' in color_hook and
        color_hook.index('val onMainThread = mainThread()') < color_hook.index('mainTaskbarOwner(') and
        color_hook.index('val onMainThread = mainThread()') < color_hook.index('hasKnownTaskbarShade(') and
        'if (onMainThread) taskbar?.let { taskbarShadeFullOffsets[it] } ?: 0 else 0' in color_hook,
        host + " checks the main thread before reading owner and weak-map state in the color callback")
    panel_hook = runtime.split('installHook("taskbar_shade_panel_progress"', 1)[1].split(
        "} catch (error: Throwable)", 1)[0]
    ok('val headerVisible = chain.args.getOrNull(0) == 0' in panel_hook and
       'val nativeShadeActive = taskbarShadeActive(controller, taskbar)' in panel_hook and
       'headerVisible || nativeShadeActive || taskbarShadeStates.containsKey(taskbar)' in panel_hook and
       'taskbarShadeStates.containsKey(taskbar)' in panel_hook and
       'updateTaskbarShade(owner, controller, taskbar, current, full, nativePanelProgress = true)' in panel_hook and
       'updateTaskbarPanelShade(owner, taskbar, current, full, nativeProgress = true)' in panel_hook,
       host + " also gates the native gradient/dynamic background from the scroll callback")
    ok('private fun taskbarShadeActive(controller: Any, taskbar: View): Boolean' in runtime and
       'return dynamic.alpha > 0f || gradient.alpha > 0f || (bottom != null && bottom.alpha > 0f)' in runtime,
       host + " detects visible native taskbar backgrounds at zero/negative offsets")
    draw_fix = runtime.split("private fun enforceMainTaskbarBackgroundHidden", 1)[1].split(
        "/** Keep page/taskbar backdrops hidden", 1)[0]
    ok('ViewTreeObserver.OnDrawListener' in runtime and
       'if (drawListener != null) observer.addOnDrawListener(drawListener)' in runtime and
       'removeOnDrawListener(listener)' in runtime and
       'val taskbar = api.listTaskbar.get(list) as? View' in draw_fix and
       'val controller = api.taskbarController.get(taskbar)' in draw_fix and
       'signal("taskbar_draw_tick")' in draw_fix and
       'signal("taskbar_draw_hidden")' in draw_fix and
       'mainReturnController' not in draw_fix and
       'TaskbarShadeGate.isFullyExpanded(current, full)' in draw_fix and
       'hide(api.pageDynamic.get(owner) as? View)' in draw_fix and
       'hide(api.pageGradient.get(owner) as? View)' in draw_fix and
       'hide(api.taskbarDynamic.get(taskbar) as? View)' in draw_fix and
       'hide(api.taskbarGradient.get(taskbar) as? View)' in draw_fix and
       'hide(background)' in draw_fix and 'view.alpha = 0f' in draw_fix and
       'clearSurface(list, currentSnapshot.revision, allowPanelTexture = true)' in draw_fix,
       host + " enforces hidden taskbar backgrounds immediately before the main list draws, "
              "resolving the live taskbar/controller without the strict page-identity chain")
    ownerless_guard = runtime.split("private fun enforceKnownMainTaskbarShade(", 1)[1].split(
         "private fun updateTaskbarShade(", 1)[0]
    ok('private fun hasKnownTaskbarShade(taskbar: View): Boolean' in runtime and
        'taskbarShadeStates.containsKey(taskbar) || taskbarPanelShadeStates.containsKey(taskbar)' in runtime and
        runtime.count('val owner = mainTaskbarOwner(controller, taskbar)') >= 2 and
        runtime.count('enforceKnownMainTaskbarShade(taskbar, current, full)') >= 2 and
        'val hold = onMainThread && (owner != null || knownMain)' in runtime and
        'if (guarded) signal("taskbar_shade_ownerless_guard")' in ownerless_guard and
        'else signal("taskbar_shade_ownerless_miss")' in ownerless_guard and
        'TaskbarShadeGate.isFullyExpanded(currentOffset, fullOffset)' in ownerless_guard and
        'TaskbarPanelShadeState(state.owner, WeakReference(background), background.alpha)' in ownerless_guard and
        'if (dynamic.alpha > state.dynamicAlpha) state.dynamicAlpha = dynamic.alpha' in ownerless_guard and
        'if (gradient.alpha > state.gradientAlpha) state.gradientAlpha = gradient.alpha' in ownerless_guard and
        'if (bottom.alpha > state.bottomAlpha) state.bottomAlpha = bottom.alpha' in ownerless_guard and
        'within(desktop, taskbar) && within(background, desktop)' in ownerless_guard and
        'if (background.alpha != 0f) background.alpha = 0f' in ownerless_guard,
        host + " re-enforces only previously main-owned shade layers during transient owner-resolution misses")
    ok('updateTaskbarPanelShade(owner, taskbar, currentOffset, fullOffset, nativeProgress = nativePanelProgress)' in runtime,
       host + " preserves native desktop-background progress sampling when routed through taskbar shade gating")
    ok(f'private const val SHADE_PANEL_PROGRESS_CALLBACK = "{panel_progress_callback}"' in runtime and
       'controller.getDeclaredMethod(SHADE_PANEL_PROGRESS_CALLBACK' in runtime and
       'taskbar_shade_panel_progress' in runtime,
       host + " binds the APK-verified b0 panel progress callback")
    ok("private val taskbarShadeFullOffsets = WeakHashMap<View, Int>()" in runtime and
        "taskbarShadeFullOffsets[taskbar] = total" in runtime and
        "val cachedFull = if (onMainThread) taskbar?.let { taskbarShadeFullOffsets[it] } ?: 0 else 0" in runtime and
        "if (cachedFull > 0) cachedFull else controller?.let { mainReturnApi.fullOffset.getInt(it) } ?: 0" in runtime,
        host + " reuses the native TaskBarContainer full-offset argument for b0 color gating")
    ok("TaskbarShadeGate.isFullyExpanded(currentOffset, fullOffset)" in runtime,
       host + " gates on native current/full offsets")
    ok(all(token in runtime for token in ("snapshot(\"main\")", "within(taskbar, decor)", "within(root, decor)",
                                           "dynamic.alpha = 0f", "gradient.alpha = 0f", "bottom.alpha = 0f")),
       host + " gates only the active Main taskbar and its three exact background layers")
    ok("chain.proceed() // Preserve the original layout/scale callback exactly once." in runtime,
       host + " preserves the native progress callback exactly once")
    ok("private val taskbarShadeStates = WeakHashMap<View, TaskbarShadeState>()" in runtime,
       host + " keeps per-container alpha state weakly owned")
    ok("fullOffset > 0 && currentOffset >= fullOffset" in helper,
       host + " defines full-open as the actual endpoint, not a partial threshold")
    ok("fun shouldSuppressUntilFullyExpanded(currentOffset: Int, fullOffset: Int)" in helper and
       "!isFullyExpanded(currentOffset, fullOffset)" in helper,
       host + " suppresses the native backdrop for every closed/partial/invalid offset")
    ok(all(token in runtime for token in (
         'loadClass("com.tencent.mm.plugin.appbrand.widget.desktop.AppBrandDesktopContainerView")',
         'getDeclaredMethod("getDesktopContainerView")',
        'desktopClass.getDeclaredField("e")',
        'check(type == ViewGroup::class.java)',
        'shadeApi.desktopContainer.invoke(taskbar)',
        'shadeApi.desktopBackgroundField.get(desktop)',
        'within(desktop, taskbar) || !within(background, desktop)',
       'TaskbarShadeGate.shouldSuppressUntilFullyExpanded(currentOffset, fullOffset)',
         'if (background.alpha != 0f) background.alpha = 0f')),
        host + " targets only the exact desktop e background ViewGroup during partial pull")
    ok(all(token in runtime for token in (
         'signal("taskbar_shade_progress_call")', 'signal("taskbar_shade_panel_progress_call")',
         'signal("taskbar_shade_color_call")', 'signal("taskbar_shade_background_call")',
         'signal("taskbar_shade_owner_missing")',
         'signal("taskbar_shade_owner_resolved_root")', 'signal("taskbar_shade_owner_resolved_decor")')),
        host + " exposes callback entry and taskbar-owner resolution counters in theme diagnostics")
    ok(all(token in runtime for token in (
         'getContext.invoke(owner) as? Activity', 'within(taskbar, root)',
         'within(taskbar, decor) && within(root, decor)',
         'signal("taskbar_shade_owner_controller_mismatch")')),
        host + " resolves the main taskbar from its registered page root and reports failed ownership")
    owner_lookup = runtime.split("private fun mainTaskbarOwner(", 1)[1].split(
        "\n    private fun updateTaskbarShade(", 1)[0]
    ok(owner_lookup.index("within(taskbar, root)") < owner_lookup.index("val activity ="),
       host + " checks direct page-root ancestry before requiring an Activity window")
    panel_gate_body = runtime.split("private fun updateTaskbarPanelShade(", 1)[1].split(
        "private fun restoreTaskbarShade(", 1)[0]
    ok('signal("taskbar_panel_offset_zero")' in panel_gate_body and
       'signal("taskbar_panel_offset_negative")' in panel_gate_body and
       panel_gate_body.index('shouldSuppressUntilFullyExpanded') < panel_gate_body.index('signal("taskbar_panel_offset_zero")'),
       host + " keeps zero/negative native offsets gated and reports each gated boundary")
    ok(all(token in runtime for token in (
         'private data class TaskbarPanelShadeState',
        'var nativeAlpha: Float',
        'state = TaskbarPanelShadeState(WeakReference(owner), WeakReference(background), background.alpha)',
        'else if (nativeProgress) {\n                state.nativeAlpha = background.alpha',
        'private fun restoreTaskbarPanelShade(taskbar: View)',
        'state.background.get()?.alpha = state.nativeAlpha',
        'restoreTaskbarShades(owner)',
        'restoreTaskbarPanelShade(taskbar)')),
       host + " captures and restores the desktop background alpha on full-open or owner cleanup")
    taskbar_update = runtime.split("private fun updateTaskbarShade(", 1)[1].split(
        "\n    private fun updateTaskbarPanelShade(", 1)[0]
    panel_gate = taskbar_update.index("updateTaskbarPanelShade(")
    state_restore = taskbar_update.index("restoreTaskbarShade(taskbar)")
    last_color_write = taskbar_update.index("if (bottom.alpha != 0f) bottom.alpha = 0f")
    ok(taskbar_update.count("updateTaskbarPanelShade(") == 1 and
       panel_gate > state_restore and panel_gate > last_color_write,
       host + " applies desktop panel suppression after taskbar state initialization/restoration")
    ok("dynamic.alpha = state.dynamicAlpha" in runtime and "bottom.alpha = state.bottomAlpha" in runtime,
       host + " restores the captured native alpha after full-open or disable")
    ok('if (gradient.alpha > state.gradientAlpha) state.gradientAlpha = gradient.alpha' in runtime and
       'if (dynamic.alpha > state.dynamicAlpha) state.dynamicAlpha = dynamic.alpha' in runtime,
       host + " preserves a later native full-open background alpha target while gated")

def jar(group, name, version):
    matches = list((args.cache / group / name / version).glob(f"*/{name}-{version}.jar"))
    if len(matches) != 1:
        raise RuntimeError(f"Expected one cached {name}-{version} jar, found {matches}")
    return str(matches[0])

stdlib = jar("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.20")
ann = jar("org.jetbrains", "annotations", "13.0")
compiler = ":".join([
    jar("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.4.20"), stdlib,
    jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"), ann,
    jar("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
])
host_results = {}
for host in HOSTS:
    work = Path(tempfile.mkdtemp(prefix=f"blackearstud-taskbar-shade-{host}-"))
    out = work / "classes"
    out.mkdir()
    harness = work / "TaskbarShadeGateTest.kt"
    harness.write_text(r'''package com.luckycry.blackearstud.core
private var checks = 0
private fun ck(value: Boolean, message: String) { checks++; check(value) { message } }
fun main() {
    val partial = listOf(0 to 1200, 1 to 1200, 300 to 1200, 1199 to 1200, -1 to 1200)
    for ((current, total) in partial) ck(!TaskbarShadeGate.isFullyExpanded(current, total), "partial $current/$total stays clear")
    ck(TaskbarShadeGate.isFullyExpanded(1200, 1200), "exact endpoint is fully expanded")
    ck(TaskbarShadeGate.isFullyExpanded(1300, 1200), "overscroll after endpoint remains fully expanded")
    ck(!TaskbarShadeGate.isFullyExpanded(0, 0), "unknown zero total fails clear")
    ck(!TaskbarShadeGate.isFullyExpanded(1500, -1), "invalid negative total fails clear")
    val suppression = listOf(
        Triple(0, 1200, true), Triple(1, 1200, true), Triple(300, 1200, true),
        Triple(1199, 1200, true), Triple(1200, 1200, false), Triple(1300, 1200, false),
        Triple(0, 0, true), Triple(1, 0, true), Triple(1500, -1, true), Triple(-1, 1200, true)
    )
    for ((current, total, expected) in suppression)
        ck(TaskbarShadeGate.shouldSuppressUntilFullyExpanded(current, total) == expected,
            "suppression $current/$total expected $expected")
    println("PASS $checks actual TaskbarShadeGate endpoint and suppression assertions")
}''')
    source = OVERLAYS / host / "app/src/main/java/com/luckycry/blackearstud/core/TaskbarShadeGate.kt"
    subprocess.run([
        "java", "-cp", compiler, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-no-stdlib", "-no-reflect", "-jvm-target", "21", "-classpath", f"{stdlib}:{ann}",
        "-d", str(out), str(source), str(harness)
    ], check=True)
    result = subprocess.run(["java", "-cp", f"{out}:{stdlib}:{ann}", "com.luckycry.blackearstud.core.TaskbarShadeGateTestKt"],
                            check=True, capture_output=True, text=True)
    print(result.stdout.strip())
    host_results[host] = {"boundaryAssertions": 19, "passed": True}

spec = importlib.util.spec_from_file_location(
    "taskbar_dex", ROOT / "engines/v8081/tests/verify-host81-target-apk.py")
dex_module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(dex_module)
abi_results = {}
for host, apk in (("v8080", args.apk8080), ("v8081", args.apk8081)):
    expected_digest = HOST_APKS[host][1]
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    ok(digest == expected_digest, host + " pinned WeChat APK digest")
    controller_name = "Lcom/tencent/mm/plugin/taskbar/ui/b0;"
    taskbar_name = "Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;"
    desktop_name = "Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;"
    selected = {}
    with zipfile.ZipFile(apk) as archive:
        for name in archive.namelist():
            if name.startswith("classes") and name.endswith(".dex") and "/" not in name:
                for owner, declaration in dex_module.Dex(archive.read(name)).selected(
                    {controller_name, taskbar_name, desktop_name}):
                    ok(owner not in selected, host + " unique " + owner)
                    selected[owner] = declaration
    ok(set(selected) == {controller_name, taskbar_name, desktop_name}, host + " exact taskbar ABI classes exist")
    controller_methods = {(m["name"], m["proto"]): m for m in selected[controller_name]["methods"]}
    taskbar_methods = {(m["name"], m["proto"]): m for m in selected[taskbar_name]["methods"]}
    progress_callback = COLOR_CALLBACKS[host]
    panel_callback = PANEL_PROGRESS_CALLBACKS[host]
    offset_getter = CURRENT_OFFSET_GETTERS[host]
    taskbar_progress = HOSTS[host]
    desktop_proto = "()" + desktop_name
    for methods, signature, label in (
        (controller_methods, (progress_callback, "(FII)V"), "native shade color callback"),
        (controller_methods, (panel_callback, "(III)V"), "native panel progress callback"),
        (controller_methods, (offset_getter, "()I"), "native current offset getter"),
        (taskbar_methods, (taskbar_progress, "(FII)V"), "native taskbar progress callback"),
        (taskbar_methods, ("getDesktopContainerView", desktop_proto), "desktop container getter"),
    ):
        method = methods.get(signature)
        ok(method is not None and not method["access"] & 0x8,
           host + " exact non-static " + label + " " + str(signature))
    controller_fields = {(f["name"], f["type"]): f for f in selected[controller_name]["fields"]}
    taskbar_fields = {(f["name"], f["type"]): f for f in selected[taskbar_name]["fields"]}
    desktop_fields = {(f["name"], f["type"]): f for f in selected[desktop_name]["fields"]}
    ok(("U", "I") in controller_fields, host + " native full offset controller.U:I")
    ok(("z", desktop_name) in taskbar_fields, host + " TaskBarContainer.z is desktop container")
    ok(("e", "Landroid/view/ViewGroup;") in desktop_fields,
       host + " desktop background e is exact ViewGroup")
    abi_results[host] = {"apkSha256": digest, "controller": controller_name,
        "colorCallback": progress_callback + "(FII)V", "panelProgressCallback": panel_callback + "(III)V",
        "currentOffsetGetter": offset_getter + "()I", "fullOffsetField": "U:I",
        "taskbarProgressCallback": taskbar_progress + "(FII)V",
        "desktopGetter": "getDesktopContainerView" + desktop_proto,
        "desktopField": "z:" + desktop_name, "backgroundField": "e:Landroid/view/ViewGroup;",
        "passed": True}
    print("PASS", host, "pinned host DEX taskbar/desktop ABI declarations")

print(f"PASS {checks} dual-version taskbar shade source and pinned-host ABI contracts; JVM covers endpoint/suppression boundaries, no device rendering")
if args.report:
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps({
        "passed": True,
        "sourceContracts": checks,
        "hosts": host_results,
        "pinnedHostAbi": abi_results,
        "deviceRenderingVerified": False,
        "scope": "version-specific source identity/guard checks, actual pinned APK DEX declaration checks, and TaskbarShadeGate JVM endpoint/suppression boundary tests; no Android rendering or device validation",
    }, ensure_ascii=False, indent=2) + "\n")
