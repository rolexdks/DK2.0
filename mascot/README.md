# DK दोस्त - 3D mascot (Filament)

यह फ़ोल्डर APK के **बाहर** है (AGENTS.md §8). ऐप `dk_mascot.glb` इंटरनेट से उतारता है
(SHA-256 pinned, [`MascotFiles`](../app/src/main/java/com/dk/assistant/mascot/MascotFiles.kt)).

| फ़ाइल | क्या |
|---|---|
| `dk_mascot.glb` | मॉडल (1.93 MB): शरीर, कान, आँखें, गाल, मुँह, हाथ (उँगलियाँ), पैर |
| `build_dk_mascot.py` | Blender (bpy 4.2) Python स्क्रिप्ट - यही GLB बनाती है |
| `render_views.py` | सामने / बगल / पीछे के Cycles render |
| `preview/` | मंज़ूर हुए render |

## रिग (हड्डियाँ)
`root, hips, chest, head, upperarm/forearm/hand .L/.R, foot.L/.R`

## Shape keys
- आँखें: `Blink, EyesHappy, LookLeft, LookRight, LookUp, LookDown`
- मुँह: `MouthOpen, MouthO, MouthWide, MouthPout`

## Animations (30 fps)
`Idle, Walk, Listen, Talk, Laugh, Sulk`

## दोबारा बनाना
```
pip install bpy==4.2.0 "numpy<2" scikit-image
python build_dk_mascot.py --out $PWD/dk_mascot.glb
python render_views.py dk_mascot.blend renders 128
```
GLB बदला = `MascotFiles.GLB` का SHA-256 / bytes / URL भी बदलो (नया नाम `dk_mascot_v2.glb`).
