// 7 दिसंबर 2026 (मालिक): Coarena API (coarena.ai) - OpenAI जैसी gateway, एक कुंजी से कई मॉडल.
// कुंजी सिर्फ़ Worker secret COARENA_API_KEY में - कभी जवाब, लॉग या ऐप में नहीं.
// मालिक: "सिर्फ़ free tier वाले मॉडल, और वे बदलें (हटें / नए आएँ) तो अपने-आप बदलते रहें" =
//  1. असली सूची GET /models (कुंजी नहीं) - 1 घंटा याद
//  2. free tier की कुंजी (GET /key -> is_free_tier) पर एक पैसे वाला मॉडल 1 token के लिए पूछो: जवाब 402 में मुफ़्त वालों
//     के नाम = मुफ़्त सूची (पैसा नहीं कटता - free tier पर पैसे वाला चलता ही नहीं). 6 घंटे याद.
//  3. चलते-चलते कोई मॉडल 402 दे = तुरंत मुफ़्त सूची से बाहर (और उसी जवाब से नई सूची).

import { COARENA } from "./config.js";

const memo = new WeakMap();
const noDb = {};

function state(env) {
  const k = env?.DB ?? noDb;
  let s = memo.get(k);
  if (!s) {
    s = { models: null, modelsAt: 0, free: null, freeAt: 0, dropped: new Set() };
    memo.set(k, s);
  }
  return s;
}

export function resetCoarena(env) {
  memo.delete(env?.DB ?? noDb);
}

export function coarenaKey(env) {
  const k = env?.[COARENA.secret];
  return typeof k === "string" && k.trim() ? k.trim() : "";
}

/** मॉडल बंद/हटाया गया? (lifecycle में retired / removed / sunset) */
function retired(m) {
  const l = m?.lifecycle;
  if (!l) return false;
  return /retired|removed|sunset|disabled/i.test(typeof l === "string" ? l : JSON.stringify(l));
}

/** एक token का अंदाज़ा भाव (छाँटने के लिए) - कीमत नहीं = 0 */
function price(m) {
  const p = m?.list_pricing ?? m?.pricing ?? {};
  return (Number(p.prompt) || 0) + (Number(p.completion) || 0);
}

/** असली सूची: [{id, price}] (बंद वाले नहीं). न मिले = पुरानी याद या null */
export async function coarenaModels(env, now = Date.now()) {
  const s = state(env);
  if (s.models && now - s.modelsAt < COARENA.modelsCacheMs) return s.models;
  try {
    const r = await fetch(COARENA.base + "/models", { headers: { accept: "application/json" } });
    if (!r.ok) {
      await r.body?.cancel();
      return s.models;
    }
    const j = await r.json();
    const list = (Array.isArray(j?.data) ? j.data : [])
      .filter((m) => m && typeof m.id === "string" && m.id && !retired(m))
      .map((m) => ({ id: m.id, price: price(m) }));
    if (!list.length) return s.models;
    s.models = list;
    s.modelsAt = now;
    return list;
  } catch {
    return s.models;
  }
}

/** 402 वाले पाठ में जो असली सूची के नाम हैं (सबसे लंबा नाम पहले मिलाओ - "gpt-6" बनाम "gpt-6-luna") */
export function namesIn(text, ids) {
  const t = String(text ?? "");
  if (!t) return [];
  const found = [];
  const sorted = [...ids].sort((a, b) => b.length - a.length);
  let rest = t;
  for (const id of sorted) {
    const re = new RegExp("(^|[^A-Za-z0-9._-])" + id.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "(?![A-Za-z0-9_-]|\\.[A-Za-z0-9])");
    if (re.test(rest)) {
      found.push(id);
      rest = rest.replace(re, "$1");
    }
  }
  return ids.filter((id) => found.includes(id));
}

async function freeTier(env, key) {
  try {
    const r = await fetch(COARENA.base + "/key", { headers: { authorization: "Bearer " + key } });
    if (!r.ok) {
      await r.body?.cancel();
      return null;
    }
    const j = await r.json();
    const v = j?.data?.is_free_tier;
    return typeof v === "boolean" ? v : null;
  } catch {
    return null;
  }
}

/** पैसे वाला मॉडल 1 token के लिए: 402 = पाठ (मुफ़्त वालों के नाम), 200 = यह मॉडल भी मुफ़्त ("ok"), बाकी = null */
async function probe(key, model) {
  const ac = new AbortController();
  const t = setTimeout(() => ac.abort(), COARENA.probeTimeoutMs);
  try {
    const r = await fetch(COARENA.base + "/chat/completions", {
      method: "POST",
      headers: { "content-type": "application/json", authorization: "Bearer " + key },
      body: JSON.stringify({ model, messages: [{ role: "user", content: "hi" }], max_tokens: 1, stream: false }),
      signal: ac.signal,
    });
    if (r.status === 402) return { text: await r.text() };
    await r.body?.cancel();
    return r.ok ? { ok: true } : null;
  } catch {
    return null;
  } finally {
    clearTimeout(t);
  }
}

function order(ids, models) {
  const p = new Map(models.map((m) => [m.id, m.price]));
  return [...ids].sort((a, b) => (p.get(b) ?? 0) - (p.get(a) ?? 0));
}

/**
 * मुफ़्त सूची (सबसे बड़ा पहले). कुंजी नहीं / सूची नहीं = []. जाँच न हो पाए = पुरानी याद, नहीं तो defaults (असली सूची में हों तो).
 * पैसे वाली (paid) कुंजी पर जाँच नहीं (उसमें पैसा कटता) - तब पुरानी याद / defaults.
 */
export async function coarenaFree(env, now = Date.now()) {
  const s = state(env);
  const key = coarenaKey(env);
  if (!key) return [];
  if (s.free && now - s.freeAt < COARENA.freeCacheMs) return s.free.filter((m) => !s.dropped.has(m));
  const models = await coarenaModels(env, now);
  if (!models?.length) return (s.free ?? []).filter((m) => !s.dropped.has(m));
  const ids = models.map((m) => m.id);
  const fallback = () => {
    const base = (s.free ?? COARENA.defaults).filter((m) => ids.includes(m) && !s.dropped.has(m));
    return base.length ? base : COARENA.defaults.filter((m) => ids.includes(m));
  };
  let free = null;
  if ((await freeTier(env, key)) === true) {
    // सबसे महँगा (जो पक्का मुफ़्त नहीं) पूछो - free tier पर 402 आएगा, पैसा नहीं कटता
    const known = new Set(s.free ?? COARENA.defaults);
    const ask = order(ids, models).find((m) => !known.has(m)) ?? order(ids, models)[0];
    const r = await probe(key, ask);
    if (r?.text != null) {
      const got = namesIn(r.text, ids).filter((m) => m !== ask);
      if (got.length) free = got;
    } else if (r?.ok) {
      free = [...new Set([...fallback(), ask])];
    }
  }
  const out = order(free ?? fallback(), models);
  s.free = out;
  s.freeAt = now;
  s.dropped = new Set();
  return out;
}

/** काम के हिसाब से क्रम: भारी काम = बड़ा पहले, बातचीत = हल्का (तेज़) पहले */
export function coarenaPick(free, task) {
  return COARENA.heavyTasks.includes(String(task ?? "chat")) ? [...free] : [...free].reverse();
}

/** चलते-चलते 402: यह मॉडल अब मुफ़्त नहीं - बाहर. पाठ में नई मुफ़्त सूची हो तो वही */
export function coarenaPaymentRequired(env, model, text) {
  const s = state(env);
  s.dropped.add(model);
  const ids = (s.models ?? []).map((m) => m.id);
  const got = namesIn(text, ids).filter((m) => m !== model);
  if (got.length) {
    s.free = order(got, s.models ?? []);
    s.dropped = new Set([model]);
  }
}

export function coarenaRequest(env, { model, system, messages, signal, extra = {} }) {
  const msgs = system ? [{ role: "system", content: system }, ...messages] : messages;
  return fetch(COARENA.base + "/chat/completions", {
    method: "POST",
    headers: { "content-type": "application/json", authorization: "Bearer " + coarenaKey(env), "x-title": "DK Assistant" },
    body: JSON.stringify({ model, messages: msgs, stream: true, ...extra }),
    signal,
  });
}
