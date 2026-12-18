#!/usr/bin/env python3
"""Payment settings scroll/navigation source-contract checks.
Does not execute Android Views, layout, gestures, WeChat or device UI; no pixel/render proof.
"""
from pathlib import Path
import hashlib

root = Path(__file__).resolve().parents[1]
s = (root / 'app/src/main/java/com/luckycry/blackearstud/ui/PaymentSettingsPanel.kt').read_text()
checks = 0

def check(ok, label):
    global checks
    assert ok, label
    checks += 1

def between(start, end):
    a = s.index(start)
    return s[a:s.index(end, a)]

nav = between('        private fun navigate(', '        private fun title(')
render = between('        private fun render(', '        private fun addFieldRow(')
restore = render[render.index('            fun restorePosition()'):]
check('private val pageScrollPositions = mutableMapOf<String?, Int>()' in s,
      'home null key and individual child pages keep separate remembered offsets')
check('private var pendingScrollPosition: Int? = null' in s,
      'pending destination position is retained until layout restoration succeeds')
check('if (busy || !live()) return' in nav and 'if (page == selectedPage) return' in nav,
      'saving/stale page/same-page navigation does not change the current viewport')
check('pageScrollPositions[selectedPage] = pendingScrollPosition ?: scroll.scrollY' in nav,
      'outgoing page remembers intended offset instead of old visible bounds while restore is pending')
check(nav.index('pageScrollPositions[selectedPage]') < nav.index('selectedPage = page'),
      'source page is saved before selecting destination')
check('render(restoreScroll = pageScrollPositions[page] ?: 0)' in nav,
      'first child starts at zero; revisiting any page restores its remembered position')
check('render(resetScroll = true)' not in s and 'resetScroll:' not in s,
      'return navigation no longer unconditionally resets home to zero')
check('restoreScroll ?: pendingScrollPosition ?: scroll.scrollY' in render,
      'same-page save/rerender preserves the active or pending scroll position')
check('val renderedPage = selectedPage' in render and 'val generation = ++renderGeneration' in render,
      'each layout restore captures a destination and render generation')
check('generation != renderGeneration || selectedPage != renderedPage' in restore,
      'old queued restore cannot scroll a later destination')
check('pendingScrollPosition == null' in restore,
      'duplicate layout/post callbacks do not restore twice after the user starts scrolling')
check('content.isLayoutRequested || scroll.isLayoutRequested' in restore,
      'viewport is not restored against pre-layout bounds')
check('OnGlobalLayoutListener' in restore and 'scroll.post { restorePosition() }' in restore,
      'restoration retries after layout without a dependency on AndroidX')
check(restore.index('scroll.scrollTo(0, previousScroll)') < restore.index('pendingScrollPosition = null'),
      'pending offset is cleared only after the scroll operation')
check('pageScrollPositions[renderedPage] = scroll.scrollY' in restore,
      'post-layout clamped actual offset becomes the next remembered position')
check('removeOnGlobalLayoutListener(it)' in restore,
      'successful restore detaches its one-shot layout observer')
check('if (selectedPage == null) dialog.dismiss() else navigate(null)' in s,
      'back from statistics/help continues to target the remembered home')
for start, end, expected in [
    ('        private fun commit(', '        private fun array(',
     '779bbd87703a27155148ac6cf1eeb9cfb88835b20f8ca474e86fd39683903dbf'),
    ('        private fun value(', '        private fun string(',
     'aaa700d3f9916b4dcba050d5982690492bc149d697b014221a7b9bd9036dc2a7'),
]:
    check(hashlib.sha256(between(start, end).encode()).hexdigest() == expected,
          start.strip() + ' remains byte-identical to the pre-scroll-fix confirmed-save code')
print(f'PASS {checks} payment scroll/navigation source-contract checks; NOT Android layout, gesture, screenshot or device verification')
