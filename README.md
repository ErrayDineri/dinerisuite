<div align="center">

<img src="icon/dinerisuite.svg" alt="DineriSuite logo: a king of diamonds" width="128">

# DineriSuite

### ${\color{#C52763}\textsf{The King of Diamonds}}$ ${\textsf{of web security testing}}$

<p>
<img src="https://img.shields.io/badge/licence-AGPL--3.0-C52763?style=for-the-badge&labelColor=121624" alt="Licence: AGPL 3.0">
<img src="https://img.shields.io/badge/Java-25-00E5FF?style=for-the-badge&labelColor=121624&logo=openjdk&logoColor=white" alt="Java 25">
<img src="https://img.shields.io/badge/engine-OWASP%20ZAP%202.17-E0468A?style=for-the-badge&labelColor=121624" alt="Scan engine: OWASP ZAP 2.17">
<img src="https://img.shields.io/badge/desktop-KDE%20Plasma-00E5FF?style=for-the-badge&labelColor=121624&logo=kde&logoColor=white" alt="Desktop: KDE Plasma">
</p>

An intercepting proxy and web security testing suite (proxy, crawler, scanner,
Intruder, Repeater and more) that takes on the colours of your desktop.

</div>

> [!NOTE]
> DineriSuite is my personal build of [**Open Suite**](https://github.com/scottsturrock/open-suite),
> a free and open-source alternative to Burp Suite built on the OWASP ZAP engine.
> It keeps Open Suite's licence (GNU AGPL v3.0) and its credits, and adds its own
> look and the features listed below.

<br>

## ♦ What's different here

| | |
|---|---|
| 🎨 **Your desktop's colours** | A **System** theme (Settings > Display) reads your KDE Plasma colour scheme and uses its window, view and header colours, its text, and its selection colour as the accent. Change your scheme and DineriSuite follows on its next start. |
| 👑 **A face of its own** | The King of Diamonds: a pink diamond and a white K under a cyan crown, in the window, the launcher, the proxy's start page and here. |
| 📐 **Fits narrow windows** | Card headings shorten instead of running into their links, and the Discover page wraps its cards to the window rather than spilling past its edge. |
| 🔐 **Decoder: Brotli** | Encode as > Brotli writes the brotli format (RFC 7932) with a small encoder of its own. |
| 🧩 **Add-on store** | Install and remove the scan engine's add-ons from inside the suite, without disturbing scans already running. |
| 🐍 **Python and Ruby extensions** | A `.py` or `.rb` file loads as an extension, through your own Jython or JRuby. |
| 📜 **Scripts that run** | Filters, custom columns, custom actions and custom scan checks run from the tools. |
| ⚡ **Faster** | The window opens sooner, large messages show at once, and busy tables keep up. |

<br>

## ♦ A look inside

<table>
<tr>
<td width="50%" valign="top">
<img src="docs/images/dinerisuite-dashboard.png" alt="The Dashboard: live tasks on the left, the selected task's summary on the right, in DineriSuite's navy and pink">
<br><sub><b>Dashboard</b>: live tasks, their findings and progress.</sub>
</td>
<td width="50%" valign="top">
<img src="docs/images/dinerisuite-discover.png" alt="The Discover page: the DineriSuite banner, resource cards and feature tiles">
<br><sub><b>Discover</b>: a getting-started guide and the roadmap.</sub>
</td>
</tr>
</table>

<br>

## ♦ The toolset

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
| **Decoder / Comparer** | Chained encode, decode and hash steps, and diffs |
| **Extensions** | Java, Python and Ruby extensions, the engine's add-on store, and a script library |

<br>

## ♦ Get started

DineriSuite is built from source. You need a JDK (`./fetch-jdk.sh` fetches the pinned one), then:

```bash
./fetch-zap.sh       # the scan engine (OWASP ZAP)
./fetch-browser.sh   # the testing browser
./build.sh           # compile into dist/dinerisuite.jar
./test.sh            # run the test suite
./run.sh             # start DineriSuite
```

`./install-desktop.sh` adds DineriSuite to your application menu, with its icon.

On first start, point your browser at the proxy (127.0.0.1, port 8080), open
**http://dinerisuite/** and install the certificate authority so HTTPS traffic can be inspected.

> [!TIP]
> On KDE Plasma, pick **System** under Settings > Display to take on your colour
> scheme. Light and Dark are there too.

<br>

## ♦ Palette

| | Colour | Used for |
|---|---|---|
| <img src="https://img.shields.io/badge/-%20%20%20%20%20%20-121624?style=flat-square" alt=""> | `#121624` navy | the background of the logo tile |
| <img src="https://img.shields.io/badge/-%20%20%20%20%20%20-C52763?style=flat-square" alt=""> | `#C52763` diamond pink | the diamond, accents and buttons |
| <img src="https://img.shields.io/badge/-%20%20%20%20%20%20-E0468A?style=flat-square" alt=""> | `#E0468A` light pink | the diamond's lit facet |
| <img src="https://img.shields.io/badge/-%20%20%20%20%20%20-00E5FF?style=flat-square" alt=""> | `#00E5FF` crown cyan | the crown, the logo's edge |

Inside the app, the **System** theme uses your desktop's own colours instead.

<br>

## ♦ Credits and licence

DineriSuite is based on [Open Suite](https://github.com/scottsturrock/open-suite) and
its contributors (see [CONTRIBUTORS.md](CONTRIBUTORS.md)), and runs scans with the
[OWASP ZAP](https://www.zaproxy.org/) engine. Bundled components and their licences
are listed in [CREDITS.md](CREDITS.md) and [DEPENDENCIES.md](DEPENDENCIES.md).

Released under the **GNU Affero General Public License v3.0**: you may use, study,
change and share it, and if you distribute a changed version or run one as a
network service, your changes are released under the same licence. The full text
is in [LICENSE](LICENSE).

<div align="center">
<br>
<sub>♦ ${\color{#C52763}\textsf{DineriSuite}}$ ♦</sub>
</div>
