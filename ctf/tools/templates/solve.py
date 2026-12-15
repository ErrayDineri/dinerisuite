#!/usr/bin/env python3
"""Solve script for this challenge. Run with the CTF venv:
    ~/projects/dinerisuite/ctf/envs/main/.venv/bin/python -I solve.py files/<input>
"""
import re
import sys
from pathlib import Path

FLAG_RE = re.compile(rb"[A-Za-z0-9_]{2,12}\{[^}]{3,}\}")   # tighten to the event's format
HERE = Path(__file__).resolve().parent
OUT = HERE / "output"


def find_flags(data: bytes) -> list[bytes]:
    return sorted(set(FLAG_RE.findall(data)))


def main(argv: list[str]) -> None:
    if len(argv) < 2:
        sys.exit(__doc__)
    data = Path(argv[1]).read_bytes()
    OUT.mkdir(exist_ok=True)

    # --- solve here -----------------------------------------------------
    result = data
    # --------------------------------------------------------------------

    (OUT / "result.bin").write_bytes(result)
    print(find_flags(result) or "no flag pattern found; inspect output/result.bin")


if __name__ == "__main__":
    main(sys.argv)
