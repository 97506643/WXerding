#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
GRADLE_CACHE_DIR="${GRADLE_CACHE_DIR:-/root/.gradle/caches/modules-2/files-2.1}"
JSON_JAR="${JSON_JAR:-/root/workspace/blackearstud-build-env/lib/json-20250517.jar}"
APK="${APK:-$ROOT/app/build/outputs/apk/release/app-release-unsigned.apk}"

if [[ ! -d "$GRADLE_CACHE_DIR" ]]; then
    printf 'Missing Gradle dependency cache: %s\n' "$GRADLE_CACHE_DIR" >&2
    exit 2
fi
if [[ ! -f "$JSON_JAR" ]]; then
    printf 'Missing org.json runtime JAR: %s\n' "$JSON_JAR" >&2
    exit 2
fi
if [[ ! -f "$APK" ]]; then
    printf 'Missing built APK: %s\n' "$APK" >&2
    exit 2
fi

cd "$ROOT"
export PYTHONDONTWRITEBYTECODE=1
python3 tools/generate-engines.py --check
host=()
if [[ -n "${WX_DEX80:-}" ]]; then host+=(--dex80 "$WX_DEX80"); fi
if [[ -n "${WX_DEX81:-}" ]]; then host+=(--dex81 "$WX_DEX81"); fi
for suite in lists alerts posts interactions; do
    python3 "tests/verify-cf-$suite.py" "${host[@]}"
done
python3 engines/v8080/tests/verify-close-friends.py
python3 engines/v8080/tests/verify-host-settings-source.py
for engine in v8080 v8081; do
    python3 engines/v8080/tests/verify-close-friends-jvm.py \
        --engine "$engine" --cache "$GRADLE_CACHE_DIR" --json-jar "$JSON_JAR"
done
python3 engines/v8080/tests/verify-local-settings.py \
    --cache "$GRADLE_CACHE_DIR" --json-jar "$JSON_JAR"
# The previous two legacy scripts cover the pinned baseline. Exercise the actual
# generated stores and shake callbacks too; the Android/host boundary is simulated.
python3 -B tests/verify-generated-runtime.py --settings-only \
    --cache "$GRADLE_CACHE_DIR" --json-jar "$JSON_JAR"
python3 engines/v8080/tests/verify-close-friends-apk.py "$APK"
python3 -B tests/verify-packaged-engines.py --apk "$APK"
