#!/usr/bin/env python3
"""office_hidden.py: find what an Office document hides (pptx, docx, xlsx).

An Office file is a ZIP of XML parts. What a reader sees is only part of
what is in it. This lists, per format:

  PowerPoint  every shape in drawing order, and the text that can't be seen:
              under an opaque shape drawn later, in the colour of what is
              behind it, tiny, transparent, off the slide, or marked hidden;
              hidden slides; speaker notes
  Word        hidden runs (w:vanish), deleted text kept by tracked changes,
              white or tiny text
  Excel       hidden and very hidden sheets, hidden rows and columns with
              their values
  all         comments, the revision log (which shapes were changed, by
              whom, when), parts left in [trash]/ or that nothing refers
              to, macros, external links, embedded objects, metadata

and every flag-looking string. It only reads the file.

Usage: office_hidden.py FILE [--out DIR]       (the Office ZIP may sit inside another file)
Importable: analyse(zip_bytes) -> Result
"""
from __future__ import annotations

import argparse
import io
import os
import posixpath
import re
import sys
import zipfile
from dataclasses import dataclass, field
from pathlib import Path
from xml.etree import ElementTree as ET

NS = {
    "p": "http://schemas.openxmlformats.org/presentationml/2006/main",
    "a": "http://schemas.openxmlformats.org/drawingml/2006/main",
    "r": "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
    "w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main",
    "s": "http://schemas.openxmlformats.org/spreadsheetml/2006/main",
    "pc": "http://schemas.microsoft.com/office/powerpoint/2013/main/command",
    "ac": "http://schemas.microsoft.com/office/drawing/2013/main/command",
    "cp": "http://schemas.openxmlformats.org/package/2006/metadata/core-properties",
    "dc": "http://purl.org/dc/elements/1.1/",
    "dcterms": "http://purl.org/dc/terms/",
}
EMU_PER_PT = 12700
DEFAULT_FLAG = r"[A-Za-z0-9_]{2,16}\{[\x21-\x7c\x7e]{3,}\}"


def q(tag: str) -> str:
    """'p:sp' -> '{namespace}sp'."""
    prefix, _, name = tag.partition(":")
    return f"{{{NS[prefix]}}}{name}"


@dataclass
class Shape:
    id: str
    name: str
    kind: str                     # sp, pic, cxnSp, graphicFrame
    z: int                        # drawing order: later is on top
    rect: tuple[int, int, int, int] | None     # x, y, w, h in EMU
    opaque: bool
    fill: str | None              # resolved RGB of its own fill, when solid
    text: str
    text_rgb: str | None          # resolved RGB of most of its text
    min_size: float | None        # smallest text size in points
    alpha: float | None           # text transparency (1 = opaque)
    hidden: bool
    findings: list[str] = field(default_factory=list)


@dataclass
class Result:
    kind: str = ""
    metadata: list[str] = field(default_factory=list)
    slides: list[tuple[str, list[Shape]]] = field(default_factory=list)
    hidden_text: list[str] = field(default_factory=list)       # each: where - what
    notes: list[str] = field(default_factory=list)
    comments: list[str] = field(default_factory=list)
    revisions: list[str] = field(default_factory=list)
    leftovers: list[str] = field(default_factory=list)
    risky: list[str] = field(default_factory=list)
    flags: list[str] = field(default_factory=list)
    all_text: str = ""


# ------------------------------------------------------------ the package --

class Package:
    def __init__(self, data: bytes):
        self.z = zipfile.ZipFile(io.BytesIO(data))
        self.names = [n for n in self.z.namelist() if not n.endswith("/")]

    def xml(self, name: str) -> ET.Element | None:
        try:
            return ET.fromstring(self.z.read(name))
        except (KeyError, ET.ParseError):
            return None

    def rels(self, part: str) -> dict[str, tuple[str, bool]]:
        """A part's relationships: id -> (target part, external)."""
        d, base = posixpath.split(part)
        root = self.xml(posixpath.join(d, "_rels", base + ".rels"))
        out = {}
        if root is None:
            return out
        for rel in root:
            target, ext = rel.get("Target", ""), rel.get("TargetMode") == "External"
            if not ext:
                target = target.lstrip("/") if target.startswith("/") else posixpath.normpath(posixpath.join(d, target))
            out[rel.get("Id")] = (target, ext)
        return out

    def referenced(self) -> tuple[set[str], list[str]]:
        """Every part some relationship points at, and every external target."""
        refs, external = set(), []
        for n in self.names:
            if not n.endswith(".rels"):
                continue
            d = posixpath.dirname(posixpath.dirname(n))
            src = posixpath.join(d, posixpath.basename(n)[:-5])
            for _, (target, ext) in self.rels(src if not n.startswith("_rels/") else "").items():
                (external.append(target) if ext else refs.add(target))
        return refs, external


def text_of(el: ET.Element | None, tag: str) -> str:
    return "" if el is None else "".join(t.text or "" for t in el.iter(q(tag)))


# ------------------------------------------------------------------ colour --

class Colours:
    """Theme colours, and the slide master's map from bg1/tx1 to them."""

    def __init__(self, pkg: Package):
        self.theme: dict[str, str] = {}
        theme = next((n for n in pkg.names if re.match(r"(ppt|word|xl)/theme/theme\d*\.xml$", n)), None)
        root = pkg.xml(theme) if theme else None
        scheme = root.find(".//" + q("a:clrScheme")) if root is not None else None
        if scheme is not None:
            for c in scheme:
                tag = c.tag.split("}")[1]
                val = c.find(q("a:srgbClr"))
                sys_ = c.find(q("a:sysClr"))
                self.theme[tag] = (val.get("val") if val is not None else sys_.get("lastClr") if sys_ is not None else "").upper()
        self.map = {"bg1": "lt1", "tx1": "dk1", "bg2": "lt2", "tx2": "dk2"}
        master = pkg.xml("ppt/slideMasters/slideMaster1.xml")
        cm = master.find(q("p:clrMap")) if master is not None else None
        if cm is not None:
            self.map.update(cm.attrib)

    def resolve(self, el: ET.Element | None) -> str | None:
        """The RGB of an a:solidFill (or a colour element itself)."""
        if el is None:
            return None
        for c in el.iter():
            tag = c.tag.split("}")[-1]
            if tag == "srgbClr":
                return c.get("val", "").upper()
            if tag == "sysClr":
                return c.get("lastClr", "").upper()
            if tag == "schemeClr":
                name = c.get("val")
                return self.theme.get(self.map.get(name, name), self.theme.get(name))
            if tag == "prstClr":
                return {"white": "FFFFFF", "black": "000000"}.get(c.get("val"), c.get("val"))
        return None

    def alpha(self, el: ET.Element | None) -> float | None:
        if el is None:
            return None
        a = el.find(".//" + q("a:alpha"))
        return int(a.get("val")) / 100000 if a is not None else None


# ------------------------------------------------------------- PowerPoint --

def _xfrm(el: ET.Element | None):
    if el is None:
        return None
    off, ext = el.find(q("a:off")), el.find(q("a:ext"))
    if off is None or ext is None:
        return None
    r = [int(off.get("x")), int(off.get("y")), int(ext.get("cx")), int(ext.get("cy"))]
    ch_off, ch_ext = el.find(q("a:chOff")), el.find(q("a:chExt"))
    if ch_off is not None and ch_ext is not None:
        r += [int(ch_off.get("x")), int(ch_off.get("y")), int(ch_ext.get("cx")) or 1, int(ch_ext.get("cy")) or 1]
    return r


def _shapes(tree: ET.Element, colours: Colours, transform=lambda r: r) -> list[Shape]:
    """The shapes of a shape tree in drawing order, group shapes opened, their positions mapped to the slide."""
    out: list[Shape] = []
    for el in tree:
        tag = el.tag.split("}")[-1]
        if tag == "grpSp":
            g = _xfrm(el.find(q("p:grpSpPr") + "/" + q("a:xfrm")))
            if g and len(g) == 8:
                gx, gy, gw, gh, cx, cy, cw, ch = g

                def inner(r, gx=gx, gy=gy, gw=gw, gh=gh, cx=cx, cy=cy, cw=cw, ch=ch, outer=transform):
                    if r is None:
                        return None
                    sx, sy = gw / cw, gh / ch
                    return outer((round(gx + (r[0] - cx) * sx), round(gy + (r[1] - cy) * sy), round(r[2] * sx), round(r[3] * sy)))
                out.extend(_shapes(el, colours, inner))
            else:
                out.extend(_shapes(el, colours, transform))
            continue
        if tag not in ("sp", "pic", "cxnSp", "graphicFrame"):
            continue
        nv = el.find(".//" + q("p:cNvPr"))
        sppr = el.find(q("p:spPr"))
        xf = _xfrm(sppr.find(q("a:xfrm")) if sppr is not None else el.find(q("p:xfrm")))
        rect = transform(tuple(xf[:4])) if xf else None
        fill_el = sppr.find(q("a:solidFill")) if sppr is not None else None
        has_fill = sppr is not None and any(sppr.find(q(t)) is not None for t in ("a:solidFill", "a:gradFill", "a:blipFill", "a:pattFill"))
        no_fill = sppr is not None and sppr.find(q("a:noFill")) is not None
        style_fill = el.find(q("p:style") + "/" + q("a:fillRef"))
        opaque = tag == "pic" or has_fill or (not no_fill and style_fill is not None and style_fill.get("idx", "0") != "0")
        if fill_el is not None and (colours.alpha(fill_el) or 1) < 0.5:
            opaque = False
        runs = el.findall(".//" + q("a:r"))
        sizes = [int(r.find(q("a:rPr")).get("sz")) / 100 for r in runs
                 if r.find(q("a:rPr")) is not None and r.find(q("a:rPr")).get("sz")]
        rgbs, alphas = [], []
        for r in runs:
            rpr = r.find(q("a:rPr"))
            f = rpr.find(q("a:solidFill")) if rpr is not None else None
            rgbs.append(colours.resolve(f) or colours.theme.get(colours.map.get("tx1", "dk1"), "000000"))
            if f is not None and colours.alpha(f) is not None:
                alphas.append(colours.alpha(f))
        paras = ["".join(t.text or "" for t in p.iter(q("a:t"))) for p in el.iter(q("a:p"))]
        text = "\n".join(p for p in paras if p)
        out.append(Shape(id=nv.get("id", "?") if nv is not None else "?", name=nv.get("name", "") if nv is not None else "",
                         kind=tag, z=0, rect=rect, opaque=opaque, fill=colours.resolve(fill_el), text=text,
                         text_rgb=max(set(rgbs), key=rgbs.count) if rgbs else None,
                         min_size=min(sizes) if sizes else None, alpha=min(alphas) if alphas else None,
                         hidden=nv is not None and nv.get("hidden") in ("1", "true")))
    return out


def _contains(outer, inner, share: float = 0.9) -> bool:
    """Whether outer covers at least share of inner."""
    ox, oy, ow, oh = outer
    ix, iy, iw, ih = inner
    w = max(0, min(ox + ow, ix + iw) - max(ox, ix))
    h = max(0, min(oy + oh, iy + ih) - max(oy, iy))
    return iw * ih > 0 and w * h >= share * iw * ih


def _background(pkg: Package, slide: str, colours: Colours) -> str:
    """The slide's background colour: its own, else its layout's, else its master's; white when none says."""
    parts = [slide]
    rels = pkg.rels(slide)
    layout = next((t for t, _ in rels.values() if "slideLayout" in t), None)
    if layout:
        parts.append(layout)
        master = next((t for t, _ in pkg.rels(layout).values() if "slideMaster" in t), None)
        if master:
            parts.append(master)
    for part in parts:
        root = pkg.xml(part)
        bg = root.find(".//" + q("p:bg")) if root is not None else None
        if bg is not None:
            rgb = colours.resolve(bg)
            if rgb:
                return rgb
    return "FFFFFF"


def check_pptx(pkg: Package, r: Result) -> None:
    colours = Colours(pkg)
    pres = pkg.xml("ppt/presentation.xml")
    sz = pres.find(q("p:sldSz")) if pres is not None else None
    sw, sh = (int(sz.get("cx")), int(sz.get("cy"))) if sz is not None else (12192000, 6858000)
    slides = sorted((n for n in pkg.names if re.match(r"ppt/slides/slide\d+\.xml$", n)), key=lambda n: int(re.findall(r"\d+", n)[-1]))
    for slide in slides:
        root = pkg.xml(slide)
        if root is None:
            continue
        label = posixpath.basename(slide)
        if root.get("show") == "0":
            r.hidden_text.append(f"{label}: the whole slide is hidden from the slide show")
        tree = root.find(".//" + q("p:spTree"))
        shapes = _shapes(tree, colours) if tree is not None else []
        for i, s in enumerate(shapes):
            s.z = i
        bg = _background(pkg, slide, colours)
        for s in shapes:
            if s.hidden:
                s.findings.append("marked hidden")
            if s.rect:
                x, y, w, h = s.rect
                if x + w <= 0 or y + h <= 0 or x >= sw or y >= sh:
                    s.findings.append("entirely off the slide")
                elif not _contains((0, 0, sw, sh), s.rect, 0.5):
                    s.findings.append("mostly off the slide")
            if s.text:
                cover = [o for o in shapes[s.z + 1:] if o.opaque and o.rect and s.rect and _contains(o.rect, s.rect)]
                if cover:
                    s.findings.append("under " + ", ".join(f"shape {o.id} ({o.name}), drawn later with an opaque fill" for o in cover))
                behind = next((o.fill for o in reversed(shapes[:s.z]) if o.opaque and o.fill and o.rect and s.rect
                               and _contains(o.rect, s.rect)), None)
                behind = s.fill or behind or bg
                if s.text_rgb and behind and s.text_rgb == behind:
                    s.findings.append(f"text in the colour of what is behind it (#{behind})")
                if s.min_size is not None and s.min_size < 4:
                    s.findings.append(f"text {s.min_size:g} pt")
                if s.alpha is not None and s.alpha < 0.1:
                    s.findings.append(f"text {s.alpha:.0%} opaque")
                if s.findings:
                    r.hidden_text.append(f"{label} shape {s.id} ({s.name}): {'; '.join(s.findings)}\n    {s.text}")
        r.slides.append((label, shapes))
    for n in sorted(x for x in pkg.names if re.match(r"ppt/notesSlides/notesSlide\d+\.xml$", x)):
        t = "\n".join("".join(x.text or "" for x in p.iter(q("a:t"))) for p in pkg.xml(n).iter(q("a:p")))
        t = re.sub(r"\n+", "\n", t).strip()
        if t and not re.fullmatch(r"\d+", t):
            r.notes.append(f"{posixpath.basename(n)}: {t}")
    for n in sorted(x for x in pkg.names if re.match(r"ppt/(comments|comments/modernComment).*\.xml$|ppt/comments/.*\.xml$", x)):
        for c in pkg.xml(n).iter():
            if c.tag.endswith("}text") or c.tag.endswith("}t"):
                if (c.text or "").strip():
                    r.comments.append(f"{posixpath.basename(n)}: {c.text.strip()}")
    names = {s.id: f"{s.kind} {s.id} ({s.name})" for _, shapes in r.slides for s in shapes}
    for n in sorted(x for x in pkg.names if x.startswith("ppt/changesInfos/")):
        root = pkg.xml(n)
        if root is None:
            continue
        for ch in root.iter():
            tag = ch.tag.split("}")[-1]
            if tag in ("spChg", "picChg", "grpSpChg", "sldChg", "docChg"):
                # (An element with no children counts as false: each lookup is tested against None.)
                data = next((x for x in (ch.find(q("ac:chgData")), ch.find(q("pc:chgData"))) if x is not None), None)
                mk = next((x for x in (ch.find(".//" + q(t)) for t in ("ac:spMk", "ac:picMk", "ac:grpSpMk")) if x is not None), None)
                what = names.get(mk.get("id"), f"shape {mk.get('id')}") if mk is not None else tag
                if data is not None and tag not in ("docChg",):
                    r.revisions.append(f"{data.get('dt', '?')}  {data.get('name', '?')}: {ch.get('chg', '')} {what}")


# ------------------------------------------------------------------- Word --

def check_docx(pkg: Package, r: Result) -> None:
    for part in sorted(n for n in pkg.names if re.match(r"word/(document|header\d*|footer\d*|footnotes|endnotes)\.xml$", n)):
        root = pkg.xml(part)
        if root is None:
            continue
        hidden, white, tiny, deleted = [], [], [], []
        for run in root.iter(q("w:r")):
            rpr = run.find(q("w:rPr"))
            t = "".join(x.text or "" for x in run.iter(q("w:t")))
            dt = "".join(x.text or "" for x in run.iter(q("w:delText")))
            if dt:
                deleted.append(dt)
            if not t or rpr is None:
                continue
            if rpr.find(q("w:vanish")) is not None or rpr.find(q("w:specVanish")) is not None:
                hidden.append(t)
            col = rpr.find(q("w:color"))
            if col is not None and col.get(q("w:val"), "").upper() in ("FFFFFF", "FEFEFE"):
                white.append(t)
            size = rpr.find(q("w:sz"))
            if size is not None and int(size.get(q("w:val"), "24")) < 8:
                tiny.append(t)
        label = posixpath.basename(part)
        for what, items in (("hidden text (w:vanish)", hidden), ("white text", white), ("text under 4 pt", tiny),
                            ("deleted text kept by tracked changes", deleted)):
            if items:
                r.hidden_text.append(f"{label}: {what}:\n    {''.join(items)}")
    c = pkg.xml("word/comments.xml")
    if c is not None:
        for com in c.iter(q("w:comment")):
            r.comments.append(f"{com.get(q('w:author'), '?')}: {text_of(com, 'w:t')}")


# ------------------------------------------------------------------ Excel --

def check_xlsx(pkg: Package, r: Result) -> None:
    sst = pkg.xml("xl/sharedStrings.xml")
    strings = ["".join(t.text or "" for t in si.iter(q("s:t"))) for si in sst.iter(q("s:si"))] if sst is not None else []
    wb = pkg.xml("xl/workbook.xml")
    rels = pkg.rels("xl/workbook.xml")
    if wb is None:
        return
    for sheet in wb.iter(q("s:sheet")):
        name, state = sheet.get("name"), sheet.get("state", "visible")
        target = rels.get(sheet.get(q("r:id")), ("", False))[0]
        ws = pkg.xml(target)
        if state != "visible":
            r.hidden_text.append(f"sheet {name!r} is {state}" + (" (only VBA or editing the XML can show it)" if state == "veryHidden" else ""))
        if ws is None:
            continue
        hidden_cols = [(int(c.get("min")), int(c.get("max"))) for c in ws.iter(q("s:col")) if c.get("hidden") in ("1", "true")]
        for row in ws.iter(q("s:row")):
            row_hidden = row.get("hidden") in ("1", "true")
            for cell in row.iter(q("s:c")):
                ref = cell.get("r", "")
                col = sum((ord(ch) - 64) * 26 ** i for i, ch in enumerate(reversed(re.match(r"[A-Z]+", ref).group()))) if ref else 0
                in_col = any(a <= col <= b for a, b in hidden_cols)
                v = cell.find(q("s:v"))
                val = text_of(cell, "s:t") if cell.get("t") == "inlineStr" else (v.text if v is not None else "")
                if cell.get("t") == "s" and val and val.isdigit() and int(val) < len(strings):
                    val = strings[int(val)]
                if val and (row_hidden or in_col or state != "visible"):
                    r.hidden_text.append(f"{name}!{ref} ({'hidden row' if row_hidden else 'hidden column' if in_col else state + ' sheet'}): {val}")
    names = wb.find(q("s:definedNames"))
    if names is not None:
        for dn in names:
            r.metadata.append(f"defined name {dn.get('name')} = {dn.text}" + (" (hidden)" if dn.get("hidden") in ("1", "true") else ""))
    for n in sorted(x for x in pkg.names if re.match(r"xl/comments\d*\.xml$", x)):
        for com in pkg.xml(n).iter(q("s:comment")):
            r.comments.append(f"{com.get('ref')}: {text_of(com, 's:t')}")


# -------------------------------------------------------------- every kind --

def check_common(pkg: Package, r: Result) -> None:
    core = pkg.xml("docProps/core.xml")
    if core is not None:
        for el in core:
            if (el.text or "").strip():
                r.metadata.append(f"{el.tag.split('}')[-1]}: {el.text.strip()}")
    app = pkg.xml("docProps/app.xml")
    if app is not None:
        for el in app:
            if el.tag.split("}")[-1] in ("Application", "Company", "Manager", "Template", "HyperlinkBase") and (el.text or "").strip():
                r.metadata.append(f"{el.tag.split('}')[-1]}: {el.text.strip()}")
    custom = pkg.xml("docProps/custom.xml")
    if custom is not None:
        for prop in custom:
            val = "".join(x.text or "" for x in prop).strip()
            r.metadata.append(f"custom property {prop.get('name')}: {val}")
    refs, external = pkg.referenced()
    for t in external:
        r.risky.append(f"external link: {t}")
    for n in pkg.names:
        low = n.lower()
        if low.endswith("vbaproject.bin"):
            r.risky.append(f"macros: {n} (olevba reads them)")
        elif "/embeddings/" in low or "/activex/" in low:
            r.risky.append(f"embedded object: {n}")
    for n in pkg.names:
        if n == "[Content_Types].xml" or n.endswith(".rels") or n in refs:
            continue
        data = pkg.z.read(n)
        what = "left in the [trash] folder" if n.startswith("[trash]") else "referred to by nothing"
        printable = re.findall(rb"[\x20-\x7e]{6,}", data)
        preview = (b" | ".join(printable[:6]).decode() if printable else data[:32].hex(" "))
        r.leftovers.append(f"{n} ({len(data)} bytes, {what}): {preview[:300]}")


def analyse(data: bytes, flag_format: str = DEFAULT_FLAG) -> Result:
    start = data.find(b"PK\x03\x04")
    pkg = Package(data[start:] if start > 0 else data)
    r = Result()
    if any(n.startswith("ppt/") for n in pkg.names):
        r.kind = "pptx"
        check_pptx(pkg, r)
    elif any(n.startswith("word/") for n in pkg.names):
        r.kind = "docx"
        check_docx(pkg, r)
    elif any(n.startswith("xl/") for n in pkg.names):
        r.kind = "xlsx"
        check_xlsx(pkg, r)
    else:
        r.kind = "zip"
    check_common(pkg, r)
    # The text as it reads: Office splits a word into several runs (spell-check, a change of style), so the
    # runs of a paragraph are joined without spaces, and paragraphs end with a new line.
    texts = [s.text for _, shapes in r.slides for s in shapes]
    for n in pkg.names:
        raw = pkg.z.read(n)
        if n.endswith(".xml"):
            x = raw.decode("utf-8", "replace")
            for para in re.split(r"</(?:\w+:)?p>", x):
                texts.append("".join(re.findall(r"<(?:\w+:)?(?:t|delText|v)\b[^>]*>([^<]*)<", para)))
        else:
            texts.append(raw.decode("latin-1"))
    r.all_text = "\n".join(texts)
    r.flags = list(dict.fromkeys(m.group() for m in re.finditer(flag_format, r.all_text)
                                 if not re.search(r"\{\s*[a-z-]+\s*:", m.group())))
    return r


def report(r: Result, say=print) -> None:
    say(f"Office document: {r.kind}")
    if r.metadata:
        say("metadata:\n  " + "\n  ".join(r.metadata))
    for label, shapes in r.slides:
        say(f"{label}: {len(shapes)} shapes, in drawing order (later is on top):")
        for s in shapes:
            pos = f"at {s.rect[0] // EMU_PER_PT},{s.rect[1] // EMU_PER_PT} pt, {s.rect[2] // EMU_PER_PT}x{s.rect[3] // EMU_PER_PT}" if s.rect else "placeholder"
            fill = "opaque" + (f" #{s.fill}" if s.fill else "") if s.opaque else "see-through"
            text = (s.text[:70].replace("\n", " / ") + ("..." if len(s.text) > 70 else "")) if s.text else ""
            say(f"  {s.z:2}. {s.kind} {s.id} ({s.name}) {pos}, {fill}" + (f": {text!r}" if text else ""))
    if r.hidden_text:
        say("TEXT THAT CAN'T BE SEEN:")
        for h in r.hidden_text:
            say("  " + h)
    else:
        say("no hidden text found")
    for title, items in (("speaker notes", r.notes), ("comments", r.comments), ("revision log", r.revisions),
                         ("leftover parts", r.leftovers), ("macros, links, embedded objects", r.risky)):
        if items:
            say(f"{title}:\n  " + "\n  ".join(items))
    say("flags: " + (", ".join(r.flags) if r.flags else "none"))


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Find what an Office document hides.")
    ap.add_argument("file", type=Path)
    ap.add_argument("--out", type=Path, default=None, help="also save every part's text here")
    ap.add_argument("--flag-format", default=os.environ.get("CTF_FLAG_FORMAT") or DEFAULT_FLAG)
    a = ap.parse_args(argv)
    try:
        r = analyse(a.file.read_bytes(), a.flag_format)
    except zipfile.BadZipFile:
        print("not an Office document (no ZIP inside); old .doc/.ppt/.xls files are OLE: try olevba or oleid")
        return 2
    report(r)
    if a.out:
        a.out.mkdir(parents=True, exist_ok=True)
        (a.out / "office-text.txt").write_text(r.all_text)
    return 0


if __name__ == "__main__":
    sys.exit(main())
