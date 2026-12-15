# Video flashed frames

Finds frames shown for an instant (a **subliminal frame**): too short to see when watching, missed by sampling one frame a second.

## How

Every frame is scored against the one before (ffmpeg's scene detection, 0 to 1). A jump **and a jump back** one or two frames later is a flashed picture. Those frames are saved as PNGs and scanned for QR codes and barcodes. A contact sheet (one frame a second, 4×4) is made to look over the rest.

## The form

| Field | What to put |
|---|---|
| Video | any format ffmpeg reads |
| Scene change that counts | 0.08 by default; lower (0.03) for a subtle overlay, higher to skip camera cuts |
| Scan a frame every N seconds | for a code that stays on screen without a jump |

## Tips

- An MP4 cut out of a bigger file plays only if its offsets still match: carve it with the Layer carver, which keeps them.
- Camera cuts score high too, without the jump back: look at the pairs.
- By hand: mpv, `.` steps one frame; VLC, `e`.
