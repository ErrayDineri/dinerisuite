#!/usr/bin/env bash
# Show which common CTF tools are installed. Installs nothing.
# Usage: check-tools.sh
have() { command -v "$1" >/dev/null 2>&1; }
row() { # category, tool, command-to-test, install hint
  if have "$3"; then printf '  \033[32m✔\033[0m %-14s %s\n' "$2" "$(command -v "$3")"
  else printf '  \033[31m✘\033[0m %-14s %s\n' "$2" "$4"; fi
}
pyrow() { # name, module, python
  if "$3" -c "import $2" 2>/dev/null; then printf '  \033[32m✔\033[0m %-14s (%s)\n' "$1" "$3"
  else printf '  \033[31m✘\033[0m %-14s pip install into a venv\n' "$1"; fi
}
PY=${CTF_PY:-$HOME/projects/dinerisuite/ctf/envs/main/.venv/bin/python}

echo "General";   for t in file xxd strings binwalk exiftool foremost jq; do row g $t $t "apt install $t"; done
echo "Network";   row n wireshark wireshark "apt install wireshark"; row n tshark tshark "apt install tshark"; row n aircrack-ng aircrack-ng "apt install aircrack-ng"; row n nmap nmap "apt install nmap"
echo "Reverse";   row r gdb gdb "apt install gdb"; row r ghidra ghidra "flatpak install flathub org.ghidra_sre.Ghidra"; row r radare2 r2 "apt install radare2"; row r ltrace ltrace "apt install ltrace"; row r strace strace "apt install strace"; row r upx upx "apt install upx-ucl"; row r jadx jadx "github.com/skylot/jadx releases"; row r checksec checksec "comes with pwntools"; row r faketime faketime "apt install faketime"
echo "Crypto/cracking"; row c hashcat hashcat "apt install hashcat"; row c john john "apt install john"; row c openssl openssl "apt install openssl"; row c sage sage "docker run -it sagemath/sagemath"
echo "Stego";     row s steghide steghide "apt install steghide"; row s stegseek stegseek "github.com/RickdeJager/stegseek releases"; row s zsteg zsteg "gem install zsteg"; row s pngcheck pngcheck "apt install pngcheck"
echo "Forensics"; row f vol vol "pipx install volatility3"; row f sleuthkit fls "apt install sleuthkit"
echo "Web";       row w burpsuite burpsuite "portswigger.net"; row w ffuf ffuf "apt install ffuf"; row w curl curl "apt install curl"
echo "Containers"; row x docker docker "apt install docker.io"
echo "Python libs ($PY)"
[ -x "$PY" ] || PY=python3
pyrow pwntools pwn "$PY"; pyrow pycryptodome Crypto "$PY"; pyrow cryptography cryptography "$PY"; pyrow requests requests "$PY"; pyrow z3 z3 "$PY"; pyrow gmpy2 gmpy2 "$PY"; pyrow sympy sympy "$PY"
