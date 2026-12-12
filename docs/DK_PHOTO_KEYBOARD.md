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
