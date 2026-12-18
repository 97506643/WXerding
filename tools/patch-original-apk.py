#!/usr/bin/env python3
"""Compile approved Kotlin source families and patch a read-only, hash-locked APK.

No Gradle, Android native executables, downloads, signing, or source edits.
All generated files go into a NEW --work-dir; --output must not exist.
Unchanged ZIP entries retain their complete original local records, compressed
bytes, and central metadata (except the necessarily changed local offsets).
Zero-filled gaps align stored payloads to 4 bytes, or 16 KiB for native .so
entries, without changing original local headers. No native zipalign is needed.
The APK Signing Block and JAR signing entries are removed; sign later.

Example (run from the project root after updating the reviewed overlay hashes):
  python3 tools/patch-original-apk.py --generate \
    --input /absolute/path/to/35.apk \
    --work-dir /absolute/path/to/NEW-patch-work \
    --output /absolute/path/to/NEW-unsigned.apk

Alternatively, --sources /absolute/path/to/generated/engines consumes an
existing relocated source tree. The whole tree plus app/src/main/java is first
compiled as module app for Kotlin metadata/friend classpath. Approved target
source groups are compiled with module app and JVM target 21; shared sources are
compiled once. ONLY their .class files are passed to D8 as program input. Everything else
is a D8 library. All original root dex files are read for incoming ABI checks;
only dex files that actually contain target family members are reassembled.
"""

from __future__ import annotations

import argparse
import copy
import hashlib
import io
import json
import os
from pathlib import Path
import re
import shlex
import shutil
import struct
import subprocess
import sys
import zipfile
import zlib


ROOT = Path(__file__).resolve().parents[1]
ORIGINAL_SHA256 = "4db7782f046ed3b97dc6f28944e8db02746e28414309ca19b45b3b452bee592b"
PREFIX = "com/luckycry/blackearstud/"
LEGACY_TARGETS = tuple(
    PREFIX + host + "/" + kind
    for host in ("v8080", "v8081")
    for kind in ("ui/HostSettingsScreen", "xposed/ChatQuickBarRuntime", "ui/ModuleColorForm", "config/HostSettingsStore")
)
TARGETS = LEGACY_TARGETS + tuple(
    PREFIX + host + "/ui/" + kind
    for host in ("v8080", "v8081")
    for kind in ("SettingsHome", "CapsuleSwitch", "CapsuleGeometry", "ModuleUiStyle")
)
NEW_TARGETS = tuple(target for target in TARGETS if target.endswith("/ModuleUiStyle"))
OLD_TARGETS = tuple(target for target in TARGETS if target not in NEW_TARGETS)
EXPECTED_DEX = {
    PREFIX + "v8080/ui/HostSettingsScreen": "classes10.dex",
    PREFIX + "v8081/ui/HostSettingsScreen": "classes3.dex",
    PREFIX + "v8080/xposed/ChatQuickBarRuntime": "classes7.dex",
    PREFIX + "v8081/xposed/ChatQuickBarRuntime": "classes7.dex",
    PREFIX + "v8080/ui/ModuleColorForm": "classes10.dex",
    PREFIX + "v8081/ui/ModuleColorForm": "classes3.dex",
    PREFIX + "v8080/config/HostSettingsStore": "classes8.dex",
    PREFIX + "v8081/config/HostSettingsStore": "classes6.dex",
    PREFIX + "v8080/ui/SettingsHome": "classes10.dex",
    PREFIX + "v8081/ui/SettingsHome": "classes3.dex",
    PREFIX + "v8080/ui/CapsuleSwitch": "classes10.dex",
    PREFIX + "v8081/ui/CapsuleSwitch": "classes3.dex",
    PREFIX + "v8080/ui/CapsuleGeometry": "classes10.dex",
    PREFIX + "v8081/ui/CapsuleGeometry": "classes3.dex",
    # New family has no original class: pin it to the corresponding host DEX.
    PREFIX + "v8080/ui/ModuleUiStyle": "classes10.dex",
    PREFIX + "v8081/ui/ModuleUiStyle": "classes3.dex",
}
SOURCE_GROUPS = tuple(
    (target + ".kt", (target,)) for target in LEGACY_TARGETS
) + tuple(
    (PREFIX + host + "/ui/SettingsHome.kt", (PREFIX + host + "/ui/SettingsHome",))
    for host in ("v8080", "v8081")
) + tuple(
    (PREFIX + host + "/ui/CapsuleSwitch.kt",
     (PREFIX + host + "/ui/CapsuleSwitch", PREFIX + host + "/ui/CapsuleGeometry"))
    for host in ("v8080", "v8081")
) + tuple(
    (PREFIX + host + "/ui/ModuleUiStyle.kt", (PREFIX + host + "/ui/ModuleUiStyle",))
    for host in ("v8080", "v8081")
)
DESC = r"\[*(?:L[^\s;]+;|[VZBSCIJFD])"
METHOD_REF = re.compile(r"(L[^\s;]+;)->([^\s(),]+\([^)]*\)" + DESC + r")")
FIELD_REF = re.compile(r"(L[^\s;]+;)->([^\s:(),]+:" + DESC + r")")
CLASS_REF = re.compile(r'L[^\s;"(){}\[\],]+;')
SIGNATURE = re.compile(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)$", re.I)


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def family(name):
    """Accept JVM internal names and DEX descriptors, including D8 synthetics."""
    if name.startswith("L") and name.endswith(";"):
        name = name[1:-1]
    return next((t for t in TARGETS if name == t or name.startswith(t + "$")), None)


def validate_emitted_classes(class_names, allowed_families, label="compiler"):
    """Reject any emitted class outside the source group's explicit family set."""
    for name in class_names:
        root = family(name)
        require(root in allowed_families, f"{label} emitted a non-family class: {name}")


def validate_original_family_dex(original):
    """Lock old family classes to reviewed DEXes and reject new family collisions."""
    new_targets = set(NEW_TARGETS)
    for owner, record in original.items():
        root = family(owner)
        if root is None:
            continue
        require(root not in new_targets,
                f"new family unexpectedly exists in original APK: {owner}")
        require(record["dex"] == EXPECTED_DEX[root],
                f"unexpected original family DEX: {owner} -> {record['dex']} "
                f"(expected {EXPECTED_DEX[root]})")


def run(command, log_dir, label):
    command = [str(x) for x in command]
    print("+ " + shlex.join(command), flush=True)
    with (log_dir / (label + ".log")).open("wb") as log:
        process = subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, check=False)
    require(process.returncode == 0,
            f"{label} exited {process.returncode}; inspect {log_dir / (label + '.log')}")


def argfile(path, args):
    # Both javac and kotlinc understand double-quoted paths in @argument files.
    require(all("\n" not in str(x) and "\r" not in str(x) for x in args), "newline in argument")
    path.write_text("\n".join('"' + str(x).replace("\\", "\\\\").replace('"', '\\"') + '"'
                              for x in args) + "\n", encoding="utf-8")
    return "@" + str(path)


def write_jar(output, classes, exclude_targets=False):
    count = 0
    with zipfile.ZipFile(output, "x", compression=zipfile.ZIP_STORED) as jar:
        for path in sorted(classes.rglob("*")):
            if not path.is_file():
                continue
            relative = path.relative_to(classes).as_posix()
            if exclude_targets and relative.endswith(".class") and family(relative[:-6]):
                continue
            require(path.suffix in (".class", ".kotlin_module"), f"unexpected compiler output {path}")
            info = zipfile.ZipInfo(relative, date_time=(2000, 1, 1, 0, 0, 0))
            info.external_attr = 0o100644 << 16
            jar.writestr(info, path.read_bytes())
            count += relative.endswith(".class")
    require(count > 0, f"empty class jar {output}")
    return count


def smali_record(path, dex):
    text = path.read_text(encoding="utf-8")
    match = re.search(r"^\.class[ \t]+(?:[^\n]*?[ \t]+)?(L[^\s;]+;)[ \t]*$", text, re.M)
    require(match is not None, f"missing class declaration in {path}")
    owner = match.group(1)
    parent = re.search(r"^\.super (L[^;]+;)\s*$", text, re.M)
    interfaces = re.findall(r"^\.implements (L[^;]+;)\s*$", text, re.M)
    methods = set(re.findall(r"^\.method [^\n]*?([^\s]+\([^\n]*\)[^\s]+)\s*$", text, re.M))
    fields = set(re.findall(r"^\.field [^\n]*?([^\s:]+:[^\s=]+)(?:\s*=.*)?$", text, re.M))
    return dict(owner=owner, text=text, path=path, dex=dex,
                parents=([parent.group(1)] if parent else []) + interfaces,
                methods=methods, fields=fields)


def index_smali(directory, dex):
    result = {}
    for path in sorted(directory.rglob("*.smali")):
        record = smali_record(path, dex)
        require(record["owner"] not in result, f"duplicate class {record['owner']}")
        result[record["owner"]] = record
    require(result, f"empty smali tree {directory}")
    return result


def references(record):
    # Ignore string literals and source/debug strings: these are not link refs.
    lines = []
    for line in record["text"].splitlines():
        stripped = line.strip()
        if stripped.startswith(("#", ".source", "const-string")):
            continue
        lines.append(re.sub(r'"(?:\\.|[^"\\])*"', '""', line))
    text = "\n".join(lines)
    yield from (("methods", owner, signature) for owner, signature in METHOD_REF.findall(text))
    yield from (("fields", owner, signature) for owner, signature in FIELD_REF.findall(text))
    yield from (("class", owner, "") for owner in set(CLASS_REF.findall(text)))


def classfile_record(data, label):
    """Read exact JVM descriptors/access flags, not javap text or API guesses."""
    cursor = 0

    def take(size):
        nonlocal cursor
        require(size >= 0 and cursor + size <= len(data), f"truncated classfile: {label}")
        result = data[cursor:cursor + size]
        cursor += size
        return result

    def number(size=2):
        return int.from_bytes(take(size), "big")

    require(take(4) == b"\xca\xfe\xba\xbe", f"invalid classfile magic: {label}")
    take(4)  # minor/major; support the compiler's Java 21 and Android stubs.
    count = number()
    pool = [None] * count
    index = 1
    while index < count:
        tag = number(1)
        if tag == 1:
            # JVM modified UTF-8 permits encoded NUL and unpaired surrogates.
            pool[index] = (tag, take(number()).replace(b"\xc0\x80", b"\0")
                           .decode("utf-8", errors="surrogatepass"))
        elif tag in (7, 8, 16, 19, 20):
            pool[index] = (tag, number())
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            take(4)
        elif tag in (5, 6):
            take(8)
            index += 1
            require(index < count, f"invalid wide constant: {label}")
        elif tag == 15:
            take(3)
        else:
            raise RuntimeError(f"unsupported constant pool tag {tag}: {label}")
        index += 1

    def constant(index, tag):
        require(0 < index < len(pool) and pool[index] and pool[index][0] == tag,
                f"invalid constant pool reference: {label}")
        return pool[index][1]

    def utf8(index):
        return constant(index, 1)

    def descriptor(index):
        return "L" + utf8(constant(index, 7)) + ";"

    def attributes():
        for _ in range(number()):
            utf8(number())
            take(number(4))

    access, this, parent = number(), number(), number()
    parents = ([descriptor(parent)] if parent else [])
    parents += [descriptor(number()) for _ in range(number())]
    members, member_access = {}, {}
    for kind in ("fields", "methods"):
        flags_by_signature = {}
        for _ in range(number()):
            flags, name, desc = number(), utf8(number()), utf8(number())
            signature = name + (":" if kind == "fields" else "") + desc
            require(signature not in flags_by_signature, f"duplicate JVM member: {label}")
            flags_by_signature[signature] = flags
            attributes()
        members[kind] = set(flags_by_signature)
        member_access[kind] = flags_by_signature
    attributes()
    require(cursor == len(data), f"trailing classfile bytes: {label}")
    return dict(owner=descriptor(this), parents=parents, access=access,
                external=True, member_access=member_access, **members)


class ExternalClasses:
    """Lazy, ordered lookup ONLY in the actual compilation library JARs."""

    def __init__(self, paths):
        self.archives, self.cache = [], {}
        try:
            for path in paths:
                archive = zipfile.ZipFile(path)
                self.archives.append((str(path), archive))
        except Exception:
            self.close()
            raise

    def get(self, owner):
        if owner not in self.cache:
            require(owner.startswith("L") and owner.endswith(";"), f"bad class descriptor: {owner}")
            name = owner[1:-1] + ".class"
            record = None
            for path, archive in self.archives:
                try:
                    payload = archive.read(name)
                except KeyError:
                    continue
                record = classfile_record(payload, path + "!/" + name)
                require(record["owner"] == owner, f"classfile name mismatch: {path}!/{name}")
                break
            self.cache[owner] = record
        return self.cache[owner]

    def close(self):
        for _, archive in self.archives:
            archive.close()

    def __enter__(self):
        return self

    def __exit__(self, *unused):
        self.close()


def resolves(records, kind, owner, signature, seen=None, external=None, inherited=False):
    record = records.get(owner)
    if record is None and external is not None and not owner.startswith("L" + PREFIX):
        record = external.get(owner)
    if record is None:
        return False
    if kind == "class":
        return True
    if signature in record[kind]:
        if record.get("external"):
            flags = record["member_access"][kind][signature]
            # Private/package members are not a platform inheritance escape.
            if not flags & 0x0001 and not (inherited and flags & 0x0004):
                return False
            if inherited and kind == "methods" and record["access"] & 0x0200 and flags & 0x0008:
                return False  # static interface methods are never inherited
        return True
    seen = set() if seen is None else seen
    if owner in seen:
        return False
    seen.add(owner)
    # Constructors and static/private compiler accessors cannot be inherited.
    if signature.startswith(("<init>(", "<clinit>(", "access$")):
        return False
    return any(resolves(records, kind, parent, signature, seen, external, True)
               for parent in record["parents"])


def backport_helper(owner):
    return bool(family(owner) and re.search(r"\$\$ExternalSyntheticBackport[0-9]+;$", owner))


def retain_backport_helpers(original, replacement, external):
    """Keep only stateless D8 Backport closure needed by unchanged callers."""
    retained, seeds, pending = {}, [], []
    for owner, record in original.items():
        if family(owner):
            continue
        for kind, destination, signature in references(record):
            if family(destination) and destination not in replacement:
                require(backport_helper(destination) and destination in original,
                        f"unchanged caller needs missing non-Backport family member: {owner} -> {destination}")
                seeds.append(dict(caller=owner, helper=destination, kind=kind, signature=signature))
                pending.append(destination)
    while pending:
        owner = pending.pop()
        if owner in retained:
            continue
        record = original[owner]
        text = record["text"]
        declaration = re.search(r"^\.class[^\n]*$", text, re.M).group(0).split()
        method_lines = re.findall(r"^\.method[^\n]*$", text, re.M)
        require("synthetic" in declaration and "final" in declaration
                and record["parents"] == ["Ljava/lang/Object;"] and not record["fields"]
                and method_lines and all("static" in line.split() and "synthetic" in line.split()
                                         and not re.search(r"<(?:cl)?init>\(", line)
                                         for line in method_lines),
                f"unsafe/non-stateless D8 Backport helper: {owner}")
        retained[owner] = record
        for kind, destination, signature in references(record):
            if destination.startswith("L" + PREFIX):
                # No old main/nested family logic, nor other app logic, may be
                # pulled in through an allegedly self-contained D8 backport.
                require(backport_helper(destination),
                        f"Backport helper links to app/non-Backport logic: {owner} -> {destination}")
                if destination not in replacement and destination not in retained:
                    require(destination in original, f"missing Backport closure class: {destination}")
                    pending.append(destination)
            else:
                require(resolves({}, kind, destination, signature, external=external),
                        f"unresolved external Backport dependency: {owner} -> {destination}->{signature}")
    return retained, seeds


def audit_abi(original, replacement, external=None, retained_helpers=None):
    retained_helpers = retained_helpers or {}
    combined = {k: v for k, v in original.items() if not family(k)}
    require(not (combined.keys() & replacement.keys()), "replacement collides with retained class")
    require(not (retained_helpers.keys() & replacement.keys()), "Backport/replacement class collision")
    combined.update(replacement)
    combined.update(retained_helpers)
    errors = []
    checked_incoming = checked_outgoing = 0
    for owner, record in original.items():
        if family(owner):
            continue
        for kind, destination, signature in references(record):
            if family(destination):
                checked_incoming += 1
                if not resolves(combined, kind, destination, signature, external=external):
                    errors.append(f"incoming {owner} -> {destination}->{signature} ({kind})")
    for owner, record in (replacement | retained_helpers).items():
        for kind, destination, signature in references(record):
            if not destination.startswith("L" + PREFIX):
                continue
            checked_outgoing += 1
            if not resolves(combined, kind, destination, signature, external=external):
                errors.append(f"outgoing {owner} -> {destination}->{signature} ({kind})")
    require(not errors, "ABI audit failed (no APK published):\n" + "\n".join(errors[:80]))
    return dict(incomingReferences=checked_incoming, outgoingReferences=checked_outgoing)


def central_records(data):
    # Classic single-disk ZIP only. Reject ZIP64/SFX rather than rewrite it.
    end = data.rfind(b"PK\x05\x06", max(0, len(data) - 65557))
    require(end >= 0 and end + 22 <= len(data), "missing ZIP end record")
    disk, cd_disk, n_disk, count, size, start, comment_size = struct.unpack_from("<4H2LH", data, end + 4)
    require(end + 22 + comment_size == len(data), "ambiguous ZIP end/trailing bytes")
    require(disk == cd_disk == 0 and n_disk == count and count < 65535,
            "multi-disk/ZIP64 not supported")
    require(start + size == end, "non-classic ZIP central directory")
    records = []
    cursor = start
    for _ in range(count):
        require(data[cursor:cursor + 4] == b"PK\x01\x02", "bad central record")
        name_size, extra_size, note_size = struct.unpack_from("<3H", data, cursor + 28)
        length = 46 + name_size + extra_size + note_size
        records.append(data[cursor:cursor + length])
        cursor += length
    require(cursor == end, "central directory size mismatch")
    return start, data[end + 22:], records


def raw_entries(data):
    start, comment, central = central_records(data)
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        infos = archive.infolist()
    require(len({x.filename for x in infos}) == len(infos), "duplicate ZIP names")
    require(len(infos) == len(central), "ZIP entry count mismatch")
    signing_start = start
    if start >= 24 and data[start - 16:start] == b"APK Sig Block 42":
        length = struct.unpack_from("<Q", data, start - 24)[0]
        signing_start = start - length - 8
        require(0 <= signing_start <= start - 32, "bad APK Signing Block size")
        require(struct.unpack_from("<Q", data, signing_start)[0] == length,
                "APK Signing Block sizes disagree")
    order = sorted(infos, key=lambda info: info.header_offset)
    require(order and order[0].header_offset == 0, "SFX/empty ZIP not supported")
    ends = {item.header_offset: (order[i + 1].header_offset if i + 1 < len(order) else signing_start)
            for i, item in enumerate(order)}
    result = {}
    for info, record in zip(infos, central):
        begin, end = info.header_offset, ends[info.header_offset]
        require(data[begin:begin + 4] == b"PK\x03\x04" and begin < end, "invalid local record")
        require(not info.flag_bits & 1, "encrypted ZIP entries unsupported")
        name_size, extra_size = struct.unpack_from("<2H", data, begin + 26)
        payload_end = begin + 30 + name_size + extra_size + info.compress_size
        require(payload_end <= end, "overlapping ZIP entries")
        require(info.file_size < 0xffffffff and info.compress_size < 0xffffffff, "ZIP64 entry")
        require(struct.unpack_from("<L", record, 42)[0] == begin, "ZIP offset mismatch")
        result[info.filename] = dict(info=info, local=data[begin:end], central=record)
    return result, comment


def serialized_entry(info, payload):
    buffer = io.BytesIO()
    info = copy.copy(info)
    require(info.compress_type in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED),
            "unsupported DEX compression")
    with zipfile.ZipFile(buffer, "w", allowZip64=False) as archive:
        archive.writestr(info, payload)
    entries, _ = raw_entries(buffer.getvalue())
    return entries[info.filename]


def patch_zip(original_data, replacements):
    entries, comment = raw_entries(original_data)
    require(set(replacements) <= entries.keys(), "attempt to add a new ZIP name")
    output = io.BytesIO()
    central = []
    kept, removed = [], []
    alignment_padding = 0
    # Preserve local-record order as well as each untouched local record.
    offsets = {}
    for name in sorted(entries, key=lambda n: entries[n]["info"].header_offset):
        entry = entries[name]
        if SIGNATURE.fullmatch(name):
            removed.append(name)
            continue
        if name in replacements:
            entry = serialized_entry(entry["info"], replacements[name])
        else:
            kept.append(name)
        if entry["info"].compress_type == zipfile.ZIP_STORED:
            name_size, extra_size = struct.unpack_from("<2H", entry["local"], 26)
            alignment = 16384 if name.endswith(".so") else 4
            padding = -(output.tell() + 30 + name_size + extra_size) % alignment
            require(output.tell() != 0 or padding == 0,
                    "first ZIP payload is not aligned; cannot preserve its original local header")
            output.write(b"\0" * padding)
            alignment_padding += padding
        offsets[name] = output.tell()
        output.write(entry["local"])
        entries[name] = entry
    start = output.tell()
    # Retain the independent central-directory ordering too.
    for name, entry in entries.items():
        if name not in offsets:
            continue
        record = bytearray(entry["central"])
        require(offsets[name] < 0xffffffff, "ZIP64 output required")
        struct.pack_into("<L", record, 42, offsets[name])
        central.append(record)
        output.write(record)
    size = output.tell() - start
    require(len(central) < 65535 and start < 0xffffffff and size < 0xffffffff, "ZIP64 output required")
    output.write(struct.pack("<4s4H2LH", b"PK\x05\x06", 0, 0, len(central), len(central),
                             size, start, len(comment)))
    output.write(comment)
    data = output.getvalue()
    after, after_comment = raw_entries(data)
    before, _ = raw_entries(original_data)
    require(after_comment == comment, "ZIP comment changed")
    with zipfile.ZipFile(io.BytesIO(original_data)) as old, zipfile.ZipFile(io.BytesIO(data)) as new:
        require(new.testzip() is None, "output ZIP CRC failure")
        for name in kept:
            old_span, new_span = before[name]["local"], after[name]["local"]
            require(new_span.startswith(old_span) and not any(new_span[len(old_span):]),
                    f"original local record changed: {name}")
            a, b = bytearray(after[name]["central"]), bytearray(before[name]["central"])
            a[42:46] = b[42:46] = b"\0" * 4
            require(a == b and old.read(name) == new.read(name), f"entry metadata/content changed: {name}")
        for name, payload in replacements.items():
            require(new.read(name) == payload, f"replacement mismatch: {name}")
        for name, entry in after.items():
            if entry["info"].compress_type == zipfile.ZIP_STORED:
                name_size, extra_size = struct.unpack_from("<2H", entry["local"], 26)
                payload_offset = entry["info"].header_offset + 30 + name_size + extra_size
                alignment = 16384 if name.endswith(".so") else 4
                require(payload_offset % alignment == 0, f"unaligned stored payload: {name}")
    return data, dict(bytePreservedOriginalLocalRecords=len(kept),
                     byteIdenticalLocalEntrySpans=sum(after[n]["local"] == before[n]["local"] for n in kept),
                     removedJarSignatures=removed, alignmentPaddingBytes=alignment_padding,
                     storedAlignment=4, nativeLibraryAlignment=16384,
                     apkSigningBlockRemoved=True, replacedEntries=sorted(replacements))


def validate_dex(data, name):
    require(data[:4] == b"dex\n" and data[7] == 0, f"invalid DEX header: {name}")
    require(struct.unpack_from("<L", data, 32)[0] == len(data), f"DEX size mismatch: {name}")
    require(data[12:32] == hashlib.sha1(data[32:]).digest(), f"DEX SHA1 mismatch: {name}")
    require(struct.unpack_from("<L", data, 8)[0] == zlib.adler32(data[12:]) & 0xffffffff,
            f"DEX Adler32 mismatch: {name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--input", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--work-dir", required=True, type=Path)
    source_group = parser.add_mutually_exclusive_group(required=True)
    source_group.add_argument("--sources", type=Path, help="existing relocated generated source tree")
    source_group.add_argument("--generate", action="store_true", help="run locked generator inside NEW work-dir")
    parser.add_argument("--project", type=Path, default=ROOT)
    parser.add_argument("--env", type=Path, default=ROOT.parent / "blackearstud-build-env")
    parser.add_argument("--smali-jars", type=Path,
                        default=ROOT.parent / "blackearstud-apkfix.eWAz7P/tools/usr/share/java")
    parser.add_argument("--android-jar", type=Path)
    parser.add_argument("--d8-jar", type=Path)
    parser.add_argument("--java", default="/usr/bin/java")
    parser.add_argument("--javac", default="/usr/bin/javac")
    parser.add_argument("--heap", default="3g")
    parser.add_argument("--expected-sha256", default=ORIGINAL_SHA256)
    args = parser.parse_args()
    source_apk = args.input.resolve(strict=True)
    output, work = args.output.absolute(), args.work_dir.absolute()
    require(not output.exists() and not output.is_symlink(), "--output must be a NEW file")
    require(not work.exists() and not work.is_symlink(), "--work-dir must be a NEW directory")
    require(output.resolve() != source_apk and work.resolve() != source_apk, "original APK is read-only")
    require(not output.resolve().is_relative_to(work.resolve()), "keep --output outside --work-dir")
    original_data = source_apk.read_bytes()
    original_hash = sha(original_data)
    require(original_hash == args.expected_sha256, f"original APK SHA256 mismatch: {original_hash}")
    raw_entries(original_data)  # Reject unsupported containers before compiling.
    env, project = args.env.resolve(), args.project.resolve()
    lib = env / "lib"
    android = (args.android_jar or env / "android-sdk/platforms/android-37.0/android.jar").resolve()
    d8 = (args.d8_jar or env / "android-sdk/build-tools/37.0.0/lib/d8.jar").resolve()
    compile_libs = [android] + [lib / name for name in (
        "libxposed-api-102.0.0.jar", "kotlin-stdlib-2.4.20.jar",
        "kotlinx-coroutines-core-jvm-1.10.2.jar", "kotlinx-coroutines-android-1.10.2.jar",
        "annotations-13.0.jar", "json-20250517.jar")]
    compiler_libs = [lib / name for name in (
        "kotlin-compiler-embeddable-2.4.20.jar", "kotlin-stdlib-2.4.20.jar",
        "kotlin-script-runtime-2.4.20.jar", "kotlin-reflect-1.6.10.jar",
        "kotlin-daemon-embeddable-2.4.20.jar", "kotlinx-coroutines-core-jvm-1.8.0.jar",
        "annotations-13.0.jar")]
    smali_libs = [args.smali_jars.resolve() / (name + ".jar") for name in
                  ("smali", "baksmali", "dexlib2", "smali-util", "antlr3-runtime", "guava", "jsr305")]
    smali_libs.append(env / "android-sdk/cmdline-tools/latest/lib/external/com/beust/jcommander/1.64/jcommander-1.64.jar")
    for path in set(compile_libs + compiler_libs + smali_libs + [d8]):
        require(path.is_file(), f"missing tool/library: {path}")
    for binary in (args.java, args.javac):
        require(shutil.which(binary), f"missing executable: {binary}")
    work.mkdir(parents=True)
    logs = work / "logs"
    logs.mkdir()
    java = [args.java, "-Xmx" + args.heap]
    compiler = java + ["-cp", os.pathsep.join(map(str, compiler_libs)), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler"]
    smali_java = java + ["-cp", os.pathsep.join(map(str, smali_libs))]
    if args.generate:
        sources = work / "engines"
        run([sys.executable, project / "tools/generate-engines.py", "--output", sources], logs, "generate")
    else:
        sources = args.sources.resolve(strict=True)
    source_roots = [project / "app/src/main/java", sources]
    all_sources = sorted({p.resolve() for root in source_roots for p in root.rglob("*")
                          if p.suffix in (".kt", ".java") and p.is_file()})
    require(all_sources, "no source files")
    selected_groups = [(sources / relative, allowed) for relative, allowed in SOURCE_GROUPS]
    for path, allowed in selected_groups:
        require(path.is_file(), f"missing target source: {path}")
        package = re.search(r"^package\s+([^\s;]+)", path.read_text(encoding="utf-8"), re.M)
        expected_packages = {target.rsplit("/", 1)[0] for target in allowed}
        require(len(expected_packages) == 1 and package
                and package.group(1).replace(".", "/") == next(iter(expected_packages)),
                f"source has wrong relocated package: {path}")
    source_hashes = {str(p): sha(p.read_bytes()) for p in all_sources}
    base = work / "classpath-classes"
    base.mkdir()
    compile_cp = os.pathsep.join(map(str, compile_libs))
    kotlin_options = ["-no-stdlib", "-no-reflect", "-no-jdk", "-module-name", "app", "-jvm-target", "21"]
    basis_args = kotlin_options + ["-classpath", compile_cp, "-d", base] + all_sources
    run(compiler + [argfile(work / "basis-kotlinc.args", basis_args)], logs, "basis-kotlinc")
    java_sources = [p for p in all_sources if p.suffix == ".java"]
    if java_sources:
        javac_args = ["-proc:none", "--release", "21", "-encoding", "UTF-8", "-classpath",
                      str(base) + os.pathsep + compile_cp, "-d", base] + java_sources
        run([args.javac, argfile(work / "basis-javac.args", javac_args)], logs, "basis-javac")
    library_jar = work / "support-library.jar"
    support_count = write_jar(library_jar, base, exclude_targets=True)
    program = work / "program-classes"
    program.mkdir()
    for i, (path, allowed) in enumerate(selected_groups):
        destination = work / f"target-{i}-classes"
        destination.mkdir()
        target_args = kotlin_options + ["-classpath", str(base) + os.pathsep + compile_cp,
                                        "-Xfriend-paths=" + str(base), "-d", destination, path]
        run(compiler + [argfile(work / f"target-{i}-kotlinc.args", target_args)], logs, f"target-{i}-kotlinc")
        emitted = list(destination.rglob("*.class"))
        require(emitted, f"target compiler emitted no classes: {path}")
        emitted_names = [cls.relative_to(destination).as_posix()[:-6] for cls in emitted]
        validate_emitted_classes(emitted_names, set(allowed), f"{path}")
        for cls in emitted:
            relative = cls.relative_to(destination)
            dest = program / relative
            require(not dest.exists(), f"duplicate program class: {relative}")
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(cls, dest)
    program_jar = work / "targets-only.jar"
    program_count = write_jar(program_jar, program)
    d8_dir = work / "new-dex"
    d8_dir.mkdir()
    d8_args = java + ["-cp", d8, "com.android.tools.r8.D8", "--release", "--min-api", "26",
                      "--output", d8_dir]
    for path in compile_libs + [library_jar]:
        d8_args += ["--lib", path]
    run(d8_args + [program_jar], logs, "d8-targets-only")
    original = {}
    original_dirs = {}
    with zipfile.ZipFile(io.BytesIO(original_data)) as apk:
        dex_names = sorted(n for n in apk.namelist() if re.fullmatch(r"classes(?:[2-9]|[1-9][0-9]+)?\.dex", n))
        require(dex_names, "no root DEX entries")
        for i, name in enumerate(dex_names):
            data = apk.read(name)
            validate_dex(data, name)
            dex_path = work / name
            dex_path.write_bytes(data)
            tree = work / "original-smali" / name.removesuffix(".dex")
            run(smali_java + ["org.jf.baksmali.Main", "disassemble", "--api", "35", "--output", tree,
                              dex_path], logs, f"original-baksmali-{i}")
            records = index_smali(tree, name)
            require(not (records.keys() & original.keys()), f"duplicate class across original DEX: {name}")
            original.update(records)
            original_dirs[name] = tree
    replacement = {}
    for i, dex_path in enumerate(sorted(d8_dir.glob("*.dex"))):
        validate_dex(dex_path.read_bytes(), str(dex_path))
        tree = work / "replacement-smali" / dex_path.stem
        run(smali_java + ["org.jf.baksmali.Main", "disassemble", "--api", "35", "--output", tree,
                          dex_path], logs, f"new-baksmali-{i}")
        records = index_smali(tree, "new")
        require(not (records.keys() & replacement.keys()), "duplicate replacement class")
        require(all(family(k) for k in records), "D8 emitted a non-target class; refusing to merge")
        replacement.update(records)
    require(replacement, "D8 emitted no DEX classes")
    for target in OLD_TARGETS:
        require("L" + target + ";" in original,
                f"missing old primary class: {target}")
    for target in TARGETS:
        require("L" + target + ";" in replacement,
                f"missing new primary class: {target}")
    validate_original_family_dex(original)
    with ExternalClasses(compile_libs) as external:
        retained_helpers, helper_seeds = retain_backport_helpers(original, replacement, external)
        abi = audit_abi(original, replacement, external, retained_helpers)
        abi["externalClassfilesRead"] = sum(record is not None for record in external.cache.values())
    mapping = {target: original["L" + target + ";"]["dex"] for target in OLD_TARGETS}
    require(mapping == {target: EXPECTED_DEX[target] for target in OLD_TARGETS},
            f"unexpected original primary class DEX mapping: {mapping}")
    mapping.update({target: EXPECTED_DEX[target] for target in NEW_TARGETS})
    changed = {r["dex"] for owner, r in original.items() if family(owner)}
    require(changed == set(EXPECTED_DEX.values()),
            f"target families unexpectedly span other DEX files: {changed}")
    patched = {}
    class_report = {}
    for i, name in enumerate(sorted(changed)):
        merged_tree = work / "merged-smali" / name.removesuffix(".dex")
        merged_tree.mkdir(parents=True)
        expected = {}
        for owner, record in original.items():
            if record["dex"] == name and (not family(owner) or owner in retained_helpers):
                relative = record["path"].relative_to(original_dirs[name])
                dest = merged_tree / relative
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(record["path"], dest)
                expected[owner] = record
        for owner, record in replacement.items():
            # Keep existing class locations; new synthetic/nested classes go
            # beside their primary class. Families can span multiple DEX files.
            destination_dex = original[owner]["dex"] if owner in original else mapping[family(owner)]
            if destination_dex != name:
                continue
            dest = merged_tree / (owner[1:-1] + ".smali")
            dest.parent.mkdir(parents=True, exist_ok=True)
            require(not dest.exists(), f"merged class collision: {owner}")
            shutil.copyfile(record["path"], dest)
            expected[owner] = record
        dex_path = work / ("patched-" + name)
        run(smali_java + ["org.jf.smali.Main", "assemble", "--api", "35", "--output", dex_path,
                          merged_tree], logs, f"smali-assemble-{i}")
        data = dex_path.read_bytes()
        validate_dex(data, name)
        check_tree = work / "verify-smali" / name.removesuffix(".dex")
        run(smali_java + ["org.jf.baksmali.Main", "disassemble", "--api", "35", "--output", check_tree,
                          dex_path], logs, f"verify-baksmali-{i}")
        verified = index_smali(check_tree, name)
        require(verified.keys() == expected.keys(), f"class set changed during DEX assembly: {name}")
        for owner, record in verified.items():
            require(record["text"] == expected[owner]["text"],
                    f"smali round-trip differs (refusing output): {owner}; inspect {check_tree}")
        patched[name] = data
        class_report[name] = dict(retained=sum(k not in replacement for k in verified),
                                 replaced=sum(k in replacement for k in verified),
                                 retainedBackportHelpers=sorted(k for k in verified if k in retained_helpers),
                                 sha256=sha(data))
    # Do not publish a mixture if the main thread edited sources while compiling.
    require(all(p.is_file() and sha(p.read_bytes()) == source_hashes[str(p)] for p in all_sources),
            "source changed during build; rerun with a fresh work-dir")
    require(sha(source_apk.read_bytes()) == original_hash, "original APK changed during build")
    unsigned, zip_report = patch_zip(original_data, patched)
    candidate = work / "candidate-unsigned.apk"
    candidate.write_bytes(unsigned)
    report = dict(original=str(source_apk), originalSha256=original_hash, output=str(output),
                  outputSha256=sha(unsigned), primaryClassDex=mapping, classes=class_report,
                  supportClassCount=support_count, programClassCount=program_count,
                   replacementDexClassCount=len(replacement), abi=abi, zip=zip_report,
                   retainedBackportHelpers=[dict(owner=k, dex=v["dex"], sha256=sha(v["path"].read_bytes()))
                                            for k, v in sorted(retained_helpers.items())],
                   backportIncomingSeeds=helper_seeds,
                  sourceHashes=source_hashes, signed=False,
                   nextStep="Already payload-aligned. Run apksigner with your own key; verify signature and device behavior. "
                   "The local debug key differs from the original certificate: this is not an in-place update.")
    report_path = work / "PATCH-REPORT.json"
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    output.parent.mkdir(parents=True, exist_ok=True)
    # Exclusive create: never overwrite the original, an old result or a symlink.
    with output.open("xb") as stream:
        stream.write(unsigned)
    print("PASS unsigned APK:", output)
    print("SHA256:", report["outputSha256"])
    print("Replaced DEX entries:", ", ".join(sorted(patched)))
    print("Report:", report_path)
    print("ALIGNED BUT UNSIGNED; sign/verify before installation. Original APK was not modified.")


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, zipfile.BadZipFile) as error:
        print("ERROR:", error, file=sys.stderr)
        sys.exit(1)
