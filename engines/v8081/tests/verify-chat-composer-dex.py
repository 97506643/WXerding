#!/usr/bin/env python3
"""Pinned WeChat composer ABI/layout contracts; static inspection only, no phone/input actions."""
from pathlib import Path
import argparse, hashlib, re, subprocess

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--reverse', type=Path, required=True)
p.add_argument('--aapt2', type=Path, default=Path('/root/workspace/blackearstud-build-env/arm64-tools/aapt2'))
a = p.parse_args()
r = a.reverse.resolve()
apk = Path('/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk')
checks = 0

def check(value, label):
    global checks
    assert value, label
    checks += 1

def run(args):
    result = subprocess.run(list(map(str, args)), cwd=r, capture_output=True, text=True)
    if result.returncode:
        raise RuntimeError(f'exit={result.returncode}: {result.stderr[-1000:]}')
    return result.stdout

check(hashlib.sha256(apk.read_bytes()).hexdigest() ==
      '60d653e1ab015a9f7a186771fcde6f9dfaccb20ef0de7f38bc7a917d157d83db',
      'official fixed WeChat8.0.81/3240/ARM64 APK')
methods = {
    'get-input': (10, 'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->getToSendEt()Llz5/i;'),
    'get-voice': (10, 'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->getVoiceRcdBtn()Landroid/view/View;'),
    'inflate': (10, 'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->r1(Landroid/content/Context;Landroid/util/AttributeSet;)V'),
    'style': (10, 'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->N(Landroid/content/Context;Z)V'),
    'flex-outer': (10, 'Lcom/tencent/mm/ui/widget/cedit/api/MMFlexEditText;->p()Landroid/view/View;'),
    'flex-inner': (10, 'Lcom/tencent/mm/ui/widget/cedit/api/MMFlexEditText;->i()Landroid/view/View;'),
    'standard-outer': (6, 'Lcom/tencent/mm/ui/widget/MMEditText;->p()Landroid/view/View;'),
    'custom-outer': (6, 'Lcom/tencent/mm/ui/widget/cedit/api/MMCustomEditText;->p()Landroid/view/View;'),
}
texts = {}
for name, (file_id, descriptor) in methods.items():
    text = run([r/'dexsql', 'decode', '--input', apk, '--file-id', file_id, '--method', descriptor])
    check('descriptor="'+descriptor+'"' in text and text.count('.method ')==1 and '.end method' in text,
          'exact native method '+name)
    texts[name] = text
check('ChatFooter;->m:Llz5/i;' in texts['get-input'], 'actual wrapper getter returns native m')
check('ChatFooter;->p:Landroid/widget/Button;' in texts['get-voice'], 'voice getter returns central native Button')
for name in ('flex-outer', 'standard-outer', 'custom-outer'):
    check('return-object v0' in texts[name] and 'iget-object' not in texts[name], name+' exposes outer View itself')
check('MMFlexEditText;->h:Llz5/i;' in texts['flex-inner'] and 'MMFlexEditText;->i:Llz5/i;' in texts['flex-inner'],
      'inner getter can select a nested editable, so cannot identify the background surface')
for token in ('0x7f0e0339', '0x7f0a0f9b', '0x7f0a1c6b', '0x7f0a71e4', 'ChatFooter;->p:Landroid/widget/Button;', '->setOnTouchListener('):
    check(token in texts['inflate'], 'fixed native composer inflation '+token)
check('ChatFooter;->Q:Landroid/view/View;' in texts['style'] and '->setBackgroundResource(I)V' in texts['style'],
      'native style assigns background to the outer central text surface')
layout = run([a.aapt2, 'dump', 'xmltree', apk, '--file', 'r/p/t8.xml'])
# Parse hierarchy indentation, not raw proximity: each attribute belongs to one exact current node.
nodes=[]; stack=[]
for line in layout.splitlines():
    match=re.match(r'^(\s*)E: (.*?) \(line=', line)
    if match:
        indent=len(match[1])
        while stack and stack[-1]['indent']>=indent: stack.pop()
        node={'name':match[2], 'indent':indent, 'parent':stack[-1] if stack else None, 'attrs':[]}
        nodes.append(node); stack.append(node)
    elif stack and line.lstrip().startswith('A: '): stack[-1]['attrs'].append(line.strip())
def nodes_for_id(hexid):
    return [n for n in nodes if any(':id(' in x and x.endswith('=@'+hexid) for x in n['attrs'])]
def attr(node, name, value):
    return any(':'+name+'(' in x and x.endswith('='+value) for x in node['attrs'])
edit=nodes_for_id('0x7f0a0f9b')
check(len(edit)==1, 'one native send-wrapper ID in exact composer layout')
edit=edit[0]; surface=edit['parent']
check(edit['name']=='com.tencent.mm.ui.widget.cedit.api.MMFlexEditText', 'send wrapper is native MMFlexEditText')
check(attr(edit,'background','@null'), 'edit wrapper itself has no drawn background')
check(surface is not None and surface['name']=='LinearLayout' and attr(surface,'id','@0x7f0a1c6b'),
      'background-bearing surface is the exact immediate LinearLayout parent')
check(attr(surface,'background','@0x7f0817d6'), 'outer text surface draws the native input background')
voices=nodes_for_id('0x7f0a71e4')
check(len(voices)==1 and voices[0]['name']=='Button' and attr(voices[0],'background','@0x7f0817d6'),
      'hold-to-record central Button draws the same input background')
check(attr(voices[0],'text','@0x7f100c95'), 'hold-record label is the fixed native resource')
root=Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/luckycry/blackearstud/xposed/ChatQuickBarRuntime.kt').read_text()
for token in ('getDeclaredMethod("p")', 'getDeclaredMethod("getVoiceRcdBtn")', 'surface?.id==COMPOSER_SURFACE_ID',
              'voice?.id==VOICE_INPUT_ID', 'inputInside(footer,surface)', 'inputInside(footer,voice)',
              'input.outlineProvider=rounded;input.clipToOutline=true', 'input.outlineProvider===state.applied'):
    check(token in s, 'actual runtime exact visual contract '+token)
for token in ('setOnTouchListener', 'setInputType', 'setText(', 'getText(', 'setBackgroundResource', '.background='):
    check(token not in s, 'runtime does not alter native input behavior/content '+token)
check('ChatQuickConfirmation' not in s and 'awaitFocusThenDispatch' not in s, 'no duplicate module action confirmation')
stale=nodes_for_id('0x7f0a0f7d')
check(len(stale)==1 and stale[0]['name']=='com.tencent.mm.ui.widget.imageview.WeImageButton', 'old composer numeric ID is now plus button: stale binding must never be reused')
print(f'PASS {checks} pinned native composer ABI/layout/source contracts ({len(methods)} exact methods); static only')
print('NOT VERIFIED: actual Android clipping/rendering, OEM fonts, IME/recording/touch or ART; no phone or native input executed.')
