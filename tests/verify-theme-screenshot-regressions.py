#!/usr/bin/env python3
"""Static regression contracts for the v8080/v8081 screenshot fixes.

This verifies source wiring only; it is not a WeChat, LSPosed or device-render test.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def require(host: str, source: str, fragments: tuple[str, ...], area: str) -> None:
    missing = [fragment for fragment in fragments if fragment not in source]
    if missing:
        raise SystemExit(f'{host}: {area} regression contract missing: {missing}')


for host in ('v8080', 'v8081'):
    base = ROOT / 'overlays' / host / 'app/src/main/java/com/luckycry/blackearstud/xposed'
    resources = (base / 'WechatThemeResourceRuntime.kt').read_text()
    background = (base / 'WechatThemeBackgroundRuntime.kt').read_text()
    chat = (base / 'WechatThemeChatRuntime.kt').read_text()

    require(host, resources, (
        'avatarBitmap(current, entry, view)',
        'avatarBitmap(snapshot, name, view)',
        'resourcesDark[resourceName] ?: snapshot.resourcesLight[resourceName]',
        'snapshot.resourcesLight[resourceName] ?: snapshot.resourcesDark[resourceName]',
        'failed("avatar_hook_lookup", it)',
    ), 'contact-avatar snapshot key / ABI')

    require(host, background, (
        'applyInsetChrome(window, validTop, current.revision, night, topSurface)',
        'activityFor(view)',
        'applyInsetChrome(window, top, current.revision, night, view)',
        'ensureActivityCallbacks(activity)',
        'override fun onActivityPaused(a: Activity)',
        'restoreWindow(a.window)',
        'activeActivities[activity] == true',
        'FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS',
        'setSystemBarsAppearance(appliedAppearance, appearanceMask)',
        'findResourceView(window.decorView, "og9")',
        'signal("status_inset_og9_missing")',
        'signal("status_inset_og9_found")',
        'signal("status_window_applied")',
        'addOnWindowFocusChangeListener',
    ), 'status-bar/inset rendering and lifecycle')

    require(host, chat, (
        'val taggedIdentity = if (tag != null && native.tag.isInstance(tag)) currentIdentity(view) else null',
        'schedulePendingApply(view, binding)',
        'rows[live] !== binding',
        'identity(message) != binding.identity || account() != binding.identity.account',
        'private class ThemedBubbleDrawable(',
        'val originalForRestore: Drawable?',
        'view.background = binding.originalBackground.get() ?: fallback ?: binding.originalBackgroundState?.newDrawable(view.resources)',
        'signal("bubble_assigned_$side")',
    ), 'ordinary-text bubble lifecycle and restoration')

print('PASS dual-version screenshot regression source contracts; not device rendering validation')
