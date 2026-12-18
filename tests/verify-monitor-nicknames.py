#!/usr/bin/env python3
"""Execute exact RC34 GroupMonitor nickname Rules and async fallback with inert JVM hosts.

No device, real database, native host, network, generation or production-source writes.
Both hosts use the queued render-timing fixture plus narrowly typed read-only contact fakes.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import runpy
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ENV = Path('/root/workspace/blackearstud-build-env')
TIMING = runpy.run_path(str(ROOT / 'tests/verify-monitor-render-timing.py'))
HOSTS = TIMING['HOSTS']


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def nickname_stubs(label):
    stubs = TIMING['timing_stubs'](label)
    stubs['android/os/Looper.java'] = '''package android.os;public class Looper{
      private static final Looper MAIN=new Looper();private static final Thread THREAD=Thread.currentThread();
      public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return Thread.currentThread()==THREAD?MAIN:null;}}'''
    # Use only inert contact rows. Object-valued cells let tests reject wrong DB types without coercion.
    stubs['android/database/Cursor.java'] = '''package android.database;public interface Cursor extends java.io.Closeable{
      int FIELD_TYPE_NULL=0,FIELD_TYPE_INTEGER=1,FIELD_TYPE_FLOAT=2,FIELD_TYPE_STRING=3,FIELD_TYPE_BLOB=4;
      int getCount();int getColumnIndex(String name);int getColumnIndexOrThrow(String name);
      int getColumnCount();boolean moveToFirst();boolean moveToNext();String getString(int index);
      boolean isNull(int index);int getType(int index);void close();boolean isClosed();}'''
    stubs['fake/Names.java'] = '''package fake;import java.util.*;import java.util.concurrent.*;
      public final class Names{
      public static final List<Object[]> rows=new ArrayList<>();public static final List<String> sql=new ArrayList<>();
      public static final List<String[]> args=new ArrayList<>();public static final List<String> threads=new ArrayList<>();
      public static int calls,opened,closed,reads;public static boolean failQuery,failRead,missingColumns,returnNull;
      public static CountDownLatch entered,release;public static Runnable duringQuery;
      public static void reset(){rows.clear();sql.clear();args.clear();threads.clear();calls=opened=closed=reads=0;
      failQuery=failRead=missingColumns=returnNull=false;entered=release=null;duringQuery=null;}
      public static android.database.Cursor query(String text,String[] bound,int flags){calls++;sql.add(text);args.add(bound==null?null:bound.clone());threads.add(Thread.currentThread().getName());
      if(entered!=null)entered.countDown();if(release!=null)try{if(!release.await(5,TimeUnit.SECONDS))throw new AssertionError("fixture-query-timeout");}catch(InterruptedException e){throw new RuntimeException(e);}
      if(duringQuery!=null)duringQuery.run();if(failQuery)throw new IllegalStateException("secret-profile-name raw_member-7");if(returnNull)return null;
      opened++;return new RowCursor(new ArrayList<>(rows));}
      public static class RowCursor implements android.database.Cursor{
      private final List<Object[]> data;private int at=-1;private boolean isClosed;RowCursor(List<Object[]> data){this.data=data;}
      public int getCount(){return data.size();}public int getColumnIndex(String s){return missingColumns?-1:("username".equals(s)?0:("nickname".equals(s)?1:-1));}
      public int getColumnIndexOrThrow(String s){int n=getColumnIndex(s);if(n<0)throw new IllegalArgumentException("secret-profile-name missing-column");return n;}
      public int getColumnCount(){return 2;}public boolean moveToFirst(){at=0;return at<data.size();}public boolean moveToNext(){at++;return at<data.size();}
      private Object cell(int n){reads++;if(failRead)throw new IllegalStateException("secret-profile-name cursor");if(isClosed||at<0||at>=data.size())throw new AssertionError("invalid cursor access");return data.get(at)[n];}
      public String getString(int n){Object value=cell(n);return value==null?null:value.toString();}
      public boolean isNull(int n){return cell(n)==null;}public int getType(int n){Object v=cell(n);return v==null?0:v instanceof String?3:v instanceof Number?1:4;}
      public void close(){if(isClosed)throw new AssertionError("cursor closed twice");isClosed=true;closed++;}public boolean isClosed(){return isClosed;}}}'''
    owner, database, method = ('b3', 'gg5', 'B') if label == 'v8080' else ('c3', 'el5', 'C')
    # Capture only the already-existing native room manager's DB handle. Never instantiate
    # a contact storage, call DI/service getters, or replace the old locator ABI.
    manager = 'com/tencent/mm/storage/' + owner + '.java'
    marker = 'public class ' + owner + '{'
    assert marker in stubs[manager]
    implementation = 'ai5' if label == 'v8080' else 'ym5'
    stubs[manager] = stubs[manager].replace(marker, marker + 'public final ' + database + '.k0 d=new ' + implementation + '.d0();')
    stubs[database + '/k0.java'] = ('package ' + database + ';public interface k0{android.database.Cursor ' + method +
        '(String sql,String[] args);}')
    for name in ['d0', 'b0']:
        stubs[implementation + '/' + name + '.java'] = ('package ' + implementation + ';public final class ' + name + ' implements ' + database + '.k0{' +
            'public android.database.Cursor ' + method + '(String sql,String[] args){return fake.Names.query(sql,args,0);}}')
    return stubs


def run(command):
    result = subprocess.run(list(map(str, command)), text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(result.stdout, end='', flush=True)
    result.check_returncode()
    return result.stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--target', choices=['generated', 'overlay'], default='generated')
    parser.add_argument('--host', choices=['both', *HOSTS], default='both')
    parser.add_argument('--cache', type=Path, default=ENV / 'gradle-user/caches/modules-2/files-2.1')
    parser.add_argument('--android-jar', type=Path, default=ENV / 'sdk/platforms/android-37.0/android.jar')
    parser.add_argument('--api-jar', type=Path, default=ENV / 'gradle-user/caches/9.7.1/transforms/82e39afe0212a1c9893adec4aab4ff89/transformed/api-102.0.0-api.jar')
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()

    def jar(group, name, version):
        matches = list((args.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
        assert len(matches) == 1, (name, matches)
        return matches[0]

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    annotations = jar('org.jetbrains', 'annotations', '13.0')
    compiler = [jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib,
                jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'), annotations,
                jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]
    command = ['java', '-cp', ':'.join(map(str, compiler)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
               '-no-stdlib', '-no-reflect', '-jvm-target', '21']
    for path in [args.android_jar, args.api_jar]:
        assert path.is_file(), 'Missing actual SDK/API: ' + str(path)
    template = (ROOT / 'tests/group-monitor/NicknameTest.kt').read_text()
    results = []
    with tempfile.TemporaryDirectory(prefix='blackear-rc34-monitor-nicknames-') as temporary:
        for label in HOSTS if args.host == 'both' else [args.host]:
            package = 'com.luckycry.blackearstud' + ('.' + label if args.target == 'generated' else '')
            base = (ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label if args.target == 'generated'
                    else ROOT / 'overlays' / label / 'app/src/main/java/com/luckycry/blackearstud')
            actual = [base / 'core/GroupMonitorRules.kt', base / 'xposed/GroupMonitorRuntime.kt']
            stage = Path(temporary) / label
            src, classes = stage / 'src', stage / 'classes'; classes.mkdir(parents=True)
            projected, hashes = [], {}
            for path in actual:
                assert path.is_file(), 'Missing input (generate first or use --target overlay): ' + str(path)
                dest = src / path.name; dest.parent.mkdir(parents=True, exist_ok=True); dest.write_bytes(path.read_bytes())
                assert digest(path) == digest(dest), 'Projection changed production bytes'
                projected.append(dest); hashes[str(path.relative_to(ROOT))] = digest(path)
            stub_files = []
            for name, text in nickname_stubs(label).items():
                dest = src / name; dest.parent.mkdir(parents=True, exist_ok=True); dest.write_text(text); stub_files.append(dest)
            run(['javac', '-d', classes, *stub_files])
            text = template.replace('PACKAGE', package)
            for token, replacement in HOSTS[label].items():
                text = re.sub(r'\b' + token + r'\b', replacement, text)
            test = src / 'NicknameTest.kt'; test.write_text(text)
            classpath = ':'.join(map(str, [classes, stdlib, annotations]))
            print('VERIFY', label, args.target, 'nickname Rules/runtime with inert contact cursor', flush=True)
            run([*command, '-classpath', classpath, '-d', classes, *projected, test])
            output = run(['java', '-cp', classpath, package + '.xposed.NicknameTestKt'])
            marker = re.search(r'PASS (\d+) monitor nickname (?:Rules|Rules/runtime) assertions', output)
            assert marker, 'Missing focused nickname assertion count'
            sdk = stage / 'actual-sdk'; sdk.mkdir()
            run([*command, '-classpath', ':'.join(map(str, [args.android_jar, args.api_jar, stdlib, annotations])), '-d', sdk, *projected])
            for path, dest in zip(actual, projected):
                assert digest(path) == digest(dest), 'Production input changed during verification'
            results.append(dict(host=label, target=args.target, sourceHashes=hashes, assertions=int(marker.group(1)),
                                actualSDK='Android37/API102', contactRows='inert JVM substitute; no actual DB/host access'))
    report = dict(passed=True, scope='Exact production Rules/runtime; queued JVM host substitute. No ART/device, database or network validation.',
                  testHashes={str(path.relative_to(ROOT)): digest(path) for path in [Path(__file__), ROOT / 'tests/group-monitor/NicknameTest.kt']}, results=results)
    if args.report:
        args.report.write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
