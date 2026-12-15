#!/usr/bin/env python3
"""pdf_hidden_text.py: read a PDF's text, and find the text that is set apart.

It decodes the text itself (Flate streams, indirect lengths, subset fonts
through their ToUnicode maps, simple and two-byte codes), works out the body
text's usual size and colour, and lists in reading order the text drawn in
another size, another colour, or invisibly (render mode 3): the usual way a
message hides in plain sight. Metadata and risky entries (JavaScript,
embedded files, launch actions, links) are reported. The PDF may sit inside
another file: everything from the first %PDF is read.

Usage: pdf_hidden_text.py FILE [--text-out FILE]
Importable: analyse(data) -> Result
"""
from __future__ import annotations

import argparse
import re
import sys
import zlib
from collections import Counter
from dataclasses import dataclass, field
from pathlib import Path


class Pdf:
    """Just enough PDF to read its text: objects, streams (Flate), fonts' ToUnicode maps, text runs with their style."""

    def __init__(self, d: bytes):
        self.d = d
        self.objs: dict[int, tuple[int, int]] = {}       # number -> (start of body, end); the last definition wins
        for m in re.finditer(rb"(?<![0-9])(\d+)\s+(\d+)\s+obj\b", d):
            end = d.find(b"endobj", m.end())
            self.objs[int(m.group(1))] = (m.end(), end if end > 0 else len(d))

    def body(self, n: int) -> bytes:
        s, e = self.objs.get(n, (0, 0))
        return self.d[s:e]

    def dict_of(self, n: int) -> bytes:
        b = self.body(n)
        i = b.find(b"stream")
        return b[:i] if i >= 0 else b

    def int_value(self, token: bytes) -> int | None:
        m = re.match(rb"\s*(\d+)\s+0\s+R", token)
        if m:
            v = re.match(rb"\s*(\d+)", self.body(int(m.group(1))))
            return int(v.group(1)) if v else None
        m = re.match(rb"\s*(\d+)", token)
        return int(m.group(1)) if m else None

    def stream(self, n: int) -> bytes | None:
        s, e = self.objs.get(n, (0, 0))
        b = self.d[s:e]
        i = b.find(b"stream")
        if i < 0:
            return None
        head = b[:i]
        m = re.search(rb"/Length\s+(\d+\s+0\s+R|\d+)", head)
        start = s + i + 6
        if self.d[start:start + 2] == b"\r\n":
            start += 2
        elif self.d[start:start + 1] in (b"\n", b"\r"):
            start += 1
        length = self.int_value(m.group(1)) if m else None
        if length is None:
            stop = self.d.find(b"endstream", start)
            length = stop - start if stop > 0 else 0
        raw = self.d[start:start + length]
        if b"FlateDecode" in head:
            try:
                return zlib.decompress(raw)
            except zlib.error:
                try:
                    return zlib.decompressobj().decompress(raw)
                except zlib.error:
                    return None
        return raw

    def cmaps(self) -> dict[bytes, tuple[dict[int, str], int]]:
        """Each font resource name (F1) -> its ToUnicode map and its code length in bytes."""
        font_map: dict[int, tuple[dict[int, str], int]] = {}
        for n in self.objs:
            head = self.dict_of(n)
            m = re.search(rb"/ToUnicode\s+(\d+)\s+0\s+R", head)
            if not m:
                continue
            cm = self.stream(int(m.group(1))) or b""
            table: dict[int, str] = {}
            width = 2
            r = re.search(rb"begincodespacerange\s*<([0-9A-Fa-f]+)>", cm)
            if r:
                width = len(r.group(1)) // 2
            for block in re.findall(rb"beginbfchar(.*?)endbfchar", cm, re.S):
                for a, b in re.findall(rb"<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>", block):
                    table[int(a, 16)] = bytes.fromhex(b.decode()).decode("utf-16-be", "replace")
            for block in re.findall(rb"beginbfrange(.*?)endbfrange", cm, re.S):
                for a, b, c in re.findall(rb"<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>", block):
                    base = int(c, 16)
                    for k in range(int(a, 16), int(b, 16) + 1):
                        table[k] = chr(base + k - int(a, 16))
            font_map[n] = (table, width)
        names: dict[bytes, tuple[dict[int, str], int]] = {}
        for n in self.objs:
            for name, ref in re.findall(rb"/([A-Za-z0-9_.+-]+)\s+(\d+)\s+0\s+R", self.dict_of(n)):
                if int(ref) in font_map:
                    names[name] = font_map[int(ref)]
        return names

    def runs(self) -> list[tuple[float, str, str, bool]]:
        """Every text run as (font size, text, fill colour, invisible), in the order drawn."""
        fonts = self.cmaps()
        out = []
        for n in self.objs:
            if b"/Length" not in self.dict_of(n):
                continue
            s = self.stream(n)
            if not s or b"BT" not in s or b"Tf" not in s:
                continue
            font, size, colour, invisible = None, 0.0, "0 0 0", False
            for t in re.finditer(rb"/([A-Za-z0-9_.+-]+)\s+(-?[\d.]+)\s+Tf|([\d.]+\s+[\d.]+\s+[\d.]+)\s+rg|(\d)\s+Tr|"
                                 rb"<([0-9A-Fa-f\s]*)>|\(((?:\\.|[^\\)])*)\)|(T\*|Td|TD|Tm|ET)", s, re.S):
                if t.group(1):
                    font, size = t.group(1), float(t.group(2))
                elif t.group(3):
                    colour = t.group(3).decode()
                elif t.group(4):
                    invisible = t.group(4) == b"3"
                elif t.group(5) is not None or t.group(6) is not None:
                    table, width = fonts.get(font, ({}, 1))
                    if t.group(5) is not None:
                        raw = bytes.fromhex(re.sub(rb"\s", b"", t.group(5)).decode() or "")
                    else:
                        raw = re.sub(rb"\\(.)", lambda m: {b"n": b"\n", b"r": b"\r", b"t": b"\t"}.get(m.group(1), m.group(1)), t.group(6))
                    if table:
                        text = "".join(table.get(int.from_bytes(raw[i:i + width], "big"), "?") for i in range(0, len(raw), width))
                    else:
                        text = raw.decode("latin-1")
                    out.append((size, text, colour, invisible))
                elif t.group(7):
                    out.append((size, "\n", colour, invisible))
        return out


@dataclass
class Result:
    text: str = ""
    objects: int = 0
    body_size: float = 0
    body_colour: str = ""
    other_sizes: dict[float, int] = field(default_factory=dict)
    odd: str = ""                                   # text in another size, colour or invisible, in order
    metadata: list[str] = field(default_factory=list)
    risky: list[str] = field(default_factory=list)


def analyse(data: bytes) -> Result:
    start = data.find(b"%PDF")
    pdf = Pdf(data[start:] if start > 0 else data)
    runs = pdf.runs()
    r = Result(objects=len(pdf.objs))
    r.text = re.sub(r"\n{2,}", "\n", "".join(t for _, t, _, _ in runs))
    sizes, colours = Counter(), Counter()
    for size, t, colour, _ in runs:
        if t.strip():
            sizes[size] += len(t.strip())
            colours[colour] += len(t.strip())
    if sizes:
        r.body_size, r.body_colour = sizes.most_common(1)[0][0], colours.most_common(1)[0][0]
        r.other_sizes = {s: c for s, c in sizes.items() if s != r.body_size}
        r.odd = "".join(t for size, t, colour, inv in runs
                        if t.strip() and (size != r.body_size or colour != r.body_colour or inv))
    info = re.search(rb"/Info\s+(\d+)\s+0\s+R", pdf.d)
    if info:
        for key, val in re.findall(rb"/(\w+)\s*(<[0-9A-Fa-f]+>|\([^)]*\))", pdf.body(int(info.group(1)))):
            if val.startswith(b"<"):
                v = bytes.fromhex(val[1:-1].decode()).decode("utf-16-be" if val[1:5] == b"FEFF" else "latin-1", "replace").lstrip("﻿")
            else:
                v = val[1:-1].decode("latin-1")
            r.metadata.append(f"{key.decode()}={v}")
    for what in (b"/JavaScript", b"/JS", b"/EmbeddedFile", b"/OpenAction", b"/Launch", b"/URI"):
        if what in pdf.d:
            r.risky.append(what.decode())
    return r


def report(r: Result, say=print) -> None:
    say(f"{r.objects} objects; {len(r.text)} characters of text")
    if not r.body_size:
        say("no text found (scanned pages, or text this reader cannot decode: try mutool draw -F txt)")
    else:
        say(f"body text: {r.body_size:g} pt, colour {r.body_colour}; other sizes: "
            + (", ".join(f"{s:g} pt ({c} chars)" for s, c in r.other_sizes.items()) or "none"))
        if r.odd:
            say(f"TEXT IN AN ODD SIZE, COLOUR OR INVISIBLE, in order:\n  {r.odd}")
    if r.metadata:
        say("metadata: " + "; ".join(r.metadata))
    for x in r.risky:
        say(f"has {x}: look at it")


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Read a PDF's text and find the text that is set apart.")
    ap.add_argument("file", type=Path)
    ap.add_argument("--text-out", type=Path, default=None, help="also save the whole decoded text here")
    a = ap.parse_args(argv)
    r = analyse(a.file.read_bytes())
    report(r)
    if a.text_out:
        a.text_out.write_text(r.text)
        print(f"text saved to {a.text_out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
