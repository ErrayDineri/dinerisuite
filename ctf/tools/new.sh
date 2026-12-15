#!/usr/bin/env bash
# Scaffold a challenge folder and (optionally) move its downloaded files in.
# Usage: new.sh <category> <event-name> [files...]
#   category: forensics crypto reverse pwn web misc osint stego
#   e.g.  new.sh forensics myctf-babyrsa ~/Downloads/chall/*
set -eu
CTF=${CTF_HOME:-$HOME/projects/dinerisuite/ctf}
cats="forensics crypto reverse pwn web misc osint stego"
[ $# -ge 2 ] || { sed -n 2,5p "$0"; exit 1; }
cat=$1 name=$2; shift 2
case " $cats " in *" $cat "*) ;; *) echo "unknown category '$cat' (use: $cats)"; exit 1;; esac

d="$CTF/challenges/$cat/$name"
[ -e "$d" ] && { echo "exists: $d"; exit 1; }
mkdir -p "$d/files" "$d/output"
sed -e "s/{{NAME}}/$name/g" -e "s/{{CATEGORY}}/$cat/g" -e "s/{{DATE}}/$(date +%F)/g" \
  "$CTF/tools/templates/WRITEUP.md" > "$d/WRITEUP.md"
cp "$CTF/tools/templates/solve.py" "$d/solve.py"
[ $# -gt 0 ] && mv -n -- "$@" "$d/files/"
find "$d/files" -type f -exec chmod a-x {} +   # originals are evidence, not programs
echo "$d"
ls -la "$d/files"
