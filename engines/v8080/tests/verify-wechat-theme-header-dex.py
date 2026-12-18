#!/usr/bin/env python3
"""Pinned official-APK evidence for narrowly scoped Me/contact header backgrounds.

Does not run WeChat, inspect user data, or prove Android rendering. Only DEX
metadata/bytecode and actual compiled XML resources are inspected read-only.
"""
from pathlib import Path
import argparse
import hashlib
import re
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--reverse', type=Path, required=True)
parser.add_argument('--evidence-dir', type=Path)
a = parser.parse_args()
reverse = a.reverse.resolve()
apk = reverse / 'weixin8080android3220_arm64.apk'
dexsql = reverse / 'dexsql'
cache = reverse / 'cache/cache.dxc2'
aapt = Path('/root/workspace/blackearstud-build-env/arm64-tools/aapt2')
checks = 0
evidence = a.evidence_dir.resolve() if a.evidence_dir else None
if evidence:
    assert evidence.parent == Path('/tmp') and evidence.name.startswith('blackearstud-063-')
    evidence.mkdir(exist_ok=True)


def check(condition, label):
    global checks
    assert condition, label
    checks += 1


def save(name, text):
    if evidence:
        path = evidence / name
        if path.exists():
            assert path.read_text() == text, 'immutable evidence differs: ' + name
        else:
            path.write_text(text)


def run(command):
    result = subprocess.run(command, capture_output=True, text=True)
    if result.returncode:
        raise RuntimeError('static command exit=' + str(result.returncode) + ': ' + result.stderr[-600:])
    return result.stdout


def query(sql):
    return run([str(dexsql), 'query-cache', '--cache-file', str(cache), '--sql', sql])


def rows(text):
    return [[c.strip() for c in line.split('|')[1:-1]] for line in text.splitlines() if line.startswith('|')][1:]


def decode(label, fid, desc, public=True):
    definition = query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='" + desc + "'")
    found = rows(definition)
    check(len(found) == 1 and found[0][0] == str(fid) and found[0][1] == desc, 'unique real definition: ' + label)
    if public:
        check(int(found[0][2]) & 1 != 0, 'public own native method: ' + label)
    text = run([str(dexsql), 'decode', '--input', str(apk), '--file-id', str(fid), '--method', desc])
    check('# file_id=' + str(fid) + ' ' in text and 'descriptor="' + desc + '"' in text, 'exact DEX decode: ' + label)
    save(label + '.definition.txt', definition)
    save(label + '.smali', text)
    return text


def xml(label, member):
    text = run([str(aapt), 'dump', 'xmltree', str(apk), '--file', member])
    save(label + '.xml.txt', text)
    result = []
    stack = []
    for line in text.splitlines():
        indentation = len(line) - len(line.lstrip())
        match = re.search(r'E: ([^ (]+)', line)
        if match:
            while stack and stack[-1]['indent'] >= indentation:
                stack.pop()
            node = {'tag': match[1], 'indent': indentation, 'parent': stack[-1] if stack else None, 'attrs': []}
            result.append(node)
            stack.append(node)
        elif stack and 'A: ' in line:
            stack[-1]['attrs'].append(line.strip())
    check(bool(result), 'actual APK XML parsed: ' + member)
    return result


def attr(node, name, value=None):
    found = [line for line in node['attrs'] if ':' + name + '(' in line]
    return bool(found) if value is None else any('=' + value in line for line in found)


def node_id(nodes, identifier):
    matches = [node for node in nodes if attr(node, 'id', '@' + identifier)]
    check(len(matches) == 1, 'unique XML identity: ' + identifier)
    return matches[0]


def ancestor_with_id(node, identifier):
    parent = node['parent']
    return parent is not None and attr(parent, 'id', '@' + identifier)


h = hashlib.sha256()
with apk.open('rb') as f:
    for block in iter(lambda: f.read(1024 * 1024), b''):
        h.update(block)
check(h.hexdigest() == '024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152', 'pinned official ARM64 8.0.80/3220')

# Stable UI XML binds one exact preference key to the account-only header layout.
me_resource = decode('me-preference-resource', 17, 'Lcom/tencent/mm/ui/MoreTabUI;->v0()I')
check('0x7f15005a' in me_resource, 'MoreTab preference XML resource ID')
preferences = xml('me-preferences', 'r/b/b5.xml')
account_entries = [n for n in preferences if n['tag'] == 'com.tencent.mm.pluginsdk.ui.preference.AccountInfoPreference']
check(len(account_entries) == 1, 'one native AccountInfoPreference in Me XML')
entry = account_entries[0]
check(attr(entry, 'key', '"more_tab_setting_personal_info"'), 'exact native personal_info key, never an invented stub key')
check(attr(entry, 'layout', '@0x7f0e162c'), 'personal preference selects account layout 162c')
find = decode('adapter-find-preference', 17, 'Lcom/tencent/mm/ui/base/preference/g0;->h(Ljava/lang/String;)Lcom/tencent/mm/ui/base/preference/Preference;')
check('Ljava/util/HashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;' in find and 'Preference;' in find, 'adapter h resolves fixed key to actual preference')
q = decode('preference-q', 17, 'Lcom/tencent/mm/ui/base/preference/Preference;->q(Landroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;')
y = decode('preference-y', 17, 'Lcom/tencent/mm/ui/base/preference/Preference;->y(Landroid/view/ViewGroup;)Landroid/view/View;')
check('Preference;->y(Landroid/view/ViewGroup;)Landroid/view/View;' in q and 'Preference;->x(Landroid/view/View;)V' in q,
      'native q inflates if necessary then binds actual returned root')
check('Preference;->F:I' in y and '->inflate(ILandroid/view/ViewGroup;Z)Landroid/view/View;' in y, 'native preference y inflates configured layout F')
account = decode('account-bind', 17, 'Lcom/tencent/mm/pluginsdk/ui/preference/AccountInfoPreference;->x(Landroid/view/View;)V')
state = decode('account-state', 17, 'Lcom/tencent/mm/pluginsdk/ui/preference/AccountInfoPreference;->W(ZZZ)V')
check('invoke-super' in account and 'AccountInfoPreference;->Q:Landroid/view/View;' in account, 'account x records exactly its bound native root Q')
for identifier, field in [('0x7f0a3794', 'M'), ('0x7f0a3796', 'N')]:
    check(identifier in account and 'AccountInfoPreference;->' + field + ':Landroid/view/View;' in account, 'exact decorative field identity ' + field)
check('AccountInfoPreference;->N:Landroid/view/View;' in state and 'AccountInfoPreference;->M:Landroid/view/View;' in state and '->setVisibility(I)V' in state,
      'story state updates only native decorative visibility')
check(not any(marker in state for marker in ('->setImage', '->setBackground', '->setImageBitmap')), 'native W does not paint user image content into those backgrounds')
account_layout = xml('account-layout', 'r/p/c2h.xml')
check(account_layout[0]['tag'] == 'RelativeLayout' and attr(account_layout[0], 'background', '@0x7f080f20') and not attr(account_layout[0], 'id'),
      'account root is NO_ID RelativeLayout with native panel fill')
for identifier, background in [('0x7f0a3794', '@0x7f06000c'), ('0x7f0a3796', '@0x7f081748')]:
    node = node_id(account_layout, identifier)
    check(node['tag'] == 'ImageView' and node['parent'] is account_layout[0], 'decoration is exact direct ImageView role ' + identifier)
    check(attr(node, 'background', background) and not attr(node, 'src') and not attr(node, 'srcCompat'), 'background-only decoration has no src ' + identifier)
    check(attr(node, 'layout_width', '-1'), 'decoration spans account panel width ' + identifier)
check(attr(node_id(account_layout, '0x7f0a3794'), 'visibility', '2'), 'second story cover starts GONE and native state may show it')
check(node_id(account_layout, '0x7f0a06fc')['tag'] == 'ImageView' and attr(node_id(account_layout, '0x7f0a06fc'), 'src'), 'avatar is separate image with actual src and must not be changed')
check(node_id(account_layout, '0x7f0a4d26')['tag'].endswith('NoMeasuredTextView'), 'account display-name content is independent and must remain native')
check(node_id(account_layout, '0x7f0a37a2')['tag'] == 'LinearLayout' and not attr(node_id(account_layout, '0x7f0a37a2'), 'background'), 'main account content container does not have the newly found fill')
shape = xml('account-decorative-shape', 'r/z/b8k.xml')
check(shape[0]['tag'] == 'shape' and attr(shape[0], 'shape', '0'), '1748 is native rectangular GradientDrawable shape, not bitmap')
check(any(n['tag'] == 'solid' and attr(n, 'color', '@0x7f06000c') for n in shape), 'decorative shape has only fixed solid background color')
check(not any(n['tag'] in ('bitmap', 'gradient', 'item') for n in shape), 'do not generalize to gradient user art or layered content')
check(any(n['tag'] == 'corners' and attr(n, 'topLeftRadius') and attr(n, 'topRightRadius') for n in shape), 'shape only adds fixed top rounded corners')

# Own fields are resolved on exact classes, not assumed to be on Preference base.
field_def = query("SELECT file_id,class_descriptor,field_name,field_descriptor,access_flags FROM class_fields WHERE (class_descriptor='Lcom/tencent/mm/pluginsdk/ui/preference/AccountInfoPreference;' AND field_name IN ('M','N','Q')) OR (class_descriptor='Lcom/tencent/mm/ui/contact/g0;' AND field_name IN ('e','f')) OR (class_descriptor='Lcom/tencent/mm/ui/contact/d4;' AND field_name IN ('e','f')) OR (class_descriptor='Lcom/tencent/mm/ui/contact/BizContactEntranceView;' AND field_name IN ('e','f','h'))")
save('header-own-fields.txt', field_def)
actual_fields = {(line[1], line[2]): (int(line[0]), line[3], int(line[4])) for line in rows(field_def)}
for klass, fid, fields in [('Lcom/tencent/mm/pluginsdk/ui/preference/AccountInfoPreference;', 17, [('M','Landroid/view/View;'),('N','Landroid/view/View;'),('Q','Landroid/view/View;')]),
                           ('Lcom/tencent/mm/ui/contact/g0;', 12, [('e','Landroid/view/View;'),('f','Landroid/view/View;')]),
                           ('Lcom/tencent/mm/ui/contact/d4;', 2, [('e','Landroid/view/View;'),('f','Landroid/view/View;')]),
                           ('Lcom/tencent/mm/ui/contact/BizContactEntranceView;', 14, [('e','Landroid/view/View;'),('f','Landroid/view/View;'),('h','Landroid/widget/LinearLayout;')])]:
    for name, typ in fields:
        check(actual_fields[(klass,name)] == (fid, klass + '->' + name + ':' + typ, 1), 'exact public own field ABI ' + klass + name)

# Repeated ordinary entrance headers are real custom View instances, not generic ID hits.
g0 = decode('ordinary-entrance-constructor', 12, 'Lcom/tencent/mm/ui/contact/g0;-><init>(Landroid/content/Context;Lcom/tencent/mm/ui/contact/f0;)V')
check('0x7f0e00d4' in g0 and '0x7f0a163a' in g0 and '0x7f0a027a' in g0, 'g0 constructor selects native entrance layout and exact containers')
g0_nodes = xml('ordinary-entrance-layout', 'r/p/dd.xml')
for identifier in ('0x7f0a163a','0x7f0a027a'):
    check(node_id(g0_nodes, identifier)['tag'] == 'LinearLayout', 'ordinary entrance container is not merely field View: ' + identifier)
label = node_id(g0_nodes, '0x7f0a027c')
panel = label['parent']
check(label['tag'] == 'TextView' and panel['tag'] == 'LinearLayout' and not attr(panel, 'id') and attr(panel, 'background', '?0x7f040397') and ancestor_with_id(panel, '0x7f0a027a'),
      'ordinary entrance has anonymous title-panel parent with native gp fill')
check(node_id(g0_nodes, '0x7f0a164d')['tag'] == 'ImageView', '164d collision in contact header is avatar/icon, never generic container')
selector = xml('ordinary-entrance-selector', 'r/z/q2.xml')
check(selector[0]['tag'] == 'selector' and any(attr(n,'state_pressed','true') for n in selector) and any(attr(n,'state_selected','true') for n in selector), '027a special native q2 is stateful feedback, not fixed panel')

# New-friend views have four layouts; hierarchy differs but role IDs/types are stable.
d4 = decode('newfriend-create', 2, 'Lcom/tencent/mm/ui/contact/d4;->a()V')
for resource in ('0x7f0e1093','0x7f0e1094','0x7f0e1095','0x7f0e1096'):
    check(resource in d4, 'newfriend branch actually inflates supported layout ' + resource)
check('0x7f0a32f9' in d4 and 'Lcom/tencent/mm/ui/contact/d4;->f:Landroid/view/View;' in d4, 'newfriend native field f identifies shared content row')
for layout in ('baw','bax','bay','baz'):
    nodes = xml('newfriend-' + layout, 'r/p/' + layout + '.xml')
    outer = node_id(nodes, '0x7f0a32ea')
    content = node_id(nodes, '0x7f0a32f9')
    check(outer['tag'] == 'LinearLayout' and content['tag'] == 'LinearLayout', 'newfriend shared roles have proven LinearLayout types: ' + layout)
    if layout == 'baw':
        check(content['parent'] is outer, 'no-new-friend content is direct child of 32ea')
        title = node_id(nodes, '0x7f0a69bd')
        parent = title['parent']
        check(parent['tag'] == 'LinearLayout' and parent['parent'] is content and not attr(parent,'id') and attr(parent,'background','?0x7f040397'), 'empty newfriend entry owns anonymous title background panel')
    else:
        parent = content['parent']
        check(parent is not None and parent['tag'] == 'LinearLayout' and parent['parent'] is outer and not attr(parent,'id') and attr(parent,'background','@0x7f081475'), 'newfriend content parent is anonymous direct selector child: ' + layout)
        check(attr(content,'background','@0x7f080f20'), 'newfriend row native bfj panel: ' + layout)
    images = [n for n in nodes if attr(n,'id','@0x7f0a164d')]
    check(bool(images) and all(n['tag']=='ImageView' for n in images), 'all repeated164d nodes are content images to preserve: ' + layout)

# Business entrance has its own exact class/field/three known containers.
biz = decode('business-entrance-init', 14, 'Lcom/tencent/mm/ui/contact/BizContactEntranceView;->a()V')
check('0x7f0e0205' in biz and '0x7f0a163a' in biz and '0x7f0a08d8' in biz and '0x7f0a09c9' in biz, 'business entrance selects kr layout and own e/f/h roles')
biz_nodes = xml('business-entrance-layout', 'r/p/kr.xml')
for identifier in ('0x7f0a163a','0x7f0a08d8','0x7f0a09c9'):
    check(node_id(biz_nodes,identifier)['tag']=='LinearLayout','business known container type ' + identifier)
panel = node_id(biz_nodes,'0x7f0a09c9')
check(ancestor_with_id(panel,'0x7f0a08d8') and attr(panel,'background','?0x7f040397'), 'business title container is exact native gp panel under08d8')
check(node_id(biz_nodes,'0x7f0a164d')['tag']=='ImageView' and node_id(biz_nodes,'0x7f0a0c81')['tag']=='TextView', 'business image/text content must not be cleared')
print(f'PASS {checks} fixed-official-APK Me/contact-header ABI and actual XML evidence assertions (not rendering/device tests)')
if evidence:
    print('Evidence: ' + str(evidence))
