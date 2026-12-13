#!/usr/bin/env python3
"""Copies the art the Android apps draw with out of the iOS asset catalogues (docs/ANDROID.md §5.2).

The source stays where it is (`ios/apps/lelu-oware/Oware/Resources/Assets.xcassets`). Each image set
listed below is written into `android/apps/lelu-oware/src/main/res`, with a name Android accepts
(`ringGold` becomes `ring_gold`, `wood-play` becomes `wood_play`).

- With `cwebp` installed (`brew install webp`) each image is written as WebP, which keeps the APK
  small. Without it the PNG or JPG is copied as it is.
- Run it again whenever the art changes; the same input gives the same files, and what it writes
  is committed.

    python3 scripts/export-android-assets.py            # write the files
    python3 scripts/export-android-assets.py --check    # fail if a committed file is out of date
"""

from __future__ import annotations

import argparse
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CATALOGUE = ROOT / "ios/apps/lelu-oware/Oware/Resources/Assets.xcassets"
RES = ROOT / "android/apps/lelu-oware/src/main/res"

# What the Android app draws today. (image set, folder under res, longest side in pixels or None
# for the size it has, name on Android or None for the image set's own name.)
# The board's sprites are scaled when drawn, as SpriteKit does, so they keep their full size.
BOARD = ["wood", "pit", "trough", "ringGold", "ringRed", "railGold", "railRed", "plaqueGold", "plaqueRed"] + [
    f"seed{n}" for n in range(1, 9)
]
# The carved icons the iOS Home screen puts on its planks and tiles (`Image("wood-…")`): shown at
# 30 points there, so 192 pixels is plenty on any screen.
ICONS = ["play", "plus", "people", "knot", "map", "book", "more", "info", "gear", "star"]
CHAPTERS = ["accra", "bonwire", "bosomtwe", "capecoast", "kumasi", "tamale", "techiman", "volta"]
PICTURES = ["ground", "heroTable", "hero", "splashMap"]

EXPORTS: list[tuple[str, str, int | None, str | None]] = (
    [(name, "drawable-nodpi", None, None) for name in BOARD]
    + [(f"wood-{name}", "drawable-nodpi", 192, None) for name in ICONS]
    # The Journey's chapter medallions (84 points on iOS) and their small marks (30 points).
    + [(f"chapter-{name}", "drawable-nodpi", 336, None) for name in CHAPTERS]
    + [(f"chapter-{name}", "drawable-nodpi", 120, None) for name in ["done", "locked"]]
    # Whole-screen pictures: the ground behind Home, the table at its head, the heritage page's
    # board and the splash map. A phone's long side is plenty.
    + [(name, "drawable-nodpi", 1600, None) for name in PICTURES]
    # The adaptive launcher icon's picture: 108 dp at the densest screen is 432 pixels.
    + [("AppIcon", "drawable-nodpi", 432, "ic_launcher_art")]
)

QUALITY = "90"


def android_name(name: str) -> str:
    """Lowercase letters, digits and underscores: `ringGold` → `ring_gold`, `wood-play` → `wood_play`."""
    name = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", "_", name)
    return re.sub(r"[^a-z0-9_]", "_", name.lower())


def source_file(image_set: str) -> Path:
    folders = sorted(CATALOGUE.rglob(f"{image_set}.imageset")) + sorted(CATALOGUE.rglob(f"{image_set}.appiconset"))
    if not folders:
        raise SystemExit(f"no image set called {image_set} in {CATALOGUE}")
    contents = json.loads((folders[0] / "Contents.json").read_text())
    files = [image["filename"] for image in contents["images"] if "filename" in image]
    if not files:
        raise SystemExit(f"{folders[0]} has no image file")
    # One file per set today; if 1x/2x/3x files arrive, the last listed is the largest.
    return folders[0] / files[-1]


def dimensions(source: Path) -> tuple[int, int]:
    """Width and height in pixels, read with sips (on every Mac)."""
    out = subprocess.run(["sips", "-g", "pixelWidth", "-g", "pixelHeight", str(source)], check=True, capture_output=True, text=True).stdout
    values = {line.split(":")[0].strip(): int(line.split(":")[1]) for line in out.splitlines() if "pixel" in line}
    return values["pixelWidth"], values["pixelHeight"]


def export(source: Path, target_stem: Path, longest: int | None, cwebp: str | None) -> Path:
    """Writes one image; returns the file written."""
    if cwebp:
        target = target_stem.with_suffix(".webp")
        command = [cwebp, "-quiet", "-q", QUALITY, "-alpha_q", "100", "-m", "6"]
        if longest:
            # The longest side becomes `longest`; the other follows, so the picture keeps its shape.
            # A picture already that small is left alone.
            width, height = dimensions(source)
            if max(width, height) > longest:
                command += ["-resize", str(longest), "0"] if width >= height else ["-resize", "0", str(longest)]
        subprocess.run(command + [str(source), "-o", str(target)], check=True)
    else:
        target = target_stem.with_suffix(source.suffix.lower())
        shutil.copyfile(source, target)
        if longest and shutil.which("sips"):
            subprocess.run(["sips", "-Z", str(longest), str(target)], check=True, stdout=subprocess.DEVNULL)
    return target


def export_all(res: Path, cwebp: str | None) -> list[Path]:
    written = []
    for image_set, folder, longest, name in EXPORTS:
        directory = res / folder
        directory.mkdir(parents=True, exist_ok=True)
        stem = directory / (name or android_name(image_set))
        # The same picture under another extension would be a duplicate resource.
        for stale in directory.glob(stem.name + ".*"):
            stale.unlink()
        written.append(export(source_file(image_set), stem, longest, cwebp))
    return written


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--check", action="store_true", help="write nothing; fail if a committed file differs")
    arguments = parser.parse_args()
    cwebp = shutil.which("cwebp")
    if not cwebp:
        print("cwebp not found (brew install webp): copying PNG and JPG as they are", file=sys.stderr)

    if arguments.check:
        with tempfile.TemporaryDirectory() as scratch:
            fresh = export_all(Path(scratch), cwebp)
            stale = [
                path.relative_to(scratch)
                for path in fresh
                if not (RES / path.relative_to(scratch)).is_file()
                or (RES / path.relative_to(scratch)).read_bytes() != path.read_bytes()
            ]
        for path in stale:
            print(f"out of date: {(RES / path).relative_to(ROOT)}")
        return 1 if stale else 0

    total = 0
    for path in export_all(RES, cwebp):
        total += path.stat().st_size
        print(f"{path.relative_to(ROOT)}  {path.stat().st_size:,} bytes")
    print(f"{len(EXPORTS)} images, {total:,} bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
