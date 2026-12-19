#!/usr/bin/env python3
"""Static contract checks for the version-specific Moments swipe-menu overlay."""
from hashlib import sha256
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
manifest = json.loads((ROOT / "overlays/MANIFEST.json").read_text())["files"]
baselines = json.loads((ROOT / "engines/BASELINES.json").read_text())
checks = 0

def check(ok, message):
    global checks
    assert ok, message
    checks += 1

for host, holder, adapter, vending in (
    ("v8080", "L", "bu", "ou"),
    ("v8081", "M", "iu", "uu"),
):
    prefix = f"{host}/app/src/main/java/com/luckycry/blackearstud/"
    options_rel = "config/MomentsOptions.kt"
    store_rel = "config/HostSettingsStore.kt"
    form_rel = "ui/MomentsForm.kt"
    screen_rel = "ui/HostSettingsScreen.kt"
    runtime_rel = "xposed/MomentsFakeLikeRuntime.kt"
    module_rel = "xposed/BlackEarStudModule.kt"
    for relative in (options_rel, store_rel, form_rel, screen_rel, runtime_rel):
        key = prefix + relative
        source_path = ROOT / "overlays" / key
        record = manifest[key]
        source_hash = sha256(source_path.read_bytes()).hexdigest()
        check(source_hash == record["sha256"], f"overlay hash: {key}")
        baseline_relative = "app/src/main/java/com/luckycry/blackearstud/" + relative
        check(record["baselineSha256"] == baselines[host]["files"][baseline_relative], f"baseline lock: {key}")

    options = (ROOT / "overlays" / prefix / options_rel).read_text()
    store = (ROOT / "overlays" / prefix / store_rel).read_text()
    form = (ROOT / "overlays" / prefix / form_rel).read_text()
    screen = (ROOT / "overlays" / prefix / screen_rel).read_text()
    runtime = (ROOT / "overlays" / prefix / runtime_rel).read_text()
    module = (ROOT / "overlays" / prefix / module_rel).read_text()
    fake_group = options.split("val fakeKeys =", 1)[1].split("val booleanKeys", 1)[0]
    check("KEY_FAKE_SWIPE_MENU" in options and "KEY_FAKE_SWIPE_MENU" not in fake_group and
          "fakeSwipeMenu" not in options,
          f"stable key is independent of fake-like option model: {host}")
    check('"moments_fake_swipe_menu"' in options, f"stable setting key: {host}")
    check("MomentsOptions.KEY_FAKE_SWIPE_MENU" in store and
          "putBoolean(MomentsOptions.KEY_FAKE_SWIPE_MENU, preferences.getBoolean" in store,
          f"standalone boolean is allowlisted and returned in snapshots: {host}")
    check('"朋友圈左滑菜单"' in screen and '"左滑打开赞/评论菜单"' in screen and
          "state.momentsSwipeMenu" in screen and "Page.MOMENTS_SWIPE_MENU" in screen,
          f"dedicated Moments child page with immediate toggle: {host}")
    check('"左滑打开赞/评论菜单"' not in form and "fakeSwipeMenu" not in form and
          "朋友圈左滑菜单" in form, f"fake-like form excludes swipe toggle and reset preserves it: {host}")
    check('getDeclaredMethod("n"' in runtime and
          f'loadClass("com.tencent.mm.plugin.sns.ui.{adapter}")' in runtime and
          f'loadClass("com.tencent.mm.plugin.sns.ui.{vending}")' in runtime,
          f"bind method ABI: {host}")
    swipe_install = runtime.index("private fun installMoreMenuSwipe")
    swipe_end = runtime.index("private fun swipeMenuEnabled", swipe_install)
    swipe_body = runtime[swipe_install:swipe_end]
    check(runtime.index("installMoreMenuSwipe(loader, swipeHandles)") < runtime.index("native = Native(loader)") and
          'loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo")' in swipe_body and
          "native.info" not in swipe_body and "swipeInstalled.compareAndSet" in swipe_body,
          f"swipe hook installs independently before fake-like reflection: {host}")
    check(f'getDeclaredField("{holder}")' in runtime and 'getDeclaredField("h")' in runtime and
          'check(type == View::class.java)' in runtime and 'findField(holderClass, "isAd")' in runtime,
          f"versioned more button plus verified row root and ad exclusion: {host}")
    check('bool(SWIPE_MENU)' in runtime and "dx <= -threshold" in runtime and
          "clickTarget.get()?.performClick()" in runtime,
          f"enabled left-swipe routes through that row's native more-button callback: {host}")
    check("WeakHashMap<View, SwipeBinding>" in runtime and
          'type.getMethod("dispatchTouchEvent", MotionEvent::class.java)' in runtime and
          "binding.dispatchOwner === owner" in runtime and "installSwipeDispatch(root, handles)" in runtime and
          "installSwipeDispatch(improveCommentViewClass!!, handles)" in runtime and
          "resolveSwipeTarget" in runtime and "comment_fallback" in runtime and
          "view.setOnTouchListener(MoreMenuSwipeListener" not in runtime,
          f"gesture is bound to row and nested comment dispatch paths: {host}")
    check("MotionEvent.ACTION_CANCEL" in runtime and "view.cancelLongPress()" in runtime and
          "gesture.takeChildCancel()" in runtime and
          "swipe_menu_listener_bound" in runtime and "swipe_menu_triggered" in runtime,
          f"gesture cancellation, binding and trigger diagnostics: {host}")
    check(runtime.index("swipeBindings.remove(root)") < runtime.index("if (isAd.getBoolean(holder)"),
          f"recycled rows are cleared before ad exclusion: {host}")
    check("density * 24f" in runtime and "requestDisallowInterceptTouchEvent(true)" in runtime and
          "releaseParent(view)" in runtime and "density * 40f" not in runtime,
          f"early parent interception control and smaller left-swipe threshold: {host}")
    check("ModuleRuntimeLogs" in runtime and "recordModuleEvent" in module and
          "最多 240 条" in screen and "复制日志" in screen and "导出 / 分享日志" in screen,
          f"redacted process-local module log viewer and export actions: {host}")
    for forbidden in (".sendLike(", ".likeSns(", "doScene(", "ContentValues"):
        check(forbidden not in runtime, f"no real-like/storage mutation: {host} {forbidden}")

print(f"PASS {checks} Moments swipe-menu overlay contracts (static only)")
