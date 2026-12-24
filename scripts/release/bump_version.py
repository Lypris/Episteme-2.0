#!/usr/bin/env python3
"""Raises BUILD_NUMBER and FORK_VERSION_CODE by one in gradle.properties."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

sys.dont_write_bytecode = True  # run by hand: leave no __pycache__ in the repository

from version_info import ROOT, read_version


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    root = parser.parse_args().root

    before = read_version(root)  # also checks that each key is there exactly once
    path = root / "gradle.properties"
    # Bytes, so that the line endings and everything else stay as they are.
    content = re.sub(
        rb"(?m)^(BUILD_NUMBER|FORK_VERSION_CODE)=(\d+)",
        lambda m: m[1] + b"=" + str(int(m[2]) + 1).encode(),
        path.read_bytes(),
    )
    path.write_bytes(content)
    after = read_version(root)

    print(f"{before['version_name']} ({before['version_code']}) -> {after['version_name']} ({after['version_code']})")
    print(f"Next: add the section \"## {after['version_name']}\" at the top of CHANGELOG-shiroikuma.md")


if __name__ == "__main__":
    main()
