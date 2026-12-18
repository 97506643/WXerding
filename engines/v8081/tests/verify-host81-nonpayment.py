#!/usr/bin/env python3
"""Read-only offline 8.0.81 nonpayment ABI/source contract verification.
Scoped metadata originates from the pinned 8081 APK. This does not execute WeChat,
LSPosed, Android UI, host actions, network, calls, or sends.
"""
import hashlib,json,pathlib,re
ROOT=pathlib.Path(__file__).resolve().parents[1]
DATA=ROOT/'tests/host81'
manifest=json.loads((DATA/'nonpayment-bindings.json').read_text())
metadata=json.loads((DATA/'nonpayment-metadata.json').read_text())
SRC=ROOT/'app/src/main/java/com/luckycry/blackearstud/xposed'
assert manifest['apkSha256']=='60d653e1ab015a9f7a186771fcde6f9dfaccb20ef0de7f38bc7a917d157d83db'
assert not manifest['unresolved'] and not manifest['errors']
checks=0
for row in manifest['contracts']:
 owner=row['ownerNew'];kind=row['kind'];sig=row['new'];cls=metadata[owner]
 found=[m for m in cls[kind] if m['name']+(m['proto'] if kind=='methods' else ':'+m['type'])==sig]
 assert len(found)==1,(owner,sig,'declared member missing or ambiguous')
 assert (found[0]['access']&8)==(row['accessOld']&8),(owner,sig,'static/instance changed')
 text=(SRC/row['file']).read_text()
 if row.get('sourceContract'):assert row['sourceContract'] in text,(row['file'],row['sourceContract'])
 if row.get('currentName'):
  assert '"'+row['currentName']+'"' in text.splitlines()[row['line']-1],(row['file'],row['line'],row['currentName'])
 checks+=1
for row in manifest['sourceHashes']:
 assert hashlib.sha256((SRC/row['file']).read_bytes()).hexdigest()==row['currentSha256'],('production source changed after audited freeze',row['file'])
for row in manifest['inventory']:
 assert (SRC/row['file']).read_text().splitlines()[row['line']-1].strip()==row['text'],('reflection inventory drift',row['file'],row['line'])
voice=(SRC/'AutoVoiceTextRuntime.kt').read_text()
assert 'voice.getDeclaredMethod("e", Int::class.javaPrimitiveType, pageClass, msg, transformInterface,\n                Int::class.javaPrimitiveType)' in voice
assert 'request.invoke(null, at, currentPage, currentMessage, component, 2)' in voice
assert 'component, true, 2)' not in voice
assert 'if (name == "i3")' in (SRC/'MomentsRetentionRuntime.kt').read_text()
assert 'val sheetAdapter = field(sheetType, "I1", adapterType)' in (SRC/'WebMenuLowerRuntime.kt').read_text()
assert 'val original = gallery.getDeclaredField("Q1")' in (SRC/'AutoOriginalImageRuntime.kt').read_text()
assert 'private val talker = base.getDeclaredMethod("N0")' in (SRC/'ChatMessageAccess.kt').read_text()
print(f'PASS {checks} nonpayment 8081 exact declaring-owner/prototype/staticness ABI contracts; {len(metadata)} target classes')
print(f'PASS {len(manifest["inventory"])} reflection/helper/equality/constructor source inventory lines; {len(manifest["sourceHashes"])} audited production hashes; unresolved=0')
print('LIMIT offline ABI and JVM/source contracts only; no Android/LSPosed/host behavior validation')
