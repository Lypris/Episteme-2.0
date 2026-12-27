#!/usr/bin/env python3
"""Raises the version of the next release in gradle.properties.

Without option: our next release on the same ShiroiKuma0 release (1.0.62+001.1 -> 1.0.62+001.2).
With --fork 13, after merging the ShiroiKuma0 release +013: 1.0.62+001.2 -> 1.0.62+013.1.
The version code goes up by one each time.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

sys.dont_write_bytecode = True  # run by hand: leave no __pycache__ in the repository

from version_info import ROOT, read_version


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--fork", type=int, metavar="N", help="number of the ShiroiKuma0 release just merged")
    parser.add_argument("--root", type=Path, default=ROOT)
    args = parser.parse_args()
    if args.fork is not None and not 0 <= args.fork <= 999:
        parser.error("--fork takes the number after the +, for example 13 for 1.0.62+013")

    before = read_version(args.root)  # also checks that each key is there exactly once
    path = args.root / "gradle.properties"

    def raised(match: re.Match[bytes]) -> bytes:
        key, value = match[1], int(match[2]) + 1
        if key == b"BUILD_NUMBER":
            value = value - 1 if args.fork is None else args.fork
        elif key == b"EPISTEME2_REVISION" and args.fork is not None:
            value = 1
        return key + b"=" + str(value).encode()

    # Bytes, so that the line endings and everything else stay as they are.
    path.write_bytes(
        re.sub(rb"(?m)^(BUILD_NUMBER|FORK_VERSION_CODE|EPISTEME2_REVISION)=(\d+)", raised, path.read_bytes())
    )
    after = read_version(args.root)

    print(f"{before['version_name']} ({before['version_code']}) -> {after['version_name']} ({after['version_code']})")
    print(f"Next: add the section \"## {after['version_name']}\" at the top of CHANGELOG-shiroikuma.md")


if __name__ == "__main__":
    main()
