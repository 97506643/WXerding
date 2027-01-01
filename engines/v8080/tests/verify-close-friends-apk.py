#!/usr/bin/env python3
"""Verify declarations and per-class constants, not DEX-wide string coincidences."""
import argparse
from pathlib import Path
import runpy
from zipfile import ZipFile

root = Path(__file__).resolve().parents[3]
Dex = runpy.run_path(str(root / 'engines/v8081/tests/verify-host81-target-apk.py'))['Dex']
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('apk', type=Path)
path = parser.parse_args().apk.expanduser()
if path.is_symlink() or not path.is_file():
    raise RuntimeError('APK must be a regular, non-symlink file')
with ZipFile(path) as apk:
    if apk.namelist().count('classes.dex') != 1:
        raise RuntimeError('Expected one primary DEX')
    dex = Dex(apk.read('classes.dex'))


def strings(owner, fields):
    """Map a class's encoded static string values to their actual field names."""
    rows = [dex.co + 32*i for i in range(dex.nc) if dex.types[dex.u(dex.co + 32*i)] == owner]
    if len(rows) != 1 or not (offset := dex.u(rows[0] + 28)):
        raise RuntimeError('Expected one definition with encoded constants: ' + owner)
    count, pos = dex.uleb(offset)
    static = [f for f in fields if f['access'] & 8]
    if count > len(static):
        raise RuntimeError('Invalid static field count: ' + owner)
    result = {}
    for field in static[:count]:
        header = dex.d[pos]
        pos += 1
        kind, width = header & 31, 1 + (header >> 5)
        if kind in (0x1e, 0x1f):  # null / boolean have no payload
            continue
        if kind in (0x1c, 0x1d):
            raise RuntimeError('Unexpected compound static initializer: ' + owner)
        if kind == 0x17:
            result[field['name']] = dex.strings[int.from_bytes(dex.d[pos:pos+width], 'little')]
        pos += width
    return result


for engine, contact, base, getter in [('v8080', 'z3', 'lm.f2', 'a1'), ('v8081', 'a4', 'tm.f2', 'Y0')]:
    prefix = f'Lcom/luckycry/blackearstud/{engine}/'
    required = {
        'xposed/CloseFriendRuntime': {'installAtSomeone', 'interceptAtSomeone', 'filterAtSomeone', 'rewriteRawQuery', 'rewriteSearch', 'rewriteTopConversations'},
        'xposed/CloseFriendPolicy': {'ids', 'options', 'command', 'showHistory', 'quickReveal', 'checkProfile'},
        'xposed/CloseFriendLists': {'install', 'installRecent', 'installRecycler'}, 'xposed/CloseFriendAlerts': {'install', 'callActivity', 'messages'},
        'xposed/CloseFriendPosts': {'install'}, 'xposed/CloseFriendPosts$Companion': {'isHidden', 'clearHidden'},
        'xposed/CloseFriendInteractions': {'install'},
        'xposed/CloseFriendGestures': {'install'}, 'ui/CloseFriendGate': {'verify', 'configure'},
        'config/CloseFriendOptions$Controls': {'valid', 'encode'},
        'config/CloseFriendOptions': {'remainingMs', 'tempRevealKey'},
        'xposed/CloseFriendShake': {'install', 'endReveal', 'onActivityPaused', 'onActivityResumed'},
        'xposed/ShakePeaks': {'accept'}, 'xposed/MomentsContactPicker': {'show'},
        'ui/HostSettingsScreen': {'show'}, 'ui/HostSettingsScreen$State': {'getCloseFriendHideAtSomeone', 'getCloseFriendShakeToHide'},
    }
    constants = {
        'config/CloseFriendOptions': {'KEY_HIDE_AT_SOMEONE': 'close_friend_hide_at_someone', 'KEY_SHAKE_TO_HIDE': 'close_friend_shake_to_hide'},
        'xposed/CloseFriendRuntime': {
            'AT_SOMEONE_LIST_CLASS': 'com.tencent.mm.ui.chatting.atsomeone.AtSomeoneLiveList',
            'AT_SOMEONE_LIST_METHOD': 'h', 'AT_SOMEONE_ITEM_CLASS': 'com.tencent.mm.ui.chatting.atsomeone.b',
            'AT_SOMEONE_CONTACT_FIELD': 'e', 'AT_SOMEONE_CONTACT_CLASS': 'com.tencent.mm.storage.' + contact,
            'AT_SOMEONE_USERNAME_OWNER': base, 'AT_SOMEONE_USERNAME_METHOD': getter,
        },
    }
    classes = dict(dex.selected({prefix + name + ';' for name in required}))
    for name, methods in required.items():
        owner = prefix + name + ';'
        if owner not in classes:
            raise RuntimeError('Missing generated class: ' + owner)
        missing = methods - {m['name'] for m in classes[owner]['methods']}
        if missing:
            raise RuntimeError(f'{owner}: missing declarations {missing}')
        if name in constants:
            actual = strings(owner, classes[owner]['fields'])
            for key, value in constants[name].items():
                if actual.get(key) != value:
                    raise RuntimeError(f'{owner}: incorrect constant {key}')
    print(f'PASS {engine}: {len(required)} classes, {sum(map(len,required.values()))} methods, '
          f'{sum(map(len,constants.values()))} class-specific constants; {contact} -> {base}.{getter}()')
