# Live setup का बैकअप (6 दिसंबर 2026, बदलाव से पहले)

- `system_instruction.txt` = पुराना पूरा सिस्टम निर्देश (30,606 अक्षर, टेस्ट फ़ोन पर; असली फ़ोन पर याद/carry जुड़कर ≈ 35,500)
- `tools.json` = पुराने tools (24,414 अक्षर, 16 सीधे + dk_agent के पीछे 27)

## वापस कैसे जाएँ
1. बिना कोड बदले: सेटिंग `live_diet` बंद (डिफ़ॉल्ट चालू) = पुराना `liveSystemPrompt(withMemory = false)` और पुराने लंबे tool विवरण, बिल्कुल पहले जैसे।
2. कोड से: `LiveDiet.kt` में `DEFAULT_ON = false` कर दें, या यह PR revert करें।

पुराना कोड (BrainManager.liveSystemPrompt / liveLitePrompt, LivePromptLite, सब tool विवरण) हटाया नहीं गया है - वही चलता है जब सेटिंग बंद हो।
