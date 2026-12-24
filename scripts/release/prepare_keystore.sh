#!/usr/bin/env bash
# Checks that the signing key can be used, then writes the keystore.properties
# that app/build.gradle.kts reads. Nothing secret is printed.
#
# Environment: KEYSTORE_FILE (absolute path), KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD.
set -euo pipefail

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
output=${1:-$root/keystore.properties}
: "${KEYSTORE_FILE:?}" "${KEYSTORE_PASSWORD:?}" "${KEY_ALIAS:?}" "${KEY_PASSWORD:?}"

# A certificate request is the shortest way to use the private key itself: a wrong
# password or alias shows here and not at the end of the build.
if ! message=$(keytool -certreq -keystore "$KEYSTORE_FILE" -alias "$KEY_ALIAS" \
  -storepass:env KEYSTORE_PASSWORD -keypass:env KEY_PASSWORD -file /dev/null 2>&1); then
  echo "error: the signing key cannot be used. Check the four ANDROID_* secrets (docs/RELEASES.md)." >&2
  echo "$message" | head -n 3 >&2
  exit 1
fi

umask 077
python3 - "$output" <<'PY'
import os
import sys


def escaped(value: str) -> str:
    """Escapes a value for java.util.Properties, which reads ISO-8859-1."""
    result = ""
    for unit in memoryview(value.encode("utf-16-le")).cast("H"):
        char = chr(unit)
        result += f"\\u{unit:04x}" if char in "\\ " or not 0x20 <= unit < 0x7F else char
    return result


with open(sys.argv[1], "w", encoding="ascii", newline="\n") as file:
    for key, variable in (
        ("storeFile", "KEYSTORE_FILE"),
        ("storePassword", "KEYSTORE_PASSWORD"),
        ("keyAlias", "KEY_ALIAS"),
        ("keyPassword", "KEY_PASSWORD"),
    ):
        file.write(f"{key}={escaped(os.environ[variable])}\n")
PY
