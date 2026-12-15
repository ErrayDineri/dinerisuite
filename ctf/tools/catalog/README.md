# Tool catalogue

Every tool also has a guide, `ctf/guide/tools/<entry name>.md`, shown in the Toolbox's Guide tab and listed under Tools in Guides.

One `.toml` file per tool tells DineriSuite how to run it. A script dropped in
`ctf/tools/` without an entry still shows up (Python in the main environment,
shell scripts with bash); an entry adds a category, inputs or an environment
of its own. A tool may also keep its entry as `dineri.toml` in its own folder.

```toml
name = "BitRSA"
category = "crypto"                 # or a list: ["crypto", "utilities"]; the first is its home
description = "One line on what it does."
group = "RSA"                       # the heading it is listed under in the Toolbox; default "Other"
# guide = "tools/bitrsa.md"         # its guide, relative to ctf/guide; default tools/<entry name>.md
path = "third-party/BitRSA"         # its folder or file, relative to ctf/tools
run = "BitRSA.py"                   # what to start, relative to path (a file path needs none)
env = "sage"                        # ctf/envs/<env>; default "main" for Python; "none" runs without one
isolated = false                    # python -I (the default, true) also hides the script's own folder
interactive = true                  # it asks questions: DineriSuite gives it an input line
workdir = "tool"                    # where it runs: "challenge" (default: the one you pick, or ctf/output/) or "tool"
args = ["--fixed", "args"]          # always passed, before the inputs

[[input]]                           # one field in DineriSuite's form, in order
name = "file"
label = "Parameters (JSON)"
type = "file"                       # text, number, file, files, folder, choice, switch (a checkbox)
flag = "-f"                         # passed as: -f <value>; ending in = joins it: --wordlist=<value>;
                                    # without a flag it is positional; a switch passes its flag when ticked
optional = true                     # an empty optional input is left out
# env = "FLAG_RE"                   # passed as an environment variable instead
# choices = ["a", "b"]              # for type = "choice"
# default = "a"                     # {ctf} is the workspace folder: "{ctf}/wordlists/rockyou.txt"

[source]                            # third-party tools: fetched by ctf/tools/fetch.sh
git = "https://github.com/..."
commit = "<full hash>"
```

Two more ways to say what starts, instead of `path` and `run`:

```toml
# A program: looked for in the environment's bin first (pip tools,
# pwntools' commands), then on PATH (system tools).
command = "xortool"
env = "main"                        # "none" for a system program
hint = "sudo apt install foremost"  # shown when it is not installed

# A package started by a function, run from its folder without installing it.
path = "third-party/RsaCtfTool"
entry = "RsaCtfTool.main:main"      # or just a module, run as python -m would
pythonpath = ["src"]                # folders put first on its import path, relative to path
```
