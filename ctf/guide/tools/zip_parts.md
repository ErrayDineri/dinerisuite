# ZIP password from parts

For the challenges that split a password into pieces found in different places (*"put the three parts together, all joined, in lowercase"*).

## What it tries

The parts joined in **every order** (up to 4 at once by default), each as given and in lowercase. Three parts make 15 orders, tried in a moment.

A part can be **the sentence you found it in**: what follows *"the password is"*, *"the code word is"*, *"le mot de passe est"* or *"mot-code"* is taken out, even when the words run together without spaces (`lemotdepasseestsapintoutenminuscules…`). When two phrases (two languages) agree, their shared word is taken.

## The form

The ZIP (or a file that ends with one), the parts or sentences comma-separated, the most parts to join, where to extract.

## Tips

- ZipCrypto is tried directly; AES entries (method 99) go through `7z`.
- No order works? Check each part's case and spelling, and whether a part is itself two words.
- For a real password with no parts, use John (`zip2john`) or hashcat instead.
