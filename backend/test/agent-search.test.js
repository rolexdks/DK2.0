// 6 दिसंबर 2026 (मालिक): /agent-search - सिर्फ़ मालिक, mode से सही API, fallback, रोज़ की सीमा, लॉग (ईमेल/key नहीं).
import { readFileSync } from "node:fs";
import assert from "node:assert/strict";
import { afterEach, describe, it } from "node:test";
import { FORBIDDEN_MSG, LIMIT_MSG, cleanQuery, ownerEmail, shape } from "../src/agentsearch.js";
import { AGENT_SEARCH } from "../src/config.js";
import { handle, cleanup } from "../src/index.js";
import { errorResponse, istDay } from "../src/util.js";
import { KEYS, OWNER, ctx, env, mockFetch, req, token } from "./helpers.js";

const KEYED = { EXA_API_KEY: "exa-secret-1", TAVILY_API_KEY: "tvly-secret-2", LINKUP_API_KEY: "lk-secret-3", OWNER_EMAIL: "owner@example.com" };
const call = async (e, r) => {
  try {
    return await handle(r, e, ctx(), { auth: { keys: KEYS } });
  } catch (err) {
    return errorResponse(err);
  }
};
const rows = (e, sql) => {
  const st = e.DB.db.prepare(sql);
  const out = [];
  while (st.step()) out.push(st.getAsObject());
  st.free();
  return out;
};
const many = (n, host) => Array.from({ length: n }, (_, i) => ({ title: "T" + i, url: `https://${host}/p${i}`, text: "x".repeat(5000), content: "c".repeat(5000) }));

/** नकली कंपनियाँ: हर एक का बुलावा गिनो; down = इनका 500 */
function apis({ down = [], empty = [] } = {}) {
  return mockFetch(async (url) => {
    const api = url.includes("exa.ai") ? "exa" : url.includes("tavily") ? "tavily" : url.includes("linkup") ? "linkup" : "other";
    if (down.includes(api)) return new Response("boom", { status: api === "tavily" ? 429 : 500 });
    if (empty.includes(api)) return Response.json({ results: [] });
    if (api === "exa") return Response.json({ results: many(10, "exa.dev") });
    if (api === "tavily") {
      if (url.endsWith("/extract")) return Response.json({ results: [{ url: "https://page.dev/a", raw_content: "पेज ".repeat(3000) }] });
      return Response.json({ answer: "सीधा जवाब", results: many(10, "tavily.dev").map((r) => ({ ...r, text: undefined })) });
    }
    if (api === "linkup") return Response.json({ results: many(3, "linkup.dev").map((r) => ({ name: r.title, url: r.url, content: r.content })), answer: "lk", sources: [] });
    return new Response("nope", { status: 404 });
  });
}

const ownerTok = () => token({ ...OWNER, email: "Owner@Example.com" });
const search = async (e, body, tok) => call(e, req("/agent-search", { method: "POST", tok: tok === undefined ? await ownerTok() : tok, body }));

let m;
afterEach(() => m?.restore());

describe("/agent-search ओनर-लॉक", () => {
  it("बिना token = 403, कोई कंपनी नहीं बुलाई", async () => {
    m = apis();
    const r = await search(env(KEYED), { query: "x" }, null);
    assert.equal(r.status, 403);
    const b = await r.json();
    assert.equal(b.error, FORBIDDEN_MSG);
    assert.equal(m.calls.length, 0);
  });

  it("दूसरा ईमेल (Google, verified) = 403", async () => {
    m = apis();
    const t = await token({ ...OWNER, sub: "uid-x", email: "someone@else.com" });
    const r = await search(env(KEYED), { query: "x" }, t);
    assert.equal(r.status, 403);
    assert.equal(m.calls.length, 0);
  });

  it("मालिक का ईमेल पर email_verified नहीं = 403", async () => {
    m = apis();
    const t = await token({ ...OWNER, email_verified: false });
    assert.equal((await search(env(KEYED), { query: "x" }, t)).status, 403);
  });

  it("गलत दस्तख़त / मियाद ख़त्म / दूसरा project / कचरा token = 403 (401 नहीं)", async () => {
    m = apis();
    const now = Math.floor(Date.now() / 1000);
    for (const t of [
      await token(OWNER, { wrongKey: true }),
      await token({ ...OWNER, exp: now - 5 }),
      await token({ ...OWNER, aud: "other-project" }),
      "abc.def.ghi",
    ]) {
      const r = await search(env(KEYED), { query: "x" }, t);
      assert.equal(r.status, 403);
      assert.equal((await r.json()).error, FORBIDDEN_MSG);
    }
    assert.equal(m.calls.length, 0);
  });

  it("ईमेल body से कभी नहीं लिया जाता", async () => {
    m = apis();
    const t = await token({ ...OWNER, sub: "uid-x", email: "someone@else.com" });
    const r = await search(env(KEYED), { query: "x", email: "owner@example.com", owner_email: "owner@example.com" }, t);
    assert.equal(r.status, 403);
  });

  it("गुमनाम (anonymous) / Basic / Premium वाला = 403", async () => {
    m = apis();
    const t = await token({ sub: "uid-guest" });
    assert.equal((await search(env(KEYED), { query: "x" }, t)).status, 403);
  });

  it("OWNER_EMAIL नहीं + ALLOWED_EMAILS में एक ईमेल = वही मालिक; कई ईमेल = कोई नहीं", () => {
    assert.equal(ownerEmail({ ALLOWED_EMAILS: " Boss@X.com " }), "boss@x.com");
    assert.equal(ownerEmail({ ALLOWED_EMAILS: "a@x.com,b@x.com" }), "");
    assert.equal(ownerEmail({ OWNER_EMAIL: "B@x.com", ALLOWED_EMAILS: "a@x.com,b@x.com" }), "b@x.com");
    assert.equal(ownerEmail({}), "");
  });

  it("OWNER_EMAIL किसी और का = मालिक का token भी 403", async () => {
    m = apis();
    assert.equal((await search(env({ ...KEYED, OWNER_EMAIL: "real@boss.com" }), { query: "x" })).status, 403);
  });
});

describe("/agent-search खोज", () => {
  it("mode नहीं = code = Exa, 8 से ज़्यादा नहीं, content छोटा, एक ही रूप", async () => {
    m = apis();
    const r = await search(env(KEYED), { query: "kotlin coroutine timeout", n: 50 });
    assert.equal(r.status, 200);
    const b = await r.json();
    assert.equal(b.mode, "code");
    assert.equal(b.api, "exa");
    assert.ok(b.results.length <= AGENT_SEARCH.maxResults);
    for (const x of b.results) {
      assert.deepEqual(Object.keys(x).sort(), ["content", "snippet", "title", "url"]);
      assert.ok(x.content.length <= AGENT_SEARCH.contentChars);
      assert.ok(x.snippet.length <= AGENT_SEARCH.snippetChars);
    }
    assert.equal(m.calls.length, 1);
    assert.match(m.calls[0].url, /api\.exa\.ai\/search/);
  });

  it("docs = Exa, news = Tavily (topic news), answer = Tavily (सीधा जवाब), fetch = Exa contents", async () => {
    m = apis();
    const e = env(KEYED);
    assert.equal((await (await search(e, { query: "okhttp docs", mode: "docs" })).json()).api, "exa");
    const news = await (await search(e, { query: "android 17 release", mode: "news" })).json();
    assert.equal(news.api, "tavily");
    assert.equal(JSON.parse(m.calls.at(-1).init.body).topic, "news");
    const ans = await (await search(e, { query: "latest okhttp version", mode: "answer" })).json();
    assert.equal(ans.api, "tavily");
    assert.equal(ans.answer, "सीधा जवाब");
    const f = await (await search(e, { mode: "fetch", url: "https://exa.dev/p0" })).json();
    assert.equal(f.api, "exa");
    assert.equal(f.results.length, 1);
    assert.ok(f.results[0].content.length <= AGENT_SEARCH.fetchChars);
    assert.match(m.calls.at(-1).url, /api\.exa\.ai\/contents/);
  });

  it("mode गलत = 400; fetch बिना url = 400", async () => {
    m = apis();
    assert.equal((await search(env(KEYED), { query: "x", mode: "weird" })).status, 400);
    assert.equal((await search(env(KEYED), { mode: "fetch" })).status, 400);
    assert.throws(() => cleanQuery({ mode: "code" }));
  });

  it("Exa फ़ेल (500) = अपने-आप Tavily", async () => {
    m = apis({ down: ["exa"] });
    const b = await (await search(env(KEYED), { query: "gradle error" })).json();
    assert.equal(b.api, "tavily");
    assert.deepEqual(b.tried.map((t) => [t.api, t.ok]), [["exa", false], ["tavily", true]]);
  });

  it("जानबूझकर फ़ेल (test_fail) Exa + Tavily = Linkup", async () => {
    m = apis();
    const b = await (await search(env(KEYED), { query: "gradle error", test_fail: ["exa", "tavily"] })).json();
    assert.equal(b.api, "linkup");
    assert.deepEqual(b.tried.map((t) => t.error ?? "ok"), ["forced", "forced", "ok"]);
  });

  it("Tavily 429 (सीमा) news में = Exa", async () => {
    m = apis({ down: ["tavily"] });
    const b = await (await search(env(KEYED), { query: "x", mode: "news" })).json();
    assert.equal(b.api, "exa");
    assert.equal(b.tried[0].error, "limit");
  });

  it("timeout = अगली कंपनी", async () => {
    m = mockFetch(async (url, init) => {
      if (url.includes("exa.ai")) return new Promise((_, rej) => init.signal.addEventListener("abort", () => rej(Object.assign(new Error("a"), { name: "AbortError" }))));
      return Response.json({ results: many(4, "tavily.dev") });
    });
    const e = env(KEYED);
    const r = await handle(req("/agent-search", { method: "POST", tok: await ownerTok(), body: { query: "x" } }), e, ctx(), { auth: { keys: KEYS }, agentSearchTimeoutMs: 30 });
    const b = await r.json();
    assert.equal(b.api, "tavily");
    assert.equal(b.tried[0].error, "timeout");
  });

  it("सिर्फ़ वही कंपनी जिसकी key है (Linkup नहीं तो नहीं)", async () => {
    m = apis({ down: ["exa", "tavily"] });
    const { LINKUP_API_KEY, ...noLinkup } = KEYED;
    const r = await search(env(noLinkup), { query: "x" });
    assert.equal(r.status, 503);
    assert.ok(!m.calls.some((c) => c.url.includes("linkup")));
  });

  it("कमज़ोर नतीजा (1) = अगली भी, सबसे अच्छा लौटे", async () => {
    m = mockFetch(async (url) => {
      if (url.includes("exa.ai")) return Response.json({ results: many(1, "exa.dev") });
      return Response.json({ results: many(5, "tavily.dev") });
    });
    const b = await (await search(env(KEYED), { query: "x" })).json();
    assert.equal(b.api, "tavily");
    assert.equal(b.tried[0].error, "weak");
  });

  it("कोई key नहीं = 503 NOT_CONFIGURED", async () => {
    m = apis();
    const r = await search(env({ OWNER_EMAIL: "owner@example.com" }), { query: "x" });
    assert.equal(r.status, 503);
  });
});

describe("/agent-search सीमा + लॉग", () => {
  it("रोज़ की सीमा: पूरी = अगली कंपनी; सब पूरी = 429 'आज की सर्च सीमा पूरी'", async () => {
    m = apis();
    const e = env({ ...KEYED, AGENT_SEARCH_LIMIT: "1" });
    assert.equal((await (await search(e, { query: "a" })).json()).api, "exa");
    assert.equal((await (await search(e, { query: "b" })).json()).api, "tavily");
    assert.equal((await (await search(e, { query: "c" })).json()).api, "linkup");
    const r = await search(e, { query: "d" });
    assert.equal(r.status, 429);
    const b = await r.json();
    assert.equal(b.code, "SEARCH_LIMIT");
    assert.equal(b.error, LIMIT_MSG);
    assert.equal(m.calls.length, 3);
    const day = istDay();
    assert.deepEqual(rows(e, "SELECT api, count FROM agent_search_daily WHERE day = '" + day + "' ORDER BY api"), [
      { api: "exa", count: 1 }, { api: "linkup", count: 1 }, { api: "tavily", count: 1 },
    ]);
  });

  it("हर API की अलग सीमा (AGENT_SEARCH_LIMIT_EXA)", async () => {
    m = apis();
    const e = env({ ...KEYED, AGENT_SEARCH_LIMIT_EXA: "0" });
    assert.equal((await (await search(e, { query: "a" })).json()).api, "tavily");
  });

  it("लॉग: समय, API, mode, सफल - ईमेल / key / query कहीं नहीं", async () => {
    m = apis({ down: ["exa"] });
    const e = env(KEYED);
    await search(e, { query: "secret-query-words", mode: "docs" });
    const log = rows(e, "SELECT * FROM agent_search_log ORDER BY id");
    assert.deepEqual(log.map((l) => [l.api, l.mode, l.ok]), [["exa", "docs", 0], ["tavily", "docs", 1]]);
    assert.ok(log.every((l) => l.at > 0 && l.day));
    const dump = JSON.stringify(rows(e, "SELECT * FROM agent_search_log")) + JSON.stringify(rows(e, "SELECT * FROM agent_search_daily"));
    for (const bad of ["owner@example.com", "Owner@Example.com", "exa-secret-1", "tvly-secret-2", "lk-secret-3", "secret-query-words", "uid-owner"]) assert.ok(!dump.includes(bad), bad);
  });

  it("जवाब में कोई key नहीं जाती", async () => {
    m = apis();
    const txt = await (await search(env(KEYED), { query: "x" })).text();
    for (const k of ["exa-secret-1", "tvly-secret-2", "lk-secret-3"]) assert.ok(!txt.includes(k));
  });

  it("7 दिन पुराना लॉग / गिनती cron से मिटे", async () => {
    const e = env(KEYED);
    const old = Date.now() - 8 * 86_400_000;
    e.DB.db.run("INSERT INTO agent_search_daily VALUES (?, 'exa', 5), (?, 'exa', 1)", [istDay(old), istDay()]);
    e.DB.db.run("INSERT INTO agent_search_log (at, day, api, mode, ok) VALUES (?, ?, 'exa', 'code', 1), (?, ?, 'exa', 'code', 1)", [old, istDay(old), Date.now(), istDay()]);
    await cleanup(e);
    assert.equal(rows(e, "SELECT COUNT(*) AS n FROM agent_search_daily")[0].n, 1);
    assert.equal(rows(e, "SELECT COUNT(*) AS n FROM agent_search_log")[0].n, 1);
  });

  it("wrangler.toml में सीमा var + shape दोहराए url हटाता है", () => {
    const w = readFileSync(new URL("../wrangler.toml", import.meta.url), "utf8");
    assert.match(w, /AGENT_SEARCH_LIMIT = "100"/);
    assert.equal(shape([{ url: "https://a.b" }, { url: "https://a.b" }, { url: "ftp://x" }], 8).length, 1);
  });
});
