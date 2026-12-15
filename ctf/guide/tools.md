# Tools catalogue

Run `~/projects/dinerisuite/ctf/tools/check-tools.sh` to see what's installed on this machine right now. It also prints an install hint for each missing tool. `sudo` installs are yours to run.

**Python:** the main environment is `~/projects/dinerisuite/ctf/envs/main` (uv), with pwntools, pycryptodome, cryptography, requests, gmpy2, sympy and z3. Run challenge scripts with `~/projects/dinerisuite/ctf/envs/main/.venv/bin/python -I solve.py …`, or from DineriSuite. Add libraries with `uv add --project ~/projects/dinerisuite/ctf/envs/main <package>`. For Sage, use `envs/sage`: main plus Sage (passagemath), where BitRSA runs.

## Local tools in this folder

| Path | What |
|---|---|
| `tools/triage.sh <files>` | First look: type, hashes, magic bytes, flag-pattern strings, metadata, embedded files, ELF imports, pcap protocols, PNG checks. Read-only. |
| `tools/new.sh <cat> <name> [files]` | Creates `challenges/<cat>/<name>/` with `files/`, `output/`, a `WRITEUP.md` and a `solve.py` from the templates, and moves the files in |
| `tools/check-tools.sh` | Shows which tools are installed and which are missing |
| `tools/templates/` | `WRITEUP.md` and `solve.py` skeletons |
| `tools/third-party/BitRSA/` | RSA attack collection (third-party clone, github.com/BitravenS/BitRSA): small e, Wiener, factoring, common modulus, common factor, Håstad, Coppersmith, related messages. See its README. |
| `wordlists/rockyou.txt` | The classic password list (hashcat, john, stegseek, zip cracking) |
| `wordlists/jwt.secrets.list` | Common JWT HMAC secrets (`hashcat -m 16500`) |

## General

| Tool | Use |
|---|---|
| `file`, `xxd`, `strings`, `binwalk`, `exiftool`, `foremost` | Identify, inspect and carve files |
| **CyberChef** (gchq.github.io/CyberChef) | Encodings, XOR, AES/DES, compression, *Magic* auto-decode |
| ImHex / `hexedit` / `ghex` | Hex editing, fixing headers |
| `jq`, `awk`, `sort \| uniq -c` | Data wrangling |
| Python + pwntools | Scripting, talking to `nc` services (`remote()`), packing (`p32`/`u64`), `xor()` |

## Forensics

| Tool | Use |
|---|---|
| **Wireshark** / `tshark` | Packet captures, Export Objects, Follow Stream |
| `aircrack-ng`, `hcxpcapngtool` | 802.11 handshakes and decryption |
| **Volatility 3** (`vol`) | Memory dumps |
| Sleuthkit (`mmls`, `fls`, `icat`), Autopsy, `photorec` | Disk images, deleted files |
| `zsteg`, `steghide`, `stegseek`, StegSolve, `pngcheck` | Image stego |
| Audacity / Sonic Visualiser | Audio spectrograms |
| `olevba`, `pdf-parser`, `pdfid`, `qpdf` | Office macros, PDFs |

## Crypto

| Tool | Use |
|---|---|
| CyberChef, **dCode.fr**, quipqiup.com | Classical ciphers, cipher identification |
| `tools/third-party/BitRSA`, RsaCtfTool, factordb.com | RSA |
| SageMath (`docker run -it sagemath/sagemath`) | Number theory, elliptic curves, lattices |
| pycryptodome, `cryptography`, gmpy2, sympy | Python crypto and maths |
| `openssl enc` | One-line symmetric decryption once you have the key and IV |
| hashcat, john, crackstation.net, `hashid` | Hash identification and cracking |
| `xortool` | Repeating-key XOR analysis |

## Reverse

| Tool | Use |
|---|---|
| **Ghidra**, IDA Free, Binary Ninja, Cutter | Disassembly and decompilation |
| `objdump`, `readelf`, `nm` | Quick static look (use `readelf -d`, never `ldd`, on untrusted binaries) |
| `gdb` + pwndbg/GEF, `strace`, `ltrace` | Dynamic analysis (in a VM for anything shady) |
| `faketime`, `LD_PRELOAD` | Control time and library calls |
| jadx, apktool | Android |
| dnSpyEx, ILSpy | .NET |
| pyinstxtractor, pycdc | Python executables and bytecode |
| z3, angr | Solving input constraints |
| `upx -d` | Unpacking UPX |

## Pwn

| Tool | Use |
|---|---|
| pwntools (`checksec`, `ELF`, `remote`, `process`) | Scripting interactions with the binary or service |
| `gdb` + pwndbg | Debugging |
| ROPgadget (in the venv) | Gadget listing |
| `patchelf`, `pwninit` | Run the binary against the challenge's own libc |
| Docker | Reproduce the challenge environment |

## Web

| Tool | Use |
|---|---|
| **Burp Suite** (with the JWT4B extension, as installed) | Proxy, Repeater, Intruder |
| Browser devtools | Requests, cookies, JS sources |
| `curl`, Python `requests` | Scripting requests |
| `ffuf` / `gobuster` + SecLists | Content discovery on the challenge host |
| `jwt_tool`, hashcat `-m 16500` + `wordlists/jwt.secrets.list` | JWT analysis |

## OSINT

| Tool | Use |
|---|---|
| Google/Bing/Yandex/TinEye image search | Reverse image search |
| `exiftool` | GPS and camera metadata |
| Wayback Machine (web.archive.org) | Old versions of pages |
| Google Maps / Street View, overpass-turbo | Geolocation |
| `sherlock` | Username across sites |
