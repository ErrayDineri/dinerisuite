#!/usr/bin/env python3
"""qr_scan.py: read the QR codes and barcodes in pictures.

Takes image files or folders (every image in them). Uses zbarimg, asking it
for the raw bytes and decoding them as UTF-8 itself: zbarimg's own guess at
the encoding garbles accented text ("deuxième" comes out "deuxi癡me").

Usage: qr_scan.py IMAGE_OR_FOLDER...
Importable: scan(path) -> [text]
Needs: zbarimg (sudo apt install zbar-tools)
"""
from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
from pathlib import Path

IMAGES = {".png", ".jpg", ".jpeg", ".gif", ".bmp", ".tif", ".tiff", ".webp", ".pgm", ".ppm"}


def available() -> bool:
    return shutil.which("zbarimg") is not None


def scan(image: Path) -> list[str]:
    """The codes in one picture, one text per line of what they hold; [] when none or zbarimg is missing."""
    if not available():
        return []
    try:
        p = subprocess.run(["zbarimg", "--raw", "-q", "-Sbinary", str(image)], capture_output=True, timeout=120)
    except (OSError, subprocess.TimeoutExpired):
        return []
    if p.returncode != 0:
        return []
    return [l for l in p.stdout.decode("utf-8", "replace").splitlines() if l.strip()]


def images_in(paths: list[Path]) -> list[Path]:
    out = []
    for p in paths:
        if p.is_dir():
            out.extend(sorted(f for f in p.rglob("*") if f.suffix.lower() in IMAGES))
        else:
            out.append(p)
    return out


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Read QR codes and barcodes in pictures.")
    ap.add_argument("paths", nargs="+", type=Path, help="images, or folders of images")
    a = ap.parse_args(argv)
    if not available():
        print("zbarimg is not installed: sudo apt install zbar-tools")
        return 2
    found = 0
    for img in images_in(a.paths):
        for line in scan(img):
            print(f"{img}: {line}")
            found += 1
    if not found:
        print("no code found")
    return 0 if found else 1


if __name__ == "__main__":
    sys.exit(main())
