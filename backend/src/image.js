// 20 नवंबर 2026 (मालिक): इमेज बनाना - सिर्फ़ Cloudflare Workers AI का FLUX-1 schnell, सिर्फ़ मालिक का Google अकाउंट.
// कोई दूसरी कंपनी, कोई fallback, कोई key ऐप में नहीं. इमेज यहाँ रखी नहीं जाती - सीधे ऐप को (base64).

import { DAILY_NEURON_BUDGET, IMAGE_LIMIT_MSG_HI, IMAGE_MODELS, IMAGE_PROMPT_MAX } from "./config.js";
import { Db } from "./db.js";
import { isQuotaError } from "./stt.js";
import { CODES, HttpError, json, readJson } from "./util.js";

export const IMAGE_LIMIT_MSG = IMAGE_LIMIT_MSG_HI;
export const IMAGE_OWNER_MSG = "इमेज बनाना सिर्फ़ मालिक के Google अकाउंट से चलता है।";
export const BASE_COST = IMAGE_MODELS.SCHNELL.neurons1024;

/** Cloudflare का दिन: 00:00 UTC पर नया (भारत में सुबह 5:30) */
export function utcDay(now) {
  return new Date(now).toISOString().slice(0, 10);
}

/** रोज़ कितनी इमेज (लगभग, SCHNELL मॉडल के हिसाब से) */
export const IMAGES_PER_DAY = Math.floor(DAILY_NEURON_BUDGET / BASE_COST);

/** आज की लगभग बची इमेज */
export function imagesLeft(u) {
  if (u?.limit_hit) return 0;
  const used = u?.neurons ?? (u?.images ? u.images * BASE_COST : 0);
  return Math.max(0, Math.floor((DAILY_NEURON_BUDGET - used) / BASE_COST));
}

function requireOwner(ident) {
  if (!ident.owner) throw new HttpError(403, CODES.FORBIDDEN, IMAGE_OWNER_MSG);
}

async function usage(db, day) {
  if (!db) return null;
  try {
    return await db.getImageUsage(day);
  } catch {
    return null;
  }
}

function status(u) {
  return { left_approx: u ? imagesLeft(u) : null, per_day_approx: IMAGES_PER_DAY, reset: "00:00 UTC (भारत सुबह 5:30)" };
}

/** GET /image/status - आज की लगभग बची इमेज */
export async function onImageStatus(env, ident, opts) {
  requireOwner(ident);
  const now = opts.now?.() ?? Date.now();
  const db = env.DB ? new Db(env.DB) : null;
  return json({ ok: true, ...status(await usage(db, utcDay(now))) });
}

/** POST /image {prompt, width, height} -> {image: base64, mime, left_approx} */
export async function onImage(req, env, ctx, ident, opts, later) {
  requireOwner(ident);
  if (!env.AI) throw new HttpError(503, CODES.NOT_CONFIGURED, "Workers AI जुड़ा नहीं");

  const b = await readJson(req, 16_000);
  const prompt = String(b?.prompt ?? "").trim();
  if (!prompt) throw new HttpError(400, CODES.BAD_REQUEST, "इमेज का वर्णन (prompt) खाली है");
  if (prompt.length > IMAGE_PROMPT_MAX) throw new HttpError(400, CODES.BAD_REQUEST, `वर्णन बहुत लंबा - ${IMAGE_PROMPT_MAX} अक्षर तक`);

  const w = parseInt(b?.width) || 1024;
  const h = parseInt(b?.height) || 1024;
  const isSmall = w <= 512 && h <= 512;
  const now = opts.now?.() ?? Date.now();
  const day = utcDay(now);
  const db = env.DB ? new Db(env.DB) : null;
  const u = await usage(db, day);
  const usedNeurons = u?.neurons ?? (u?.images ? u.images * BASE_COST : 0);
  const budget = DAILY_NEURON_BUDGET - usedNeurons;

  if (u?.limit_hit || budget <= 0) {
    throw new HttpError(429, CODES.IMAGE_LIMIT, IMAGE_LIMIT_MSG, { left_approx: 0 });
  }

  // A. मॉडल का चुनाव: शब्द-आधारित सरल नियम
  const allModelsList = Object.values(IMAGE_MODELS);
  const p = prompt.toLowerCase();

  const quality = p.includes("photo") || p.includes("फ़ोटो") || p.includes("फोटो") ||
                  p.includes("detail") || p.includes("art") || p.includes("कला") || p.includes("चित्र") || p.includes("quality");
  const draft = p.includes("draft") || p.includes("ड्राफ़्ट") || p.includes("ड्राफ्ट") ||
                p.includes("simple") || p.includes("साधारण") || p.includes("तेज़") || p.includes("जल्दी") || isSmall;

  const explicit = allModelsList.find(m => p.includes(m.name) || p.includes(m.id));

  let chain = [];
  if (explicit) {
    chain = [explicit, ...allModelsList.filter(m => m.id !== explicit.id)];
  } else if (quality) {
    // Quality -> Klein 4b पहले, फिर Schnell, फिर बाकी
    chain = [IMAGE_MODELS.KLEIN_4B, IMAGE_MODELS.SCHNELL, IMAGE_MODELS.SDXL_LIGHTNING, IMAGE_MODELS.SDXL_BASE];
  } else if (draft) {
    // Draft -> Schnell पहले, फिर Klein 4b, फिर बाकी
    chain = [IMAGE_MODELS.SCHNELL, IMAGE_MODELS.KLEIN_4B, IMAGE_MODELS.SDXL_LIGHTNING, IMAGE_MODELS.SDXL_BASE];
  } else {
    // Default -> Schnell पहले, फिर Klein 4b, फिर बाकी
    chain = [IMAGE_MODELS.SCHNELL, IMAGE_MODELS.KLEIN_4B, IMAGE_MODELS.SDXL_LIGHTNING, IMAGE_MODELS.SDXL_BASE];
  }

  let lastErr = null;
  for (const m of chain) {
    const cost = isSmall ? m.neurons512 : m.neurons1024;
    if (cost > budget) continue;

    try {
      const inputObj = { prompt, width: w, height: h };
      if (m.id.includes("flux-1-schnell")) inputObj.num_steps = 4;

      const out = await env.AI.run(m.id, inputObj);
      let b64Str = "";
      if (typeof out?.image === "string") {
        b64Str = out.image;
      } else if (out instanceof ReadableStream || out instanceof ArrayBuffer || out instanceof Uint8Array) {
        // Binary output
        const bytes = out instanceof Uint8Array ? out : new Uint8Array(out instanceof ArrayBuffer ? out : await new Response(out).arrayBuffer());
        let binary = "";
        for (let i = 0; i < bytes.byteLength; i++) binary += String.fromCharCode(bytes[i]);
        b64Str = btoa(binary);
      } else if (out && typeof out === "object") {
        // multipart/json structure or object with image field
        if (out.image) b64Str = out.image;
      }

      if (!b64Str) throw new Error(`Empty image response from model ${m.id}`);

      if (db) later(ctx, () => db.addImageNeurons(day, cost, 1));
      const after = { neurons: usedNeurons + cost, limit_hit: u?.limit_hit ?? 0 };
      return json({
        ok: true,
        image: b64Str,
        mime: b64Str.startsWith("iVBOR") ? "image/png" : "image/jpeg",
        model: m.id,
        ...status(after)
      });
    } catch (e) {
      console.error(`Image gen failed for model ${m.id}:`, e?.message || e);
      lastErr = e;
      if (isQuotaError(e)) {
        if (db) await later(ctx, () => db.setImageLimitHit(day));
        throw new HttpError(429, CODES.IMAGE_LIMIT, IMAGE_LIMIT_MSG, { left_approx: 0 });
      }
      // अगला मॉडल (fallback) स्वतः आज़माओ
    }
  }

  if (isQuotaError(lastErr)) {
    if (db) await later(ctx, () => db.setImageLimitHit(day));
    throw new HttpError(429, CODES.IMAGE_LIMIT, IMAGE_LIMIT_MSG, { left_approx: 0 });
  }
  throw new HttpError(429, CODES.IMAGE_LIMIT, IMAGE_LIMIT_MSG, { left_approx: 0 });
}
