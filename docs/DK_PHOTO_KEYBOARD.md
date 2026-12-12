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
