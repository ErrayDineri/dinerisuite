# Motus / Wordle solver

Solves a word-guessing grid from its guesses against a word list.

## Marks

| Mark | Means | Motus | Wordle |
|---|---|---|---|
| `R` (or `2`, `G`) | right letter, right place | red square | green |
| `Y` (or `1`) | in the word, somewhere else | yellow circle | yellow |
| `.` (or `0`, `-`) | not in the word | no mark | grey |

A letter marked absent in one place but present elsewhere in the same guess means the word holds it **exactly that many times** (both games' rule).

## The form

The guesses as `GUESS:MARKS` separated by spaces (`crane:.YR.R slate:R.R.R`), letters already placed (`s...e`), and the word list (English, or French with `wfrench` installed).

## Tips

- Transcribe the grid carefully: one wrong mark gives no answer.
- Several words fit? The challenge's theme usually picks one.
