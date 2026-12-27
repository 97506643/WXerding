#!/usr/bin/env python3
"""Compile real FeatureOptions against typed Android substitutes; not Binder/device testing."""
from pathlib import Path
import argparse, subprocess, tempfile
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, required=True)
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
def jar(group, artifact, version):
    matches = list((a.cache/group/artifact/version).glob('*/'+artifact+'-'+version+'.jar'))
    if len(matches) != 1: raise RuntimeError('Missing cached artifact '+artifact+' '+version)
    return str(matches[0])
compiler = jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
reflect = jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
annotations = jar('org.jetbrains', 'annotations', '13.0')
coroutines = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
out = Path(tempfile.mkdtemp(prefix='blackearstud-feature-options-'))
sources = [root/'app/src/main/java/com/luckycry/blackearstud/config/FeatureOptions.kt',
    root/'app/src/main/java/com/luckycry/blackearstud/core/LocalMessageEditRules.kt']
sources += sorted((root/'tests/feature-options').rglob('*.kt'))
subprocess.run(['java', '-cp', ':'.join([compiler, stdlib, reflect, annotations, coroutines]),
    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21',
    '-classpath', ':'.join([stdlib, annotations]), '-d', str(out), *map(str, sources)], check=True)
subprocess.run(['java', '-cp', ':'.join([str(out), stdlib]), 'FeatureOptionsTestKt'], check=True)
print('Test output:', out)
