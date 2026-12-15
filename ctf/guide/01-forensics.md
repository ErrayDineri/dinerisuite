# 01 · Forensics

Forensics means "recover something from an artefact": files, packet captures, memory, disks, logs and stego.

## File identification

```bash
file f; xxd f | head; exiftool f; binwalk f; strings -n6 f | head -50
```

### Magic bytes

| Type | Hex at offset 0 | Notes |
|---|---|---|
| JPEG | `FF D8 FF` (E0 JFIF / E1 Exif) | ends `FF D9` |
| PNG | `89 50 4E 47 0D 0A 1A 0A` | chunks: IHDR … IEND, each has a CRC |
| GIF | `47 49 46 38 39 61` (`GIF89a`) | |
| PDF | `25 50 44 46` (`%PDF`) | |
| ZIP / docx / apk / jar | `50 4B 03 04` | Office files are ZIPs: `unzip` them |
| gzip | `1F 8B` | |
| 7z | `37 7A BC AF 27 1C` | |
| RAR | `52 61 72 21` | |
| ELF | `7F 45 4C 46` | |
| PE (exe) | `4D 5A` (`MZ`) | |
| pcap / pcapng | `D4 C3 B2 A1` / `0A 0D 0D 0A` | |
| SQLite | `53 51 4C 69 74 65` | `sqlite3 f .dump` |
| WAV / AVI | `52 49 46 46` (`RIFF`) | |

**Broken headers** are a classic. If `file` says "data" but the rest looks like a PNG/JPEG, fix the first bytes with a hex editor (`hexedit`, `ghex`, ImHex). For PNG, check `pngcheck -v f`: a wrong CRC usually means the width or height was edited, so brute-force the IHDR dimensions until the CRC matches.

## Carving and embedded files

```bash
binwalk -e f          # extract known signatures
binwalk --dd='.*' f   # extract everything
foremost -i f -o out  # carve by header/footer
dd if=f of=out bs=1 skip=$((0x1234)) count=N
```

## Network captures (pcap)

**Wireshark first:** *Statistics → Protocol Hierarchy* and *Conversations* give you the big picture in 30 seconds.

| Goal | How |
|---|---|
| Reassemble a TCP conversation | right-click → *Follow → TCP Stream* |
| Files sent over HTTP/SMB/FTP-data/TFTP | *File → Export Objects → HTTP…* |
| Find credentials | filter `ftp \|\| telnet \|\| http.authorization \|\| pop \|\| imap`, or *Tools → Credentials* |
| DNS exfiltration | `dns.qry.name` with long or base32-looking subdomains |
| ICMP exfiltration | `icmp` and look at `data` |
| USB keyboard | `usb.capdata` → map HID keycodes (scripts: "usb keyboard pcap ctf") |
| Absolute time | *View → Time Display Format → UTC Date and Time* |

**tshark for scripting:**

```bash
tshark -r c.pcap -qz conv,tcp
tshark -r c.pcap -Y 'http.request' -T fields -e http.host -e http.request.uri
tshark -r c.pcap -Y 'dns' -T fields -e dns.qry.name | sort -u
tshark -r c.pcap --export-objects http,outdir/
```

### Wi-Fi / 802.11 captures

- Link type 127/105 = raw 802.11. Frame types: management (beacon `0x08`, probe req/resp `0x04`/`0x05`, auth `0x0b`, assoc `0x00`/`0x01`), control, data.
- **Beacons carry Information Elements** (tag number + length + value). Data can be hidden in an unusual tag. Filter with `wlan.tag.number == N` (e.g. 96 = Collocated Interference Report, 221 = vendor-specific). Fields: `wlan.ssid`, `wlan.bssid`, `wlan.fc.type_subtype`.
- **Evil twin:** same SSID, different BSSID or channel.
- **WPA2 handshake cracking:** `aircrack-ng -w rockyou.txt c.pcap`, or convert with `hcxpcapngtool -o h.hc22000 c.pcap` then `hashcat -m 22000 h.hc22000 rockyou.txt`.
- **Decrypt the traffic** once you know the PSK: *Edit → Preferences → Protocols → IEEE 802.11 → Decryption keys* (`wpa-pwd` = `pass:SSID`), or `airdecap-ng -e SSID -p pass c.pcap`.
- **TLS:** with an SSLKEYLOGFILE use *Preferences → Protocols → TLS → (Pre)-Master-Secret log*. With an RSA private key (old ciphers only), add it in the TLS RSA keys list.

## Memory dumps (Volatility 3)

```bash
vol -f mem.raw windows.info
vol -f mem.raw windows.pslist / windows.pstree / windows.cmdline
vol -f mem.raw windows.netscan
vol -f mem.raw windows.filescan | grep -i flag
vol -f mem.raw windows.dumpfiles --virtaddr 0x...
vol -f mem.raw windows.hashdump          # NTLM hashes → hashcat -m 1000
vol -f mem.raw windows.clipboard / windows.consoles (vol2) / windows.registry.printkey
vol -f mem.raw linux.bash / linux.pslist / linux.elfs
```

Always try `strings -el mem.raw | grep -i flag` first, because it's quick. Notepad, browsers and cmd buffers often keep the text.

## Disk images

```bash
fdisk -l disk.img; mmls disk.img                       # partitions (sleuthkit)
fls -r -o <offset> disk.img                            # list files, deleted marked *
icat -o <offset> disk.img <inode> > file               # extract by inode
sudo mount -o ro,loop,offset=$((512*START)) disk.img /mnt/x
photorec disk.img                                      # recover deleted files
```

Autopsy is the GUI for all of this. Also check `.bash_history`, browser SQLite DBs (`places.sqlite`, `History`), `/var/log`, and the Windows registry (`RegRipper`).

## Logs

- Build a **timeline**: sort by timestamp, find the first malicious event, and correlate across sources (pcap time ↔ log time).
- Look for patterns that break: a different thread or user ID, an odd file name, a size outlier.
- `awk`, `sort | uniq -c | sort -n`, and `grep -v` (remove the noise and see what's left).

## Steganography

Go down the list from cheap to expensive:

```bash
exiftool img; strings -n6 img | tail; binwalk img        # metadata, appended data
zsteg -a img.png                                          # PNG/BMP LSB in all channel orders
stegseek img.jpg rockyou.txt                              # steghide brute-force (fast)
steghide extract -sf img.jpg -p ''                        # empty password
pngcheck -v img.png                                       # broken chunks / wrong size
```

- **Look at the image.** Sometimes the flag is just drawn in it. Zoom in, and use StegSolve / `stegoveritas` for bit-plane and colour filters.
- **Audio:** look at the spectrogram (Audacity → Spectrogram view, or Sonic Visualiser). Also check for DTMF tones, Morse, SSTV (`qsstv`), and LSB in WAV.
- **Text:** zero-width unicode characters, whitespace stego (`stegsnow`), homoglyphs.
- **Two similar images:** subtract or XOR them (ImageMagick `compare`, or Python with PIL/numpy).

## Documents

- Office: `olevba f.docm` (macros), `unzip` the docx and grep the XML.
- PDF: `pdfid`, `pdf-parser -a`, `qpdf --qdf --object-streams=disable in.pdf out.pdf` to see the streams, and `pdfimages`. Look for text hidden under an image.

## Worked example

