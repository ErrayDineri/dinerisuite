# PDF hidden text

Reads a PDF's text and lists the text that is **set apart** from the body, in reading order: the usual way a message hides in plain sight.

## What it reads

- Compressed streams (Flate), lengths given indirectly (`/Length 3 0 R`).
- **Subset fonts**: the codes in the page (`<01><02>`) mean nothing until mapped through the font's `ToUnicode` table, which it does.
- One- and two-byte codes, literal and hex strings.

## What counts as set apart

The body is the size and colour used by most characters. Anything else is listed: **another size** (letters at 22 pt among 14 pt), **another colour** (white on white), or **invisible** (render mode `3 Tr`).

It also prints the metadata and flags risky entries: `/JavaScript`, `/EmbeddedFile`, `/OpenAction`, `/Launch`, `/URI`.

## Tips

- The PDF may sit inside another file (a polyglot): everything from the first `%PDF` is read.
- Text drawn as shapes or images has no text to read: render the page (`mutool draw -o page.png file.pdf`) and look.
- A size set through the text matrix (`Tm`) instead of `Tf` isn't seen as a different size.
