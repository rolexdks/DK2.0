#!/usr/bin/env python3
"""
29 नवंबर 2026 (मालिक): island में "सब साफ़ करें" दबाने पर "जैसे सब मिटाते हैं" वैसी अलग आवाज़.
DK की अपनी बनाई आवाज़ (किसी और की रिकॉर्डिंग नहीं) - दोबारा बनानी हो तो:
    python3 tools/sounds/clear_sound.py
  dk_clear.wav = "श्श्शूऊ" - हवा जैसा झाड़ू / मिटाने का झोंका (नीचे से ऊपर जाता शोर), आख़िर में हल्की "टिंक" (~0.55 s)
22050 Hz, mono, 16-bit - जैसे coder_*.wav.
"""
import math, os, random, struct, wave

SR = 22050
OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "res", "raw")


def whoosh(dur=0.46):
    rnd = random.Random(29)          # हर बार वही आवाज़
    n = int(dur * SR)
    out = []
    y1 = y2 = x1 = x2 = 0.0
    for i in range(n):
        p = i / n
        f = 500 * (9.0 ** p)         # 500 Hz -> 4.5 kHz
        q = 1.6
        w = 2 * math.pi * f / SR
        alpha = math.sin(w) / (2 * q)
        b0, b2 = alpha, -alpha
        a0, a1, a2 = 1 + alpha, -2 * math.cos(w), 1 - alpha
        x = rnd.uniform(-1, 1)
        y = (b0 * x + b2 * x2 - a1 * y1 - a2 * y2) / a0
        x2, x1 = x1, x
        y2, y1 = y1, y
        e = math.sin(math.pi * min(1.0, p / 0.85)) ** 1.6 if p < 0.85 else 0.0
        out.append(y * e)
    return out


def tink(f=2637, dur=0.16):
    return [math.sin(2 * math.pi * f * i / SR) * math.exp(-i / SR * 30) * 0.35 for i in range(int(dur * SR))]


def save(name, s, peak=0.85):
    m = max(abs(v) for v in s) or 1.0
    fade = int(0.01 * SR)
    for i in range(fade):
        s[-1 - i] *= i / fade
    with wave.open(os.path.join(OUT, name), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(v / m * peak * 32767)) for v in s))


if __name__ == "__main__":
    w = whoosh()
    m = max(abs(v) for v in w)
    w = [v / m for v in w]
    t = tink()
    off = int(0.36 * SR)
    s = w + [0.0] * max(0, off + len(t) - len(w))
    for i, v in enumerate(t):
        s[off + i] += v
    save("dk_clear.wav", s)
    print("बन गई:", OUT)
