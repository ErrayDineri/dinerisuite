# 07 · OSINT

OSINT means answering a question (where, who, when) from **public** information. In CTFs the target is a fictional persona or a public place set up by the organisers. Stay within that scope, and don't dig into real private people.

## Images: where was this taken?

1. **Metadata first:** `exiftool -gps:all -DateTimeOriginal -Model img.jpg`. GPS coordinates make the challenge trivial, and they're surprisingly often left in.
2. **Reverse image search** on several engines. They give different results. Yandex is strong for places and buildings, Google Lens for objects and landmarks, plus TinEye and Bing. Crop to the distinctive part first.
3. **Read everything in the frame:** signs, shop names, licence plates (format and colour → country), phone number prefixes, language and script, road markings, bollards, utility poles, which side of the road cars drive on.
4. **Nature and sky:** vegetation, terrain, the sun's direction and shadow length → hemisphere, time of day. SunCalc.org gives the sun position for a place and time.
5. **Confirm** with Google Street View or Mapillary from the same viewpoint.

The geolocation skill builds with practice. GeoGuessr-style reasoning (bollards, road lines, poles) is exactly what helps here.

## People and usernames (fictional CTF personas)

- `sherlock <username>` or whatsmyname.app checks which sites a handle exists on.
- Look at profile pictures (reverse search them), bio links, the people they follow, and the timestamps of posts.
- Things deleted from the page still show up in the **Wayback Machine** (web.archive.org) and in search engine caches.

## Websites and domains

- `whois domain`, DNS records (`dig any domain`, `dig txt domain`). Flags sometimes sit in TXT records.
- Certificate transparency: crt.sh lists subdomains.
- `robots.txt`, `sitemap.xml`, page source comments, and the repository behind a site (GitHub history, including deleted commits).

## Search operators

```
"exact phrase"   site:example.com   filetype:pdf   inurl:admin   intitle:"index of"
before:2020-01-01   after:2019-01-01   -exclude
```

## Time

- When was a photo taken? EXIF `DateTimeOriginal`, shadows, event posters, weather archives (timeanddate.com historic weather).
- Timezones: always write the timezone down with every time you note.

## Note-taking

Keep a `notes.md` in the challenge folder: every lead, the URL, and what it confirmed. OSINT chains are long, and it's easy to lose the thread.
