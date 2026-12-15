#!/usr/bin/env python3
"""video_flashes.py: find the frames of a video that flash, and read codes in them.

A picture shown for one or two frames (a subliminal frame) can't be seen by
watching, nor by sampling a frame a second. This scores every frame against
the one before (ffmpeg's scene detection): a jump and a jump back a frame or
two later is a flashed picture. Those frames are extracted, scanned for QR
codes and barcodes, and a contact sheet (one frame a second) is made to look
over the rest.

Usage: video_flashes.py VIDEO [--out DIR] [--threshold 0.08] [--every SECONDS]
Importable: analyse(video, out_dir, threshold, every) -> Result
Needs: ffmpeg/ffprobe; zbarimg for codes
"""
from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import qr_scan  # noqa: E402


@dataclass
class Result:
    info: str = ""
    frames: int = 0
    jumps: list[tuple[int, float, float]] = field(default_factory=list)    # (frame, seconds, score)
    extracted: list[Path] = field(default_factory=list)
    codes: list[tuple[Path, str]] = field(default_factory=list)
    sheet: Path | None = None
    problem: str = ""


def run(cmd: list[str], timeout: int = 900) -> str:
    try:
        p = subprocess.run(cmd, capture_output=True, text=True, errors="replace", timeout=timeout)
        return p.stdout + p.stderr
    except (OSError, subprocess.TimeoutExpired) as e:
        return str(e)


def analyse(video: Path, out: Path, threshold: float = 0.08, every: float = 0) -> Result:
    r = Result()
    if not (shutil.which("ffmpeg") and shutil.which("ffprobe")):
        r.problem = "ffmpeg/ffprobe are not installed"
        return r
    out.mkdir(parents=True, exist_ok=True)
    v = str(video)
    r.info = run(["ffprobe", "-v", "error", "-show_entries", "format=duration:stream=codec_type,codec_name,width,height,nb_frames",
                  "-of", "compact=p=0:nk=0", v]).strip()
    scores = out / "scenes.txt"
    run(["ffmpeg", "-nostdin", "-v", "error", "-i", v, "-vf",
         f"select='gte(scene,0)',metadata=print:key=lavfi.scene_score:file={scores}", "-an", "-f", "null", "-"])
    rows = [(int(f), float(t), float(s)) for f, t, s in
            re.findall(r"frame:(\d+)\s+pts:\S+\s+pts_time:([0-9.]+)\s*\n?lavfi\.scene_score=([0-9.]+)",
                       scores.read_text() if scores.exists() else "")]
    r.frames = len(rows)
    r.jumps = [x for x in rows if x[2] >= threshold]
    frames_dir = out / "frames"
    frames_dir.mkdir(exist_ok=True)
    wanted = sorted({f for f, _, _ in r.jumps})
    if wanted:
        expr = "+".join(f"eq(n\\,{f})" for f in wanted)
        run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-i", v, "-vf", f"select='{expr}'", "-vsync", "0",
             str(frames_dir / "flash-%03d.png")])
    if every > 0:
        run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-i", v, "-vf", f"fps=1/{every}", str(frames_dir / "every-%04d.png")])
    sheet = out / "contact-sheet.png"
    run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-i", v, "-vf", "fps=1,scale=320:-1,tile=4x4", "-frames:v", "1", str(sheet)])
    r.sheet = sheet if sheet.exists() else None
    r.extracted = sorted(frames_dir.glob("*.png"))
    for f in r.extracted:
        for line in qr_scan.scan(f):
            r.codes.append((f, line))
    return r


def report(r: Result, threshold: float, say=print) -> None:
    if r.problem:
        say(r.problem)
        return
    say(r.info or "(ffprobe said nothing)")
    if r.jumps:
        say(f"{len(r.jumps)} sudden change(s) (scene score >= {threshold}): "
            + ", ".join(f"frame {f} at {t:.2f}s ({s:.2f})" for f, t, s in r.jumps[:12]))
        say("a change and a change back a frame or two later is a flashed picture: those frames are extracted")
    else:
        say(f"no sudden change (scene score >= {threshold}) among {r.frames} frames")
    for f, line in r.codes:
        say(f"CODE in {f.name}: {line}")
    if r.extracted and not qr_scan.available():
        say("zbarimg is not installed: the extracted frames were not scanned for codes (sudo apt install zbar-tools)")


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Find a video's flashed frames and read codes in them.")
    ap.add_argument("video", type=Path)
    ap.add_argument("--out", type=Path, default=Path("output") / "flashes")
    ap.add_argument("--threshold", type=float, default=0.08, help="scene-change score that counts as a sudden change (0-1)")
    ap.add_argument("--every", type=float, default=0, help="also extract and scan a frame every N seconds")
    a = ap.parse_args(argv)
    r = analyse(a.video, a.out, a.threshold, a.every)
    report(r, a.threshold)
    if r.extracted:
        print(f"frames in {a.out / 'frames'}")
    if r.sheet:
        print(f"contact sheet: {r.sheet}")
    return 2 if r.problem else 0


if __name__ == "__main__":
    sys.exit(main())
