#!/usr/bin/env python3
"""Read-only ABI/evidence checks against a supplied official target APK using dexsql.

No device, real WeChat DB, contacts, networking or installation. This proves static
native structure, not runtime hooking, server semantics or actual protobuf bytes.
"""
import argparse
from pathlib import Path
import subprocess

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--dexsql', type=Path, required=True)
p.add_argument('--apk', type=Path, required=True)
a = p.parse_args()
assert a.dexsql.is_file() and a.apk.is_file()
checks = 0

def check(value, label):
    global checks
    assert value, label
    checks += 1

def decode(descriptor):
    r = subprocess.run([str(a.dexsql.resolve()), 'decode', '--input', str(a.apk.resolve()),
                        '--file-id', '14', '--method', descriptor],
                       check=True, capture_output=True, text=True)
    check('entry="classes6.dex"' in r.stdout, 'expected target DEX definition')
    return r.stdout

convert = decode('Lcom/tencent/mm/plugin/sns/model/m4;->l(Lgd5/tf6;)Lgd5/mg6;')
check('iget v4, v2, Lgd5/sf6;->m:I\n    iput v4, v3, Lgd5/mg6;->i:I' in convert,
      'action creation time maps to comment i, not the stable ID')
check('iget v4, v2, Lgd5/sf6;->p:I\n    iput v4, v3, Lgd5/mg6;->m:I' in convert,
      'action server ID p maps to comment m')
check('Lgd5/sf6;->h:I\n    iput v4, v3, Lgd5/mg6;->g:I' in convert,
      'action kind maps to node kind')
remote = decode('Lcom/tencent/mm/plugin/sns/model/f3;->L(Lgd5/tf6;Lgd5/sf6;JJLjava/lang/String;Lcom/tencent/mm/sdk/platformtools/n3;)Z')
check('.method public final L(' in remote and 'processCommentDelAction' in remote,
      'ordinary instance deletion action ABI')
check('Lgd5/tf6;->f:Lgd5/sf6;' in remote and 'const/16 v11, 0x9' in remote,
      'native action uses nested detail with delete kind9')
check('Lgd5/mg6;->m:I' in remote and 'Lgd5/sf6;->p:I' in remote,
      'native removal matches actual server IDs')
check('Ljava/util/LinkedList;->remove(Ljava/lang/Object;)Z' in remote,
      'native deletion removes a cached node')
check('CommentCount:I' not in remote and 'CommentUserListCount:I' not in remote,
      'native action does not maintain either comment count')
check('Lcom/tencent/mm/plugin/sns/storage/SnsInfo;->setAttrBuf([B)V' in remote and
      'Lcom/tencent/mm/plugin/sns/storage/f2;->l5(JLcom/tencent/mm/plugin/sns/storage/SnsInfo;)Z' in remote,
      'native action writes attr through the existing storage path')
check('Lw41/z1;->u()Ljava/lang/String;' in remote and 'Lgd5/mg6;->s:I' in remote,
      'native own-comment branch differs and must not be bypassed')
replace = decode('Lcom/tencent/mm/plugin/sns/storage/f2;->l5(JLcom/tencent/mm/plugin/sns/storage/SnsInfo;)Z')
check('Lcom/tencent/mm/plugin/sns/storage/f2;->A5(JLcom/tencent/mm/plugin/sns/storage/SnsInfo;)Z' in replace,
      'cached-row l5 delegates to the already scoped A5 hook')
setter = decode('Lcom/tencent/mm/plugin/sns/storage/SnsInfo;->setAttrBuf([B)V')
check('field_attrBuf:[B' in setter and 'contentByteMd5' in setter,
      'use native attr setter to maintain its associated hash')
get_text = decode('Lcl4/p;->V0()Ljava/lang/String;')
check('.method public final V0()Ljava/lang/String;' in get_text and 'I1:' in get_text,
      'Improve display getter is a tiny final lazy accessor')
view = decode('Lyk4/o2;->t()V')
check('Lel4/b;->n()Lcl4/p;' in view and 'Lcl4/p;->V0()Ljava/lang/String;' in view,
      'verified synchronous UI caller is the only deoptimized display scope')
check('loadContentView' in view and 'ImproveContentView;->y:Ljava/lang/CharSequence;' in view,
      'native Improve view consumes the string in its real content bind')
print(f'PASS {checks} static official-APK ABI/evidence assertions (not device or wire-protobuf validation)')
