# KB1 photo layers (12 Dec 2026, flat version)

Raster assets for the "DK Typewriter Keyboard" (KB1) photo mode — `TwPhotoLayers`.
Nothing here is drawn with Canvas / XML shapes / vectors / PIL drawing: images were AI-generated
photographs, then only **cropped, resized, flipped and alpha-masked** (Pillow / OpenCV).

Layout is flat and edge-to-edge (x = 0..width, no outer frame / tray): one 46dp toolbar, the axle housing,
then the keys with at least 12dp side margins.

| File (`res/drawable-xxhdpi/`) | Size | Notes |
|---|---|---|
| `bar_toolbar.webp` | 1440x138 | The single off-white toolbar (flat crop of an ivory bar photo, no rounded ends). |
| `axle_housing.webp` | 1440x96 | Dark brushed-steel housing with the chrome axle (centre at 55% of height, thickness 27%) and a black slit along the bottom. Drawn **above** the rods. |
| `bg_mechanical_cavity.webp` | 1440x611 | Deep dark recessed floor (soft shadow under the slit). **No rods, no keys.** |
| `rod_lever_vertical.png` | 42x760 | One straight, rigid, round chrome rod (rod = 73% of width, centred). Transparent. |
| `rod_slot_guide.png` | 72x145 | Narrow guide block with a slot open at the bottom (slot = 33% of width, centred; drawn at 1.5 x its width). One per rod, on the housing's bottom edge, above the rod, so the rod disappears up into it. |
| `rod_spacebar_bottom_bracket.png` | 200x332 | Twin brackets peeking below the spacebar. |
| `rod_collar.png` | 76x38 | (17 Dec 2026) Steel collar clamped on each rod, half inside the slot mouth; slides out with the rod when its key is pressed so the joint visibly moves. Cropped from the cross-bar of `rod_spacebar_bottom_bracket.png` (x 62..138, y 192..230), no drawing. |
| `ic_squiggle_line.png`, `ic_kb1_theme.png`, `ic_kb1_settings.png`, `ic_kb1_clear_all.png`, `ic_kb1_ghost.png` | small | Toolbar icons (transparent). |

Keys (`key_round|pill|red|space_normal|pressed.png`), font `typewriter_serif.ttf` (Libre Baskerville, OFL)
and sounds (`tw_*.ogg` / `typewriter_*.ogg`, BigSoundBank CC0) are reused from the existing assets.

Constants that depend on these images live in `TwGeometry` (`FLAT_*`), `TwRodMap` (`SLOT_HOLE`, `COLLAR_*`) and `TwPhotoLayers`
(`ROD_BAR_CX`, `ROD_BAR_W`). If an image is replaced, re-measure them.
