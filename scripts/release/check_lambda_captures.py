#!/usr/bin/env python3
"""The lambda-capture check of the Gradle task buildApk, for assembleOssRelease.

A lambda's captures become the arguments of one constructor, and a method takes
at most 255 argument words. Past the limit R8 says nothing and Android rejects
the class at run time, so the app crashes on opening a reader. The workflow does
not use buildApk because that task also raises the version. Keep the rule and
the limit equal to those in app/build.gradle.kts.
"""

from __future__ import annotations

import argparse
import re
import sys
from collections import Counter

LIMIT = 250
CAPTURE = re.compile(r"^\s+(\S+) \S+\.f\$\d+ -> \S+$")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mapping")
    words: Counter[str] = Counter()
    owner = ""
    with open(parser.parse_args().mapping, encoding="utf-8") as mapping:
        for line in mapping:
            line = line.rstrip("\r\n")
            if line and not line[0].isspace() and line[0] != "#":
                owner = line.split(" -> ")[0]
            elif match := CAPTURE.match(line):
                words[owner] += 2 if match[1] in ("long", "double") else 1

    # One more word for the receiver.
    worst = [(name, count + 1) for name, count in words.most_common(3)]
    if not worst:
        sys.exit("error: no lambda capture found in the R8 mapping; its format must have changed")
    for name, count in worst:
        print(f"lambda captures: {count}/255 words  {name}")
    if worst[0][1] > LIMIT:
        sys.exit(f"error: {worst[0][0]} captures {worst[0][1]} words, the limit is {LIMIT}. Bundle captured locals.")


if __name__ == "__main__":
    main()
