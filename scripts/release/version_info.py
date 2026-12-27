#!/usr/bin/env python3
"""Prints the version of the next release, read from the Gradle files.

The output is `key=value` lines, the format of $GITHUB_OUTPUT. The version is
computed as in app/build.gradle.kts:
"<upstream>+<BUILD_NUMBER on 3 digits>.<EPISTEME2_REVISION>".
The release workflow compares the result with the built APK, so a change of
that rule in Gradle cannot go unnoticed.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
# The bare tags ("1.0.62+001") belong to the fork this one is based on.
TAG_PREFIX = "episteme2-"


def only_match(pattern: str, text: str, what: str) -> str:
    found = re.findall(pattern, text, re.MULTILINE)
    if len(found) != 1:
        sys.exit(f"error: expected exactly one {what}, found {len(found)}")
    return found[0]


def read_version(root: Path = ROOT) -> dict[str, str]:
    properties = (root / "gradle.properties").read_text(encoding="utf-8")
    gradle = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
    build = only_match(r"^BUILD_NUMBER=(\d+)\s*$", properties, "BUILD_NUMBER in gradle.properties")
    code = only_match(r"^FORK_VERSION_CODE=(\d+)\s*$", properties, "FORK_VERSION_CODE in gradle.properties")
    revision = only_match(r"^EPISTEME2_REVISION=(\d+)\s*$", properties, "EPISTEME2_REVISION in gradle.properties")
    upstream = only_match(
        r'^\s*versionName = "([0-9][0-9.]*)"\s*$', gradle, "literal versionName in app/build.gradle.kts"
    )
    package = only_match(r'^\s*applicationId = "([^"]+)"\s*$', gradle, "applicationId in app/build.gradle.kts")
    name = f"{upstream}+{int(build):03d}.{int(revision)}"
    return {
        "version_name": name,
        "version_code": code,
        "package": package,
        "tag": TAG_PREFIX + name,
        "apk_name": f"Episteme-2.0_{name}_arm64-v8a.apk",
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    for key, value in read_version(parser.parse_args().root).items():
        print(f"{key}={value}")
