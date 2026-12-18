#!/usr/bin/env python3
"""Verify UI-refresh ABI and local-only bytecode chain in the pinned official APK.
Reads the offline APK/cache only. Optional evidence is confined to a chosen /tmp/blackearstud-055-* directory.
Does not open a user database, instantiate WeChat code, contact a network, or operate a phone.
"""
from pathlib import Path
import argparse
import hashlib
import re
import subprocess

EXPECTED = '024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--reverse', type=Path, required=True)
    parser.add_argument('--evidence-dir', type=Path)
    args = parser.parse_args()
    reverse = args.reverse.resolve()
    tool = reverse / 'dexsql'
    apk = reverse / 'weixin8080android3220_arm64.apk'
    cache = reverse / 'cache/cache.dxc2'
    checks = 0

    def verify(ok, message):
        nonlocal checks
        assert ok, message
        checks += 1

    evidence = args.evidence_dir.resolve() if args.evidence_dir else None
    if evidence:
        assert evidence.parent == Path('/tmp') and evidence.name.startswith('blackearstud-055-'), evidence
        evidence.mkdir(parents=True, exist_ok=True)

    def save(name, text):
        if evidence:
            path = evidence / name
            if path.exists():
                assert path.read_text() == text, 'Existing immutable evidence differs: ' + str(path)
            else:
                path.write_text(text)

    digest = hashlib.sha256()
    with apk.open('rb') as handle:
        for block in iter(lambda: handle.read(1024 * 1024), b''):
            digest.update(block)
    verify(digest.hexdigest() == EXPECTED, 'not the pinned official ARM64 8.0.80/3220 APK')
    save('apk-sha256.txt', digest.hexdigest() + '\n')

    def run(command):
        result = subprocess.run(command, cwd=reverse, text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError('dexsql exit=' + str(result.returncode) + ': ' + result.stderr)
        return result.stdout

    def query(sql):
        return run([str(tool), 'query-cache', '--cache-file', str(cache), '--sql', sql])

    def rows(table):
        lines = [line for line in table.splitlines() if line.startswith('|')]
        return [[cell.strip() for cell in line.split('|')[1:-1]] for line in lines[1:]]

    def decode(label, file_id, method):
        sql = "SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='" + method + "'"
        definitions = query(sql)
        defined = rows(definitions)
        verify(len(defined) == 1 and int(defined[0][0]) == file_id and defined[0][1] == method, 'unique definition/file id: ' + label)
        flags = int(defined[0][2])
        verify(bool(flags & 1) or method.endswith('-><clinit>()V'), 'public native ABI: ' + label)
        save(label + '.definition.txt', definitions)
        text = run([str(tool), 'decode', '--input', str(apk), '--file-id', str(file_id), '--method', method])
        verify('# file_id=' + str(file_id) + ' ' in text and 'descriptor="' + method + '"' in text, 'exact DEX decode target: ' + label)
        save(label + '.smali', text)
        return text

    companion = decode('receiver-companion', 14, 'Lcq0/i;->a(Ljava/lang/Class;)Landroidx/lifecycle/c1;')
    storage = decode('receiver-storage', 14, 'Lcq0/k;->K7(Ljava/lang/Class;)Lcom/tencent/mm/sdk/storage/mvvm/MvvmStorage;')
    find = decode('targeted-find', 14, 'Lel4/g;->T7(J)Lcl4/p;')
    query_body = decode('native-select', 14, 'Lcom/tencent/mm/sdk/storage/mvvm/MvvmStorage;->O7(Landroid/content/ContentValues;Llb6/d;)Lgg5/f0;')
    materialize = decode('fresh-materialization', 12, 'Lkg5/l0;->o(Lgg5/k0;Ljava/lang/Class;)Lgg5/f0;')
    post = decode('local-post', 14, 'Lel4/g;->a8(Lcl4/p;Ljg5/b;)V')
    bridge = decode('native-d8', 14, 'Lel4/g;->d8(JLjg5/b;)Z')
    notifier = decode('pending-notifier', 2, 'Ljg5/e;->a(Ljg5/c;)V')
    events = decode('event-identities', 16, 'Ljg5/b;-><clinit>()V')
    consumer = decode('improve-consumer', 14, 'Lcom/tencent/mm/plugin/sns/ui/improve/component/data/ImproveDataUIC;->P7(Ljg5/c;)V')
    diff = decode('native-diff', 14, 'Lel4/b;->h0(Ljava/lang/Object;)Z')
    legacy = decode('legacy-global-only', 14, 'Lcom/tencent/mm/plugin/sns/ui/bu;->m()V')
    write = decode('original-write-timing', 14, 'Lcom/tencent/mm/plugin/sns/storage/f2;->A5(JLcom/tencent/mm/plugin/sns/storage/SnsInfo;)Z')

    for fragment in ('sget-object v0, Lcq0/k;->i:[B', 'monitor-enter v0', 'Lzp0/f;->c()V', 'Landroidx/lifecycle/j1;->a(Ljava/lang/Class;)'):
        verify(fragment in companion, 'current-account native warehouse resolver: ' + fragment)
    verify('Lcq0/j;-><init>(Lcq0/k;)V' in storage, 'warehouse-native storage factory')
    verify('Landroidx/lifecycle/j1;->a(Ljava/lang/Class;)' in storage, 'warehouse storage lookup')
    verify('"snsId"' in find and 'MvvmStorage;->O7(' in find, 'lookup only by exact snsId')
    verify('Lkg5/i0;->c(II)' in query_body and 'const/4 v1, 0x1' in query_body, 'native query limit1')
    verify('Lkg5/l0;->o(' in query_body, 'native row materialization route')
    verify('Ljava/lang/Class;->newInstance()' in materialize and 'Lgg5/f0;->convertFrom(Landroid/database/Cursor;)' in materialize,
           'fresh new model from cursor, not cached/shared model')
    verify('StoragePendingEventNotifier' in notifier and '->sendMessage(Landroid/os/Message;)Z' in notifier,
           'event bridge queues a local handler message')
    verify('"UPDATE"' in events and 'Ljg5/b;->d:Ljg5/b;' in events, 'jg5.b.d is UPDATE not DELETE/INSERT')
    verify('new-instance v2, Ljg5/c;' in post and 'Ljg5/c;->d:Lgg5/f0;' in post and 'Ljg5/e;->a(Ljg5/c;)V' in post,
           'a8 only wraps the supplied fresh model and posts an event')
    forbidden = re.compile(r'->(?:update|replace|insert|delete|execSQL|doScene|sendReq|rawQuery)\(')
    for label, text in [('T7', find), ('O7', query_body), ('materialize', materialize), ('a8', post), ('notifier', notifier)]:
        verify(not forbidden.search(text), 'no storage-write/network call in verified local route: ' + label)
    verify('Lel4/g;->T7(J)Lcl4/p;' in bridge and 'Lel4/g;->a8(Lcl4/p;Ljg5/b;)V' in bridge and '->d2:J' not in bridge,
           'd8 alone does not force a diff')
    verify(consumer.count('new-instance v4, Lcl4/p;') >= 1 and 'Llm/t6;->convertFrom(' in consumer,
           'ImproveDataUIC clones a model, invalidating its lazy display caches')
    verify('iget-wide v13, v1, Lcl4/p;->d2:J' in consumer and 'iput-wide v13, v4, Lcl4/p;->d2:J' in consumer,
           'UPDATE consumer explicitly preserves the presentation force stamp')
    verify('MvvmList;->H(' in consumer, 'UPDATE feeds the native existing-item list path')
    verify(diff.count('Lcl4/p;->d2:J') == 2 and 'cmp-long' in diff and 'compareContent' in diff,
           'content diff compares both presentation force stamps')
    verify('a5;->notifyDataSetChanged()V' in legacy, 'legacy m is global notification, deliberately not invoked')
    verify(write.index('storage/r2;->p(') < write.index('Luj4/e;->k(') < write.index('return v2'),
           'native A5 writes and notifies before an after-hook can record the marker')

    field_sql = "SELECT file_id,class_descriptor,field_name,field_descriptor,access_flags FROM class_fields WHERE (class_descriptor='Lcq0/k;' AND field_name='h') OR (class_descriptor='Lcl4/p;' AND field_name='d2') OR (class_descriptor='Ljg5/b;' AND field_name='d')"
    fields = query(field_sql)
    save('field-abi.txt', fields)
    actual_fields = {(r[1], r[2]): (int(r[0]), r[3], int(r[4])) for r in rows(fields)}
    verify(actual_fields[('Lcq0/k;', 'h')] == (14, 'Lcq0/k;->h:Lcq0/i;', 25), 'public static final companion field')
    verify(actual_fields[('Lcl4/p;', 'd2')] == (14, 'Lcl4/p;->d2:J', 1), 'public instance long presentation field')
    verify(actual_fields[('Ljg5/b;', 'd')] == (16, 'Ljg5/b;->d:Ljg5/b;', 25), 'public static final UPDATE field')
    print(f'SNS UI refresh DEX: {checks} pinned-official-APK ABI/bytecode checks PASS (no execution of WeChat code)')
    if evidence:
        print('Evidence: ' + str(evidence))


if __name__ == '__main__':
    main()
