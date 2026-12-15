#!/usr/bin/env python3
"""zip_parts.py: open an encrypted ZIP with a password made of parts.

CTFs often split a password into pieces found in different places ("put the
three parts together, in lowercase"). This tries the parts joined in every
order (up to 4 of them), as given and in lowercase, against a ZIP (the ZIP
may sit inside another file). A part can be a whole sentence: what follows
"the password is" / "le mot de passe est" / "the code word is" is taken out,
even when the words run together without spaces, and when two such phrases
(two languages) agree, their shared word is taken.

ZipCrypto entries are tried with Python's zipfile; AES ones (method 99) with
7z when it is installed.

Usage: zip_parts.py ZIP --part WORD [--part SENTENCE]... [--out DIR] [--max 4]
Importable: phrase_candidates(text) -> [word], try_parts(zip_bytes, parts) -> (password, {name: bytes}) | None
"""
from __future__ import annotations

import argparse
import io
import itertools
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


def phrase_candidates(text: str) -> list[str]:
    """What follows 'the password is' / 'le mot de passe est' (spaced or run together), as possible password parts.

    When two such phrases follow each other (one per language), the word they share is the answer."""
    t = text.lower()
    # Each phrase's answer runs to where the next phrase starts: run-together text has no spaces to stop at.
    key = re.compile(r"(?:the ?)?(?:password|pass ?word|code ?word|(?:le ?)?mot[ -]?de[ -]?passe|(?:le ?)?mot[ -]?code)"
                     r"\W*(?:is|est|:)?\W*")
    hits = list(key.finditer(t))
    caps = []
    for k, m in enumerate(hits):
        stop = hits[k + 1].start() if k + 1 < len(hits) else len(t)
        word = re.match(r"[a-z0-9_]+", t[m.end():stop])
        if word and len(word.group()) >= 3:
            caps.append(word.group())
    out: list[str] = []
    for a, b in itertools.combinations(caps, 2):
        common = os.path.commonprefix([a, b])
        if len(common) >= 4:
            out.append(common)
    if out:     # two phrases agree on a word: that is the answer, their tails are not
        return list(dict.fromkeys(out))
    for c in caps:
        # One phrase alone: the answer is somewhere at its start (the rest is "all in lowercase" and so on).
        out.extend([c] if len(c) <= 12 else [c[:k] for k in range(4, 13)])
    return list(dict.fromkeys(out))


def expand(parts: list[str]) -> list[str]:
    """The parts to try: each given word, and the words taken out of any sentence among them, best first."""
    out: list[str] = []
    for p in parts:
        found = phrase_candidates(p)
        out.extend(found)
        if not found and " " not in p.strip():
            out.append(p.strip())
    return list(dict.fromkeys(x for x in out if x))


def _aes_try(zip_bytes: bytes, password: str) -> dict[str, bytes] | None:
    if not shutil.which("7z"):
        return None
    with tempfile.TemporaryDirectory() as t:
        src, dst = Path(t) / "a.zip", Path(t) / "x"
        src.write_bytes(zip_bytes)
        p = subprocess.run(["7z", "x", "-y", f"-p{password}", f"-o{dst}", str(src)], capture_output=True)
        if p.returncode != 0:
            return None
        return {str(f.relative_to(dst)): f.read_bytes() for f in dst.rglob("*") if f.is_file()}


def try_parts(zip_bytes: bytes, parts: list[str], most: int = 4) -> tuple[str, dict[str, bytes], int] | None:
    """The password that opens the ZIP, its files, and how many tries it took; None when no order of the parts works."""
    z = zipfile.ZipFile(io.BytesIO(zip_bytes))
    infos = [i for i in z.infolist() if not i.is_dir()]
    target = min(infos, key=lambda i: i.file_size)
    aes = any(i.compress_type == 99 for i in infos)
    pool = expand(parts)[:10]
    tried = 0
    for r in range(1, min(most, len(pool)) + 1):
        for combo in itertools.permutations(pool, r):
            for pw in dict.fromkeys(("".join(combo), "".join(combo).lower())):
                tried += 1
                if aes:
                    files = _aes_try(zip_bytes, pw)
                    if files is not None:
                        return pw, files, tried
                    continue
                try:
                    z.read(target, pwd=pw.encode())
                except Exception:
                    continue
                return pw, {i.filename: z.read(i, pwd=pw.encode()) for i in infos}, tried
    return None


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Open an encrypted ZIP with a password made of parts, in every order.")
    ap.add_argument("zip", type=Path, help="the ZIP, or a file with a ZIP at its end")
    ap.add_argument("--part", action="append", default=[], help="a part, or a sentence holding one (repeatable, or comma-separated)")
    ap.add_argument("--max", type=int, default=4, help="most parts joined at once")
    ap.add_argument("--out", type=Path, default=Path("output") / "zip")
    a = ap.parse_args(argv)
    parts = [p for v in a.part for p in v.split(",") if p.strip()]
    if not parts:
        print("give the parts with --part")
        return 2
    print(f"parts to try: {expand(parts)[:10]}")
    found = try_parts(a.zip.read_bytes(), parts, a.max)
    if not found:
        print("no order of the parts opened it")
        return 1
    pw, files, tried = found
    print(f"PASSWORD FOUND after {tried} tries: {pw}")
    a.out.mkdir(parents=True, exist_ok=True)
    for name, data in files.items():
        dest = a.out / Path(name).name          # names only: a ZIP's paths could point outside the folder
        dest.write_bytes(data)
        print(f"{name} -> {dest}")
        if len(data) < 4000:
            print(data.decode("utf-8", "replace").strip())
    return 0


if __name__ == "__main__":
    sys.exit(main())
