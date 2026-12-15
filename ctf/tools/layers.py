#!/usr/bin/env python3
"""layers.py: find the files inside a file, by offset, and carve them out.

Each format is found by parsing its own structure (PNG chunks to IEND, JPEG
segments to FFD9, MP4 top-level boxes, ZIP from its end-of-central-directory,
ICO directory entries, PDF from %PDF to the last %%EOF), not by signatures
alone, so sizes are right and stray signature bytes inside other data don't
count. Carved layers still open in ordinary programs: an MP4 keeps its
absolute sample offsets behind an empty 'free' box, a ZIP's central directory
is rewritten to count from its own start, a PDF near the start keeps what
came before it.

Usage: layers.py FILE [--out DIR] [--no-carve]
Importable: map_layers(data) -> [Layer], carve(data, layer, out_dir) -> Path
"""
from __future__ import annotations

import argparse
import re
import struct
import sys
from dataclasses import dataclass
from pathlib import Path


@dataclass
class Layer:
    kind: str
    start: int
    end: int
    note: str = ""
    path: Path | None = None


def map_ico(d: bytes) -> list[Layer]:
    """An ICO header at the start: each icon entry names an offset and a size, often a PNG elsewhere in the file."""
    if len(d) < 6 or d[:4] != b"\0\0\1\0":
        return []
    count = struct.unpack("<H", d[4:6])[0]
    if not 0 < count < 64 or 6 + 16 * count > len(d):
        return []
    out = [Layer("ico", 0, 6 + 16 * count, f"{count} icon(s)")]
    for i in range(count):
        w, h, _, _, _, bpp, size, off = struct.unpack("<BBBBHHII", d[6 + 16 * i:22 + 16 * i])
        if 0 < size and off + size <= len(d):
            kind = "png" if d[off:off + 8] == b"\x89PNG\r\n\x1a\n" else "bmp"
            out.append(Layer(f"ico-image-{kind}", off, off + size, f"icon {i}: {w or 256}x{h or 256}, {bpp} bpp"))
    return out


def png_end(d: bytes, start: int) -> int | None:
    p = start + 8
    while p + 12 <= len(d):
        length, kind = struct.unpack(">I4s", d[p:p + 8])
        p += 12 + length
        if kind == b"IEND":
            return p
        if length > len(d):
            return None
    return None


def jpeg_end(d: bytes, start: int) -> int | None:
    """Walk a JPEG's segments to the scan, then find its end marker."""
    p = start + 2
    while p + 4 <= len(d):
        if d[p] != 0xFF:
            return None
        marker = d[p + 1]
        if marker == 0xD9:
            return p + 2
        if marker in (0x01, *range(0xD0, 0xD8)):
            p += 2
            continue
        length = struct.unpack(">H", d[p + 2:p + 4])[0]
        if marker == 0xDA:      # start of scan: entropy-coded data until a marker that is not a stuffed byte or a restart
            q = p + 2 + length
            while q + 1 < len(d):
                if d[q] == 0xFF and d[q + 1] not in (0x00, *range(0xD0, 0xD8)):
                    if d[q + 1] == 0xD9:
                        return q + 2
                    p = q
                    break
                q += 1
            else:
                return None
            continue
        p += 2 + length
    return None


def mp4_span(d: bytes, ftyp_at: int) -> tuple[int, int] | None:
    """From an ftyp box, walk the top-level boxes while they make sense."""
    start = ftyp_at - 4
    if start < 0:
        return None
    p, end = start, start
    while p + 8 <= len(d):
        size, kind = struct.unpack(">I4s", d[p:p + 8])
        if size == 1 and p + 16 <= len(d):
            size = struct.unpack(">Q", d[p + 8:p + 16])[0]
        if size < 8 or p + size > len(d) or not re.fullmatch(rb"[ -~\xa9]{4}", kind):
            break
        p += size
        end = p
    return (start, end) if end - start > 32 else None


def zip_span(d: bytes) -> tuple[int, int] | None:
    e = d.rfind(b"PK\x05\x06")
    if e < 0 or e + 22 > len(d):
        return None
    comment_len = struct.unpack("<H", d[e + 20:e + 22])[0]
    first = d.find(b"PK\x03\x04")
    return (first if first >= 0 else e, min(len(d), e + 22 + comment_len))


def zip_kind(d: bytes, start: int) -> str:
    """What kind of ZIP, from its part names: an Office document, an OpenDocument, a Java or Android archive, or a plain ZIP."""
    import io
    import zipfile
    try:
        names = zipfile.ZipFile(io.BytesIO(d[start:])).namelist()
    except (zipfile.BadZipFile, ValueError):
        return "zip"
    if "[Content_Types].xml" in names:
        for top, kind in (("word/", "docx"), ("ppt/", "pptx"), ("xl/", "xlsx")):
            if any(n.startswith(top) for n in names):
                return kind
        return "ooxml"
    if "mimetype" in names and b"opendocument" in d[start:start + 200]:
        return "odf"
    if "AndroidManifest.xml" in names:
        return "apk"
    if "META-INF/MANIFEST.MF" in names:
        return "jar"
    return "zip"


def map_layers(d: bytes) -> list[Layer]:
    layers = map_ico(d)
    for m in re.finditer(re.escape(b"\x89PNG\r\n\x1a\n"), d):
        end = png_end(d, m.start())
        if end and not any(l.start == m.start() for l in layers):
            layers.append(Layer("png", m.start(), end))
    for m in re.finditer(b"\xff\xd8\xff", d):
        end = jpeg_end(d, m.start())
        if end:
            layers.append(Layer("jpeg", m.start(), end))
    pdfs = [m.start() for m in re.finditer(rb"%PDF-\d", d)]
    if pdfs:
        eof = d.rfind(b"%%EOF")
        if eof > pdfs[0]:
            end = eof + 5
            while end < len(d) and d[end:end + 1] in (b"\r", b"\n"):
                end += 1
            layers.append(Layer("pdf", pdfs[0], end, f"{len(pdfs)} header(s)"))
    for m in re.finditer(b"ftyp", d):
        span = mp4_span(d, m.start())
        if span:
            layers.append(Layer("mp4", *span, d[m.start() + 4:m.start() + 8].decode("latin-1")))
            break
    h = re.search(rb"<!doctype html|<html", d, re.I)
    if h:
        e = re.compile(rb"</html\s*>", re.I).search(d, h.start())
        end = e.end() if e else len(d)
        # A page that never closes runs into the next layer: it ends where that one starts.
        nxt = [l.start for l in layers if l.start > h.start()]
        layers.append(Layer("html", h.start(), min([end, *nxt])))
    z = zip_span(d)
    if z:
        kind = zip_kind(d, z[0])
        layers.append(Layer("zip", *z, kind if kind != "zip" else ""))
    for sig, kind in ((b"GIF8", "gif"), (b"7z\xbc\xaf\x27\x1c", "7z"), (b"Rar!\x1a\x07", "rar"), (b"\x1f\x8b\x08", "gzip"),
                      (b"\x7fELF", "elf"), (b"OggS", "ogg"), (b"<svg", "svg")):
        for m in re.finditer(re.escape(sig), d):
            if not any(l.start <= m.start() < l.end and l.kind not in ("ico",) for l in layers):
                layers.append(Layer(kind, m.start(), m.start() + len(sig), "signature only, not carved"))
                break
    return sorted(layers, key=lambda l: l.start)


def standalone_zip(d: bytes, start: int, end: int) -> bytes:
    """The ZIP cut out with its offsets rewritten to count from its own start.

    The central directory records where each entry and the directory itself
    begin as positions in the whole file. Inside a polyglot those count from
    the polyglot's first byte, so a plain cut leaves every one pointing past
    the end: Python's zipfile quietly makes up the difference, but Ark,
    unzip and libarchive refuse the archive."""
    z = bytearray(d[start:end])
    e = z.rfind(b"PK\x05\x06")
    if e < 0:
        return bytes(z)
    n, cd_size, cd_off = struct.unpack("<HII", z[e + 10:e + 20])
    real_cd = e - cd_size
    shift = cd_off - real_cd          # how far the stored offsets are off: the bytes before the ZIP, when they count them
    if shift <= 0:
        return bytes(z)
    struct.pack_into("<I", z, e + 16, real_cd)
    p = real_cd
    for _ in range(n):
        if z[p:p + 4] != b"PK\x01\x02":
            break
        name_len, extra_len, comment_len = struct.unpack("<HHH", z[p + 28:p + 34])
        local = struct.unpack("<I", z[p + 42:p + 46])[0]
        if local >= shift:
            struct.pack_into("<I", z, p + 42, local - shift)
        p += 46 + name_len + extra_len + comment_len
    return bytes(z)


EXT = {"png": "png", "ico-image-png": "png", "ico-image-bmp": "bmp", "jpeg": "jpg", "pdf": "pdf", "mp4": "mp4",
       "html": "html", "zip": "zip"}


def carve(d: bytes, layer: Layer, out: Path) -> Path | None:
    ext = EXT.get(layer.kind)
    if not ext:
        return None
    if layer.kind == "zip" and layer.note in ("docx", "pptx", "xlsx", "odf", "jar", "apk"):
        ext = {"odf": "odt"}.get(layer.note, layer.note)
    path = out / f"layer-{layer.start:08x}-{layer.kind}.{ext}"
    if layer.kind == "mp4" and layer.start >= 8:
        # The sample table points at absolute offsets in the whole file: put an empty 'free' box where the
        # bytes before it were, so every offset still lands on its frame.
        data = struct.pack(">I4s", layer.start, b"free") + b"\0" * (layer.start - 8) + d[layer.start:layer.end]
    elif layer.kind == "zip":
        data = standalone_zip(d, layer.start, layer.end)
    elif layer.kind == "pdf" and layer.start < 1024:
        # The cross-reference table holds absolute offsets too; readers accept bytes before %PDF in the first kilobyte.
        data = d[:layer.end]
    else:
        data = d[layer.start:layer.end]
    path.write_bytes(data)
    layer.path = path
    return path


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Find the files inside a file, by offset, and carve them out.")
    ap.add_argument("file", type=Path)
    ap.add_argument("--out", type=Path, default=Path("output") / "layers")
    ap.add_argument("--no-carve", action="store_true", help="only print the map")
    a = ap.parse_args(argv)
    d = a.file.read_bytes()
    layers = map_layers(d)
    print(f"{a.file.name}: {len(d)} bytes, {len(layers)} layer(s)")
    if not a.no_carve:
        a.out.mkdir(parents=True, exist_ok=True)
    for l in layers:
        where = carve(d, l, a.out) if not a.no_carve else None
        print(f"  0x{l.start:08x}-0x{l.end:08x}  {l.kind:14} {l.end - l.start:>9} bytes  {l.note}" + (f"  -> {where}" if where else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
