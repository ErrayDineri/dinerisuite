# New challenge

Makes a challenge folder from the templates: `challenges/<category>/<event-name>/` with `files/` (the originals, executable bits removed), `output/`, a `WRITEUP.md` and a `solve.py`, and moves your downloaded files in.

## Usage

```
new.sh <category> <event-name> [files...]
```

- *category*: forensics, crypto, reverse, pwn, web, misc, osint or stego.
- *event-name*: e.g. `myctf-babyrsa`.
- *files*: what you downloaded (they are moved, not copied).

In the Toolbox, type these under **More arguments**.

## Tips

- The **New…** button in Challenges runs it with a dialog, and opens the new challenge.
- Fill the write-up's `**Flag:**`, `**Event:**` and `**Tags:**` lines: DineriSuite reads them to show the challenge's state.
