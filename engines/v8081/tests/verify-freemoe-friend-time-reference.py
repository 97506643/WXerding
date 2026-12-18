#!/usr/bin/env python3
"""Static, read-only comparison of a supplied FreeMoe APK and pinned official WeChat.

Never installs/loads/runs either APK or its native libraries. Reimplements only
its statically recovered byte-string transform, not its module code. No user DB,
phone operations or networking. This proves a display source, not first friendship.
"""
from pathlib import Path
import argparse, hashlib, re, subprocess

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--module', type=Path, required=True)
p.add_argument('--reverse', type=Path, required=True)
a = p.parse_args()
module = a.module.resolve()
reverse = a.reverse.resolve()
tool = reverse / 'dexsql'
wechat = reverse / 'weixin8080android3220_arm64.apk'
cache = reverse / 'cache/cache.dxc2'
checks = 0

def check(ok, label):
    global checks
    assert ok, label
    checks += 1

def sha(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for b in iter(lambda: f.read(1024 * 1024), b''):
            h.update(b)
    return h.hexdigest()

check(sha(module) == 'b3f18f2d1b010153b37de9c852155af0ddd74cc75055fea2b39d0fc97ecca4c4', 'fixed user-supplied reference module')
check(sha(wechat) == '024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152', 'fixed official target APK')

def run(*args):
    r = subprocess.run([str(tool), *args], text=True, capture_output=True)
    if r.returncode:
        raise RuntimeError('dexsql exit=' + str(r.returncode) + ': ' + r.stderr)
    return r.stdout

def query(sql, official=False):
    if official:
        return run('query-cache', '--cache-file', str(cache), '--sql', sql)
    # Do not create a second reference cache or depend on the parent's cache.
    return run('query', '--input', str(module), '--sql', sql)

def rows(t):
    return [[s.strip() for s in line.split('|')[1:-1]] for line in t.splitlines() if line.startswith('|')][1:]

def decode(desc, fid=0, official=False):
    found = rows(query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='" + desc + "'", official))
    check(len(found) == 1 and found[0][0] == str(fid) and found[0][1] == desc, 'unique method definition: ' + desc)
    text = run('decode', '--input', str(wechat if official else module), '--file-id', str(fid), '--method', desc)
    check('descriptor="' + desc + '"' in text and '# file_id=' + str(fid) + ' ' in text, 'exact DEX method decode')
    return text

# Parent independently recovered this static seed/transform from ARM64 instructions.
# We use Python hashlib/arithmetic only, never dlopen/call the untrusted library.
key = hashlib.sha256(b'freemoe520').digest()
def decoded_array(owner, name):
    text = decode(owner + '->' + name + '()[B')
    data = text.split('.array-data 1', 1)[1].split('.end array-data', 1)[0]
    cipher = bytes(int(x, 0) & 255 for x in re.findall(r'(-?0x[0-9a-f]+)t', data))
    plain = bytes(v ^ (i & 255) ^ key[i % 32] for i, v in enumerate(cipher))
    check(len(plain) >= 5 and plain[0] == 0 and int.from_bytes(plain[1:5], 'big') == len(plain) - 5, 'decoded mode/length header: ' + name)
    return plain[5:].decode('utf-8')

markers = {name: decoded_array('Ld7/m4;', name) for name in ('avq', 'avr', 'avs', 'avt', 'avu', 'avv')}
check(markers == {'avq': 'verifyFlag', 'avr': 'showHead', 'avs': 'getUsername(...)', 'avt': 'usernameList', 'avu': 'username', 'avv': 'long'}, 'six actual finder markers recovered independently from bytecode arrays')
finder = decode('Ld7/m4;->dexFinder()V')
for name in markers:
    check('Ld7/m4;->' + name + '()[B' in finder, 'finder actually consumes marker ' + name)
check('const-class v13, Ljava/lang/String;' in finder and 'Lo7/k;->k0([Ljava/lang/Class;)V' in finder, 'finder requires String argument')
check('Lo7/k;->r0([Ljava/lang/String;)V' in finder and 'Lo7/k;->o0(Lo7/k;Ljava/lang/String;)V' in finder, 'finder uses string marker and long return type')
class_match = rows(query("SELECT method_class,count(DISTINCT value) AS markers FROM method_strings WHERE value IN ('verifyFlag','showHead','getUsername(...)','usernameList') GROUP BY method_class HAVING count(DISTINCT value)=4", True))
check(class_match == [['Ldi5/d;', '4']], 'only official di5.d matches all four class strings')
method_match = rows(query("SELECT m.file_id,m.descriptor FROM methods m JOIN method_strings s ON m.file_id=s.file_id AND m.method_idx=s.method_idx WHERE m.class_descriptor='Ldi5/d;' AND m.access_flags IS NOT NULL AND m.param_descriptors='Ljava/lang/String;' AND m.return_descriptor='J' AND s.value='username'", True))
check(method_match == [['12', 'Ldi5/d;->c(Ljava/lang/String;)J']], 'unique official native String-to-long username source')
source = decode('Ldi5/d;->c(Ljava/lang/String;)J', 12, True)
for f in ('Llm/f2;->k2:Lkg5/d;', 'Llm/f2;->a2:Lkg5/d;', 'Llm/f2;->g2:Lkg5/d;', 'Lkg5/m0;->d(Lkg5/m;)Lkg5/m;', 'Lkg5/l0;->n(Lgg5/k0;)J'):
    check(f in source, 'native source query route: ' + f)
schema = decode('Llm/f2;-><clinit>()V', 2, True)
for name, field in [('username', 'a2'), ('encryptUsername', 'g2'), ('createTime', 'k2')]:
    check('"' + name + '"' in schema and 'Llm/f2;->' + field + ':Lkg5/d;' in schema, 'official table column mapping ' + name)
check('"rcontact"' in schema, 'rcontact source table, not module history')
callback = decode('Ld7/q3;->afterHookedMethod(Lde/robv/android/xposed/XC_MethodHook$MethodHookParam;)V')
check('Ld7/m4;->a:Ljava/lang/Class;' in callback and 'Ld7/m4;->b:Ljava/lang/reflect/Method;' in callback and 'XposedHelpers;->newInstance' in callback and 'Ljava/lang/reflect/Method;->invoke' in callback, 'profile callback uses discovered native class/method')
check('Ljava/lang/Long;->longValue()J' in callback and 'const-wide/16 v10, 0x3e8\n    mul-long v12, v2, v10' in callback, 'source seconds converted to milliseconds exactly once')
check('Ljava/time/Instant;->ofEpochMilli(J)' in callback and 'Ljava/time/ZoneId;->of(' in callback and 'Ljava/time/format/DateTimeFormatter;->ofPattern(' in callback, 'native profile display formats epoch milliseconds')
formatting = {n: decoded_array('Ld7/q3;', n) for n in ('bbc', 'bbd', 'bbe', 'bbb')}
check(formatting['bbc'] == 'Asia/Shanghai' and formatting['bbd'] == 'yyyy-MM-dd HH:mm:ss', 'reference explicitly formats to seconds in Shanghai time')
check(formatting['bbe'] == '添加时间：' and formatting['bbb'] == '添加时间：无法获取到时间，疑似未添加对方为好友', 'actual profile text labels and fallback recovered')
print(f'PASS {checks} fixed-reference/official-APK static friend-time source and formatter checks (not exact friendship semantics or device execution)')
print('SOURCE: native rcontact.createTime seconds via di5.d.c(String), not module-local friendship history; display Asia/Shanghai yyyy-MM-dd HH:mm:ss')
