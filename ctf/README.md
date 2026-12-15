# DineriSuite CTF workspace

Everything CTF-related lives here: challenges, write-ups, solve scripts, tools, Python environments, wordlists and the guide. DineriSuite runs the tools and shows the guide; everything also works from a terminal.

What git keeps: this README, `guide/`, your own scripts in `tools/` with their catalogue entries, and the environments' recipes. What it doesn't keep: `challenges/` (files, flags, write-ups), the environments themselves, third-party tools and wordlists. On a fresh clone, `uv sync --project envs/<env>` rebuilds an environment, a third-party tool's catalogue entry names the repository and commit to clone it from, and `wordlists/README.md` says where the lists come from.

```
~/projects/dinerisuite/ctf/
├── README.md              ← you are here
├── guide/                 ← general CTF guide (how to think, per-category cheat sheets)
├── tools/                 ← scripts, templates, catalog/ (how to run each tool), third-party/
├── envs/                  ← Python environments (uv): main, and one per tool that needs its own
├── wordlists/             ← rockyou.txt, jwt.secrets.list (not in git)
└── challenges/<category>/<event>-<name>/   ← one folder per challenge
```

## Quick start for a new challenge

```bash
~/projects/dinerisuite/ctf/tools/new.sh forensics myctf-babyrsa ~/Downloads/chall/*   # scaffold + move the files in
cd ~/projects/dinerisuite/ctf/challenges/forensics/myctf-babyrsa
~/projects/dinerisuite/ctf/tools/triage.sh files/*                                         # first look
FLAG_RE='ADV\{[^}]+\}' ~/projects/dinerisuite/ctf/tools/triage.sh files/*                  # with the event's flag format
~/projects/dinerisuite/ctf/envs/main/.venv/bin/python -I solve.py files/…                # solve with the main environment
# fill in WRITEUP.md while it's fresh
```

## Guide

| Chapter | Covers |
|---|---|
| [00 · Methodology](guide/00-methodology.md) | The read → triage → hypothesise → test → automate → write-up loop, a gotcha checklist, safety, what to do when stuck |
| [01 · Forensics](guide/01-forensics.md) | Magic bytes, carving, pcaps (incl. 802.11), memory, disk, logs, stego, documents |
| [06 · Misc](guide/06-misc.md) | Encodings, esolangs, QR codes, archives, git history, scripting `nc` services |
| [07 · OSINT](guide/07-osint.md) | Image geolocation, personas, domains, search operators |
| [Tools catalogue](guide/tools.md) | What to use for each category, and where it lives on this machine |

Chapters 02 (crypto), 03 (reverse), 04 (pwn) and 05 (web) aren't written yet. Until they are, the tools catalogue and the write-ups below cover those areas.

## Tools

| Path | What |
|---|---|
| `tools/triage.sh` | Read-only first look at any file(s) |
| `tools/new.sh` | Scaffold `challenges/<cat>/<name>/` from the templates |
| `tools/check-tools.sh` | Installed/missing tools, with install hints |
| `tools/templates/` | `WRITEUP.md`, `solve.py` |
| `tools/polyglot.py` | Takes any file apart layer by layer and runs the tools below on each layer |
| `tools/layers.py` | Finds and carves the files inside a file (offsets kept so they open) |
| `tools/pdf_hidden_text.py` | PDF text, and the text set apart by size, colour or invisibility |
| `tools/video_flashes.py` | Frames a video shows for an instant, with the QR codes in them |
| `tools/qr_scan.py` | QR codes and barcodes in pictures |
| `tools/office_hidden.py` | What a pptx, docx or xlsx hides |
| `tools/zip_parts.py` | An encrypted ZIP opened with a password made of parts |
| `tools/motus.py` | Motus / Wordle grids solved against a word list |
| `tools/catalog/` | One entry per tool: category, how to run it, its inputs, its environment ([format](tools/catalog/README.md)) |
| `tools/third-party/BitRSA/` | RSA attack collection (git clone, not in git here), run in `envs/sage` |

Scripts in `tools/` show up in DineriSuite's Toolbox on their own; a catalogue entry gives a tool a category, a form for its inputs, an environment and a group heading. Each tool's guide is `guide/tools/<entry or script name>.md`.

## Python environments

Managed with [uv](https://docs.astral.sh/uv/) (in `~/.local/bin`). Each is a folder in `envs/` with a `pyproject.toml`, `.python-version` and `uv.lock`; the `.venv` inside is generated.

| Env | Python | For |
|---|---|---|
| `envs/main` | 3.12 | Everything by default: pwntools, pycryptodome, cryptography, requests, gmpy2, sympy, z3 |
| `envs/sage` | 3.12 | Everything in main plus Sage (passagemath, about 4 GB): BitRSA and any Sage-based tool or solver. It *extends* main: its package list is main's plus its own `extra`, resolved together, and DineriSuite keeps it in step when main changes. It is built when a tool first needs it. |

```bash
uv add --project ~/projects/dinerisuite/ctf/envs/main z3-solver          # add a library to main
uv sync --project ~/projects/dinerisuite/ctf/envs/main                   # rebuild an environment from its lock
```

A tool gets its own environment only when it needs one: different pins, another Python version, or something heavy. An environment can extend another (`[tool.dineri] extends = "main"`, with its own packages in `extra`) rather than repeat it; stacking two environments at run time is avoided on purpose, since a package in both, in two versions, would silently mix. DineriSuite's Environments tab checks a requirements file against main and offers to make one.

## Challenge folder convention

```
challenges/<category>/<event>-<name>/
├── files/        untouched originals as given (evidence; executable bits removed)
├── output/       anything recovered or decrypted
├── solve.py      reproducible solution
└── WRITEUP.md    template: tools/templates/WRITEUP.md
```

Categories: `forensics crypto reverse pwn web misc osint stego`. Put a challenge under its **main** category and list the others in its *Tags* line, so `grep -ri "tags:.*aes" challenges` finds it.

## Challenges

The index of challenges, with their flags, is [`challenges/INDEX.md`](challenges/INDEX.md). It and everything else under `challenges/` stay out of git, apart from the empty category folders.

## Safety

- Challenge files are untrusted. Only run malware samples in a VM. Static analysis is always fine.
- Run Python with `-I` and pass challenge files as arguments, so a planted module in a downloaded folder can't be imported.
- Only attack infrastructure that the CTF puts in scope.
