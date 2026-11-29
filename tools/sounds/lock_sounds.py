#!/usr/bin/env python3
"""
29 नवंबर 2026 (मालिक): "फ़ोन लॉक और अनलॉक होने पर अलग-अलग आवाज़".
DK की अपनी बनाई आवाज़ें (किसी और की रिकॉर्डिंग नहीं) - दोबारा बनानी हों तो:
    python3 tools/sounds/lock_sounds.py
  dk_lock.wav   = ताला बंद: छोटा "क्लिक" और फिर नीचे जाता भारी "ठक" (~0.32 s)
  dk_unlock.wav = ताला खुला: ऊपर चढ़ती हल्की दो सुर वाली "टिंग-टिंग" (~0.45 s)
22050 Hz, mono, 16-bit - जैसे coder_*.wav.
"""
import math, os, struct, wave

SR = 22050
OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "res", "raw")


def env(t, a, d):
    """a = चढ़ने का समय, d = गिरने की रफ़्तार"""
    return (t / a if t < a else 1.0) * math.exp(-max(0.0, t - a) * d)


def tone(f0, f1, dur, a, d, harm=(1.0,), vol=1.0):
    out = []
    ph = [0.0] * len(harm)
    n = int(dur * SR)
    for i in range(n):
        t = i / SR
        f = f0 + (f1 - f0) * (i / max(1, n - 1))
        s = 0.0
        for k, h in enumerate(harm):
            ph[k] += 2 * math.pi * f * (k + 1) / SR
            s += h * math.sin(ph[k])
        out.append(s * env(t, a, d) * vol)
    return out


def mix(*parts):
    n = max(off + len(p) for off, p in parts)
    o = [0.0] * n
    for off, p in parts:
        for i, v in enumerate(p):
            o[off + i] += v
    return o


def save(name, s, peak=0.85):
    m = max(abs(v) for v in s) or 1.0
    fade = int(0.01 * SR)
    for i in range(fade):           # आख़िर में क्लिक न हो
        s[-1 - i] *= i / fade
    with wave.open(os.path.join(OUT, name), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(v / m * peak * 32767)) for v in s))


def lock():
    click = tone(2400, 1800, 0.03, 0.001, 160, (1.0, 0.3), 0.55)
    thunk = tone(420, 230, 0.30, 0.003, 17, (1.0, 0.45, 0.2), 1.0)
    return mix((0, click), (int(0.045 * SR), thunk))


def unlock():
    a = tone(784, 784, 0.30, 0.004, 11, (1.0, 0.25, 0.08), 0.8)     # G5
    b = tone(1175, 1175, 0.36, 0.004, 9, (1.0, 0.25, 0.08), 0.9)    # D6
    return mix((0, a), (int(0.09 * SR), b))


if __name__ == "__main__":
    save("dk_lock.wav", lock())
    save("dk_unlock.wav", unlock())
    print("बन गईं:", OUT)
