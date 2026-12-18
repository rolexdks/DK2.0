# DK Photo Typewriter Keyboard (12 दिसंबर 2026)

अलग Android कीबोर्ड: `com.dk.assistant.dkkb.DKKeyboardService` (पुराना DK Typewriter Keyboard / KB2 वैसा ही है).

## Assets (असली raster, Canvas ड्रॉइंग नहीं)
| फ़ाइल | स्रोत |
|---|---|
| `drawable-xxhdpi/bg_typewriter_chassis.webp` | AI से बनी photoreal तस्वीर (reference photo जैसी), Python से सिर्फ़ crop + resize |
| `drawable-xxhdpi/key_{round,pill,red,space}_{normal,pressed}.png` | AI photoreal बटन, Python (OpenCV) से सिर्फ़ background हटाया (परछाईं रखी), crop, resize |
| `drawable-xxhdpi/ic_*.png`, `ic_top_coil.png` | AI icon sheet से crop (पारदर्शी) |
| `font/typewriter_serif.ttf` | Libre Baskerville Regular (wght 400 instance), Google Fonts, SIL OFL 1.1 - `docs/licenses/LibreBaskerville-OFL.txt` |
| `raw/typewriter_key.wav`, `_2`, `_3`, `_4` | 17 दिसंबर 2026 से: "WWS Typewriter" - Work With Sounds / Konrad Gutkowski (Erika 5, Seidel & Naumann 1940), **CC BY 4.0**, Wikimedia Commons - https://commons.wikimedia.org/wiki/File:WWS_Typewriter.ogg - 4.45s / 8.24s / 16.78s / 7.08s की असली अक्षर-चोट ("clack-tack"), 140ms |
| `raw/typewriter_space.wav` | उसी recording में Space bar (9.31s), 190ms - SoundPool पर 0.90–0.98 सुर (भारी "thud") |
| `raw/typewriter_backspace.wav`, `typewriter_backspace_repeat.wav` | उसी recording का कैरिज खटका (6.13s और 11.99s), 170ms / 150ms |
| `raw/typewriter_enter.wav` | उसी recording में कैरिज लौटकर टकराना (21.02s), 320ms |
| `raw/typewriter_shift.wav` | उसी recording का लीवर-खटका (21.55s), 150ms - ⇧ / Caps Lock |
| `raw/typewriter_return_bell.wav` | BigSoundBank #2844 "Typewriter, Bell" (CC0) - https://bigsoundbank.com/typewriter-bell-s2844.html - घंटी की चोट से 340ms, Enter के साथ 22% आवाज़ पर |

17 दिसंबर 2026 से सब आवाज़ें 16-bit PCM mono 44.1kHz .wav: 110Hz high-pass (बिजली की गुनगुनाहट हटी), शुरुआत ठीक चोट के पहले zero-crossing से (0ms खाली हवा), अंत में cos² fade, चोटी -1.5 से -6 dBFS. Work With Sounds की आवाज़ें CC BY 4.0 हैं: श्रेय - "WWS Typewriter" by Work With Sounds / Konrad Gutkowski, CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/), काटी / छाँटी गई.

## KB1 (DK Typewriter Keyboard) — photoreal skin, 12 Dec 2026

KB1 keeps its own design (cream frame, black tray, comb rod, typebars, beige plate, rollers, round + pill keys).
Only the materials were upgraded using the same real raster sources as the DK Photo keyboard
(crop / resize / alpha-mask only, no drawing):

- `assets/kb/tw/key_face|key_ring|key_base.webp`: cream face, knurled chrome ring and a darkened metal wall cut from the round key photo (face = 83% of radius).
- `assets/kb/tw/pill_face|pill_ring|pill_base|pill_red.webp`: long keys cut from the pill / red key photos, resampled to 3:1.
- `assets/kb/tw/ic_shift|ic_backspace|ic_enter|ic_emoji.webp`: same printed glyphs as the DK Photo keyboard.
- Font `res/font/typewriter_serif_bold.ttf`: Libre Baskerville at wght 700 (OFL, see `docs/licenses/LibreBaskerville-OFL.txt`), used for "serif_bold" (default); "serif" uses the 400 weight.
- Sounds `tw_clack_1..3`, `tw_space`, `tw_back`, `tw_return`: real Hermes Precisa 305 recordings by Joseph Sardin, BigSoundBank (CC0): s2842, s2839, s2843, s2844.

### KB1 photo mode with moving rods (12 Dec 2026, flat)

Flat, edge-to-edge (no outer 3D frame / tray). `TwPhotoLayers` stacks behind `TwKeyboardView`: `bg_mechanical_cavity.webp`
(dark recessed floor, no rods) -> `MechanicalRodOverlay` (one straight `rod_lever_vertical.png` per key; Space = 2 rods + 2
`rod_spacebar_bottom_bracket.png`, Enter = 2 rods; `TwRodMap` maps key -> only its own rods) -> `axle_housing.webp` + one
`rod_slot_guide.png` per rod (rod tops vanish into the slots) -> `bar_toolbar.webp` (the only toolbar, 46dp) -> key PNGs.
Rows: 10 / 9 (centred) / Shift 1.5 + 7 + red Backspace 1.5 / 123 1.4 + Emoji 1 + Space 4.6 + Enter 2.2, side margins >= 12dp.
Press: key and its rods move down 4dp together in 30 ms (key 0.96, rods -18% brightness); release = springs
(STIFFNESS_HIGH, DAMPING_RATIO_MEDIUM_BOUNCY). Toolbar: keyboard icon + "English ▾" | "DKAI" + squiggle | clear-all,
settings, ghost, DK (opens the app). Typing: left side and "DKAI ~" fade, suggestions / typed word show; empty field =
default toolbar at once. Clear-all and settings always stay. Asset details: `tools/kb1_photo/README.md`.

## DK Photo keyboard = theme "DK कीबोर्ड 2" (12 Dec 2026)

Owner: "अलग कीबोर्ड नहीं - एक ही DK Typewriter Keyboard, थीम में DK कीबोर्ड 2 चुनें तो फ़ोटो वाला आए".

- The separate IME `dkkb.DKKeyboardService` + `KeyboardSetupActivity` + `res/xml/method.xml` are removed. Android again lists exactly one DK keyboard.
- Settings -> कीबोर्ड -> थीम -> "DK कीबोर्ड 2" now shows the photo typewriter keyboard inside the same service (`Dk2Switch` -> `dkkb.DkPhotoHost`). "English ⌄" on the keyboard opens a small theme bar to go back to DK कीबोर्ड 1.
- The old canvas KB2 (`Dk2Host`, `Dk2KeyboardView`, ...) is replaced. Backup: `backup/dk-kb2-canvas-dec12`.
- Crash fix ("DK AI keeps stopping" while typing): `TypewriterKeyView` built `SpringForce()` without a final position, so every key release threw `IllegalStateException` in `SpringAnimation.start()`. Every spring now has its rest value. Test: `DkPhotoHostTest`.
- Lag fix: the chassis photo, bottom strip, fade and toolbar are rendered once per size into one bitmap; each frame is a single blit.

## 12 दिसंबर 2026 - दोनों कीबोर्ड की ऊपर की पट्टी एक जैसी

- KB1: भूत के बगल वाला DK बटन (`ic_kb1_dk`) हटा. दाएँ से: 👻 | ⚙ | सब-मिटाओ; बीच "DKAI" + लहर.
- KB2 (`dkkb`): बाएँ "English ⌄", बीच "DKAI" + `ic_squiggle_line`, दाएँ सब-मिटाओ | ⚙ | 👻. पुराना `ic_dk_ai` (ऐप खोलता था) पट्टी से हटा.
- KB2 का 👻 = आवाज़ से टाइपिंग (`TwGhostVoice`, KB1 वाला ही); बोला हुआ अक्षर-अक्षर खाने में, वही बटन दबता दिखे. ⚙ = कीबोर्ड सेटिंग.
- KB2 में टाइप करते ही "English" और "DKAI" धीरे से छिपते, अभी की पंक्ति ऊपर पट्टी में; खाना खाली = तुरंत वापस.

## 12 दिसंबर 2026 (बाद में) - सिर्फ़ DK कीबोर्ड 2

- DK कीबोर्ड 1 हटा: `Dk2Prefs.theme()` हमेशा KB2 (सिर्फ़ Android 8 पर, जहाँ KB2 नहीं चलता, सेवा का अपना view). नाम वही.
- सेटिंग से थीम कार्ड, KB1 प्रीव्यू और KB1 "दिखावट" हटे; कीबोर्ड के अंदर की थीम पट्टी हटी ("English ⌄" = फ़ोन का कीबोर्ड चुनना).
- 👻 सुनते समय कोई लिखा संदेश नहीं; भूत ऊपर-नीचे तैरता / झूलता. भूत की टाइपिंग में हर अक्षर का असली बटन दबता (आवाज़ + कंपन).
- टाइपिंग में सिर्फ़ 👻 रहता है (English, DKAI, सब-मिटाओ, ⚙ छिपते); खाना खाली = सब वापस.
- ⚙ लंबा दबाओ = `DkSettingsPanel`: अक्षर का साइज़ (80-140%), ऊँचाई (80-120%), आवाज़, कंपन, भूत की रफ़्तार, पहले जैसा, ऐप की सेटिंग.

## 12 दिसंबर 2026 (और बाद में) - KB2 में भाषा + पूरे इमोजी

- "English ⌄" टैप = `DkLangPanel` (English, हिंदी, मराठी, Hinglish, ગુજરાતી, বাংলা, ਪੰਜਾਬੀ); लंबा दबाओ = फ़ोन के कीबोर्ड.
- 🌐 टैप = अगली चालू भाषा, लंबा दबाओ = फ़ोन के कीबोर्ड. भाषा KB1 वाली `TwPrefs.lang` में (👻 भी उसी भाषा में सुनता है).
- भारतीय भाषाओं के बटन `TwLayouts.indic` से (⇧ = स्वर + बाकी व्यंजन); 10 से ज़्यादा खानों वाली पंक्ति में बटन थोड़े छोटे.
- Hinglish: रोमन शब्द रेखांकित, स्पेस / Enter पर `TwTranslit.word` से देवनागरी.
- 😊 = `DkEmojiPanel`: ऊपर 🕘 हाल के + 9 कैटेगरी (`DkEmoji`, Unicode Emoji 13.0 की पूरी सूची, ~1800), बीच खिसकने वाली जाली,
  नीचे ABC | स्पेस | ⌫. जो इमोजी फ़ोन का फ़ॉन्ट नहीं दिखा सकता वह छिपा (`Paint.hasGlyph`). पैनल कीबोर्ड जितना ही ऊँचा.

## 12 दिसंबर 2026 — KB2 में शब्द-सुझाव / ऑटो-करेक्ट, अक्षर 200%
- टाइप करते समय ऊपर की पट्टी में लिखा हुआ नहीं, **3 शब्द-सुझाव** (`DkWords` + KB1 वाला `TwPredict`): सही किया शब्द, आगे पूरा होने वाले शब्द, स्पेस के बाद अगला शब्द. छूते ही वह शब्द + स्पेस. लंबा दबाओ = अपने शब्दकोश से हटाओ.
- अंग्रेज़ी में स्पेस पर पक्की गलती अपने-आप ठीक (`teh` → `the`). पासवर्ड / नंबर / incognito खाने में न सुझाव, न सीखना.
- टाइपिंग में छिपते सिर्फ़ English, DKAI, ⚙ — **सब-मिटाओ और 👻 रहते हैं**.
- ⚙ लंबा दबाने वाले पैनल में अक्षर का साइज़ 80%–**200%** (पहले 140%); बड़ा अक्षर बटन से बाहर नहीं जाता.

## 12 दिसंबर 2026 — KB2 क्लिपबोर्ड / स्क्रीनशॉट चिप, OTP नंबर-पैड
- कुछ भी कॉपी करें (टेक्स्ट, लिंक, कोड, इमेज) = पट्टी के पहले खाने में **📋 चिप** (`DkClipboard`, 5 मिनट). छुओ = चिपकाओ, लंबा दबाओ = हटाओ. ऐप ने "sensitive" बताया = चिप नहीं; पासवर्ड जैसा = बिंदु दिखते हैं.
- नया **स्क्रीनशॉट** (2 मिनट तक) = कीबोर्ड खुलते ही चिप (गैलरी की इजाज़त चाहिए - ⚙ लंबा दबाकर "📋 स्क्रीनशॉट" चालू). इमेज वहीं सीधे चिपकती है जहाँ ऐप इमेज लेता है (`commitContent`); नहीं तो फ़ोन के क्लिपबोर्ड में रख दी जाती है.
- **नंबर / फ़ोन / तारीख / OTP / PIN** खाना = सिर्फ़ अंकों वाला पैड (`DkPage.PHONE`, `DkNumPad`); OTP खाने में कॉपी किए मैसेज का कोड (4-8 अंक) चिप में, छूते ही भर जाता है.

## 17 दिसंबर 2026 — KB1 पूरी तरह हटा, सिर्फ़ KB2

मालिक: "KB1 को पूरी तरह से हटा दो. KB2 ही रखो, सिर्फ़."

- `typewriter/TwKeyboardService` (नाम वही, ताकि फ़ोन में चालू कीबोर्ड चालू रहे) अब सीधे `dkkb.DkPhotoHost` (KB2) दिखाती है —
  `Dk2Switch` / `Dk2ComponentFactory` / manifest का `appComponentFactory` हटे. अब Android 8 (API 26-27) पर भी KB2.
- KB1 का code हटा: `TwKeyboardView`, `TwPhotoLayers`, `TwRodMap`, `TwArt`, `TwGeometry`, `TwPanels`, `TwSize`, `TwTheme`, `TwSwipe`,
  `TwHaptic`, `TwSound`, `TwEmoji`, `TwFonts`, `TwStrip` (उसके `typedLine` / `TYPED_MAX` अब `TwText` में).
- KB1 के चित्र / आवाज़ें हटे: `rod_*`, `axle_housing`, `bar_toolbar`, `bg_mechanical_cavity`, `ic_kb1_theme`, `raw/tw_*.ogg`, `assets/kb/tw/`.
- साझा हिस्से रहे (KB2 इन्हें इस्तेमाल करता है): `TwLang`, `TwLayouts`, `TwPrefs`, `TwPredict`, `TwTranslit`, `TwPrivacy`, `TwText`,
  `TwVoice`, `TwVoiceText`, `TwGhostVoice`, `TwClip`, `TwClipStore`, `TwEmails`, `TwPermActivity`, `TwSettingsLink`.
- DK AI → Settings → DK Typewriter Keyboard: सिर्फ़ वे विकल्प जो KB2 पढ़ता है (चालू करना, सुझाव / ऑटो-करेक्ट / सीखना, भाषाएँ,
  क्लिपबोर्ड / स्क्रीनशॉट). आवाज़, कंपन, साइज़, ऊँचाई, भूत की रफ़्तार = कीबोर्ड पर ⚙ लंबा दबाएँ.

## 17 दिसंबर 2026 - लंबा दबाना, तुरंत आवाज़, कंपन की ताक़त

- लंबा दबाओ (320ms): q-p = 1-0, a-m = @ # $ _ & - + ( ) * " ' : ; ! ?, स्वर पर é è ê ë आदि; हिंदी ऊपर की पंक्ति = 1-0 और १-०. बटन के कोने में संकेत. सेटिंग में बंद कर सकते हैं.
- Space दो बार (600ms में) = ". " (हिंदी में "। "). Space पर उँगली खिसकाओ = cursor; ⌫ से बाएँ खिसकाओ = पूरे शब्द मिटें.
- आवाज़ पहले: उँगली लगते ही पहले SoundPool.play, फिर कंपन / animation. खाली loop (`typewriter_silence`) 30 सेकंड तक audio को जगाए रखता है ताकि पहला टैप देर से न बजे.
- कंपन: `DkHaptics` (VibrationEffect.createOneShot, अलग thread), ताक़त 10-100% सेटिंग से. आवाज़ की ताक़त 10-100%.
- उँगली उठाने पर हल्की "खटक" (`typewriter_release`, पुराने मेटल कैलकुलेटर की आवाज़, CC BY-SA 4.0, Subhashish Panigrahi, https://commons.wikimedia.org/wiki/File:Keystrokes_in_a_vintage_mechanical_calculator.webm).
- बटन की आवाज़ें (Erika 5, CC BY 4.0, https://commons.wikimedia.org/wiki/File:WWS_Typewriter.ogg) 5 kHz से ऊपर दबाई गईं, ताकि चुभें नहीं.

## 17 दिसंबर 2026 - मालिक की अपनी आवाज़ें

मालिक की भेजी 15 सेकंड की recording (`AUD-20261217-WA0018.mp3`) से काटी, 48 kHz 16-bit mono .wav, शुरुआत ठीक चोट से, अंत में fade. धातु की खनक (6 / 11 / 14 kHz) बरकरार: सिर्फ़ पहली 40ms की तीखी चोट में 5 kHz से ऊपर का हिस्सा धीमा (चुभे नहीं, 20% से कम), उसके बाद खनक -4 dB पर:

| फ़ाइल | recording में कहाँ से |
|---|---|
| `typewriter_key.wav`, `_2`, `_3`, `_4` | 0.13s, 1.40s, 2.32s, 2.68s - बटन की खट + धातु की खनक, 160ms |
| `typewriter_space.wav` | 4.32s - Space (6 kHz की धातु-गूँज के साथ), 190ms |
| `typewriter_enter.wav` | 5.62s - घंटी जैसी "टिंग" (Enter / सर्च), 300ms |
| `typewriter_return_bell.wav` | उसी टिंग का 3 गुना नीचा "टन", 320ms, Enter के साथ 35% पर |
| `typewriter_backspace.wav` | 12.58s - ⌫ एक बार, 110ms |
| `typewriter_backspace_repeat.wav` | 14.01s - ⌫ दबाए रखा (लगातार खट), 90ms |

`typewriter_shift.wav` और `typewriter_release.wav` पुरानी ही. पुरानी आवाज़ों का backup: branch `backup/dk-kb2-sounds-before-user-audio`. आवाज़ की ताक़त: कीबोर्ड पर ⚙ लंबा दबाएँ → आवाज़ 10-100% (डिफ़ॉल्ट 70%).

## 17 दिसंबर 2026 (रात) - मालिक की दूसरी recording

`AUD-20261217-WA0019.mp3` (16.8s, पहली से अलग - मिलान 5%): शुरू में 17 बार एक-एक बटन, फिर 5 बार सर्च, आख़िर में 6 बार मिटाना. 48 kHz 16-bit mono, शुरुआत ठीक चोट से, पहली 40ms में 5 kHz से ऊपर धीमा, फिर धातु की खनक -4 dB:

| फ़ाइल | recording में कहाँ से |
|---|---|
| `typewriter_key.wav`, `_2`, `_3`, `_4` | 1.769s, 4.584s, 7.566s, 8.115s - 170ms |
| `typewriter_space.wav` | 5.097s - 190ms (SoundPool पर भारी सुर) |
| `typewriter_shift.wav` | 2.889s - 170ms |
| `typewriter_release.wav` | 1.974s - बटन छोड़ने की असली खट, 80ms |
| `typewriter_enter.wav` | 12.67s - सर्च की धातु "टिंग", 320ms |
| `typewriter_return_bell.wav` | 9.90s - दूसरी सर्च-आवाज़, 320ms, Enter के साथ 35% |
| `typewriter_backspace.wav` | 13.294s - 190ms |
| `typewriter_backspace_repeat.wav` | 15.037s - 120ms |

पिछली आवाज़ों का backup: branch `backup/dk-kb2-sounds-before-recording-2`.

### 17 दिसंबर 2026 (रात, बाद में) - शोर हटा

मालिक की तीसरी recording `AUD-20261217-WA0020.mp3` जाँची: यह दूसरी (`WA0019`) ही है - समय एक-एक नमूने तक वही, बस 29 dB (27 गुना) तेज़ और पीछे का शोर साथ (मिलान 92%). इसलिए बटन वही रखे, सिर्फ़ शोर हटाया: recording के खाली हिस्सों (1.03-1.15s, 9.40-9.85s, 16.3-16.8s आदि) से शोर का नमूना लेकर पूरी recording से stationary noise reduction (`noisereduce`, ~30 dB कम; बटन की चोट सिर्फ़ ~1 dB), फिर ऊपर की तालिका वाली जगहों से दोबारा काटा. पिछली आवाज़ों का backup: `backup/dk-kb2-sounds-before-denoise`.

### 18 दिसंबर 2026: विंटेज टाइपराइटर "खटखट" परत

मालिक की recording वाली आवाज़ें वैसी ही हैं; उन्हीं पर हल्की विंटेज टाइपराइटर की खटखट मिलाई (typebar की धातु "खट",
platen की "थक", carriage की escapement "टिक"; Enter पर carriage की किर्र-किर्र, Shift पर basket की "चक").
दोनों का बैलेंस: खटखट पुरानी से ~2 dB धीमी. बनाने वाला: `tools/sounds/kb2_vintage_clack/`.
पुरानी फ़ाइलें: branch `backup/dk-before-kb2-vintage-clack`. घंटी (`typewriter_return_bell.wav`) नहीं बदली.

### 18 दिसंबर 2026 (दूसरा रूप): लोहे की हल्की टन + वाइब्रेशन ठीक
- पहली खटखट हटाई. अब नरम "ठक" + हल्की लोहे की "टन" (style A, `tools/sounds/kb2_vintage_clack/clack2.py`). B / C विकल्प वहीं से बनते हैं.
- वाइब्रेशन: झटका अब `USAGE_HARDWARE_FEEDBACK` (Android 13+) के साथ - बैटरी सेवर / touch-vibration बंद पर भी चलता है;
  Android 11+ पर फ़ोन का अपना CLICK/THUD; सबसे हल्की सेटिंग पर भी तीव्रता ≥110; पहली गलती DKLog में.
