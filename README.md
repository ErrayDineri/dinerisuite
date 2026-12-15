<div align="center">

<img src="icon/dinerisuite.svg" alt="DineriSuite logo: a king of diamonds" width="96">

# DineriSuite

**A Swiss Army knife for CTFs, sorted by category.**

<p>
<img src="https://img.shields.io/badge/licence-AGPL--3.0-C52763?style=flat-square" alt="Licence: AGPL 3.0">
<img src="https://img.shields.io/badge/Java-25-00E5FF?style=flat-square&logo=openjdk&logoColor=white" alt="Java 25">
<img src="https://img.shields.io/badge/engine-OWASP%20ZAP%202.17-E0468A?style=flat-square" alt="Scan engine: OWASP ZAP 2.17">
</p>

</div>

One desktop app for a whole CTF: a full web-testing suite, your challenges and write-ups,
every solver and tool with a form to run it, their Python environments, and a guide per category.
A rail down the left picks **Web, Crypto, Forensics, Reverse, Pwn, Stego, OSINT, Misc** or **Utilities**.

> [!NOTE]
> DineriSuite is my personal build of [**Open Suite**](https://github.com/scottsturrock/open-suite),
> a free and open-source alternative to Burp Suite built on the OWASP ZAP engine.
> It keeps Open Suite's licence (GNU AGPL v3.0) and its credits.

## ♦ The CTF workspace

`ctf/` holds everything CTF-related, and DineriSuite runs all of it ([its README](ctf/README.md)).

- **Toolbox:** every tool, grouped under headings, with a form for its inputs. Pick the challenge to run in, watch the output live, type to it while it runs; flags in the output are marked and collected. Each tool has a **Run** tab and a **Guide** tab. A form remembers what you typed per challenge, and can be saved as a preset.
- **Challenges:** one folder per challenge (`files/` untouched, `output/`, a write-up, a solve script), with its state read from the write-up, its files, a one-click triage, and **New…** to make one from the templates.
- **Guides:** a methodology chapter, cheat sheets per category and a guide for every tool, rendered in the app and searchable.
- **Environments:** Python environments managed by [uv](https://docs.astral.sh/uv/): `envs/main` for everything, a separate one only when a tool clashes or needs another Python (`envs/sage` adds Sage on top of main). A tool's requirements are checked against main before anything is installed.
- A tool is any script in `ctf/tools/`, any challenge's `solve*.py`, or anything with an entry in [`ctf/tools/catalog/`](ctf/tools/catalog/README.md), which gives it a category, a form, an environment and a group.

### Forensics tools so far

| Tool | What it does |
|---|---|
| **Polyglot dissector** (`polyglot.py`) | Takes any file apart layer by layer (ICO, PNG, JPEG, PDF, MP4, HTML, ZIP, Office documents) and runs the tools below on each layer |
| **Layer carver** (`layers.py`) | Finds the files inside a file by parsing each format, and carves them out so they still open |
| **PDF hidden text** | Decodes a PDF's text (subset fonts included) and lists text set apart by size, colour or invisibility |
| **Video flashed frames** | Finds frames shown for an instant and reads the QR codes in them |
| **QR / barcode scan** | Reads codes in pictures, accented text intact |
| **Office document inspector** | What a pptx, docx or xlsx hides: covered or same-colour text, hidden runs and sheets, notes, revisions, leftover parts |
| **ZIP password from parts** | Opens a ZIP whose password is split into parts, trying every order |
| **Motus / Wordle solver** | Solves a word-guessing grid against a word list |

Challenges, environments' `.venv`, third-party tools and wordlists stay out of git (personal or regenerable).

## ♦ Web

The Web category is a complete intercepting-proxy suite:

| Tool | What it does |
|------|--------------|
| **Dashboard** | Live tasks, issues and event log; start a crawl-and-audit scan from a guided wizard |
| **Target** | Site map, filters, and the scope every tool and the scan engine follow |
| **Proxy** | Intercept, HTTP and WebSocket history, match and replace, a per-host certificate authority |
| **Scanner** | Crawl and audit a target, or audit one request; scans can stay logged in |
| **Logger** | Every request DineriSuite and the engine make |
| **Intruder** | Four attack types with payload sets and processing |
| **Repeater** | Edit and reissue requests, one tab each |
| **Collaborator** | Out-of-band interaction capture for blind vulnerabilities |
| **Organizer** | Keep and annotate interesting requests |
| **Sequencer** | Token randomness analysis |
| **Decoder / Comparer** | Chained encode, decode and hash steps (Brotli included), and diffs |
| **Extensions** | Java, Python and Ruby extensions, the engine's add-on store, and a script library |

<table>
<tr>
<td width="50%" valign="top">
<img src="assets/dinerisuite-dashboard.png" alt="The Dashboard: live tasks on the left, the selected task's summary on the right">
<br><sub><b>Dashboard</b>: live tasks, their findings and progress.</sub>
</td>
<td width="50%" valign="top">
<img src="assets/dinerisuite-discover.png" alt="The Discover page: resource cards and feature tiles">
<br><sub><b>Discover</b>: a getting-started guide and the roadmap.</sub>
</td>
</tr>
</table>

## ♦ For developers: adding a tool to a category

A tool joins a category by naming it: `ToolModule.categories()` returns its categories, its home first, and is Web
when a tool says nothing. A tool can be in several categories at once and is still one tool, its view following you
between them. Extensions loaded from a jar use the same method. For a script, a catalogue entry in `ctf/tools/catalog/` is enough.

## ♦ Get started

DineriSuite is built from source. You need a JDK (`./fetch-jdk.sh` fetches the pinned one), then:

```bash
./fetch-zap.sh       # the scan engine (OWASP ZAP)
./fetch-browser.sh   # the testing browser
./build.sh           # compile into dist/dinerisuite.jar
./test.sh            # run the test suite
./run.sh             # start DineriSuite
```

`tools/launcher/dinerisuite-update` tests, builds and installs the app with its menu entry and icon; `tools/launcher/dinerisuite`
then starts it (link both into `~/.local/bin`). For the CTF tools, install [uv](https://docs.astral.sh/uv/) and run
`uv sync --project ctf/envs/main`; video and QR tools use `ffmpeg` and `zbarimg` (`zbar-tools`).

On first start, point your browser at the proxy (127.0.0.1, port 8080), open **http://dinerisuite/** and install the
certificate authority so HTTPS traffic can be inspected.

> [!TIP]
> The interface follows your desktop: its scale matches your other apps (KDE's display scale), and on KDE Plasma the
> **System** theme (Settings > Display) takes on your colour scheme. Light and Dark are there too.

## ♦ Credits and licence

DineriSuite is based on [Open Suite](https://github.com/scottsturrock/open-suite) and its contributors, and runs scans
with the [OWASP ZAP](https://www.zaproxy.org/) engine. Bundled components and their licences are listed in
[NOTICE.md](NOTICE.md).

Released under the **GNU Affero General Public License v3.0**: you may use, study, change and share it, and if you
distribute a changed version or run one as a network service, your changes are released under the same licence.
The full text is in [LICENSE](LICENSE).
