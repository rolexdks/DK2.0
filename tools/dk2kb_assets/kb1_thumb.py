# 11 दिसंबर 2026: थीम कार्ड के लिए DK कीबोर्ड 1 की छोटी तस्वीर.
# पहले: ./gradlew :app:testDebugUnitTest --tests com.dk.assistant.dk2kb.Dk2Kb1ThumbTest  (KB1 का असली view -> app/build/dk2-shots/kb1_full.png)
from PIL import Image
im = Image.open("app/build/dk2-shots/kb1_full.png").convert("RGB")
w = 480
im = im.resize((w, round(im.height * w / im.width)), Image.LANCZOS)
im.save("app/src/main/assets/kb2/kb1_thumb.webp", "WEBP", quality=80, method=6)
print(im.size)
