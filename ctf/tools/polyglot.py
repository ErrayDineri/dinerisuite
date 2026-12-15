#!/usr/bin/env python3
"""polyglot.py: take a polyglot file apart, layer by layer.

A polyglot is one file that is several valid files at once (ICO + PNG + PDF +
MP4 + HTML + ZIP...), because each format only looks where it looks: a ZIP
reads from its end, a PDF skips what comes before %PDF and inside streams, an
MP4 jumps over boxes it does not know, a browser renders HTML and ignores
comments. An Office document is one too, in its way: a ZIP of XML parts that
shows only some of what it holds. This tool runs the subtools beside it:

  layers.py           maps every layer by offset and carves each one out
  pdf_hidden_text.py  the PDF's text, and the text set apart (size, colour, invisible)
  video_flashes.py    frames that flash, extracted, with the codes in them
  qr_scan.py          QR codes and barcodes in the pictures
  office_hidden.py    what a pptx/docx/xlsx hides (covered or same-colour text, notes, revisions...)
  zip_parts.py        an encrypted ZIP opened with the password parts found or given

then prints a report (also saved as report.txt) and every flag it sees. It
only reads and carves: nothing from the file is ever run.

Usage:
  polyglot.py FILE [--out DIR] [--part WORD]... [--ocr] [--flash 0.08] [--qr-every SECONDS]
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile
import zlib
from dataclasses import dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import layers as layers_tool          # noqa: E402
import office_hidden                  # noqa: E402
import pdf_hidden_text                # noqa: E402
import qr_scan                        # noqa: E402
import video_flashes                  # noqa: E402
import zip_parts                      # noqa: E402

DEFAULT_FLAG = r"[A-Za-z0-9_]{2,16}\{[\x21-\x7c\x7e]{3,}\}"


class Report:
    """What is printed, kept to be saved as report.txt too."""

    def __init__(self) -> None:
        self.lines: list[str] = []

    def head(self, title: str) -> None:
        self.say(f"\n== {title} ==")

    def say(self, text: str = "") -> None:
        print(text, flush=True)
        self.lines.append(text)


@dataclass
class Findings:
    """What the checks turned up, for the ZIP's password and the flag search."""
    candidates: list[str] = field(default_factory=list)     # possible password parts, best first
    texts: list[str] = field(default_factory=list)          # every decoded text, searched for flags
    images: list[Path] = field(default_factory=list)        # pictures worth a human look

    def add_candidate(self, c: str) -> None:
        c = c.strip()
        if c and c not in self.candidates:
            self.candidates.append(c)

    def add_sentence(self, text: str) -> None:
        """A sentence that may name a password part ("the password is X")."""
        for c in zip_parts.phrase_candidates(text):
            self.add_candidate(c)


# ---------------------------------------------------------------- checks --

def check_pdf(layer, rep: Report, found: Findings, out: Path) -> None:
    r = pdf_hidden_text.analyse(layer.path.read_bytes())
    (out / f"layer-{layer.start:08x}-pdf.txt").write_text(r.text)
    pdf_hidden_text.report(r, rep.say)
    rep.say("page text saved next to the carved PDF")
    found.texts.append(r.text)
    if r.odd:
        found.texts.append(r.odd)
        found.add_sentence(r.odd)


def check_video(layer, rep: Report, found: Findings, out: Path, flash: float, every: float) -> None:
    r = video_flashes.analyse(layer.path, out / f"layer-{layer.start:08x}-video", flash, every)
    video_flashes.report(r, flash, rep.say)
    if r.sheet:
        found.images.append(r.sheet)
    found.images.extend(r.extracted)
    for _, line in r.codes:
        found.texts.append(line)
        found.add_sentence(line)


def check_image(layer, rep: Report, found: Findings, ocr: bool) -> None:
    found.images.append(layer.path)
    if layer.path.suffix == ".png":
        d = layer.path.read_bytes()
        w, h = struct.unpack(">II", d[16:24])
        rep.say(f"{w}x{h}")
        p = 8
        while p + 12 <= len(d):
            length, kind = struct.unpack(">I4s", d[p:p + 8])
            body = d[p + 8:p + 8 + length]
            if zlib.crc32(kind + body) & 0xffffffff != struct.unpack(">I", d[p + 8 + length:p + 12 + length])[0]:
                rep.say(f"chunk {kind.decode('latin-1')} at {p}: CRC WRONG (an edited size hides part of the picture)")
            if kind in (b"tEXt", b"iTXt", b"zTXt"):
                rep.say(f"text chunk: {body[:200]!r}")
                found.texts.append(body.decode("latin-1"))
            p += 12 + length
    for line in qr_scan.scan(layer.path):
        rep.say(f"CODE: {line}")
        found.texts.append(line)
        found.add_sentence(line)
    if ocr and shutil.which("tesseract"):
        try:
            text = subprocess.run(["tesseract", str(layer.path), "-", "--psm", "6"], capture_output=True, text=True,
                                  errors="replace", timeout=120).stdout.strip()
        except (OSError, subprocess.TimeoutExpired):
            text = ""
        if text:
            rep.say("OCR: " + " / ".join(l for l in text.splitlines() if l.strip())[:400])
            found.texts.append(text)


def check_html(layer, rep: Report, found: Findings) -> None:
    h = layer.path.read_bytes().decode("utf-8", "replace")
    title = re.search(r"<title>(.*?)</title>", h, re.S | re.I)
    if title:
        rep.say("title: " + title.group(1).strip())
    body = re.sub(r"(?is)<(style|script)\b.*?</\1>", " ", h)
    text = re.sub(r"\s+", " ", re.sub(r"(?s)<[^>]+>", " ", body)).strip()
    rep.say("visible text: " + text[:1500] + (" ..." if len(text) > 1500 else ""))
    found.texts.append(text)
    found.add_sentence(text)
    for c in re.findall(r"(?s)<!--(.*?)-->", h):
        if c.strip() and re.search(r"[A-Za-z]{3}", c):
            rep.say("comment: " + c.strip()[:300])
            found.texts.append(c)
    attrs = [v for _, v in re.findall(r'\bdata-([\w-]+)="([^"]{20,})"', h)]
    if attrs:
        rep.say(f"{len(attrs)} long data-* attribute(s), e.g. translations or hidden text: " + attrs[0][:200])
        found.texts.extend(attrs)
    scripts = re.findall(r"(?is)<script\b[^>]*>(.*?)</script>", h)
    if scripts:
        rep.say(f"{len(scripts)} script(s), {sum(len(s) for s in scripts)} characters: read them in the carved file")


def check_office(layer, rep: Report, found: Findings, out: Path, flag_format: str) -> None:
    r = office_hidden.analyse(layer.path.read_bytes(), flag_format)
    office_hidden.report(r, rep.say)
    found.texts.append(r.all_text)
    for h in r.hidden_text + r.notes + r.comments:
        found.texts.append(h)
        found.add_sentence(h)
    (out / f"layer-{layer.start:08x}-office-text.txt").write_text(r.all_text)


def check_zip(layer, rep: Report, found: Findings, out: Path, parts: list[str]) -> None:
    data = layer.path.read_bytes()
    z = zipfile.ZipFile(layer.path)
    infos = [i for i in z.infolist() if not i.is_dir()]
    for i in infos[:40]:
        enc = "AES" if i.compress_type == 99 else "ZipCrypto" if i.flag_bits & 1 else "not encrypted"
        rep.say(f"{i.filename}: {i.file_size} bytes, {enc}")
    if len(infos) > 40:
        rep.say(f"... {len(infos) - 40} more entries")
    if z.comment:
        rep.say(f"comment: {z.comment!r}")
    dest = out / f"layer-{layer.start:08x}-zip-contents"
    if not any(i.flag_bits & 1 for i in infos):
        dest.mkdir(exist_ok=True)
        for i in infos:
            # Names only, never the ZIP's own paths: those could point outside the folder.
            target = dest / re.sub(r"[^\w.\-\[\]]", "_", i.filename)
            target.write_bytes(z.read(i))
            if i.file_size < 100000:
                found.texts.append(target.read_bytes().decode("utf-8", "replace"))
        rep.say(f"extracted to {dest}")
        return
    pool = list(dict.fromkeys([*parts, *found.candidates]))
    if not pool:
        rep.say("encrypted, and no password parts found or given: pass some with --part")
        return
    rep.say(f"trying the parts {zip_parts.expand(pool)[:10]}, joined in every order (up to 4), as given and in lowercase")
    hit = zip_parts.try_parts(data, pool)
    if not hit:
        rep.say("no order of the parts opened it: find or give more parts (--part)")
        return
    pw, files, tried = hit
    rep.say(f"PASSWORD FOUND after {tried} tries: {pw}")
    dest.mkdir(exist_ok=True)
    for name, content in files.items():
        (dest / Path(name).name).write_bytes(content)
        text = content.decode("utf-8", "replace")
        found.texts.append(text)
        rep.say(f"{name}:\n{text.strip()[:2000]}")


# ------------------------------------------------------------------ main --

def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Take a polyglot file apart, layer by layer.")
    ap.add_argument("file", type=Path)
    ap.add_argument("--out", type=Path, default=None, help="where carved layers go (default: the challenge's output/polyglot)")
    ap.add_argument("--part", action="append", default=[], help="a password part you found yourself (repeatable, or comma-separated)")
    ap.add_argument("--ocr", action="store_true", help="also read text in pictures with tesseract")
    ap.add_argument("--flash", type=float, default=0.08, help="scene-change score that counts as a sudden change (0-1)")
    ap.add_argument("--qr-every", type=float, default=0, help="also scan a frame every N seconds for codes (0: off)")
    ap.add_argument("--flag-format", default=os.environ.get("CTF_FLAG_FORMAT") or DEFAULT_FLAG)
    a = ap.parse_args(argv)
    d = a.file.read_bytes()
    # A challenge's file (in files/) goes to that challenge's output/; otherwise into the output folder it runs in.
    if a.out:
        out = a.out
    elif a.file.resolve().parent.name == "files":
        out = a.file.resolve().parent.parent / "output" / "polyglot"
    elif Path.cwd().name == "output":
        out = Path.cwd() / "polyglot"
    else:
        out = Path.cwd() / "output" / "polyglot"
    out.mkdir(parents=True, exist_ok=True)
    parts = [p.strip() for v in a.part for p in v.split(",") if p.strip()]
    rep, found = Report(), Findings()

    rep.head(f"{a.file.name}: {len(d)} bytes")
    found_layers = layers_tool.map_layers(d)
    rep.head("layers, by offset")
    for l in found_layers:
        rep.say(f"  0x{l.start:08x}-0x{l.end:08x}  {l.kind:14} {l.end - l.start:>9} bytes  {l.note}")
    for l in found_layers:
        layers_tool.carve(d, l, out)

    office = ("docx", "pptx", "xlsx", "ooxml")
    order = {"pdf": 0, "mp4": 1, "png": 2, "ico-image-png": 2, "ico-image-bmp": 2, "jpeg": 2, "html": 3, "zip": 9}
    for l in sorted((l for l in found_layers if l.path), key=lambda l: order.get(l.kind, 5)):
        rep.head(f"{l.note if l.kind == 'zip' and l.note in office else l.kind} at 0x{l.start:x} -> {l.path}")
        try:
            if l.kind == "pdf":
                check_pdf(l, rep, found, out)
            elif l.kind == "mp4":
                check_video(l, rep, found, out, a.flash, a.qr_every)
            elif l.kind in ("png", "ico-image-png", "ico-image-bmp", "jpeg"):
                check_image(l, rep, found, a.ocr)
            elif l.kind == "html":
                check_html(l, rep, found)
            elif l.kind == "zip" and l.note in office:
                check_office(l, rep, found, out, a.flag_format)
            elif l.kind == "zip":
                check_zip(l, rep, found, out, parts)
        except Exception as e:      # one broken layer must not hide the others
            rep.say(f"(could not check this layer: {type(e).__name__}: {e})")

    rep.head("for a human look")
    for img in found.images:
        rep.say(f"  {img}")
    if found.candidates or parts:
        rep.say("password parts seen or given: " + ", ".join(dict.fromkeys([*parts, *found.candidates])))
    # A CSS rule (body{font-size:0}) has the shape of a flag: those are left out.
    flags = list(dict.fromkeys(m.group() for t in [*found.texts, d.decode("latin-1")]
                               for m in re.finditer(a.flag_format, t)
                               if not re.search(r"\{\s*[a-z-]+\s*:", m.group())))
    rep.head("flags")
    rep.say("\n".join(flags) if flags else "none yet")
    (out / "report.txt").write_text("\n".join(rep.lines) + "\n")
    print(f"\nreport: {out / 'report.txt'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
