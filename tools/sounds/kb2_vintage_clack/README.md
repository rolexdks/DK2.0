# KB2 vintage typewriter "खटखट" परत (18 दिसंबर 2026)

मालिक: "आवाज़ सही है, उसी पर हल्की विंटेज टाइपराइटर की खटखट जोड़ो - पुरानी हटानी नहीं, दोनों का बैलेंस."

- पुरानी आवाज़ (मालिक की recording) वैसी ही है; ऊपर एक synth परत मिलाई: typebar की धातु "खट" (1-3.4 kHz noise + धातु सुर),
  platen की हल्की "थक" (130-260 Hz), carriage की escapement "टिक" (~30 ms बाद). Enter पर carriage की किर्र-किर्र + आख़िरी धप,
  Shift पर basket की भारी "चक".
- बैलेंस: पहले 15 ms में 1-4.5 kHz की ताक़त पुरानी से ~2 dB कम (दोनों सुनाई दें); बटन छोड़ने वाली खट पर और हल्की.
- हर फ़ाइल की लंबाई वही, 0 ms से चोट, 5 kHz से ऊपर का हिस्सा पुरानी जितना या कम (tests).
- सिर्फ़ NumPy, कोई recording / paid चीज़ नहीं. पुरानी फ़ाइलें: branch `backup/dk-before-kb2-vintage-clack`.

दोबारा बनाने: `git show backup/dk-before-kb2-vintage-clack:app/src/main/res/raw/<name>.wav` से पुरानी फ़ाइलें `orig/` में,
फिर `python3 mix.py orig out 0.8` (0.55 = हल्की खटखट).
