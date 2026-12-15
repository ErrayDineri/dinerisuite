# Polyglot dissector

Takes a **polyglot** apart: one file that is several valid files at once. It maps every layer by offset, carves each one out so a normal program opens it, and then looks where challenges usually hide things. It only reads and carves: nothing from the file is run.

It runs its subtools, each also a tool of its own in the Toolbox: **Layer carver** (`layers.py`), **PDF hidden text**, **Video flashed frames**, **QR / barcode scan**, **Office document inspector** and **ZIP password from parts**.

## Why polyglots work

Each format only reads the part it cares about, so the others can hide in its blind spots:

| Format | What it ignores | So another file can hide… |
|---|---|---|
| **ZIP** | everything before its local headers: it is read **from the end** (the central directory) | in front of it |
| **PDF** | bytes before `%PDF` (in the first 1 KB), the inside of any stream | in front of it, or inside a big stream object |
| **MP4** | boxes it doesn't know (`free`, `skip`, unknown types) | inside a `skip` box |
| **HTML** | comments `<!-- … -->`, binary after the page; browsers are forgiving | around and inside comments |
| **ICO** | everything except its 6-byte header and its directory, which points at an image **anywhere** in the file | the icon itself, far away |
| **PNG / JPEG** | nothing before their signature when carved; trailing data after `IEND` / `FFD9` | after their end |

The tricks to recognise: a PDF stream `<</Length N>>` wrapping half the file; HTML comments opened at the start and closed later; an MP4 `skip` box hundreds of KB long; an ICO header pointing deep into the file.

## The form

| Field | What to put |
|---|---|
| Polyglot file | the challenge file |
| Password parts | words you found by eye, comma-separated (an image riddle, a word game): they're tried with whatever the tool finds |
| Also read text in pictures | runs `tesseract` OCR on images and flashed frames |
| Scene change that counts as a flash | 0.08 by default; lower it if a subtle frame is missed |
| Scan a frame every N seconds | also reads QR codes in regular frames, for a code that stays on screen without a scene change |

It writes into the challenge's `output/polyglot/`: one file per layer (`layer-<offset>-<type>.<ext>`), the PDF's text, the video's flashed frames and a contact sheet, the ZIP's contents once opened, and `report.txt`.

## What each check looks for

- **Layers:** found by parsing each format's own structure (PNG chunks to `IEND`, JPEG segments to `FFD9`, MP4 top-level boxes, ZIP from its end-of-central-directory, ICO directory entries, PDF from `%PDF` to the last `%%EOF`), not just by signatures, so the sizes are right.
- **Carving that still opens:** an **MP4** keeps its offsets (its sample table points at absolute positions in the whole file), so the bytes before it become an empty `free` box of the same size. A **PDF** near the start keeps the bytes before it for the same reason. A **ZIP**'s central directory stores absolute positions too: they're rewritten to count from the ZIP's own start, so Ark, `unzip` and 7-Zip open the carved archive (Python's `zipfile` copes either way, which hides the problem).
- **PDF:** decodes the page text even with subset fonts (through each font's `ToUnicode` map), works out the body text's size and colour, and prints **text set in another size, another colour, or invisibly** (render mode 3), in reading order. That's the classic hidden sentence. Metadata, and any JavaScript, embedded file, launch action or link, is reported.
- **Video:** scores every frame against the previous one (ffmpeg's scene detection). A jump and a jump back one or two frames later is a **flashed picture**; those frames are extracted and scanned for QR codes and barcodes.
- **Images:** PNG chunk CRCs (a wrong IHDR CRC means the height was cut), text chunks, QR codes; OCR with the option.
- **HTML:** title, visible text, comments, long `data-*` attributes (translations or hidden text), scripts.
- **Office documents** (pptx, docx, xlsx): the Office document inspector: text under other shapes or in the background colour, hidden runs and sheets, notes, comments, the revision log, leftover parts.
- **ZIP:** entries and whether they're ZipCrypto or AES. If encrypted, it tries the password parts (found and given) **joined in every order**, as found and in lowercase. A sentence like *"the password is X"* / *"le mot de passe est X"* gives X, even run together without spaces. When two phrases (two languages) agree, their shared word is taken.

## Tips

- Read the HTML's visible text first: in these challenges it usually tells you how many parts there are, where each one hides, and how to join them.
- Look at every picture listed under *for a human look*: word games (Motus, Wordle), crosswords and handwriting need eyes, not code. Pass the answer with **Password parts**.
- Opening layers by hand: rename the file to the type you want (`.pdf`, `.mp4`, `.png`, `.ico`, `.zip`) and most programs just work; `7z l` lists the ZIP whatever comes before it.
- Needs `ffmpeg` for video and `zbarimg` (`sudo apt install zbar-tools`) for codes; `tesseract` only for OCR.
