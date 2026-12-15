#!/usr/bin/env bash
# First-look triage of one or more challenge files. Read-only: never executes the file.
# Usage: triage.sh <file>...        FLAG_RE='ADV\{[^}]+\}' triage.sh f   (custom flag regex)
set -u
FLAG_RE=${FLAG_RE:-'[A-Za-z0-9_]{2,12}\{[^}]{3,}\}'}
have() { command -v "$1" >/dev/null 2>&1; }
hr() { printf '\n\033[1;36m== %s ==\033[0m\n' "$*"; }

[ $# -ge 1 ] || { sed -n 2,3p "$0"; exit 1; }

for f in "$@"; do
  [ -f "$f" ] || { echo "skip (not a file): $f"; continue; }
  printf '\n\033[1;33m################ %s ################\033[0m\n' "$f"

  hr identity
  file -b "$f"
  stat -c 'size: %s bytes' "$f"
  sha256sum "$f" | cut -d' ' -f1
  hr "first bytes"
  xxd "$f" | head -4

  hr "flag-looking strings ($FLAG_RE)"
  { strings -a -n6 "$f"; strings -a -el -n6 "$f"; } | grep -aoE "$FLAG_RE" | sort -u | head -20 || true

  hr "interesting strings"
  strings -a -n6 "$f" | grep -aiE 'flag|pass|key|secret|token|http|BEGIN|admin|ctf' | sort -u | head -25 || true

  if have exiftool; then hr metadata; exiftool -q -S "$f" | grep -vE '^(FileName|Directory|FilePermissions|FileAccessDate|FileInodeChangeDate|FileModifyDate):' | head -30; fi
  if have binwalk; then hr "embedded signatures"; binwalk "$f" 2>/dev/null | sed -n '4,20p'; fi

  case "$(file -b "$f")" in
    ELF*)
      hr "ELF: needed libs / imports"
      readelf -d "$f" 2>/dev/null | grep NEEDED
      nm -D --undefined-only "$f" 2>/dev/null | awk '{print $2}' | tr '\n' ' '; echo
      hr "ELF: defined functions"
      nm "$f" 2>/dev/null | awk '$2=="T"{print $3}' | tr '\n' ' '; echo
      have checksec && { hr protections; checksec --file="$f" 2>/dev/null; } ;;
    *pcap*|*capture*)
      have tshark && { hr "protocol hierarchy"; tshark -r "$f" -qz io,phs 2>/dev/null | head -40; } ;;
    *PNG*)
      have pngcheck && { hr pngcheck; pngcheck -v "$f" | tail -5; }
      have zsteg && { hr zsteg; zsteg "$f" 2>/dev/null | head -20; } ;;
    *Zip*|*zip*)
      hr "zip listing"; unzip -l "$f" 2>/dev/null | head -30 ;;
  esac
done
