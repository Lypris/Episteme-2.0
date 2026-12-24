#!/usr/bin/env python3
"""Refuses an APK that is not the release we meant to build.

Checks the signature (scheme v2 or v3), the package, the version, the ABI and
that the APK is not debuggable, then prints its SHA-256 and the SHA-256 of the
signing certificate as `key=value` lines, the format of $GITHUB_OUTPUT.
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import subprocess
import sys
from pathlib import Path


def build_tools() -> Path:
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not sdk:
        sys.exit("error: ANDROID_HOME is not set")
    stable = [p for p in Path(sdk, "build-tools").iterdir() if re.fullmatch(r"[\d.]+", p.name)]
    if not stable:
        sys.exit(f"error: no build-tools in {sdk}")
    return max(stable, key=lambda p: [int(n) for n in p.name.split(".")])


def run(tool: str, *args: str) -> str:
    base = build_tools() / tool
    # The suffixes are for a run on Windows.
    path = next((p for p in (base, base.with_suffix(".exe"), base.with_suffix(".bat")) if p.is_file()), None)
    if path is None:
        sys.exit(f"error: {base} not found")
    result = subprocess.run([str(path), *args], capture_output=True, text=True, encoding="utf-8", errors="replace")
    if result.returncode != 0:
        sys.exit(f"error: {tool} failed on the APK:\n{result.stdout}{result.stderr}")
    return result.stdout


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--package", required=True)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--version-code", required=True)
    args = parser.parse_args()
    problems: list[str] = []

    signature = run("apksigner", "verify", "--verbose", "--print-certs", str(args.apk))
    if not re.search(r"^Verified using v(2|3|3\.1) scheme .*: true\s*$", signature, re.MULTILINE):
        problems.append("no APK signature of scheme v2 or v3")
    certificates = set(re.findall(r"certificate SHA-256 digest: ([0-9a-f]{64})", signature))
    if len(certificates) != 1:
        problems.append(f"expected one signing certificate, found {len(certificates)}")

    badging = run("aapt2", "dump", "badging", str(args.apk))
    package = re.search(r"^package: name='([^']*)' versionCode='([^']*)' versionName='([^']*)'", badging, re.MULTILINE)
    found = package.groups() if package else ("?", "?", "?")
    expected = (args.package, args.version_code, args.version_name)
    for label, want, got in zip(("package", "versionCode", "versionName"), expected, found):
        if want != got:
            problems.append(f"{label} is {got}, expected {want}")
    if re.search(r"^application-debuggable", badging, re.MULTILINE):
        problems.append("the APK is debuggable")
    abis = re.search(r"^native-code: (.*)$", badging, re.MULTILINE)
    if not abis or abis[1].split() != ["'arm64-v8a'"]:
        problems.append(f"native code is {abis[1].strip() if abis else 'missing'}, expected only 'arm64-v8a'")

    if problems:
        sys.exit("error: this APK must not be published:\n" + "\n".join(f"- {p}" for p in problems))

    with args.apk.open("rb") as apk:
        print(f"sha256={hashlib.file_digest(apk, 'sha256').hexdigest()}")
    # Same notation as keytool, to compare the two at a glance.
    print(f"certificate={bytes.fromhex(certificates.pop()).hex(':').upper()}")


if __name__ == "__main__":
    main()
