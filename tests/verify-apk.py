#!/usr/bin/env python3
"""Verify a BlackEarStud APK without building/installing/signing it.

Usage: python3 tests/verify-apk.py /absolute/path/to/BlackEarStud.apk
Normal execution prints exactly one JSON report to stdout, with exit status 0
only if ZIP, Xposed metadata, DEX headers, manifest badging and signature pass.
Requires Python 3, Java and the already prepared local SDK/aapt2 tools.
This checks a packaged artifact, not LSPosed injection or live WeChat behavior.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import shutil
import struct
import subprocess
import sys
import zipfile
import zlib

PROJECT_ROOT = Path(__file__).resolve().parents[1]
ENV_ROOT = Path(os.environ.get('BLACK_EAR_STUD_BUILD_ENV', PROJECT_ROOT.parent / 'blackearstud-build-env'))
SDK = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or ENV_ROOT / 'android-sdk')
DEFAULT_AAPT2 = SDK / 'build-tools/37.0.0/aapt2'
DEFAULT_APKSIGNER = SDK / 'build-tools/37.0.0/lib/apksigner.jar'
EXPECTED_PACKAGE = 'com.luckycry.blackearstud'
BUILD_CONFIG = (PROJECT_ROOT / 'app/build.gradle.kts').read_text()
EXPECTED_VERSION_NAME = re.search(r'versionName\s*=\s*"([^"]+)"', BUILD_CONFIG).group(1)
EXPECTED_VERSION_CODE = re.search(r'versionCode\s*=\s*([0-9]+)', BUILD_CONFIG).group(1)
EXPECTED_ENTRY = EXPECTED_PACKAGE + '.xposed.BlackEarStudModule'
METADATA_PREFIX = 'META-INF/xposed/'
MAX_METADATA_BYTES = 64 * 1024
MAX_DEX_BYTES = 512 * 1024 * 1024


class VerificationError(Exception):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise VerificationError(message)


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def metadata_lines(data: bytes) -> list[str]:
    text = data.decode('utf-8-sig', errors='strict')
    return [line.strip() for line in text.splitlines()
            if line.strip() and not line.lstrip().startswith(('#', '!'))]


def parse_properties(data: bytes) -> dict[str, str]:
    properties: dict[str, str] = {}
    for line in metadata_lines(data):
        key, separator, value = line.partition('=')
        require(bool(separator), 'Malformed module.prop property: ' + line)
        key, value = key.strip(), value.strip()
        require(bool(key), 'Empty module.prop property key')
        require(key not in properties, 'Duplicate module.prop property: ' + key)
        properties[key] = value
    return properties


def verify_dex(data: bytes, name: str) -> dict:
    require(len(data) >= 112, name + ': DEX header shorter than 112 bytes')
    magic = data[:8]
    require(re.fullmatch(rb'dex\n0(?:35|37|38|39|40|41)\x00', magic) is not None,
            name + ': unsupported or invalid standard DEX magic')
    version = magic[4:7].decode('ascii')
    declared_size, header_size, endian = struct.unpack_from('<III', data, 32)
    require(endian == 0x12345678, name + ': invalid DEX endian tag')
    require(header_size == (120 if version == '041' else 112),
            name + ': unexpected DEX header_size')
    require(len(data) >= header_size, name + ': incomplete DEX header')
    # D8 normally emits one standalone DEX per ZIP entry. Deliberately reject a
    # concatenated v041 container rather than silently inspect only its first DEX.
    require(declared_size == len(data), name + ': DEX declared size mismatch or multi-DEX container')
    if version == '041':
        container_size, header_offset = struct.unpack_from('<II', data, 112)
        require(container_size == len(data) and header_offset == 0,
                name + ': only standalone v041 DEX containers are supported')
    expected_checksum = struct.unpack_from('<I', data, 8)[0]
    require(expected_checksum == zlib.adler32(data[12:]) & 0xFFFFFFFF,
            name + ': DEX Adler32 mismatch')
    require(data[12:32] == hashlib.sha1(data[32:]).digest(),
            name + ': DEX SHA1 header signature mismatch')
    return {'name': name, 'version': version, 'bytes': len(data),
            'headerSize': header_size, 'checksumValid': True, 'sha1Valid': True}


def dex_class_descriptors(data: bytes) -> set[str]:
    """Read only class_def descriptors, not arbitrary DEX string references."""
    strings_count, strings_offset, types_count, types_offset = struct.unpack_from('<IIII', data, 56)
    classes_count, classes_offset = struct.unpack_from('<II', data, 96)
    require(strings_offset + strings_count * 4 <= len(data), 'Invalid DEX string table')
    require(types_offset + types_count * 4 <= len(data), 'Invalid DEX type table')
    require(classes_offset + classes_count * 32 <= len(data), 'Invalid DEX class definition table')
    result = set()
    for index in range(classes_count):
        class_index = struct.unpack_from('<I', data, classes_offset + index * 32)[0]
        require(class_index < types_count, 'Invalid DEX class type index')
        string_index = struct.unpack_from('<I', data, types_offset + class_index * 4)[0]
        require(string_index < strings_count, 'Invalid DEX descriptor string index')
        offset = struct.unpack_from('<I', data, strings_offset + string_index * 4)[0]
        for byte_index in range(5):
            require(offset < len(data), 'Invalid DEX string data offset')
            byte = data[offset]
            offset += 1
            if byte & 0x80 == 0:
                break
        else:
            raise VerificationError('Invalid DEX descriptor string length')
        end = data.find(b'\x00', offset)
        require(end >= offset, 'Unterminated DEX descriptor')
        result.add(data[offset:end].decode('utf-8'))
    return result


def verify_zip(path: Path) -> tuple[dict, list[dict]]:
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)), 'Duplicate ZIP entry names are not accepted')
        require(archive.testzip() is None, 'ZIP CRC integrity check failed')
        require('AndroidManifest.xml' in names, 'AndroidManifest.xml is missing')
        metadata = {}
        for basename in ('java_init.list', 'module.prop', 'scope.list'):
            name = METADATA_PREFIX + basename
            require(name in names, 'Missing Xposed metadata: ' + name)
            require(archive.getinfo(name).file_size <= MAX_METADATA_BYTES,
                    'Xposed metadata is unexpectedly large: ' + name)
            metadata[basename] = archive.read(name)
        entries = metadata_lines(metadata['java_init.list'])
        scopes = metadata_lines(metadata['scope.list'])
        properties = parse_properties(metadata['module.prop'])
        require(entries == [EXPECTED_ENTRY], 'Unexpected Xposed Java entry list')
        require(scopes == ['com.tencent.mm'], 'Scope must contain only com.tencent.mm')
        for key, expected in {'minApiVersion': '102', 'targetApiVersion': '102',
                              'staticScope': 'true', 'autoHotReload': 'false'}.items():
            require(properties.get(key) == expected,
                    'Unexpected module.prop value: ' + key + ' (expected ' + expected + ')')
        dex_names = sorted(name for name in names
                           if re.fullmatch(r'classes(?:[2-9]|[1-9][0-9]+)?\.dex', name))
        require('classes.dex' in dex_names, 'Primary classes.dex is missing')
        all_root_dex = sorted(name for name in names if '/' not in name and name.endswith('.dex'))
        require(all_root_dex == dex_names, 'Unexpected root DEX filename')
        dex_reports = []
        descriptors = set()
        for name in dex_names:
            require(archive.getinfo(name).file_size <= MAX_DEX_BYTES,
                    'DEX is unexpectedly large: ' + name)
            data = archive.read(name)
            dex_reports.append(verify_dex(data, name))
            descriptors.update(dex_class_descriptors(data))
        require('L' + EXPECTED_ENTRY.replace('.', '/') + ';' in descriptors,
                'Module entry class definition is missing')
        require(not any(name.startswith('Lio/github/libxposed/service/') for name in descriptors),
                'Module-app service classes must not be bundled')
        require(not any(name.startswith('Lio/github/libxposed/api/') for name in descriptors),
                'Framework API classes must remain compileOnly, not be bundled')
        require('Lcom/luckycry/blackearstud/config/SettingsBridgeProvider;' not in descriptors,
                'Removed settings bridge provider must not remain')
        require('Lcom/luckycry/blackearstud/ui/SettingsActivity;' not in descriptors,
                'Old standalone Activity must not remain in DEX')
        require(not any(n.startswith(('Landroidx/compose/', 'Lna4/', 'Lfb4/', 'Lte4/', 'Llf4/')) for n in descriptors),
                'Compose or compile-only host stubs must not be bundled')
        require('Lcom/luckycry/blackearstud/config/SettingsBridgeConnectReceiver;' not in descriptors,
                'Removed broadcast handshake must not remain')
        require('Lcom/luckycry/blackearstud/ui/SettingsBridgeBootstrapActivity;' not in descriptors,
                'Removed Activity handshake must not be bundled')
        for name in ('xposed/BlackEarStudEngine', 'xposed/ChatQuickActions80', 'xposed/ChatQuickBarRuntime', 'ui/ChatQuickActionChip', 'xposed/AntiRecallRuntime', 'xposed/ChatRowRuntime', 'xposed/ChatMessageAccess',
                     'xposed/CameraScanRuntime', 'xposed/RecallLedger', 'config/FeatureOptions', 'ui/TimeOptionsForm', 'xposed/GroupHistoryRuntime', 'xposed/RoundAvatarRuntime', 'xposed/RuntimeDiagnostics', 'config/HostSettingsStore', 'ui/SettingsHome', 'ui/SettingsIcon', 'xposed/ProfileIdRuntime', 'xposed/GroupMonitorRuntime', 'xposed/PlusMenuEntry', 'ui/CapsuleSwitch', 'xposed/DisablePatRuntime', 'xposed/InviteDetailsRuntime', 'xposed/MemberTitleRuntime', 'config/MemberTitleOptions', 'ui/MemberTitleForm', 'config/MomentsOptions', 'ui/MomentsForm', 'xposed/MomentsPostNotifyRuntime', 'xposed/MomentsRetentionRuntime', 'xposed/MomentsAdsRuntime', 'xposed/MomentsFakeLikeRuntime', 'xposed/MomentsContactPicker', 'xposed/LocalMessageEditRuntime', 'xposed/OpenDetailsDialog', 'xposed/ArticleAdsRuntime', 'xposed/AutoVoiceTextRuntime', 'xposed/AutoOriginalImageRuntime', 'xposed/NoTypingStatusRuntime', 'xposed/RestartWechatDialog', 'config/RecallStyleOptions', 'ui/RecallStyleForm', 'ui/MomentsContactSelectionDialog', 'core/MomentsRetentionNoticeState', 'xposed/MomentsRetentionUiRefresh', 'config/ModuleTheme', 'xposed/MomentsFakeLikeUiRefresh', 'xposed/FriendAddedTimeRuntime', 'xposed/FriendAddedTimeSource', 'core/FriendAddedTimeRules', 'core/WechatThemeArchive', 'config/WechatThemeOptions', 'xposed/WechatThemeSnapshot', 'xposed/WechatThemePackage', 'xposed/WechatThemeManager', 'xposed/WechatThemeBackgroundRuntime', 'xposed/WechatThemeChatRuntime', 'ui/WechatThemePanel', 'xposed/WechatThemeIdleDrawable'):
            for engine in ('v8080', 'v8081'):
                require('Lcom/luckycry/blackearstud/' + engine + '/' + name + ';' in descriptors,
                        'Versioned feature class is missing: ' + engine + '/' + name)
        expected_assets = {'assets/wechat-entry/'+label+'/classes.dex' for label in ('v8080','v8081')}
        require({n for n in names if n.startswith('assets/wechat-entry/') and n.endswith('.dex')} == expected_assets,
                'Exactly two version-specific host row DEX assets required')
        require('Lcom/luckycry/blackearstud/host/BlackEarStudEntry;' not in descriptors,
                'Native host row must not enter main DEX parent classloader')
        for label in ('v8080','v8081'):
            require('Lcom/luckycry/blackearstud/'+label+'/xposed/BlackEarStudModule;' not in descriptors,
                    'Old module callbacks must not remain under engine namespace')
            entry_data = archive.read('assets/wechat-entry/'+label+'/classes.dex')
            verify_dex(entry_data, 'embedded settings entry '+label)
            require(dex_class_descriptors(entry_data) == {'Lcom/luckycry/blackearstud/host/BlackEarStudEntry;'},
                    'Each embedded DEX defines only own row, never host stubs: '+label)
    return {'javaEntries': entries, 'scope': scopes, 'moduleProperties': properties,
            'entryClassPresent': True, 'serviceProviderClassPresent': False,
            'settingsBridgeProviderClassPresent': False, 'frameworkApiClassesBundled': False,
            'classDefinitionCount': len(descriptors)}, dex_reports


def run_tool(argv: list[str], timeout: int = 120) -> dict:
    try:
        result = subprocess.run(argv, capture_output=True, text=True, errors='replace',
                                timeout=timeout, check=False)
    except (OSError, subprocess.TimeoutExpired) as error:
        raise VerificationError('Inspection tool could not run: ' + str(error)) from error
    # Retain tool output for failure diagnostics; never interpret it as commands.
    return {'command': argv, 'exitCode': result.returncode,
            'stdout': result.stdout, 'stderr': result.stderr}


def parse_badging(text: str, expected_package: str = EXPECTED_PACKAGE) -> dict:
    package_line = re.search(r'^package:\s+(.*)$', text, re.MULTILINE)
    require(package_line is not None, 'aapt badging package line is missing')
    attributes = dict(re.findall(r"([A-Za-z][A-Za-z0-9_-]*)='([^']*)'", package_line.group(1)))
    sdk = re.search(r"^(?:sdkVersion|minSdkVersion):'([^']+)'", text, re.MULTILINE)
    target = re.search(r"^targetSdkVersion:'([^']+)'", text, re.MULTILINE)
    launcher = re.findall(r"^launchable-activity:\s+name='([^']+)'", text, re.MULTILINE)
    require(attributes.get('name') == expected_package, 'Manifest package name does not match')
    require(attributes.get('versionName') == EXPECTED_VERSION_NAME,
            'Manifest versionName does not match app/build.gradle.kts')
    require(attributes.get('versionCode') == EXPECTED_VERSION_CODE,
            'Manifest versionCode does not match app/build.gradle.kts')
    require(sdk is not None and sdk.group(1) == '26', 'Manifest minSdk must be 26')
    require(target is not None and target.group(1) == '35', 'Manifest targetSdk must be 35')
    require(not launcher, 'Standalone launcher Activity must be absent; entry is inside WeChat settings')
    return {'packageName': attributes['name'], 'versionName': attributes['versionName'],
            'versionCode': int(attributes['versionCode']), 'minSdk': int(sdk.group(1)),
            'targetSdk': int(target.group(1)), 'launcherActivity': None}


def resolve_aapt(explicit: str | None) -> str:
    if explicit:
        require(Path(explicit).is_file(), 'Specified aapt/aapt2 tool does not exist')
        return str(Path(explicit).resolve())
    # Linux SDK Build Tools ship x86-64 binaries; ARM hosts may provide a native aapt2.
    if sys.platform == 'linux' and platform.machine().lower() in ('aarch64', 'arm64'):
        native = shutil.which('aapt2')
        if native:
            return native
    if DEFAULT_AAPT2.is_file():
        return str(DEFAULT_AAPT2)
    fallback = shutil.which('aapt2') or shutil.which('aapt')
    require(fallback is not None, 'No aapt2 or aapt executable available')
    return fallback


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', help='APK to inspect; not modified')
    parser.add_argument('--expected-package', default=EXPECTED_PACKAGE,
                        help='Expected manifest applicationId; module entry identity stays fixed')
    parser.add_argument('--aapt', help='Override aapt2/aapt executable path')
    parser.add_argument('--apksigner-jar', default=str(DEFAULT_APKSIGNER),
                        help='Official Android SDK apksigner.jar')
    parser.add_argument('--expected-signer-sha256',
                        default='c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06',
                         help='Expected signer SHA-256; defaults to the Android Debug certificate used by 2.0.3/2.0.4/2.0.5')
    parser.add_argument('--java', default=shutil.which('java') or 'java')
    args = parser.parse_args(argv)
    report = {'ok': False, 'apk': str(Path(args.apk).expanduser().resolve()),
              'zipValid': False, 'signatureVerified': False,
              'apiClassDefinitionCheck': 'class_def table parsed; framework API classes must not be bundled',
              'runtimeVerified': False}
    try:
        path = Path(report['apk'])
        require(path.is_file(), 'APK path is not an existing regular file')
        report.update(bytes=path.stat().st_size, sha256=sha256_file(path))
        metadata, dex = verify_zip(path)
        report.update(zipValid=True, metadata=metadata, dexCount=len(dex), dex=dex)
        aapt = resolve_aapt(args.aapt)
        badging = run_tool([aapt, 'dump', 'badging', str(path)])
        report['badgingTool'] = badging
        require(badging['exitCode'] == 0, 'aapt dump badging failed')
        report.update(parse_badging(badging['stdout'], args.expected_package))
        signer = Path(args.apksigner_jar).expanduser().resolve()
        require(signer.is_file(), 'Official SDK apksigner.jar is missing')
        signature = run_tool([args.java, '-jar', str(signer), 'verify', '--verbose',
                              '--print-certs', '--min-sdk-version', '26', str(path)])
        report['signatureTool'] = signature
        require(signature['exitCode'] == 0, 'apksigner signature verification failed')
        output = signature['stdout'] + '\n' + signature['stderr']
        fingerprints = re.findall(r'(?im)^(?:Signer #\d+ |V[1-4](?:\.[0-9]+)? Signer: )certificate SHA-256 digest:\s*([0-9a-f:]+)\s*$', output)
        require(bool(fingerprints), 'apksigner did not report any signer certificate SHA256 digest')
        normalized = [fingerprint.replace(':', '').lower() for fingerprint in fingerprints]
        require(all(re.fullmatch(r'[0-9a-f]{64}', value) for value in normalized),
                'Malformed public certificate SHA256 fingerprint')
        expected_signer = args.expected_signer_sha256.replace(':', '').lower()
        require(re.fullmatch(r'[0-9a-f]{64}', expected_signer) is not None,
                'Expected signer SHA256 must contain 64 hexadecimal characters')
        require(normalized == [expected_signer], 'Signer certificate does not match the requested certificate')
        report.update(signatureVerified=True, signerCertificateSha256=normalized,
                      expectedSignerCertificateSha256=expected_signer, ok=True)
    except Exception as error:
        report['error'] = type(error).__name__ + ': ' + str(error)
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if report['ok'] else 1


if __name__ == '__main__':
    sys.exit(main())
