#!/usr/bin/env python3
"""motus.py: solve a Motus / Wordle / Lingo grid from its guesses.

Type each guess with its marks, one letter per mark:
    R (or 2, G) right letter, right place     (red in Motus, green in Wordle)
    Y (or 1)    in the word, somewhere else   (yellow)
    . (or 0, -) not in the word
A letter marked absent in one place but present elsewhere in the same guess
means the word holds it exactly that many times (the rule both games use).

Usage:
  motus.py crane:.YR.R slate:R.R.R
  motus.py --known "s...e" GUESS:MARKS...        (letters already placed, . unknown)
  motus.py --words my-list.txt --lang fr ...          (a word list; default /usr/share/dict/words)
Importable: solve(rows, words, known="") -> [word]
"""
from __future__ import annotations

import argparse
import re
import sys
import unicodedata
from pathlib import Path

LISTS = {"en": ["/usr/share/dict/words", "/usr/share/dict/american-english", "/usr/share/dict/british-english"],
         "fr": ["/usr/share/dict/french", "/usr/share/dict/francais"]}


def plain(word: str) -> str:
    """Lowercase, without accents: Motus is played on bare letters."""
    return "".join(c for c in unicodedata.normalize("NFD", word.lower()) if not unicodedata.combining(c))


def norm_marks(marks: str) -> str:
    return marks.upper().translate(str.maketrans({"2": "R", "G": "R", "1": "Y", "0": ".", "-": ".", "_": "."}))


def fits(word: str, rows: list[tuple[str, str]], known: str = "") -> bool:
    if known and any(k not in ".?_" and k != c for k, c in zip(known.lower(), word)):
        return False
    for guess, marks in rows:
        for i, (g, m) in enumerate(zip(guess, marks)):
            if m == "R" and word[i] != g:
                return False
            if m == "Y" and (word[i] == g or g not in word):
                return False
            if m == "." and word.count(g) != sum(1 for j in range(len(guess)) if guess[j] == g and marks[j] in "RY"):
                return False
    return True


def solve(rows: list[tuple[str, str]], words: list[str], known: str = "") -> list[str]:
    n = len(rows[0][0]) if rows else len(known)
    # Capitalised entries are names (Ronny, Paris): Motus and Wordle words are common words.
    cands = {plain(w) for w in words if w[:1].islower()}
    return sorted(w for w in cands if len(w) == n and w.isalpha() and fits(w, rows, known))


def load_words(path: str | None, lang: str) -> list[str]:
    for p in ([path] if path else LISTS.get(lang, [])):
        if p and Path(p).is_file():
            return Path(p).read_text(errors="ignore").split()
    return []


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Solve a Motus / Wordle grid from its guesses.")
    ap.add_argument("rows", nargs="*", help="GUESS:MARKS, marks R/Y/. (or 2/1/0)")
    ap.add_argument("--known", default="", help="letters already placed, . for unknown (e.g. s...e)")
    ap.add_argument("--words", default=None, help="a word list, one per line")
    ap.add_argument("--lang", default="en", choices=sorted(LISTS), help="which system word list to use")
    a = ap.parse_args(argv)
    rows = []
    # The rows may come as one argument with spaces (a form's text field): split them.
    for r in (x for arg in a.rows for x in arg.split()):
        guess, _, marks = r.partition(":")
        guess, marks = plain(guess), norm_marks(marks)
        if len(guess) != len(marks) or not re.fullmatch(r"[RY.]+", marks):
            print(f"{r}: write it GUESS:MARKS, as many marks as letters (R, Y or .)")
            return 2
        rows.append((guess, marks))
    if not rows and not a.known:
        print("give at least one GUESS:MARKS row, or --known")
        return 2
    words = load_words(a.words, a.lang)
    if not words:
        print("no word list found: give one with --words (sudo apt install wfrench for French)")
        return 2
    hits = solve(rows, words, a.known)
    print(f"{len(hits)} word(s) fit: " + (", ".join(hits[:50]) if hits else "none: check the marks, or try another word list"))
    return 0 if hits else 1


if __name__ == "__main__":
    sys.exit(main())
