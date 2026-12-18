#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd -- "$(dirname -- "$0")/.." && pwd)
ECJ=${1:?Usage: bash tests/run-core-tests.sh /path/to/ecj.jar}
OUT=$(mktemp -d "${TMPDIR:-/tmp}/blackearstud-tests-XXXXXX")
java -jar "$ECJ" -21 -d "${OUT:?}" \
    "$ROOT"/app/src/main/java/com/luckycry/blackearstud/core/*.java \
    "$ROOT"/tests/*.java
java -cp "${OUT:?}" GameEmojiRulesTest
java -cp "${OUT:?}" TextFoldRulesTest
java -cp "${OUT:?}" GameSequenceStateTest
java -cp "${OUT:?}" BridgeFailureRulesTest
java -cp "${OUT:?}" RecallNoticeRulesTest
printf 'Compiled test classes: %s\n' "$OUT"
