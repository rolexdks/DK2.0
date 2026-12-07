// 20 नवंबर 2026 (मालिक): इमेज बनाना - सिर्फ़ Cloudflare Workers AI, सिर्फ़ मालिक का Google अकाउंट. इमेज यहाँ रखी नहीं जाती (base64).
// 7 दिसंबर 2026 (मालिक): स्मार्ट सिस्टम - सिर्फ़ सस्ते Cloudflare मॉडल (config.js IMAGE_MODELS), शब्दों से मॉडल का चुनाव
// (कोई LLM नहीं), रोज़ के 10,000 Neurons का बजट (D1), अपने-आप अगला मॉडल, इमेज में अक्षर नहीं (टेक्स्ट ऐप ऊपर से लिखता है).
// कोई बाहरी API / दूसरी कंपनी कभी नहीं. यूज़र को मॉडल का नाम नहीं - सिर्फ़ log में.

import { withTimeout } from "./ai.js";
import { DAILY_NEURONS, IMAGE_COUNT_AS, IMAGE_MODELS, IMAGE_PROMPT_MAX, IMAGE_SIZE, IMAGE_TIMEOUT_MS } from "./config.js";
import { Db } from "./db.js";
import { isQuotaError } from "./stt.js";
import { CODES, HttpError, json, readJson } from "./util.js";

export const IMAGE_LIMIT_MSG = "आज की मुफ़्त इमेज सीमा पूरी हो गई है, सुबह लगभग 5:30 बजे फिर चलेगा।";
export const IMAGE_OWNER_MSG = "इमेज बनाना सिर्फ़ मालिक के Google अकाउंट से चलता है।";
export const TEXT_NOTE = "ध्यान दें: तस्वीर के अंदर अंग्रेज़ी शब्द के अक्षर कभी-कभी बिगड़ सकते हैं।";
export const NO_TEXT = "no text, no letters, no words, no watermark, no signature, clean empty space left for a caption";

/** Cloudflare का दिन: 00:00 UTC पर नया (भारत में सुबह 5:30) */
export function utcDay(now) {
  return new Date(now).toISOString().slice(0, 10);
}

// ------------------------------------------------------------------ भाव (pure)
/** एक इमेज के Neurons: 512x512 के टुकड़े x भाव + steps x भाव. schnell साइज़ नहीं लेता = हमेशा 1024 */
export function imageCost(key, size = IMAGE_SIZE.normal) {
  const m = IMAGE_MODELS[key];
  const s = m.sizable ? size : IMAGE_SIZE.normal;
  const tiles = Math.ceil(s / 512) * Math.ceil(s / 512);
  return Math.round((tiles * m.perTile + m.steps * m.perStep) * 100) / 100;
}

const COUNT_COST = imageCost(IMAGE_COUNT_AS, IMAGE_SIZE.normal);
/** रोज़ लगभग कितनी (रोज़मर्रा वाली 1024 इमेज) */
export const IMAGES_PER_DAY = Math.floor(DAILY_NEURONS / COUNT_COST);

/** बचे Neurons -> लगभग बची इमेज */
export function imagesLeft(leftNeurons) {
  return Math.max(0, Math.floor(Math.max(0, leftNeurons) / COUNT_COST));
}

// ------------------------------------------------------------------ चुनाव (pure, सिर्फ़ शब्द - कोई LLM नहीं)
const has = (re, s) => re.test(s);
const QUALITY = /(फ़ोटो जैसी|फोटो जैसी|फ़ोटो जैसा|फोटो जैसा|असली जैसी|असली जैसा|रियलिस्टिक|डिटेल|विस्तार से|कलात्मक|कला|पेंटिंग|पोर्ट्रेट|सिनेमैटिक|सुंदर|ख़ूबसूरत|खूबसूरत|बढ़िया|शानदार|हाई क्वालिटी|प्रोफ़ेशनल|प्रोफेशनल|वॉलपेपर|\b(photo ?realistic|realistic|photograph|photo of|real photo|detailed|highly detailed|hyper|artistic|art ?work|painting|portrait|cinematic|4k|8k|hd|high quality|professional|wallpaper|poster|beautiful|stunning)\b)/i;
const DRAFT = /(ड्राफ़्ट|ड्राफ्ट|जल्दी|झटपट|कच्चा|रफ़|सादा|सादी|टेस्ट|\b(draft|quick|fast|rough|simple|test|sketch|jaldi)\b)/i;
const SMALL = /(छोटी|छोटा|जल्दी वाली|जल्दी वाला|\b(small|tiny|512|thumbnail|jaldi wali)\b)/i;
const WANT_KLEIN = /(klein|क्लाइन|क्लेन|flux ?2|फ्लक्स ?2)/i;
const WANT_SCHNELL = /(schnell|श्नेल|flux ?1|फ्लक्स ?1)/i;

/** यूज़र के शब्द -> {kind: quality|draft|plain, small, forced} */
export function classify(words) {
  const s = String(words ?? "");
  const forced = has(WANT_KLEIN, s) ? "klein" : has(WANT_SCHNELL, s) ? "schnell" : "";
  const kind = has(/(ड्राफ़्ट|ड्राफ्ट|\bdraft\b)/i, s) ? "draft" : has(QUALITY, s) ? "quality" : has(DRAFT, s) ? "draft" : "plain";
  return { kind, small: has(SMALL, s), forced };
}

/**
 * किस क्रम में मॉडल (पहला फ़ेल = अगला). क्वालिटी: klein -> schnell. ड्राफ़्ट/साधारण: schnell -> klein.
 * यूज़र ने नाम लिया = वही पहले. छोटी (512) = klein पहले (schnell 512 बना ही नहीं सकता, और klein-512 सबसे सस्ता).
 * अंग्रेज़ी शब्द इमेज में लिखना = klein पहले (अक्षर उसी में बेहतर).
 */
export function modelOrder(c, wantsWord = false) {
  let order = c.kind === "quality" ? ["klein", "schnell"] : ["schnell", "klein"];
  if (c.small || wantsWord) order = ["klein", "schnell"];
  if (c.forced) order = [c.forced, ...order.filter((k) => k !== c.forced)];
  return order;
}

// ------------------------------------------------------------------ इमेज में अक्षर (pure)
const TEXT_ASK = /(लिखा|लिखो|लिख दो|लिखें|लिखकर|लिखे|लिखना|टेक्स्ट|कोट|स्लोगन|कैप्शन|शीर्षक|नाम हो|नाम लिख|\b(text|quote|slogan|caption|written|saying|heading|title|likha|likho)\b)/i;
const QUOTED = /["“”'‘’]([^"“”'‘’]{1,300})["“”'‘’]/g;

/**
 * यूज़र ने इमेज में कुछ लिखवाना चाहा?
 * word = 1-3 छोटे अंग्रेज़ी शब्द (उद्धरण में) -> prompt में, klein पर, चेतावनी के साथ.
 * overlay = बाकी सब (हिंदी/लंबा) -> इमेज बिना अक्षर, ऐप ऊपर से लिखे.
 */
export function textPlan(words) {
  const s = String(words ?? "");
  const q = [...s.matchAll(QUOTED)].map((m) => m[1].trim()).filter(Boolean);
  if (!q.length && !TEXT_ASK.test(s)) return { mode: "none", text: "" };
  const t = q.join(" ").trim();
  const shortEnglish = q.length > 0 && /^[A-Za-z0-9 !?.&'-]{1,20}$/.test(t) && t.split(/\s+/).length <= 3;
  if (shortEnglish && TEXT_ASK.test(s)) return { mode: "word", text: t };
  return { mode: "overlay", text: t };
}

/** मॉडल को जाने वाला आख़िरी अंग्रेज़ी prompt: उद्धरण वाला टेक्स्ट हटे, "no text..." हमेशा (सिवाय छोटे अंग्रेज़ी शब्द के) */
export function finalPrompt(prompt, plan) {
  let p = String(prompt ?? "").replace(QUOTED, " ").replace(/\s+/g, " ").trim().replace(/[,.\s]+$/, "");
  if (plan.mode === "word") {
    p = `${p}, with only the exact short text "${plan.text}" written clearly in large simple letters, no other text, no watermark`;
  } else {
    p = `${p}, ${NO_TEXT}`;
  }
  return p.slice(0, IMAGE_PROMPT_MAX);
}

// ------------------------------------------------------------------ चलाना
function b64(bytes) {
  let s = "";
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(s);
}

/** Cloudflare का जवाब -> base64 ({image: base64} या सीधा इमेज डेटा / stream) */
async function toBase64(out) {
  if (typeof out?.image === "string") return out.image;
  if (typeof out?.result?.image === "string") return out.result.image;
  if (out instanceof Uint8Array) return b64(out);
  if (out instanceof ArrayBuffer) return b64(new Uint8Array(out));
  if (out && typeof out.getReader === "function") return b64(new Uint8Array(await new Response(out).arrayBuffer()));
  return "";
}

async function runModel(env, key, prompt, size) {
  const m = IMAGE_MODELS[key];
  if (m.input === "multipart") {
    // FLUX.2: FormData, "भले सिर्फ़ prompt हो" (Cloudflare docs). steps 4 पर तय
    const form = new FormData();
    form.append("prompt", prompt);
    form.append("width", String(size));
    form.append("height", String(size));
    const r = new Response(form);
    return env.AI.run(m.id, { multipart: { body: r.body, contentType: r.headers.get("content-type") } });
  }
  return env.AI.run(m.id, { prompt, steps: m.steps });
}

function requireOwner(ident) {
  if (!ident.owner) throw new HttpError(403, CODES.FORBIDDEN, IMAGE_OWNER_MSG);
}

/** आज के बचे Neurons: 10,000 - (इमेज + Workers AI वाली चैट). Cloudflare ने सीमा पूरी बताई = 0. D1 न चले = null */
async function budget(db, day) {
  if (!db) return null;
  try {
    const [u, img, prov] = await Promise.all([db.getImageUsage(day), db.imageNeurons(day), db.providerDay(day)]);
    if (u?.limit_hit) return 0;
    const chat = prov.filter((r) => r.provider === "cloudflare" || r.provider === "dk").reduce((a, r) => a + (Number(r.neurons) || 0), 0);
    return Math.max(0, DAILY_NEURONS - img - chat);
  } catch {
    return null; // D1 की गलती - गिनती न दिखे, इमेज फिर भी बने
  }
}

function status(left) {
  return {
    left_approx: left == null ? null : imagesLeft(left),
    left_neurons: left == null ? null : Math.round(left),
    per_day_approx: IMAGES_PER_DAY,
    reset: "00:00 UTC (भारत सुबह 5:30)",
  };
}

/** GET /image/status - आज की लगभग बची इमेज */
export async function onImageStatus(env, ident, opts) {
  requireOwner(ident);
  const now = opts.now?.() ?? Date.now();
  const db = env.DB ? new Db(env.DB) : null;
  return json({ ok: true, ...status(await budget(db, utcDay(now))) });
}

/**
 * POST /image {prompt, user_words?, size?: "small"|"normal", model?: "klein"|"schnell"}
 * -> {image: base64, mime, size, left_approx, overlay_text?, text_note?}
 * prompt = DK के चैट मॉडल का बनाया विस्तृत अंग्रेज़ी वर्णन; user_words = यूज़र के अपने शब्द (चुनाव इन्हीं से).
 * जाँच के लिए (सिर्फ़ मालिक): test_fail: ["klein"] = वह मॉडल फ़ेल माना जाए, test_left: बचे Neurons इतने मानो.
 */
export async function onImage(req, env, ctx, ident, opts, later) {
  requireOwner(ident);
  if (!env.AI) throw new HttpError(503, CODES.NOT_CONFIGURED, "Workers AI जुड़ा नहीं");
  const b = await readJson(req, 16_000);
  const raw = String(b?.prompt ?? "").trim();
  if (!raw) throw new HttpError(400, CODES.BAD_REQUEST, "इमेज का वर्णन (prompt) खाली है");
  if (raw.length > IMAGE_PROMPT_MAX) throw new HttpError(400, CODES.BAD_REQUEST, `वर्णन बहुत लंबा - ${IMAGE_PROMPT_MAX} अक्षर तक`);
  const words = String(b?.user_words ?? "").trim() || raw;
  const c = classify(`${words} ${b?.size === "small" ? "small" : ""} ${IMAGE_MODELS[b?.model] ? b.model : ""}`);
  const plan = textPlan(words);
  const order = modelOrder(c, plan.mode === "word");
  const size = c.small ? IMAGE_SIZE.small : IMAGE_SIZE.normal;
  const prompt = finalPrompt(raw, plan);
  const fail = new Set(Array.isArray(b?.test_fail) ? b.test_fail.map(String) : []);

  const now = opts.now?.() ?? Date.now();
  const day = utcDay(now);
  const db = env.DB ? new Db(env.DB) : null;
  let left = await budget(db, day);
  if (Number.isFinite(b?.test_left)) left = Math.max(0, Math.min(left ?? Infinity, Number(b.test_left)));

  const tried = [];
  for (const key of order) {
    const cost = imageCost(key, size);
    if (left != null && cost > left) {
      tried.push({ m: key, ok: false, limit: true, why: `budget ${Math.round(left)} < ${cost}` });
      continue;
    }
    const t0 = Date.now();
    try {
      if (fail.has(key)) throw new Error("test_fail: जानबूझकर फ़ेल");
      const out = await withTimeout(runModel(env, key, prompt, size), IMAGE_TIMEOUT_MS);
      const image = await toBase64(out);
      if (!image) throw new Error("खाली जवाब");
      tried.push({ m: key, ok: true, ms: Date.now() - t0, neurons: cost });
      if (db) {
        later(ctx, () => db.addImageNeurons(day, key, cost));
        later(ctx, () => db.addImage(day, false));
      }
      log(c, size, plan, tried);
      const after = left == null ? null : left - cost;
      return json({
        ok: true,
        image,
        mime: image.startsWith("iVBOR") ? "image/png" : image.startsWith("UklGR") ? "image/webp" : "image/jpeg",
        size,
        ...(plan.mode === "overlay" && plan.text ? { overlay_text: plan.text } : {}),
        ...(plan.mode === "word" ? { text_note: TEXT_NOTE } : {}),
        ...status(after),
      });
    } catch (e) {
      const q = isQuotaError(e) && !String(e?.message).startsWith("test_fail");
      tried.push({ m: key, ok: false, limit: q, ms: Date.now() - t0, why: String(e?.message ?? e).slice(0, 160) });
      if (q && db) await later(ctx, () => db.addImage(day, true));
    }
  }
  log(c, size, plan, tried);
  // सब सीमा/बजट से रुके = साफ़ हिंदी संदेश (कोई बाहरी स्रोत नहीं); वरना असली गड़बड़ी
  if (tried.every((t) => t.limit)) {
    throw new HttpError(429, CODES.IMAGE_LIMIT, IMAGE_LIMIT_MSG, { left_approx: 0 });
  }
  throw new HttpError(502, CODES.ALL_FAILED, "इमेज नहीं बन पाई - थोड़ी देर बाद फिर कोशिश करें");
}

/** डीबग के लिए (Cloudflare logs): कौन सा मॉडल, क्यों छूटा. prompt/ईमेल/key नहीं */
function log(c, size, plan, tried) {
  try {
    console.log(JSON.stringify({ tag: "image", kind: c.kind, forced: c.forced || undefined, size, text: plan.mode, tried }));
  } catch {
    // log न लिखे तो भी इमेज चले
  }
}
