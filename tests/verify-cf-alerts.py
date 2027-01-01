#!/usr/bin/env python3
"""Test alert overlays and optional, version-pinned host DEX references (no ART execution)."""
import argparse
from pathlib import Path
import runpy
import struct

ROOT = Path(__file__).resolve().parents[1]
Dex = runpy.run_path(str(ROOT / 'engines/v8081/tests/verify-host81-target-apk.py'))['Dex']
MM = 'Lcom/tencent/mm/'
S = 'Ljava/lang/String;'
I = 'Landroid/content/Intent;'
V = 'Landroid/view/View;'
T = 'Landroid/widget/TextView;'


def methods(d, owners):
    """Read code offsets for the selected methods only, never loading the app."""
    for i in range(d.nc):
        c, _, _, _, _, _, p, _ = struct.unpack_from('<8I', d.d, d.co + 32*i)
        if not p or d.types[c] not in owners:
            continue
        counts = []
        for _ in range(4):
            v, p = d.uleb(p)
            counts.append(v)
        for _ in range(2 * sum(counts[:2])):
            _, p = d.uleb(p)
        for count in counts[2:]:
            idx = 0
            for _ in range(count):
                v, p = d.uleb(p)
                idx += v
                _, p = d.uleb(p)
                off, p = d.uleb(p)
                if off:
                    yield d.methods[idx], off


def refs(d, off):
    """Extract selected method/field/const-string references preceding DEX payloads."""
    start = off + 16
    i = 0
    while i < d.u(off + 12):
        p = start + 2*i
        op = d.d[p]
        if op == 0 and d.d[p+1] in (1, 2, 3):
            break
        if op in (26, 27):
            yield d.strings[d.h(p+2) if op == 26 else d.u(p+2)]
        elif 0x52 <= op <= 0x6d:
            yield d.fields[d.h(p+2)]
        elif 0x6e <= op <= 0x72 or 0x74 <= op <= 0x78:
            yield d.methods[d.h(p+2)]
        if op == 0x18:
            i += 5
        elif op in (0xfa, 0xfb):
            i += 4
        elif op in (3, 6, 9, 0x14, 0x17, 0x1b, 0x24, 0x25, 0x26, 0x2a, 0x2b, 0x2c, 0xfc, 0xfd) or 0x6e <= op <= 0x78:
            i += 3
        elif (op in (2, 5, 8, 0x13, 0x15, 0x16, 0x19, 0x1a, 0x1c, 0x1f, 0x20, 0x22, 0x23, 0x29, 0xfe, 0xff)
              or 0x2d <= op <= 0x3d or 0x44 <= op <= 0x6d or 0x90 <= op <= 0xaf or 0xd0 <= op <= 0xe2):
            i += 2
        else:
            i += 1


def verify_host(v, folder):
    core, rows, screen = ((15, 11, 15), (13, 10, 14))[v]
    notification = MM + 'booter/notification/'
    storage = MM + 'storage/'
    call = MM + 'plugin/voip/'
    msg = storage + ('f9;', 'i9;')[v]
    conv = storage + ('l4;', 'm4;')[v]
    base = ('Llm/', 'Ltm/')[v]
    adapter = ('Lcp5/', 'Lzt5/')[v]
    title = MM + 'ui/HomeUI;'
    activity = call + 'ui/VideoActivity;'
    legacy = MM + 'ui/conversation/'
    predicate = notification + 'm0;', ('b', 'a')[v], '(' + S + msg + 'IZ)Z'
    name = base + 'd8;', ('O0', 'N0')[v], '()' + S
    username = base + 'j2;', ('h1', 'e1')[v], '()' + S
    count = base + 'j2;', ('a1', 'Y0')[v], '()I'
    checks = {}

    def add(n, method, *required):
        checks.setdefault(n, {})[method] = set(required)

    add((15, 10)[v], predicate, 'preNullTalker', 'preReadyNotified')
    add(core, (notification + 'x;', 'a', '(' + msg + ')V'), predicate, name,
        (base + 'd8;', ('A0', 'C0')[v], '()I'), (base + 'd8;', 'G0', '()J'))
    add(core, (notification + 'x;', 'c', '(Ljava/util/List;)V'), predicate, name)
    add((15, 10)[v], (title, ('z', 'A')[v], '(Z)V'), (title, 'e', T),
        (title, 't', MM + 'ui/MainTabUI;'), (MM + 'ui/MainTabUI;', 'e', 'I'), '(', ')')
    add(rows, (adapter + 'j0;', 'a', '(I' + adapter + 's;' + adapter + 'a0;' + conv + ')V'),
        username, count, (adapter + 's;', ('g', 'h')[v], T), (adapter + 's;', ('l', 'm')[v], V), 'handleShowTipCnt')
    add(rows, (legacy + 't2;', 'getView', '(I' + V + 'Landroid/view/ViewGroup;)' + V),
        username, count, (legacy + 's2;', ('h', 'i')[v], T), (legacy + 's2;', ('m', 'n')[v], V))
    add(rows, (storage + ('m4;', 'n4;')[v], ('b0', 'e0')[v], '(' + S + ')Z'), 'updateUnreadByTalker %s', 'unReadCount')
    add(15, (call + 'widget/k;', 'f', '(' + I + S*3 + 'Z)V'), (notification + 'x;', 'n', '(ILandroid/app/Notification;Z)V'))
    add(15, (call + 'widget/k$$d;', 'invoke', '(Ljava/lang/Object;)Ljava/lang/Object;'),
        'Voip_User', 'Voip_Outcall', 'Voip_VideoCall', 'Voip_Is_Talking')
    for name, proto in [('onCreate', '(Landroid/os/Bundle;)V'), ('onNewIntent', '(' + I + ')V'), ('onResume', '()V')]:
        add(screen, (activity, name, proto))
    for n, expected in checks.items():
        d = Dex((folder / f'classes{n}.dex').read_bytes())
        for method, off in methods(d, {k[0] for k in expected}):
            if method in expected:
                missing = expected.pop(method) - set(refs(d, off))
                assert not missing, (method, missing)
        assert not expected, (n, expected)
        del d
    print(f'8.0.8{v}: all 12 targeted method declarations and reference sets matched')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dex80', type=Path)
    parser.add_argument('--dex81', type=Path)
    args = parser.parse_args()
    overlays = []
    for v, dex in enumerate((args.dex80, args.dex81)):
        src = (ROOT / f'overlays/v808{v}/app/src/main/java/com/luckycry/blackearstud/xposed/CloseFriendAlerts.kt').read_text()
        marker = 'private val version81 = ' + ('false', 'true')[v]
        assert src.count(marker) == 1
        overlays.append(src.replace(marker, ''))
        assert src.count('if (original != true) false else') == 1
        assert src.index('val original = chain.proceed() as? Boolean') < src.index('if (original != true) false else')
        assert src.index('if (original != true) false else') < src.index('received(tag, user, token, options.vibrate)')
        for required in ('user !in policy.ids()', 'username.invoke(message) != user', 'sender.invoke(message) != 0',
                         'options.notifications', 'options.vibrate', 'options.badges', 'options.bold', 'policy.options().calls',
                         'longArrayOf(0, 40)', 'longArrayOf(0, 200)', 'longArrayOf(0, 250, 120, 250)',
                         'longArrayOf(0, 120, 80, 120, 80, 120)', 'getBooleanExtra("Voip_Outcall", true)',
                         'getStringExtra("Voip_User")', 'policy.onRefresh', 'showAgain(activity)'):
            assert required in src, required
        for forbidden in ('NotificationManager', 'cancelAll(', 'startForeground(', 'finish(', 'ContentValues', 'rawQuery(', 'Log.', 'getContent('):
            assert forbidden not in src, forbidden
        if dex:
            verify_host(v, dex)
    assert overlays[0] == overlays[1]
    print('Overlay consistency and source safeguards passed; no device runtime test')


if __name__ == '__main__':
    main()
