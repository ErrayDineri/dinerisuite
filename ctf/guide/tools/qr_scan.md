# QR / barcode scan

Reads the QR codes and barcodes in pictures, or in every picture of a folder (under More arguments).

It asks `zbarimg` for the raw bytes and decodes them as UTF-8 itself: zbarimg's own guess at the encoding garbles accents (*deuxième* comes out *deuxi癡me*).

## Tips

- A code too small or blurry: scale it up first (`ffmpeg -i in.png -vf scale=iw*3:-1 big.png`) or crop it.
- A damaged QR code (missing corners, inverted colours) may need fixing by hand: invert with ImageMagick (`convert in.png -negate out.png`).
- Needs `zbar-tools`.
