# Office document inspector

Finds what a **pptx, docx or xlsx** hides. An Office file is a ZIP of XML parts, and what a reader shows is only part of what's in it.

## What it checks

| Format | Hidden places |
|---|---|
| PowerPoint | every shape in **drawing order** (later is on top), and text that can't be seen: **under an opaque shape drawn later**, **in the colour of what's behind it**, under 4 pt, nearly transparent, off the slide, or marked hidden; hidden slides; speaker notes |
| Word | hidden runs (`w:vanish`), **deleted text** kept by tracked changes, white or tiny text |
| Excel | hidden and **very hidden** sheets, hidden rows and columns with their values, defined names |
| all | comments, the **revision log** (which shapes were changed, by whom, when), parts left in `[trash]/` or referred to by nothing, macros (`vbaProject.bin`), external links, embedded objects, metadata (author, editor, dates, custom properties) |

Text is joined run by run, the way it reads: Office splits words into several runs (a spell-check mark, a change of style), which hides a flag from a plain `grep`.

## Tips

- The revision log is a map of the trick: the shapes the last editor touched are the ones to look at.
- A white box over text: in PowerPoint, the Selection Pane (Home > Arrange > Selection Pane) lists every shape, hidden ones too; drag them apart.
- Old `.doc`, `.ppt`, `.xls` files are OLE, not ZIP: use `olevba` and `oleid`.
