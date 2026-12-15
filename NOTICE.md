# Notices

DineriSuite is released under the GNU Affero General Public License v3.0 (see `LICENSE`).

**Based on Open Suite**, https://github.com/scottsturrock/open-suite, by Scott Sturrock and its
contributors, under the same licence. Their copyright notices are kept in the source.

**Bundled tools and libraries**, each under its own licence:

| Component | Use | Pinned in | Licence |
|---|---|---|---|
| OWASP ZAP, by the ZAP dev team, https://github.com/zaproxy/zaproxy | headless scan engine, fetched by `fetch-zap.sh` into `engine/` | `tools/versions` | Apache 2.0 |
| Chromium | embedded testing browser, fetched by `fetch-browser.sh` into `browser/` | `tools/versions` | BSD |
| BouncyCastle | the proxy's certificate authority, jar in `lib/` | `tools/versions` | MIT |
| Brotli decoder | reading brotli bodies, jar in `lib/` | `tools/versions` | MIT |
| commonmark-java, https://github.com/commonmark/commonmark-java | reading the CTF workspace's Markdown guides, jars in `lib/` | `tools/versions` | BSD-2-Clause |
| autolink-java, https://github.com/robinst/autolink-java | links in those guides, jar in `lib/` | `tools/versions` | MIT |
| Flying Saucer, https://github.com/flyingsaucerproject/flyingsaucer | drawing the guides (HTML and CSS 2.1, painted with Swing), jar in `lib/` | `tools/versions` | LGPL 2.1 or later |
| jsoup, https://jsoup.org | turning those guides' HTML into a well-formed document, jar in `lib/` | `tools/versions` | MIT |
| SLF4J (api and nop), https://www.slf4j.org | the logging interface Flying Saucer needs, silenced, jars in `lib/` | `tools/versions` | MIT |

The application icon (`icon/dinerisuite.svg` and its copies under `src/dinerisuite/ui/icons/`)
is the project's own drawing, under the project's licence.
