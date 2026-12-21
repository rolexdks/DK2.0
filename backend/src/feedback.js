// 21 दिसंबर 2026 (मालिक): "आवाज़ बातचीत कटे / धीमी हो = DK से ही रिपोर्ट, सीधे मेरे GitHub repo में issue".
// ऐप बातचीत का हिसाब (देरी, कटना, नेटवर्क, सुना हुआ) भेजता है -> यहाँ साफ़ करके (फ़ोन नंबर / ईमेल छुपाकर) GitHub issue.
// GitHub का token सिर्फ़ सर्वर पर (FEEDBACK_GITHUB_TOKEN) - ऐप में कभी नहीं. token नहीं = 503 (साफ़ हिंदी कारण).
import { CODES, HttpError, json, readJson } from "./util.js";

export const REPORT_MAX_BYTES = 64_000;
export const PER_USER_HOUR = 6;      // एक user एक घंटे में इससे ज़्यादा नहीं (गलती से बार-बार दबना / दुरुपयोग)
const MAX_TURNS = 30;
const recent = new Map();             // uid -> [समय] (isolate की याद; DB में नई table नहीं = "मेरा डेटा" वैसा ही)

/** test के लिए: याद साफ़ */
export function resetFeedbackLimits() { recent.clear(); }

/** फ़ोन नंबर, ईमेल, @mention, HTML - issue public हो सकता है */
export function redact(s, max = 400) {
  let t = String(s ?? "").replace(/[\u0000-\u0008\u000b-\u001f]/g, " ");
  t = t.replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, "[ईमेल छुपाया]");
  t = t.replace(/\+?\d[\d\s-]{6,}\d/g, "[नंबर छुपाया]");
  t = t.replace(/@(?=\w)/g, "@\u200b").replace(/</g, "‹").replace(/>/g, "›");
  return t.length > max ? t.slice(0, max) + "…" : t;
}

const cell = (s, max = 160) => redact(s, max).replace(/\|/g, "¦").replace(/\r?\n/g, " ");
const num = (v) => (Number.isFinite(Number(v)) ? Math.round(Number(v)) : null);
const ms = (v) => { const n = num(v); return n == null || n < 0 ? "-" : n >= 1000 ? (n / 1000).toFixed(1) + "s" : n + "ms"; };
const list = (v, n = 20) => (Array.isArray(v) ? v.slice(0, n) : []);

async function shortId(uid) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(String(uid)));
  return [...new Uint8Array(d)].slice(0, 4).map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** ऐप की रिपोर्ट -> issue का title + body (markdown). शुद्ध फ़ंक्शन (test में सीधे) */
export function buildIssue(r, who = {}) {
  const s = r && typeof r === "object" ? r : {};
  const auto = list(s.problems, 15).map((p) => ({ title: cell(p?.title, 120), cause: cell(p?.cause, 200), level: cell(p?.level, 10) }));
  const picked = list(s.userIssues, 10).map((x) => cell(x, 80)).filter(Boolean);
  const note = redact(s.note, 1500).trim();
  const top = picked[0] || auto[0]?.title || "बातचीत की राय";
  const title = `आवाज़ रिपोर्ट: ${top} • v${cell(s.appVersion || "?", 20)}`.slice(0, 140);
  const L = [];
  L.push("> DK ऐप से अपने-आप बनी रिपोर्ट (आवाज़ बातचीत). कोडिंग एजेंट: नीचे का हिसाब देखकर जड़ ढूँढें; दिक्कत न हो तो issue बंद करें.", "");
  L.push("### यूज़र ने क्या बताया");
  L.push(picked.length ? picked.map((x) => "- " + x).join("\n") : "- (कुछ नहीं चुना)");
  if (note) L.push("", "यूज़र की बात: " + note.replace(/\r?\n/g, " "));
  L.push("", "### ऐप ने क्या पकड़ा");
  L.push(auto.length ? auto.map((p) => `- **${p.title}**${p.level ? ` (${p.level})` : ""} — कारण: ${p.cause || "-"}`).join("\n") : "- कोई दिक्कत नहीं पकड़ी गई");
  const n = s.net || {};
  L.push("", "### बातचीत का सार", "| चीज़ | मान |", "|---|---|");
  const rows = [
    ["कितनी देर", ms(s.durationMs)], ["बारियाँ (turns)", num(s.turnCount) ?? list(s.turns, 999).length],
    ["औसत देरी (बोलना ख़त्म → पहली आवाज़)", ms(s.avgLatencyMs)], ["सबसे ज़्यादा देरी", ms(s.maxLatencyMs)],
    ["कैसे ख़त्म हुई", cell(s.endReason, 200)], ["बातचीत का तरीका", cell(s.engine, 80)], ["मॉडल", cell(s.model, 80)],
    ["कनेक्शन टूटे", num(s.drops) ?? 0], ["नेटवर्क", cell([n.type, n.level, n.downKbps >= 0 ? n.downKbps + " kbps" : "", n.online === false ? "इंटरनेट नहीं" : ""].filter(Boolean).join(" • "), 120) || "-"],
    ["फ़ोन", cell(s.device, 80)], ["Android", cell(s.android, 20)], ["user", who.id ? `${who.id}${who.owner ? " (मालिक)" : ""}` : "-"],
  ];
  for (const [k, v] of rows) L.push(`| ${k} | ${v === "" || v == null ? "-" : v} |`);
  const turns = list(s.turns, MAX_TURNS);
  if (turns.length) {
    const withText = s.includeText === true;
    L.push("", "### हर बारी", withText ? "| # | देरी | देरी के हिस्से | DK ने क्या सुना | DK का जवाब |" : "| # | देरी | देरी के हिस्से | सुना? | जवाब? |",
      withText ? "|---|---|---|---|---|" : "|---|---|---|---|---|");
    turns.forEach((t, i) => {
      const heard = withText ? cell(t?.heard, 160) || "(खाली)" : t?.heard ? "हाँ" : "नहीं";
      const reply = withText ? cell(t?.reply, 160) || "(खाली)" : t?.reply ? "हाँ" : "नहीं";
      L.push(`| ${i + 1} | ${ms(t?.latencyMs)} | ${cell(t?.breakdown, 200) || "-"} | ${heard} | ${reply} |`);
    });
    if (!withText) L.push("", "(यूज़र ने बोली हुई बातें नहीं भेजीं - सिर्फ़ हाँ/नहीं)");
  }
  const ev = list(s.events, 40).map((e) => cell(e, 200)).filter(Boolean);
  if (ev.length) L.push("", "### घटनाएँ (समय के साथ)", ev.map((e) => "- " + e).join("\n"));
  const c = s.counters && typeof s.counters === "object" ? Object.entries(s.counters).slice(0, 60) : [];
  if (c.length || s.stats) {
    L.push("", "<details><summary>अंदर की गिनतियाँ (Live)</summary>", "");
    if (c.length) L.push("| गिनती | मान |", "|---|---|", ...c.map(([k, v]) => `| ${cell(k, 40)} | ${cell(v, 60)} |`));
    if (s.stats) L.push("", "```", redact(s.stats, 3000).replace(/```/g, "'''"), "```");
    L.push("", "</details>");
  }
  return { title, body: L.join("\n").slice(0, 60_000), labels: ["voice-report", auto.length || picked.length ? "voice-problem" : "voice-ok"] };
}

function allow(uid, now) {
  const hour = now - 3_600_000;
  const xs = (recent.get(uid) || []).filter((t) => t > hour);
  if (xs.length >= PER_USER_HOUR) { recent.set(uid, xs); return false; }
  xs.push(now); recent.set(uid, xs);
  if (recent.size > 5000) recent.delete(recent.keys().next().value);
  return true;
}

async function postIssue(env, issue) {
  const repo = String(env.FEEDBACK_REPO || "rolexdks/DK2.0");
  const go = (body) => fetch(`https://api.github.com/repos/${repo}/issues`, {
    method: "POST",
    headers: {
      authorization: "Bearer " + env.FEEDBACK_GITHUB_TOKEN,
      accept: "application/vnd.github+json",
      "content-type": "application/json",
      "user-agent": "dk-backend-feedback",
      "x-github-api-version": "2022-11-28",
    },
    body: JSON.stringify(body),
  });
  let r = await go(issue);
  // label लगाने की इजाज़त न हो (422/403) = बिना label वही issue (रिपोर्ट न खोए)
  if (r.status === 422 || r.status === 403) r = await go({ title: issue.title, body: issue.body });
  return r;
}

export async function onVoiceReport(req, env, ident, opts = {}) {
  if (!env.FEEDBACK_GITHUB_TOKEN) throw new HttpError(503, CODES.NOT_CONFIGURED, "रिपोर्ट भेजना अभी सर्वर पर चालू नहीं (GitHub token नहीं लगा)");
  const b = await readJson(req, REPORT_MAX_BYTES);
  if (!b || typeof b !== "object" || Array.isArray(b)) throw new HttpError(400, CODES.BAD_REQUEST, "रिपोर्ट सही नहीं");
  const now = typeof opts.now === "function" ? opts.now() : Date.now();
  if (!allow(ident.uid, now)) throw new HttpError(429, CODES.BAD_REQUEST, "बहुत सारी रिपोर्ट - थोड़ी देर बाद भेजें");
  const issue = buildIssue(b, { id: await shortId(ident.uid), owner: ident.owner === true });
  let r;
  try { r = await postIssue(env, issue); } catch { throw new HttpError(502, CODES.ALL_FAILED, "GitHub तक नहीं पहुँच पाया - फिर से भेजें"); }
  if (!r.ok) {
    const st = r.status;
    const why = st === 401 ? "GitHub token गलत / पुराना" : st === 404 ? "GitHub repo नहीं मिला या token को इजाज़त नहीं" : "GitHub ने मना किया (" + st + ")";
    throw new HttpError(502, CODES.ALL_FAILED, "रिपोर्ट नहीं बनी: " + why);
  }
  const g = await r.json().catch(() => ({}));
  return json({ ok: true, number: g.number ?? null, url: g.html_url ?? null });
}
