# Icon credits

The DineriSuite application icon (`icon/dinerisuite.svg`, the wordmark and the
rasterised copies under `src/dinerisuite/ui/icons/`) is the project's own drawing:
a king of diamonds, a pink diamond with a white K under a cyan crown, on a dark
navy tile. It is released under the same licence as the rest of the project.
DineriSuite is based on Open Suite (https://github.com/scottsturrock/open-suite),
whose own icon was a two-tone cloud.

# Bundled tools

DineriSuite drives these external tools, fetched on demand into the product rather
than packed into the jar:

- **OWASP ZAP** (Zed Attack Proxy), by the ZAP dev team / Checkmarx, licensed
  Apache 2.0. Source: https://github.com/zaproxy/zaproxy. DineriSuite runs ZAP with
  no user interface, as a headless scan engine on the loopback: its crawler
  (spider) and active-scan rules power DineriSuite's crawl and audit, and its
  findings are mapped into DineriSuite's own issue model and shown in DineriSuite's UI.
  Nothing of ZAP's interface is shown to the user. The engine is fetched by
  `fetch-zap.sh`. Apache 2.0 is compatible with DineriSuite's AGPL-3.0 licence.
- **Chromium**, the embedded testing browser, BSD-licensed open-source build,
  fetched by `fetch-browser.sh`, or by the application itself the first time
  the browser is opened on a machine that has none.

# Organisation logos

The logos in the "Supporting software freedom" section are each organisation's
own mark, shown to credit and link to them. Trademarks remain the property of
their respective owners.

- **Electronic Frontier Foundation**, **Software Freedom Conservancy** and the
  **Free Software Foundation** logos are each organisation's own, from their
  websites.
- The **Open Source Initiative** keyhole is from Wikimedia Commons, licensed
  CC BY 2.5.
- The **Free Software Foundation Europe** logo is from Wikimedia Commons, by
  FSFE, licensed CC BY-SA 3.0.

# Contributors

DineriSuite is built by its community, and every contribution is credited. The
list of contributors and issue reporters lives in
[CONTRIBUTORS.md](CONTRIBUTORS.md), which is the single place it is kept.
