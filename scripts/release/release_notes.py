#!/usr/bin/env python3
"""Writes the notes of a GitHub release from CHANGELOG-shiroikuma.md.

With --check, only makes sure that the changelog has a section for the version.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

from version_info import ROOT

NOTES = """\
## Installation

1. Sur la tablette, téléchargez `{apk}` (plus bas, dans « Assets »).
2. Ouvrez le fichier et autorisez votre navigateur à installer des applications si Android le demande.
3. L'application se met à jour en gardant la bibliothèque, à condition que la version installée soit signée avec la même clé. Si Android annonce un conflit, **ne désinstallez pas** l'application avant d'avoir exporté une sauvegarde.

Appareils ARM 64 bits (arm64-v8a), Android 8.0 ou plus récent.

- SHA-256 du fichier : `{sha256}`
- SHA-256 du certificat de signature : `{certificate}`

## Nouveautés de {version}

{section}
"""


def changelog_section(changelog: str, version: str) -> str:
    lines = changelog.splitlines()
    heading = re.compile(rf"## {re.escape(version)}(\s|$)")
    start = next((i for i, line in enumerate(lines) if heading.match(line)), None)
    if start is None:
        sys.exit(f'error: CHANGELOG-shiroikuma.md has no section "## {version}". Add it, merge it, then run again.')
    end = next((i for i in range(start + 1, len(lines)) if lines[i].startswith("## ")), len(lines))
    section = "\n".join(lines[start + 1 : end]).strip()
    if not section:
        sys.exit(f'error: the section "## {version}" of CHANGELOG-shiroikuma.md is empty.')
    return section


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--changelog", type=Path, default=ROOT / "CHANGELOG-shiroikuma.md")
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--apk-name")
    parser.add_argument("--sha256")
    parser.add_argument("--certificate")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()

    section = changelog_section(args.changelog.read_text(encoding="utf-8"), args.version)
    if args.check:
        return
    if not (args.apk_name and args.sha256 and args.certificate and args.output):
        parser.error("--apk-name, --sha256, --certificate and --output are required without --check")
    notes = NOTES.format(
        apk=args.apk_name,
        sha256=args.sha256,
        certificate=args.certificate,
        version=args.version,
        section=section,
    )
    args.output.write_text(notes, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
