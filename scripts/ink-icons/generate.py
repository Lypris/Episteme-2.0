"""Inks the strokes of strokes.py and writes the icons of the app.

    python scripts/ink-icons/generate.py            writes the Kotlin table and the drawables
    python scripts/ink-icons/generate.py sheet.svg  draws a contact sheet instead

Needs shapely and numpy. The output is committed: a build never runs this.
"""
import re, sys, zlib
from math import hypot, pi, sin
from pathlib import Path

import numpy as np
from shapely.geometry import MultiPoint, Point, Polygon
from shapely.ops import unary_union

sys.path.insert(0, str(Path(__file__).parent))
from strokes import ALIASES, ICONS

ROOT = Path(__file__).resolve().parents[2]
KOTLIN = ROOT / 'shared/src/commonMain/kotlin/com/aryan/reader/shared/ui/InkIconPaths.kt'
APP = ROOT / 'app/src/main/res/drawable-nodpi'
SHARED = ROOT / 'shared/src/mobileMain/composeResources/drawable'
WIDTH, GRID, TOLERANCE = 2.6, 960, .035
PROFILES = {  # pressure of the brush along the stroke
    'press': [(0, .75), (.3, 1), (.7, .8), (1, .34)],
    'wedge': [(0, 1), (.5, .85), (1, .3)],
    'taper': [(0, .35), (.4, 1), (1, .25)],
    'even': [(0, .92), (.5, 1), (1, .88)],
}


def sample(path):
    """The path as polylines."""
    lines, x, y = [], 0, 0
    for c, args in re.findall(r'([MLHVCQZ])([^MLHVCQZ]*)', path):
        n = [float(v) for v in re.findall(r'-?\d*\.?\d+', args)]
        if c == 'M':
            x, y = n; lines.append([(x, y)])
        elif c == 'Z': lines[-1].append(lines[-1][0])
        elif c in 'HV':
            x, y = (n[0], y) if c == 'H' else (x, n[0])
            lines[-1].append((x, y))
        elif c == 'L':
            for i in range(0, len(n), 2): lines[-1].append((n[i], n[i + 1]))
            x, y = n[-2:]
        else:
            size = 6 if c == 'C' else 4
            for i in range(0, len(n), size):
                p = [(x, y)] + [(n[i + k], n[i + k + 1]) for k in range(0, size, 2)]
                for t in np.linspace(0, 1, 17)[1:]:
                    u = 1 - t
                    w = (u ** 3, 3 * u * u * t, 3 * u * t * t, t ** 3) if c == 'C' else (u * u, 2 * u * t, t * t)
                    lines[-1].append(tuple(sum(k * q[a] for k, q in zip(w, p)) for a in (0, 1)))
                x, y = p[-1]
    return lines


def ink(line, width, profile, seed):
    """One brush stroke: discs of changing size, joined; the hand trembles a little."""
    pts = np.array(line)
    keep = [0] + [i for i in range(1, len(pts)) if hypot(*(pts[i] - pts[i - 1])) > 1e-6]
    pts = pts[keep]
    s = np.concatenate([[0], np.cumsum(np.hypot(*np.diff(pts, axis=0).T))])
    n = max(8, int(s[-1] / .45))
    at = np.unique(np.concatenate([np.linspace(0, s[-1], n), s]))  # the corners stay
    xy = np.stack([np.interp(at, s, pts[:, 0]), np.interp(at, s, pts[:, 1])], 1)
    phase = seed % 628 / 100
    shake = .13 * np.sin(at / 2.9 + phase) + .07 * np.sin(at / 1.3 + 2 * phase)
    xy = xy + np.stack([shake, np.roll(shake, 3)], 1)
    k = np.interp(at / s[-1], *zip(*PROFILES[profile]))
    r = np.maximum(width * k * (1 + .05 * np.sin(at / 1.7 + phase)) / 2, .28)
    discs = [Point(*p).buffer(q, 7) for p, q in zip(xy, r)]
    return unary_union([a.union(b).convex_hull for a, b in zip(discs, discs[1:])])


def shape(name):
    parts = []
    for i, mark in enumerate(ICONS[name]):
        seed = zlib.crc32(f'{name}{i}'.encode())
        if isinstance(mark, tuple) and mark[0] == 'fill':
            parts += [Polygon(l).buffer(.25, 4) for l in sample(mark[1])]
            continue
        path, width, profile = (mark, WIDTH, 'press') if isinstance(mark, str) else (*mark, 'press')[:3]
        parts += [ink(l, width, profile, seed) for l in sample(path)]
    return unary_union(parts).simplify(TOLERANCE)


def data(geometry):
    """Outlines on the 960 grid, holes the other way round, in short relative lines."""
    out = []
    for g in getattr(geometry, 'geoms', [geometry]):
        rings = [(g.exterior, True)] + [(r, False) for r in g.interiors if Polygon(r).area > .12]
        for ring, outer in rings:
            p = [(round(x * GRID / 24), round(y * GRID / 24)) for x, y in ring.coords[:-1]]
            if ring.is_ccw != outer: p.reverse()
            out.append('M%d %d' % p[0] + 'l' + ' '.join('%d %d' % (b[0] - a[0], b[1] - a[1]) for a, b in zip(p, p[1:]) if a != b) + 'z')
    return ''.join(out).replace(' -', '-')


def drawable(path, mirrored):
    extra = '\n    android:autoMirrored="true"' if mirrored else ''
    return f'''<!-- Drawn by scripts/ink-icons/generate.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="960"
    android:viewportHeight="960"
    android:tint="?attr/colorControlNormal"{extra}>
  <path
      android:fillColor="@android:color/white"
      android:pathData="{path}"/>
</vector>
'''


def sheet(target, paths):
    cols, cell = 14, 64
    rows = -(-len(paths) // cols)
    body = ''.join(f'<g transform="translate({12 + i % cols * cell} {12 + i // cols * cell * 1.25})"><path transform="scale({40 / GRID})" d="{d}"/>'
                   f'<text x="20" y="54" font-size="7" text-anchor="middle" font-family="sans-serif">{n}</text></g>' for i, (n, d) in enumerate(paths.items()))
    Path(target).write_text(f'<svg xmlns="http://www.w3.org/2000/svg" width="{cols * cell + 12}" height="{int(rows * cell * 1.25) + 12}"><rect width="100%" height="100%" fill="#fff"/>{body}</svg>', 'utf-8')


def main():
    paths = {n: data(shape(n)) for n in ICONS}
    print(len(paths), 'icons,', sum(map(len, paths.values())) // len(paths), 'characters on average, longest', max(paths, key=lambda n: len(paths[n])), max(map(len, paths.values())))
    if len(sys.argv) > 1: return sheet(sys.argv[1], paths)
    names = {**{n: n for n in ICONS}, **ALIASES}
    lines = ''.join(f'    "{n}" to\n        "{d}",\n' for n, d in sorted(paths.items()))
    alias = ''.join(f'    "{a}" to "{b}",\n' for a, b in sorted(ALIASES.items()) if a != b)
    KOTLIN.write_text(f'''package com.aryan.reader.shared.ui

// Drawn by scripts/ink-icons/generate.py from the strokes of strokes.py: change those, not this.

/** The outline of each ink icon on a {GRID} x {GRID} grid. */
internal val InkIconPaths: Map<String, String> = mapOf(
{lines})

/** Other names the same drawings go by. */
internal val InkIconAliases: Map<String, String> = mapOf(
{alias})
''', 'utf-8', newline='\n')
    done = []
    for f in sorted([*APP.glob('*.xml'), *SHARED.glob('*.xml'), *SHARED.glob('*.svg')]):
        n = names.get(f.stem)
        if n is None: continue
        old = f.read_text('utf-8')
        f = f if f.suffix == '.xml' else f
        if f.suffix == '.svg':
            f.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" height="24" viewBox="0 0 960 960" width="24"><path d="{paths[n]}"/></svg>\n', 'utf-8', newline='\n')
        else: f.write_text(drawable(paths[n], 'autoMirrored="true"' in old), 'utf-8', newline='\n')
        done.append(f.stem)
    print(len(done), 'drawables:', ' '.join(done))


if __name__ == '__main__': main()
