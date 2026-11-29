// 29 नवंबर 2026 (मालिक): "पहली बार DK खोलने पर हर कदम पर स्पीकर - टैप करो तो बोलकर बताए, आवाज़ DK के बैकएंड से, एकदम नेचुरल".
// - बिना लॉगिन (पहला कदम लॉगिन से पहले है), पर सिर्फ़ यही तय लाइनें (id से) - कोई मनमाना लेख नहीं, इसलिए खर्च / गलत इस्तेमाल नहीं.
// - एक बार बनी आवाज़ Cloudflare cache में 30 दिन (हर id की एक ही बार Gemini TTS) - सर्वर की key बहुत कम खर्च.
// - लेख ऐप में भी वही (app/.../onboard/GuideText.kt) - JVM test दोनों मिलाता है.
import { CODES, HttpError } from "./util.js";

/** लेख बदलो तो GUIDE_V बढ़ाओ - पुरानी cache वाली आवाज़ अपने-आप छूट जाती है */
export const GUIDE_V = 1;
export const GUIDE_VOICE = "Sulafat";
export const GUIDE_MODELS = ["gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts"];
export const GUIDE_STYLE = "Read this in warm, natural, friendly conversational Hindi, at a calm medium pace, like a helpful friend explaining step by step";
const CACHE_S = 30 * 24 * 3600;

export const GUIDE = {
  welcome:
    "नमस्ते! मैं DK हूँ, आपका अपना AI असिस्टेंट। आप मुझसे बोलकर या लिखकर बात कर सकते हैं, सवाल पूछ सकते हैं, और फ़ोन के काम करवा सकते हैं, जैसे कॉल करना, मैसेज भेजना या अलार्म लगाना। चलिए, कुछ आसान कदमों में मुझे सेट कर लेते हैं। हर पेज पर स्पीकर दबाएँगे, तो मैं बोलकर समझाऊँगा।",
  login:
    "पहला कदम है Google से लॉगिन। नीचे वाला बटन दबाइए और अपना Google खाता चुनिए। इससे आपकी पहचान बनती है, आपका प्लान चालू होता है, और अपनी key न चले तो DK का सर्वर तुरंत जवाब देता है। आपका पासवर्ड DK कभी नहीं देखता।",
  details:
    "अब अपनी जानकारी भरिए। सबसे ज़रूरी है आपका नाम, मैं इसी नाम से आपको बुलाऊँगा। चाहें तो बॉस, सर या मैडम भी चुन सकते हैं। मोबाइल नंबर और शहर भरना अपनी मर्ज़ी है। यह सब सिर्फ़ आपके इसी फ़ोन में रहता है।",
  perms:
    "अब इजाज़तें। हर इजाज़त के आगे लिखा है कि वह किस काम आती है। आप एक-एक करके चालू कर सकते हैं, या सब चालू करें दबाइए, तो मैं एक के बाद एक सब इजाज़तें खोलता जाऊँगा, आप बस हाँ दबाते जाइए। कुछ इजाज़तें सेटिंग्स में खुलती हैं, वहाँ DK को चालू करके वापस आइए, अगली अपने-आप खुल जाएगी।",
  key:
    "अब API key। Google AI Studio से मुफ़्त Gemini key बनाइए और यहाँ पेस्ट कीजिए। इसी एक key से चैट, आवाज़ और फ़ोन के सारे काम चलेंगे। चैट पहले आपकी key से होगी, और उसकी लिमिट खत्म हो जाए तो DK का सर्वर तुरंत जवाब देगा, बात रुकेगी नहीं। key अभी नहीं है, तो बाद में डालें दबाइए।",
  guide:
    "बस, DK तैयार है! इस्तेमाल करना बहुत आसान है। बीच वाले गोले को दबाकर बोलिए, या हेलो DK कहिए। चैट में लिखकर भी पूछ सकते हैं। सेटिंग्स में आवाज़, थीम और ओर्ब बदल सकते हैं। और कोई भी बात पूछनी हो, तो बस मुझसे पूछ लीजिए। चलिए, शुरू करते हैं!",
};

function b64ToBytes(s) {
  const bin = atob(String(s || ""));
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

/** कच्चा PCM (16-bit, mono) -> WAV */
export function pcmToWav(pcm, rate) {
  const out = new Uint8Array(44 + pcm.length);
  const v = new DataView(out.buffer);
  const s = (o, t) => { for (let i = 0; i < t.length; i++) out[o + i] = t.charCodeAt(i); };
  s(0, "RIFF"); v.setUint32(4, 36 + pcm.length, true); s(8, "WAVE");
  s(12, "fmt "); v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true);
  v.setUint32(24, rate, true); v.setUint32(28, rate * 2, true); v.setUint16(32, 2, true); v.setUint16(34, 16, true);
  s(36, "data"); v.setUint32(40, pcm.length, true);
  out.set(pcm, 44);
  return out;
}

const isWav = (b) => b.length > 12 && b[0] === 0x52 && b[1] === 0x49 && b[2] === 0x46 && b[3] === 0x46;

/** Gemini TTS -> WAV bytes (मॉडल एक के बाद एक) */
export async function speakGuide(env, text, fetcher = fetch) {
  let last = 0;
  for (const m of GUIDE_MODELS) {
    const r = await fetcher(`https://generativelanguage.googleapis.com/v1beta/models/${m}:generateContent`, {
      method: "POST",
      headers: { "content-type": "application/json", "x-goog-api-key": env.GEMINI_API_KEY },
      body: JSON.stringify({
        contents: [{ parts: [{ text: `${GUIDE_STYLE}: ${text}` }] }],
        generationConfig: { responseModalities: ["AUDIO"], speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: GUIDE_VOICE } } } },
      }),
    });
    if (!r.ok) {
      last = r.status;
      continue;
    }
    const j = await r.json().catch(() => null);
    const parts = j?.candidates?.[0]?.content?.parts || [];
    const inl = parts.map((p) => p.inlineData || p.inline_data).find((x) => x?.data);
    if (!inl) {
      last = 502;
      continue;
    }
    const bytes = b64ToBytes(inl.data);
    const rate = Number(/rate=(\d+)/.exec(inl.mimeType || inl.mime_type || "")?.[1]) || 24000;
    return isWav(bytes) ? bytes : pcmToWav(bytes, rate);
  }
  throw new HttpError(502, CODES.ALL_FAILED, `आवाज़ अभी नहीं बनी (${last})`);
}

/** GET /guide/voice?id=welcome - बिना लॉगिन, सिर्फ़ तय id, cache 30 दिन */
export async function onGuideVoice(req, env, ctx, opts = {}) {
  const id = new URL(req.url).searchParams.get("id") || "";
  const text = Object.prototype.hasOwnProperty.call(GUIDE, id) ? GUIDE[id] : null;
  if (!text) throw new HttpError(404, CODES.NOT_FOUND, "यह गाइड नहीं मिली");
  if (!env.GEMINI_API_KEY) throw new HttpError(503, CODES.NOT_CONFIGURED, "सर्वर पर Gemini key (GEMINI_API_KEY) नहीं डली");
  const cache = opts.cache !== undefined ? opts.cache : typeof caches !== "undefined" ? caches.default : null;
  const key = new Request(`https://dk-guide.cache/v${GUIDE_V}/${id}`);
  if (cache) {
    const hit = await cache.match(key).catch(() => null);
    if (hit) return hit;
  }
  const wav = await speakGuide(env, text);
  const headers = { "content-type": "audio/wav", "cache-control": `public, max-age=${CACHE_S}`, "x-dk-guide": `v${GUIDE_V}` };
  if (cache) {
    const p = cache.put(key, new Response(wav, { headers })).catch(() => {});
    if (ctx?.waitUntil) ctx.waitUntil(p);
  }
  return new Response(wav, { headers });
}
