#!/usr/bin/env python3
"""Read-only pinned-APK entry-chain checks; no ART, UI, permissions, sends or calls.

Only exact methods are decoded. Requires --reverse containing dexsql, the existing
cache/cache.dxc2 and weixin8080android3220_arm64.apk. No audit-directory dependency.
"""
from pathlib import Path
import argparse
import hashlib
import re
import subprocess

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse', type=Path, required=True)
a = p.parse_args()
r = a.reverse.resolve()
apk = r / 'weixin8080android3220_arm64.apk'
checks = 0


def check(value, label):
    global checks
    assert value, label
    checks += 1


def run(args):
    result = subprocess.run(args, cwd=r, capture_output=True, text=True)
    if result.returncode:
        raise RuntimeError('dexsql exit=' + str(result.returncode) + ': ' + result.stderr[-1600:])
    return result.stdout


check(hashlib.sha256(apk.read_bytes()).hexdigest() ==
      '024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152',
      'pinned official WeChat 8.0.80/3220 ARM64 APK')
methods = {
    'listener': (6, 'Lcom/tencent/mm/pluginsdk/ui/chat/a;->onItemClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)V'),
    'location': (2, 'Lcom/tencent/mm/ui/chatting/s4;->n(II)V'),
    'favorite': (2, 'Lcom/tencent/mm/ui/chatting/s4;->k()V'),
    'contact': (2, 'Lcom/tencent/mm/ui/chatting/s4;->b()V'),
    'video': (2, 'Lcom/tencent/mm/ui/chatting/s4;->w(II)V'),
    'voice': (2, 'Lcom/tencent/mm/ui/chatting/s4;->p()V'),
    'group': (2, 'Lcom/tencent/mm/ui/chatting/s4;->j()V'),
    'video-end': (2, 'Lcom/tencent/mm/ui/chatting/h4;->I()V'),
    'voice-end': (2, 'Lcom/tencent/mm/ui/chatting/h4;->H()V'),
    'group-end': (2, 'Lcom/tencent/mm/ui/chatting/h4;->G()V'),
    'music': (2, 'Lqd0/h;->Ej(Landroid/content/Context;)V'),
    'music-launch': (14, 'Lqd0/f;->invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;'),
    'call-mode': (6, 'Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->D()V'),
    'capabilities': (6, 'Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->s()V'),
    'call-choices': (2, 'Lcom/tencent/mm/ui/chatting/t4;->onCreateMMMenu(Lak5/h4;)V'),
    'call-choice-click': (2, 'Lcom/tencent/mm/ui/chatting/u4;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V'),
}
sql = "SELECT file_id,descriptor FROM methods WHERE access_flags IS NOT NULL AND descriptor IN (" + ','.join("'" + d + "'" for _, d in methods.values()) + ')'
definitions = run([str(r / 'dexsql'), 'query-cache', '--cache-file', str(r / 'cache/cache.dxc2'), '--sql', sql])
rows = [[c.strip() for c in line.split('|')[1:-1]] for line in definitions.splitlines() if line.startswith('|')][1:]
texts = {}
for name, (file_id, descriptor) in methods.items():
    found = [row for row in rows if len(row) == 2 and row[1] == descriptor]
    check(found == [[str(file_id), descriptor]], 'unique defined native method ' + name)
    text = run([str(r / 'dexsql'), 'decode', '--input', str(apk), '--file-id', str(file_id), '--method', descriptor])
    check('descriptor="' + descriptor + '"' in text and text.count('.method ') == 1 and '.end method' in text,
          'bounded exact method decode ' + name)
    texts[name] = text

listener = texts['listener']
switch = re.search(r'packed-switch\s+v\d+,\s*:(\w+)', listener)
check(switch is not None, 'native listener switches on mapped semantic')
payload = re.search(r'^\s*:' + re.escape(switch.group(1)) + r'\s*\n\s*\.packed-switch\s+0x0\s*\n(.*?)\s*\.end packed-switch', listener, re.M | re.S)
check(payload is not None, 'the referenced switch payload starts at semantic zero')
labels = re.findall(r'^\s*:(\w+)\s*$', payload.group(1), re.M)
check(len(labels) == 26 and len(set(labels)) == 26, 'all 26 fixed semantics have distinct targets')
starts = {label: re.search(r'^\s{4}:' + re.escape(label) + r'\s*$', listener, re.M).start() for label in labels}


def case(semantic):
    start = starts[labels[semantic]]
    end = min([pos for pos in starts.values() if pos > start] + [payload.start()])
    return listener[start:end]


check('mul-int/2addr' in listener and 'add-int/2addr' in listener and
      'Lcom/tencent/mm/pluginsdk/ui/chat/m;->a(I)I' in listener,
      'native page position is mapped before semantic switch')
for semantic, method in [(2, 'w(II)V'), (3, 'j()V'), (4, 'p()V'), (6, 'n(II)V'), (12, 'k()V'), (16, 'b()V')]:
    check('Lcom/tencent/mm/pluginsdk/ui/chat/u;->' + method in case(semantic),
          'semantic ' + str(semantic) + ' selects exact original interface branch ' + method)
check('Lqd0/h;->Ej(Landroid/content/Context;)V' in case(22), 'music22 calls concrete native music page entry')
check('Lcom/tencent/mm/pluginsdk/model/app/v0;-><init>(Ljava/lang/String;)V' in case(22) and
      'Lcom/tencent/mm/pluginsdk/ui/chat/f5;->c()Ljava/lang/String;' in case(22) and
      'Lqd0/h;->e:Lnt3/f;' in case(22), 'music22 supplies a native chat-context model rather than a guessed string field')
for semantic in (2, 4, 6, 12, 16):
    check('Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->C:' in case(semantic) and
          'if-' in case(semantic), 'native capability/conditional preflight remains for ' + str(semantic))

location = texts['location']
for token in ['new-instance v7, Lcom/tencent/mm/ui/widget/dialog/k0;',
              'Lcom/tencent/mm/ui/chatting/component/aj;-><init>',
              'Lcom/tencent/mm/ui/chatting/component/bj;-><init>',
              'Lcom/tencent/mm/ui/widget/dialog/k0;->n:Lak5/p4;',
              'Lcom/tencent/mm/ui/widget/dialog/k0;->s:Lak5/u4;',
              'Lcom/tencent/mm/ui/widget/dialog/k0;->w()V']:
    check(token in location, 'location6 original native menu route ' + token)
check(location.index('->n:Lak5/p4;') < location.index('->w()V') and
      location.index('->s:Lak5/u4;') < location.index('->w()V'), 'location menu creator/callback installed before showing')
favorite = texts['favorite']
for token in ['chat_attachment_item_favorite', 'fav.ui.FavSelectUI', 'key_to_user', 'key_fav_item_id',
              'Lbe2/a3;->O0(Landroid/content/Context;Ljava/lang/String;Landroid/content/Intent;Landroid/os/Bundle;)V']:
    check(token in favorite, 'favorite12 selection-page route ' + token)
contact = texts['contact']
check('Lcom/tencent/mm/ui/mvvm/MvvmContactListUI;' in contact, 'contact16 intent identifies native contact list Activity')
check('received_card_name' in contact and 'Lwk5/d;->x()Ljava/lang/String;' in contact,
      'contact16 retains native chat context for later card selection')
for entry, terminal in [('video', 'I'), ('voice', 'H'), ('group', 'G')]:
    check('Lcom/tencent/mm/ui/chatting/h4;->' + terminal + '()V' in texts[entry], 'original ' + entry + ' continuation')
for entry in ('video-end', 'voice-end', 'group-end'):
    check('android.permission.RECORD_AUDIO' in texts[entry] and 'Lyb5/u;->a(' in texts[entry], entry + ' retains native permission preflight')
for entry in ('video-end', 'voice-end'):
    check('Lcom/tencent/mm/autogen/events/VoipEvent;-><init>()V' in texts[entry], entry + ' may initiate a real call')
check('android.permission.CAMERA' in texts['video-end'], 'video native camera preflight retained')
check('MultiTalkSelectContactUI' in texts['group-end'] and 'Lzy5/p;->q8(' in texts['group-end'],
      'group voice includes selection and existing-conference branch; never assume preview-only')
check('Lqd0/f;-><init>(Landroid/content/Context;Lkotlin/coroutines/Continuation;)V' in texts['music'],
      'music22 native coroutine owns page launch')
launch = texts['music-launch']
check('"music_chat"' in launch and '"/"' in launch and 'Lem0/l1;->p(' in launch, 'music coroutine constructs music_chat root route')
check('Lem0/l1;->v(' in launch and 'Lcom/tencent/mm/flutter/ui/FlutterPageStyle;' in launch, 'music coroutine requests the native Flutter page')
mode=texts['call-mode'];caps=texts['capabilities'];video=texts['video'];choices=texts['call-choices'];choice_click=texts['call-choice-click']
check('Lrp/e;->i()I' in mode and 'Lcom/tencent/mm/pluginsdk/ui/chat/a0;->m:' in mode and 'const/4 v1, 0x2' in mode,
      'native mode2 controls independent voice display bit m')
check(re.search(r'->m:Lcom/tencent/mm/pluginsdk/ui/chat/z;.*?->l:Lcom/tencent/mm/pluginsdk/ui/chat/z;.*?const/4 v6, 0x4.*?aput-boolean v3, v0, v6',caps,re.S),
      'native voice4 hidden when display bit m is false despite voice l remaining allowed')
check('EnableVoiceVoipFromPlugin' in video and 'Lrp/j;->c(Ljava/lang/String;I)I' in video and 'Lrp/e;->i()I' in video,
      'existing entry2 gates combined choice using exact native config')
check(video.index('EnableVoiceVoipFromPlugin')<video.index('Lcom/tencent/mm/ui/chatting/t4;-><init>')<video.index('->w()V'),
      'combined choice built and shown only after native config preflight')
check('Lcom/tencent/mm/ui/chatting/u4;-><init>' in video and 'Lcom/tencent/mm/ui/widget/dialog/k0;->s:Lak5/u4;' in video,
      'native combined menu keeps its original choice callback')
check('0x7f10044a' in choices and 'const/4 v7, 0x1' in choices and 'Lak5/h4;->b(III)Landroid/view/MenuItem;' in choices,
      'native combined menu contains explicit user-selectable voice item1')
check('0x7f100448' in choices and 'const/4 v2, 0x2' in choices, 'combined menu also has video2 so module must never auto-select')
check('Lcom/tencent/mm/ui/chatting/h4;->L()V' in choice_click and 'Lcom/tencent/mm/ui/chatting/h4;->M()V' in choice_click,
      'voice and video choices have distinct native continuations')
check('getItemId()I' in choice_click and 'voip_chat_actionsheet_voice' in choice_click, 'native user choice is routed by original menu item ID')
print(f'PASS {checks} pinned-APK chat entry-chain assertions ({len(methods)} exact methods); static evidence only')
print('NOT VERIFIED: actual ART hooks, Android permission/UI appearance, media selection, music service/Flutter behavior, sends, calls or conference joining.')
