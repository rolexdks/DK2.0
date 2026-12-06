// 6 दिसंबर 2026 (मालिक): कोडिंग एजेंट की वेब-खोज - POST /agent-search. सिर्फ़ और सिर्फ़ मालिक (OWNER_EMAIL).
//
// ओनर-लॉक: Authorization: Bearer <Firebase ID token> -> Google की public keys से दस्तख़त, exp, iat, aud, iss (auth.js
// verifyIdToken) -> email_verified === true -> token वाला ईमेल === OWNER_EMAIL. ईमेल कभी body से नहीं.
// कुछ भी गलत (token नहीं / गलत / मियाद ख़त्म / कोई और ईमेल / OWNER_EMAIL सेट नहीं) = एक ही 403, एक ही संदेश - कोई जानकारी बाहर नहीं.
//
// बँटवारा (mode): code/docs = Exa पहले, news/answer = Tavily पहले, Linkup तीसरा विकल्प. fetch = पेज का पूरा पाठ (छोटा करके).
// कोई कंपनी फ़ेल (सीमा / timeout / गलती / खाली) = अपने-आप अगली. नतीजा एक ही रूप: [{title, url, snippet, content}].
// हर कंपनी की रोज़ की गिनती D1 में (agent_search_daily); सीमा config/var में. हर अनुरोध का लॉग (agent_search_log) - ईमेल/key कभी नहीं.

import { AGENT_SEARCH } from "./config.js";
import { verifyIdToken } from "./auth.js";
import { CODES, HttpError, istDay, json, readJson, safeEqual } from "./util.js";

export const FORBIDDEN_MSG = "मना है";
export const LIMIT_MSG = "आज की सर्च सीमा पूरी";

const forbidden = () => new HttpError(403, CODES.FORBIDDEN, FORBIDDEN_MSG);
const clip = (s, n) => String(s ?? "").replace(/\s+/g, " ").trim().slice(0, n);
const okUrl = (u) => /^https?:\/\/[^\s]+$/i.test(String(u || ""));

/** मालिक का ईमेल: Worker secret OWNER_EMAIL. न हो तो ALLOWED_EMAILS - पर सिर्फ़ तब जब उसमें ठीक एक ही ईमेल हो (वरना कोई नहीं) */
export function ownerEmail(env) {
  const own = String(env.OWNER_EMAIL || "").trim().toLowerCase();
  if (own) return own;
  const list = String(env.ALLOWED_EMAILS || "").split(",").map((s) => s.trim().toLowerCase()).filter(Boolean);
  return list.length === 1 ? list[0] : "";
}

/** ओनर-लॉक. कोई भी चूक = वही 403 (अंदर की वजह बाहर नहीं) */
export async function requireOwner(req, env, authOpts = {}) {
  const owner = ownerEmail(env);
  const m = /^Bearer\s+(\S+)$/i.exec(req.headers.get("authorization") || "");
  if (!owner || !m) throw forbidden();
  let claims;
  try {
    claims = await verifyIdToken(m[1], env.FIREBASE_PROJECT_ID, authOpts);
  } catch {
    throw forbidden();
  }
  if (claims?.email_verified !== true) throw forbidden();
  const email = String(claims.email || "").trim().toLowerCase();
  if (!email || !safeEqual(email, owner)) throw forbidden();
  return { uid: claims.sub };
}

// ---------------------------------------------------------------- कंपनियाँ

async function post(url, headers, body, signal) {
  const r = await fetch(url, { method: "POST", headers: { "content-type": "application/json", ...headers }, body: JSON.stringify(body), signal });
  if (!r.ok) {
    const e = new Error(r.status === 429 || r.status === 432 || r.status === 402 ? "limit" : `http ${r.status}`);
    e.status = r.status;
    throw e;
  }
  return r.json();
}

/** एक ही रूप + छोटा पाठ (एजेंट का context न भरे) */
export function shape(list, n, contentChars = AGENT_SEARCH.contentChars) {
  const seen = new Set();
  const out = [];
  for (const r of list ?? []) {
    const url = String(r?.url || "").trim();
    if (!okUrl(url) || seen.has(url)) continue;
    seen.add(url);
    const content = clip(r.content, contentChars);
    out.push({ title: clip(r.title || url, 160), url, snippet: clip(r.snippet || content, AGENT_SEARCH.snippetChars), content });
    if (out.length >= n) break;
  }
  return out;
}

const textOf = (r) => r.text || (Array.isArray(r.highlights) ? r.highlights.join(" … ") : "") || r.summary || "";

export const AGENT_APIS = {
  exa: {
    secret: "EXA_API_KEY",
    async run(key, q, signal) {
      const h = { "x-api-key": key };
      const text = { maxCharacters: q.mode === "fetch" ? AGENT_SEARCH.fetchChars : AGENT_SEARCH.contentChars };
      if (q.mode === "fetch") {
        const j = await post("https://api.exa.ai/contents", h, { urls: [q.url], text }, signal);
        return { results: (j.results ?? []).map((r) => ({ title: r.title, url: r.url || r.id || q.url, content: r.text })) };
      }
      if (q.url) {
        // मिलते-जुलते पेज (code/docs के साथ url दिया हो)
        const j = await post("https://api.exa.ai/findSimilar", h, { url: q.url, numResults: q.n, contents: { text } }, signal);
        return { results: (j.results ?? []).map((r) => ({ title: r.title, url: r.url, content: textOf(r) })) };
      }
      const body = { query: q.query, numResults: q.n, type: "auto", contents: { text } };
      if (q.mode === "news") body.category = "news";
      const j = await post("https://api.exa.ai/search", h, body, signal);
      return { results: (j.results ?? []).map((r) => ({ title: r.title, url: r.url, content: textOf(r) })) };
    },
  },
  tavily: {
    secret: "TAVILY_API_KEY",
    async run(key, q, signal) {
      const h = { authorization: "Bearer " + key };
      if (q.mode === "fetch") {
        const j = await post("https://api.tavily.com/extract", h, { urls: [q.url] }, signal);
        return { results: (j.results ?? []).map((r) => ({ title: r.url, url: r.url, content: clip(r.raw_content, AGENT_SEARCH.fetchChars) })) };
      }
      const body = { query: q.query, max_results: q.n, search_depth: "basic", include_answer: q.mode === "answer" || q.mode === "news" };
      if (q.mode === "news") Object.assign(body, { topic: "news", days: 7 });
      const j = await post("https://api.tavily.com/search", h, body, signal);
      return { answer: clip(j.answer, AGENT_SEARCH.answerChars), results: (j.results ?? []).map((r) => ({ title: r.title, url: r.url, snippet: r.content, content: r.content })) };
    },
  },
  linkup: {
    secret: "LINKUP_API_KEY",
    async run(key, q, signal) {
      const h = { authorization: "Bearer " + key };
      if (q.mode === "fetch") {
        const j = await post("https://api.linkup.so/v1/fetch", h, { url: q.url }, signal);
        return { results: [{ title: q.url, url: q.url, content: clip(j.markdown ?? j.content, AGENT_SEARCH.fetchChars) }] };
      }
      if (q.mode === "answer") {
        const j = await post("https://api.linkup.so/v1/search", h, { q: q.query, depth: "standard", outputType: "sourcedAnswer" }, signal);
        return { answer: clip(j.answer, AGENT_SEARCH.answerChars), results: (j.sources ?? []).map((r) => ({ title: r.name || r.title, url: r.url, content: r.snippet || r.content })) };
      }
      const j = await post("https://api.linkup.so/v1/search", h, { q: q.query, depth: "standard", outputType: "searchResults", maxResults: q.n }, signal);
      return { results: (j.results ?? []).map((r) => ({ title: r.name || r.title, url: r.url, content: r.content })) };
    },
  },
};

// ---------------------------------------------------------------- सीमा + लॉग (D1)

/** हर कंपनी की रोज़ की सीमा: var AGENT_SEARCH_LIMIT_<API> → AGENT_SEARCH_LIMIT → config (100) */
export function dailyLimit(env, api) {
  for (const v of [env["AGENT_SEARCH_LIMIT_" + api.toUpperCase()], env.AGENT_SEARCH_LIMIT]) {
    const n = Number(v);
    if (v !== undefined && v !== "" && Number.isFinite(n) && n >= 0) return Math.floor(n);
  }
  return AGENT_SEARCH.dailyLimit;
}

/** एक खोज की जगह पक्की करो (एक ही SQL में: सीमा से कम हो तभी +1). true = चलाओ */
export async function reserve(env, day, api, limit) {
  await env.DB.prepare("INSERT OR IGNORE INTO agent_search_daily (day, api, count) VALUES (?, ?, 0)").bind(day, api).run();
  const r = await env.DB.prepare("UPDATE agent_search_daily SET count = count + 1 WHERE day = ? AND api = ? AND count < ?").bind(day, api, limit).run();
  return (r?.meta?.changes ?? 0) === 1;
}

async function writeLog(env, row) {
  // ईमेल, uid, key, query - कुछ नहीं. बस समय, API, mode, सफल/नहीं
  try {
    await env.DB.prepare("INSERT INTO agent_search_log (at, day, api, mode, ok, ms, error) VALUES (?, ?, ?, ?, ?, ?, ?)")
      .bind(row.at, row.day, row.api, row.mode, row.ok ? 1 : 0, row.ms, row.error ?? null).run();
  } catch {
    /* लॉग न लिखा जाए तो भी खोज न रुके */
  }
  try {
    console.log(JSON.stringify({ ev: "agent_search", ...row }));
  } catch {
    /* कुछ नहीं */
  }
}

// ---------------------------------------------------------------- अनुरोध

export function cleanQuery(b) {
  const mode = AGENT_SEARCH.modes.includes(b?.mode) ? b.mode : b?.mode == null || b?.mode === "" ? "code" : null;
  if (!mode) throw new HttpError(400, CODES.BAD_REQUEST, "mode गलत - code, docs, news, answer या fetch");
  const query = clip(b?.query, AGENT_SEARCH.queryChars);
  const url = typeof b?.url === "string" && okUrl(b.url.trim()) ? b.url.trim().slice(0, 2000) : "";
  if (mode === "fetch" && !url) throw new HttpError(400, CODES.BAD_REQUEST, "fetch के लिए url ज़रूरी");
  if (mode !== "fetch" && !query && !(url && (mode === "code" || mode === "docs"))) throw new HttpError(400, CODES.BAD_REQUEST, "query ज़रूरी");
  const n = Math.min(Math.max(Math.floor(Number(b?.n) || AGENT_SEARCH.defaultResults), 1), AGENT_SEARCH.maxResults);
  return { mode, query, url: mode === "fetch" || mode === "code" || mode === "docs" ? url : "", n: mode === "fetch" ? 1 : n };
}

/** कमज़ोर नतीजा = अगली कंपनी भी आज़माओ (पर यह बचा रहे) */
function weak(mode, r) {
  if (mode === "fetch") return !r.results.some((x) => x.content.length >= 80);
  if (mode === "answer") return !r.answer && r.results.length < AGENT_SEARCH.minGood;
  return r.results.length < AGENT_SEARCH.minGood;
}

/**
 * @param opts.now समय (test), opts.fail = ["exa", ...] जानबूझकर फ़ेल (सिर्फ़ fallback की जाँच के लिए; मालिक ही बुला सकता है)
 */
export async function agentSearch(env, body, opts = {}) {
  const q = cleanQuery(body);
  const now = opts.now ?? Date.now();
  const day = istDay(now);
  const fail = new Set(Array.isArray(opts.fail) ? opts.fail.map(String) : []);
  const chain = AGENT_SEARCH.chains[q.mode].filter((id) => env[AGENT_APIS[id].secret]);
  if (!chain.length) throw new HttpError(503, CODES.NOT_CONFIGURED, "बैकएंड में कोई खोज key नहीं डली");
  const tried = [];
  let best = null;
  let limited = 0;
  for (const api of chain) {
    let ok = false;
    try {
      ok = await reserve(env, day, api, dailyLimit(env, api));
    } catch {
      tried.push({ api, ok: false, error: "db" });
      continue;
    }
    if (!ok) {
      limited++;
      tried.push({ api, ok: false, error: "daily_limit" });
      continue;
    }
    const t0 = Date.now();
    const ac = new AbortController();
    const timer = setTimeout(() => ac.abort(), opts.timeoutMs ?? AGENT_SEARCH.timeoutMs);
    let error = null;
    try {
      if (fail.has(api)) throw new Error("forced");
      const raw = await AGENT_APIS[api].run(env[AGENT_APIS[api].secret], q, ac.signal);
      const r = { answer: clip(raw.answer, AGENT_SEARCH.answerChars), results: shape(raw.results, q.n, q.mode === "fetch" ? AGENT_SEARCH.fetchChars : AGENT_SEARCH.contentChars) };
      if (!r.results.length && !r.answer) error = "empty";
      else if (weak(q.mode, r)) {
        error = "weak";
        if (!best || r.results.length > best.results.length) best = { api, ...r };
      } else {
        best = { api, ...r };
      }
    } catch (e) {
      error = e?.name === "AbortError" ? "timeout" : String(e?.message || "network").slice(0, 30);
    } finally {
      clearTimeout(timer);
    }
    const okNow = error === null;
    tried.push({ api, ok: okNow, ...(error ? { error } : {}) });
    await writeLog(env, { at: now, day, api, mode: q.mode, ok: okNow || error === "weak", ms: Date.now() - t0, error });
    if (okNow) break;
  }
  if (best) return { ok: true, mode: q.mode, api: best.api, ...(best.answer ? { answer: best.answer } : {}), results: best.results, tried };
  if (limited && tried.every((t) => t.error === "daily_limit")) {
    throw new HttpError(429, "SEARCH_LIMIT", LIMIT_MSG, { tried });
  }
  throw new HttpError(503, CODES.ALL_FAILED, "अभी खोज नहीं हो पाई", { tried });
}

/** POST /agent-search - पहले ओनर-लॉक, फिर खोज */
export async function onAgentSearch(req, env, opts = {}) {
  await requireOwner(req, env, opts.auth);
  if (req.method !== "POST") throw new HttpError(404, CODES.NOT_FOUND, "रास्ता नहीं मिला");
  const b = await readJson(req, 8_000);
  return json(await agentSearch(env, b, { now: opts.now?.(), fail: b?.test_fail, timeoutMs: opts.agentSearchTimeoutMs }));
}
