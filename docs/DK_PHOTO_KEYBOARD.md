# DK Photo Typewriter Keyboard (12 दिसंबर 2026)

अलग Android कीबोर्ड: `com.dk.assistant.dkkb.DKKeyboardService` (पुराना DK Typewriter Keyboard / KB2 वैसा ही है).

## Assets (असली raster, Canvas ड्रॉइंग नहीं)
| फ़ाइल | स्रोत |
|---|---|
| `drawable-xxhdpi/bg_typewriter_chassis.webp` | AI से बनी photoreal तस्वीर (reference photo जैसी), Python से सिर्फ़ crop + resize |
| `drawable-xxhdpi/key_{round,pill,red,space}_{normal,pressed}.png` | AI photoreal बटन, Python (OpenCV) से सिर्फ़ background हटाया (परछाईं रखी), crop, resize |
| `drawable-xxhdpi/ic_*.png`, `ic_top_coil.png` | AI icon sheet से crop (पारदर्शी) |
| `font/typewriter_serif.ttf` | Libre Baskerville Regular (wght 400 instance), Google Fonts, SIL OFL 1.1 - `docs/licenses/LibreBaskerville-OFL.txt` |
| `raw/typewriter_key.ogg` | BigSoundBank #2842 "Typewriter, Key" (Joseph Sardin, CC0) - https://bigsoundbank.com/typewriter-key-s2842.html |
| `raw/typewriter_space.ogg` | BigSoundBank #2843 "Typewriter, space" (CC0) - https://bigsoundbank.com/typewriter-space-s2843.html |
| `raw/typewriter_backspace.ogg` | BigSoundBank #2839 "Typewriter 6" की एक चोट, high-pass (CC0) - https://bigsoundbank.com/typewriter-6-s2839.html |
| `raw/typewriter_return_bell.ogg` | BigSoundBank #1065 (कैरिज खिसकना) + #2844 "Typewriter, Bell" (CC0) - https://bigsoundbank.com/typewriter-s1065.html , https://bigsoundbank.com/typewriter-bell-s2844.html |

सब आवाज़ें ffmpeg से mono 44.1kHz Vorbis (.ogg), loudnorm.

## KB1 (DK Typewriter Keyboard) — photoreal skin, 12 Dec 2026

KB1 keeps its own design (cream frame, black tray, comb rod, typebars, beige plate, rollers, round + pill keys).
Only the materials were upgraded using the same real raster sources as the DK Photo keyboard
(crop / resize / alpha-mask only, no drawing):

- `assets/kb/tw/key_face|key_ring|key_base.webp`: cream face, knurled chrome ring and a darkened metal wall cut from the round key photo (face = 83% of radius).
- `assets/kb/tw/pill_face|pill_ring|pill_base|pill_red.webp`: long keys cut from the pill / red key photos, resampled to 3:1.
- `assets/kb/tw/ic_shift|ic_backspace|ic_enter|ic_emoji.webp`: same printed glyphs as the DK Photo keyboard.
- Font `res/font/typewriter_serif_bold.ttf`: Libre Baskerville at wght 700 (OFL, see `docs/licenses/LibreBaskerville-OFL.txt`), used for "serif_bold" (default); "serif" uses the 400 weight.
- Sounds `tw_clack_1..3`, `tw_space`, `tw_back`, `tw_return`: real Hermes Precisa 305 recordings by Joseph Sardin, BigSoundBank (CC0): s2842, s2839, s2843, s2844.

### KB1 photo mode with moving rods (12 Dec 2026)

`TwPhotoLayers` stacks 4 layers behind/over `TwKeyboardView`: L1 `bg_typewriter_cavity.webp` (no rods), L2 two ivory bars
(Tier 1: theme icon, "English ▾", squiggle / typed text, clear-all, settings, ghost; Tier 2: 3 suggestions with hairline
dividers), L3 `MechanicalRodOverlay` (one `rod_vertical_lever.png` per key, Space = 2 levers + 2
`rod_spacebar_bottom_bracket.png`, Enter = 2 levers; map key index -> its own rods, see `TwRodMap`), L4 key PNGs.
Press: key +5dp / 0.94 in 30 ms, its rods +6dp, scaleY 0.95 (pivot top), -18% brightness; release: springs
(STIFFNESS_HIGH, DAMPING_RATIO_MEDIUM_BOUNCY). While typing, theme icon / language / squiggle / settings fade out and
the typed line is shown in Tier 1; clear-all and ghost stay. Asset details: `tools/kb1_photo/README.md`.

## DK Photo keyboard = theme "DK कीबोर्ड 2" (12 Dec 2026)

Owner: "अलग कीबोर्ड नहीं - एक ही DK Typewriter Keyboard, थीम में DK कीबोर्ड 2 चुनें तो फ़ोटो वाला आए".

- The separate IME `dkkb.DKKeyboardService` + `KeyboardSetupActivity` + `res/xml/method.xml` are removed. Android again lists exactly one DK keyboard.
- Settings -> कीबोर्ड -> थीम -> "DK कीबोर्ड 2" now shows the photo typewriter keyboard inside the same service (`Dk2Switch` -> `dkkb.DkPhotoHost`). "English ⌄" on the keyboard opens a small theme bar to go back to DK कीबोर्ड 1.
- The old canvas KB2 (`Dk2Host`, `Dk2KeyboardView`, ...) is replaced. Backup: `backup/dk-kb2-canvas-dec12`.
- Crash fix ("DK AI keeps stopping" while typing): `TypewriterKeyView` built `SpringForce()` without a final position, so every key release threw `IllegalStateException` in `SpringAnimation.start()`. Every spring now has its rest value. Test: `DkPhotoHostTest`.
- Lag fix: the chassis photo, bottom strip, fade and toolbar are rendered once per size into one bitmap; each frame is a single blit.
