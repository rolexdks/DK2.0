# DK CodingAgent मैप (AGENT_MAP.md)

यह दस्तावेज़ DK कोडिंग एजेंट की संरचना और विभिन्न फ़ाइलों की भूमिका का वर्णन करता है।

## फ़ाइल संरचना और उनकी ज़िम्मेदारी
1. **CodingAgent.kt**: कोर एजेंट लूप, स्टेट प्रबंधन, टीम लोड/सेव, और टास्क निष्पादन संभालता है।
2. **CodingAgentPrompt.kt**: सिस्टम प्रॉम्प्ट, सुरक्षित नियम और प्रोजेक्ट संदर्भ तैयार करता है।
3. **CodingAgentTools.kt**: AI टूल्स (फ़ाइल पढ़ना, ग्रैप करना, फ़ज़ी रिप्लेस, डिफ आदि) को लागू करता है।
4. **CoderAi.kt**: LLM क्लाइंट और टोकन/रेट-लिमिट प्रबंधन।
5. **CoderHistory.kt / CoderContext.kt**: चेकपॉइंट, स्टेट परसिस्टेन्स और संदर्भ आकार सीमाएँ।
6. **SevenRunner.kt / CoderTeam.kt**: टीम वर्कफ़्लो, गिट शाखाएँ और PR प्रबंधन।

## नया फ़ीचर जोड़ना, बदलना या हटाना
- **नया टूल जोड़ना**: `CodingAgentTools.kt` में नया फ़ंक्शन जोड़ें और `runTool` में उसका रूटिंग जोड़ें।
- **प्रॉम्प्ट या नियम बदलना**: `CodingAgentPrompt.kt` को संपादित करें।
- **एजेंट का मुख्य लूप या टाइमिंग/कैश बदलना**: `CodingAgent.kt` में समय माप, गिट ट्री कैश या स्टेप निष्पादन देखें।
- **UI या गतिविधियाँ**: `CodingActivity.kt` और `CodeLivePanel.kt` देखें।
- **सेटिंग्स**: `Prefs.kt` और `SettingsCoder.kt` में जोड़ें।
## पहले लोकल, फिर API (4 दिसंबर 2026)
- **LocalFind.kt**: फ़ोन में रखी रिपो-copy (zip snapshot) में फ़ाइल खोजने का क्रम — सटीक → बड़े-छोटे अक्षर → `_ - खाली जगह` → दूसरा एक्सटेंशन → fuzzy नाम → अंदर का class/fun नाम. 0 GitHub API कॉल.
- **CodingAgentTools.kt**: `fromRepo()` पहले snapshot; copy पूरी हो और फ़ाइल न हो = "नई फ़ाइल" (API नहीं). GitHub सिर्फ़ copy न हो / 80MB से बड़े रिपो पर.
- **CoderLive.kt**: `State.MISSING` + `HOW_NEW` = "फ़ाइल नहीं मिली, नई बनेगी" (शांत रंग), `finding()` = "🔍 फ़ाइल खोज रहा हूँ…", काम के अंत में GitHub API कॉल की गिनती.
- GitHub API सिर्फ़: zip (1 कॉल), branch/commit/push (createTree/createCommit), PR, merge, Actions, Codespace.
