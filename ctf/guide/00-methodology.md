# 00 · Methodology: how to approach any CTF challenge

The tools change from one category to the next, but the thinking loop doesn't:

```
read → triage → hypothesise → test small → automate → verify → write up
```

## 1. Read the description like a detective

Authors put hints in the text on purpose. Look for:

- **Puns in the title and the flag.** *"On time"* → the key is a timestamp. *"Leaky"* → an info leak. *"Baby"* → the intended path is short.
- **Odd adjectives:** "weak password", "single key", "sequentially", "old library", "custom", "homemade". Each one names the weakness.
- **What files you're given, and what's missing.** A missing library or server means you're supposed to rebuild its output from other evidence (a missing library → read the value it would have produced from a capture or a log).
- **Flag format.** Write the regex down right away (`ADV\{[^}]+\}`) and grep for it everywhere.

## 2. Triage every file (5 minutes, always)

```bash
~/projects/dinerisuite/ctf/tools/triage.sh <file>     # does all of the below
```

| Question | Command |
|---|---|
| What is it really? | `file f`, `xxd f \| head`, compare the magic bytes (see [01-forensics](01-forensics.md#magic-bytes)) |
| Any readable text? | `strings -n6 f \| less`, `strings -el f` (UTF-16) |
| Flag in plain sight? | `grep -aoE 'FLAG\{[^}]+\}' -r .` |
| Metadata? | `exiftool f` |
| Embedded files? | `binwalk f` |
| Compressed/encrypted? | high entropy (`binwalk -E f`, `ent f`) + no magic = encrypted or compressed |
| Binary? | `checksec --file=f`, `rabin2 -I f`, `nm`/symbols, imports |
| Two files similar? | `cmp -l a b \| head`, `xxd` both, XOR them |

**Compare files with each other.** If two ciphertexts share a prefix, the same keystream or nonce was used. If two binaries differ by a few bytes, that's the patch.

## 3. Identify the category, then use that guide

| You see… | Go to |
|---|---|
| pcap, memory dump, disk image, weird image/audio, logs | [01-forensics](01-forensics.md) |
| numbers `n, e, c`, ciphertext, "encrypted", a custom cipher script | crypto: see [tools](tools.md#crypto) and `tools/third-party/BitRSA` (chapter not written yet) |
| a binary/APK/.pyc that asks for a password or produces output | reverse: see [tools](tools.md#reverse) (chapter not written yet) |
| a binary + `nc host port` | pwn: see [tools](tools.md#pwn) (chapter not written yet) |
| a URL | web: see [tools](tools.md#web) (chapter not written yet) |
| an encoding mess, jail, QR, esolang, game | [06-misc](06-misc.md) |
| a photo/username and "find where/who" | [07-osint](07-osint.md) |

Many challenges cross categories. A typical one starts as forensics (a pcap and logs), turns into reverse (find how the key is derived), and ends in crypto (spot the weak key). Solve them as a **chain of small questions**:
*"What algorithm? → Where does the key come from? → Where does the IV come from? → Can I get each one?"*

## 4. Hypothesise and test small

- State the hypothesis in one sentence, e.g. "AES-CTR, key = the time at second precision".
- Test it on the **smallest possible input**: decrypt 16 bytes and check for the magic bytes, rather than decrypting the whole 300 kB file.
- Use **oracles** to check guesses quickly: JPEG `FF D8 FF`, PNG `89 50 4E 47`, ZIP `PK\x03\x04`, the flag prefix, printable ASCII ratio.
- If a guess fails, change **one variable at a time** (endianness, ±1 offset, timezone, 0- vs 1-based indexing).

## 5. Automate

When the search space is bigger than ~5 manual tries, write a script. Templates are in [`../tools/templates/`](../tools/templates/). Search from the most likely candidate outward, and print as soon as you get a hit.

## 6. Verify, then write it up

- Check that the flag matches the format exactly. Watch for `l`/`1`/`I` and `0`/`O` look-alikes in images.
- Write the write-up **while it's fresh**: `tools/new.sh` creates `WRITEUP.md` from the template. Future you will search these.

## Gotcha checklist (the stuff that costs hours)

- **Endianness.** x86 is little-endian, network order is big-endian. `0x07EA` is stored as `ea 07`.
- **Off-by-one in time:** `tm_mon` is 0-11, `tm_year` counts from 1900, `tm_wday` has Sunday = 0. Python's `weekday()` has Monday = 0.
- **Timezones:** `gmtime` vs `localtime`. Use the log's `+00:00`, and look at the pcap's absolute timestamps in UTC.
- **Encodings stack:** base64 → hex → rot13 → zlib. Use CyberChef's *Magic* operation.
- **Text vs bytes:** a key given as `"TheGrinchBe4XMas"` is UTF-8 bytes, not hex.
- **Line endings / trailing newline** when hashing or comparing (`echo -n`!).
- **Signed vs unsigned** and 32-bit wraparound in reversed arithmetic (`& 0xffffffff`).
- **Pick the right libc/glibc** for pwn: always run against the libc they provide.

## Safety

- Challenge files are **untrusted**. Malware samples (`enc_release`) only get run inside a VM, container or throwaway user. Static analysis is always safe.
- Use the CTF venv (`~/projects/dinerisuite/ctf/envs/main/.venv/bin/python -I`) for challenge work, and pass files as arguments. Don't `cd` into a downloaded folder and run `python` there, because a planted `json.py` would be imported.
- Only attack the infrastructure the CTF puts in scope.

## When you're stuck (go down the list)

1. Re-read the description. Every word.
2. List what you **know**, what you **need**, and which file could hold each missing piece.
3. Check the files you dismissed (logs, the "boring" pcap frames, metadata).
4. Search the exact error/strange string/function name. CTF authors reuse classic tricks.
5. Explain the problem out loud (rubber duck). Then take a 10-minute break.
6. After the CTF, **read other people's write-ups** for what you missed. That's where most of the learning is.
