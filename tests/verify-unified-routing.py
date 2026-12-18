#!/usr/bin/env python3
"""Compile actual unified routing/bootstrap against JVM fakes; no device/network use.

Uses only already cached compiler artifacts. Fake engines record construction and
bootstrap calls; they install no feature hooks. This does not replace Android/API
compilation or an on-device libxposed integration run.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_CACHE = Path('/root/workspace/blackearstud-build-env/gradle-user/caches/modules-2/files-2.1')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cache', type=Path, default=DEFAULT_CACHE)
    parser.add_argument('--java', default='java')
    args = parser.parse_args()

    def jar(group, artifact, version):
        matches = sorted((args.cache / group / artifact / version).glob(f'*/{artifact}-{version}.jar'))
        if len(matches) != 1:
            raise RuntimeError(f'Expected one cached {artifact}:{version} in {args.cache}; found {len(matches)}')
        return str(matches[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    annotations = jar('org.jetbrains', 'annotations', '13.0')
    compiler_cp = os.pathsep.join([
        jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'),
        stdlib,
        jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10'),
        annotations,
        jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
    ])
    actual = ROOT / 'app/src/main/java/com/luckycry/blackearstud/xposed'
    sources = [actual / 'HostVersionRouting.kt', actual / 'BlackEarStudModule.kt']
    sources += sorted((ROOT / 'tests/routing').rglob('*.kt'))
    for source in sources:
        if not source.is_file():
            raise RuntimeError(f'Missing source: {source}')
    with tempfile.TemporaryDirectory(prefix='blackearstud-unified-routing-') as temp:
        subprocess.run([
            args.java, '-cp', compiler_cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-no-stdlib', '-no-reflect', '-jvm-target', '17',
            '-classpath', os.pathsep.join([stdlib, annotations]), '-d', temp,
            *map(str, sources),
        ], check=True)
        print('PASS compile: actual HostVersionRouting.kt + BlackEarStudModule.kt (Kotlin 2.4.20, JVM fakes)', flush=True)
        subprocess.run([
            args.java, '-cp', os.pathsep.join([temp, stdlib]),
            'com.luckycry.blackearstud.xposed.UnifiedRoutingTestKt',
        ], check=True)
    print('LIMIT: fake Android/libxposed and count-only engines; no feature hooks, Android/API linkage, APK install, phone, or network exercised.', flush=True)


if __name__ == '__main__':
    main()
