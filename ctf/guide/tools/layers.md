# Layer carver

Finds the files inside a file, by offset, and carves each one out. It parses each format's own structure rather than trusting signatures, so it finds real boundaries and ignores stray magic bytes inside other data.

## What it recognises

| Format | Found by |
|---|---|
| ICO | header at offset 0; each directory entry points at an image (often a PNG far away) |
| PNG | chunks walked to `IEND` |
| JPEG | segments walked to the scan, then to `FFD9` |
| PDF | first `%PDF` to the last `%%EOF` |
| MP4 | top-level boxes from `ftyp` while they make sense |
| ZIP | from its end-of-central-directory; tells Office documents (docx, pptx, xlsx), OpenDocument, JAR and APK apart by their part names |
| HTML | `<!DOCTYPE html>` / `<html>` to `</html>` or the next layer |
| GIF, 7z, RAR, gzip, ELF, Ogg, SVG | signature only, reported but not carved |

## Carving that still opens

- **MP4:** its sample table points at absolute offsets, so the bytes before it become an empty `free` box of the same size.
- **ZIP:** its central directory's offsets are rewritten to count from the ZIP's own start (Ark and `unzip` refuse it otherwise; Python's `zipfile` hides the problem).
- **PDF** near the start of the file: the bytes before it are kept, as readers accept them.

## The form

The file, where to carve (default `output/layers` in the challenge), or **only print the map**.

## Tips

- A ZIP's stored files that weren't compressed (PNG, JPEG) show up as their own layers too: that's normal in Office documents.
- `binwalk` finds more formats; this one gives exact boundaries and files that open.
