# KB1 photo layers (12 Dec 2026)

Raster assets for the "DK Typewriter Keyboard" (KB1) photo mode — `TwPhotoLayers`.
Nothing here is drawn with Canvas / XML shapes / vectors / PIL drawing: images were AI-generated
photographs, then only **cropped, resized and alpha-masked** (OpenCV flood-fill + Pillow).

| File (`res/drawable-xxhdpi/`) | Size | Notes |
|---|---|---|
| `bg_typewriter_cavity.webp` | 1440x1059 | Layer 1. Chrome frame + dark well + chrome axle. **No rods, no keys.** Outside of frame transparent. Axle centre at 24.0% of height, thickness 1.1%. |
| `bar_tier1.webp`, `bar_tier2.webp` | 1440x132 / 1440x122 | Layer 2. Ivory bars, drawn as 3-slice (ends kept, middle stretched). |
| `rod_vertical_lever.png` | 72x739 | Layer 3. One lever: hook (top ~60 px) hangs over the axle. Bar centre x = 0.809 of width, bar width = 0.348 of width. Transparent background. |
| `rod_spacebar_bottom_bracket.png` | 200x332 | Layer 3. Two brackets peeking below the spacebar. |
| `ic_squiggle_line.png`, `ic_kb1_theme.png`, `ic_kb1_settings.png`, `ic_kb1_clear_all.png`, `ic_kb1_ghost.png` | small | Tier-1 icons (transparent). |

Keys (`key_round|pill|red|space_normal|pressed.png`), font `typewriter_serif.ttf` (Libre Baskerville, OFL)
and sounds (`typewriter_*.ogg`, BigSoundBank CC0) are reused from the existing assets.

Constants that depend on these images live in `TwGeometry` (`PHOTO_*`) and `TwPhotoLayers` (`ROD_BAR_CX`, `ROD_BAR_W`).
If an image is replaced, re-measure them.
