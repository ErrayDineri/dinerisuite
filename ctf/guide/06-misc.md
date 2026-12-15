# 06 · Misc

Misc is the catch-all category. The skill it needs most is **recognising a format quickly**.

## Encodings and number formats

- **CyberChef → Magic** is the first try for anything that looks like gibberish text.
- Numbers: decimal ASCII (`72 101 108`), octal (`110 145`), binary in groups of 8, and big ints → `long_to_bytes(n)`.
- Unicode tricks: zero-width characters (`U+200B`, `U+200C`, `U+200D`, `U+FEFF`). Check with `cat -v` or `python -c "print([hex(ord(c)) for c in s])"`.
- Number bases in a puzzle: base 3, base 36, phone keypad (T9), Morse, braille, semaphore, pigpen. dCode.fr has a decoder for almost all of them.

## Esoteric languages

| Looks like | Language | Run it at |
|---|---|---|
| `++++[>+++<-]>.` | Brainfuck | dCode, tio.run |
| `Ook. Ook?` | Ook! | dCode |
| only spaces/tabs/newlines | Whitespace | tio.run |
| colourful pixel blocks | Piet | npiet online |
| `(=<\`#9]~6ZY` | Malbolge | tio.run |
| JS made of `[]()!+` | JSFuck | paste it into the browser console (in a private window) |

## QR codes and barcodes

- `zbarimg img.png` decodes QR and barcodes.
- Damaged QR: rebuild the missing finder patterns in an image editor, or recover it by hand with QRazyBox (merricx.github.io/qrazybox) using the format info and the error correction.
- Look at every colour channel separately. There can be several codes layered in one image.

## Archives

```bash
zipinfo f.zip; 7z l f.7z
zip2john f.zip > h; john --wordlist=~/projects/dinerisuite/ctf/wordlists/rockyou.txt h
fcrackzip -u -D -p ~/projects/dinerisuite/ctf/wordlists/rockyou.txt f.zip
```

- **ZipCrypto with one known file** (e.g. a standard `LICENSE` or a PNG header you can predict): `bkcrack` recovers the internal keys without the password.
- Nested archives (zip in zip, 1000 levels deep): script the unpacking loop.
- Archive comments and "extra fields" can hold data: `zipinfo -v`.

## Git repositories

```bash
git log --all --oneline --graph
git log -p --all | grep -i flag
git reflog; git stash list; git fsck --lost-found     # dangling/deleted commits
```

A deleted secret is still in the history. Check branches, tags and stashes too.

## Talking to services (`nc host port`)

Many misc challenges are "answer 100 maths/quiz questions in under 1 second each". Use pwntools:

```python
from pwn import remote
r = remote("host", 1337)
while True:
    line = r.recvline(timeout=5)
    if not line: break
    print(line)
    # parse the question, compute, then r.sendline(answer.encode())
```

`recvuntil(b"> ")` is more reliable than fixed `sleep()`s.

## Games and puzzles

- Sudoku, mazes, nonograms and similar puzzles: use z3 or a known solver rather than solving by hand.
- Browser games: client-side state lives in devtools (localStorage, JS variables, WebSocket messages).
- Sound/music: notes can spell letters (A–G), and so can Morse rhythms.
