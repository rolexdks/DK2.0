// 21 दिसंबर 2026 (मालिक): आवाज़ बातचीत की रिपोर्ट -> GitHub issue (बिना GitHub खोले)
import assert from "node:assert/strict";
import { afterEach, describe, it } from "node:test";
import { buildIssue, redact, resetFeedbackLimits, PER_USER_HOUR } from "../src/feedback.js";
import { handle } from "../src/index.js";
import { clearLevelCache } from "../src/license.js";
import { errorResponse } from "../src/util.js";
import { KEYS, OWNER, ctx, env, mockFetch, req, token } from "./helpers.js";

const call = async (e, r) => {
  try { return await handle(r, e, ctx(), { auth: { keys: KEYS } }); } catch (err) { return errorResponse(err); }
};
let m = null;
afterEach(() => { clearLevelCache(); resetFeedbackLimits(); m?.restore(); m = null; });

const report = {
  appVersion: "9.9", durationMs: 95_000, turnCount: 2, avgLatencyMs: 3200, maxLatencyMs: 5100, endReason: "connection टूटा (1011)",
  engine: "Gemini Live", model: "gemini-live", drops: 2, net: { type: "mobile", level: "SLOW", downKbps: 400, online: true },
  problems: [{ title: "जवाब देर से", cause: "नेटवर्क धीमा (400 kbps)", level: "high" }],
  userIssues: ["सही नहीं सुना"], note: "मेरा नंबर 98765 43210 है, mail a.b@x.com",
  turns: [{ heard: "आज मौसम कैसा है", reply: "धूप है", latencyMs: 3200, breakdown: "upload 900ms | server 2.1s" }],
  events: ["10s: कनेक्शन टूटा code=1011"], counters: { reconnects: 2, unheard: 1 }, stats: "model=x",
};
const gh = () => mockFetch(async (url) => {
  if (url.startsWith("https://api.github.com/")) return new Response(JSON.stringify({ number: 42, html_url: "https://github.com/rolexdks/DK2.0/issues/42" }), { status: 201 });
  return new Response("no", { status: 500 });
});

describe("आवाज़ रिपोर्ट -> GitHub issue", () => {
  it("बिना login = 401", async () => {
    assert.equal((await call(env({ FEEDBACK_GITHUB_TOKEN: "t" }), req("/voice/report", { method: "POST", body: report }))).status, 401);
  });

  it("token नहीं लगा = 503 साफ़ कारण", async () => {
    const r = await call(env(), req("/voice/report", { method: "POST", tok: await token({ sub: "u1" }), body: report }));
    assert.equal(r.status, 503);
    assert.match((await r.json()).error, /GitHub token/);
  });

  it("भेजते ही issue बनता है - token सिर्फ़ header में, नंबर/ईमेल छुपे", async () => {
    m = gh();
    const r = await call(env({ FEEDBACK_GITHUB_TOKEN: "ghp_secret" }), req("/voice/report", { method: "POST", tok: await token({ sub: "u1" }), body: report }));
    assert.equal(r.status, 200);
    const b = await r.json();
    assert.equal(b.number, 42);
    assert.equal(m.calls.length, 1);
    assert.equal(m.calls[0].url, "https://api.github.com/repos/rolexdks/DK2.0/issues");
    assert.equal(m.calls[0].init.headers.authorization, "Bearer ghp_secret");
    const sent = JSON.parse(m.calls[0].init.body);
    assert.ok(!sent.body.includes("ghp_secret"));
    assert.ok(!sent.body.includes("98765"));
    assert.ok(!sent.body.includes("a.b@x.com"));
    assert.match(sent.title, /सही नहीं सुना/);
    assert.ok(sent.labels.includes("voice-report"));
    assert.ok(sent.labels.includes("voice-problem"));
    assert.match(sent.body, /नेटवर्क धीमा/);
    // बोली हुई बात तभी जब user ने टिक किया
    assert.ok(!sent.body.includes("आज मौसम"));
  });

  it("FEEDBACK_REPO से दूसरा (private) repo", async () => {
    m = gh();
    await call(env({ FEEDBACK_GITHUB_TOKEN: "t", FEEDBACK_REPO: "me/private-dk" }), req("/voice/report", { method: "POST", tok: await token({ sub: "u1" }), body: report }));
    assert.equal(m.calls[0].url, "https://api.github.com/repos/me/private-dk/issues");
  });

  it("label की इजाज़त नहीं (422) = बिना label फिर से", async () => {
    let n = 0;
    m = mockFetch(async () => (++n === 1 ? new Response("{}", { status: 422 }) : new Response(JSON.stringify({ number: 7 }), { status: 201 })));
    const r = await call(env({ FEEDBACK_GITHUB_TOKEN: "t" }), req("/voice/report", { method: "POST", tok: await token(OWNER), body: report }));
    assert.equal(r.status, 200);
    assert.equal(m.calls.length, 2);
    assert.equal(JSON.parse(m.calls[1].init.body).labels, undefined);
  });

  it("GitHub token गलत = 502 हिंदी कारण", async () => {
    m = mockFetch(async () => new Response("{}", { status: 401 }));
    const r = await call(env({ FEEDBACK_GITHUB_TOKEN: "t" }), req("/voice/report", { method: "POST", tok: await token({ sub: "u1" }), body: report }));
    assert.equal(r.status, 502);
    assert.match((await r.json()).error, /token गलत/);
  });

  it("एक घंटे में ज़्यादा रिपोर्ट = 429", async () => {
    m = gh();
    const e = env({ FEEDBACK_GITHUB_TOKEN: "t" });
    const tok = await token({ sub: "u-many" });
    for (let i = 0; i < PER_USER_HOUR; i++) assert.equal((await call(e, req("/voice/report", { method: "POST", tok, body: report }))).status, 200);
    assert.equal((await call(e, req("/voice/report", { method: "POST", tok, body: report }))).status, 429);
  });

  it("गलत body = 400", async () => {
    const r = await call(env({ FEEDBACK_GITHUB_TOKEN: "t" }), req("/voice/report", { method: "POST", tok: await token({ sub: "u1" }), body: [1, 2] }));
    assert.equal(r.status, 400);
  });
});

describe("issue का text", () => {
  it("टिक किया = सुनी हुई बात और जवाब दिखते हैं", () => {
    const i = buildIssue({ ...report, includeText: true });
    assert.match(i.body, /आज मौसम कैसा है/);
    assert.match(i.body, /धूप है/);
    assert.match(i.body, /3\.2s/);
  });
  it("कोई दिक्कत नहीं = voice-ok label", () => {
    const i = buildIssue({ appVersion: "1", turns: [] });
    assert.deepEqual(i.labels, ["voice-report", "voice-ok"]);
    assert.match(i.body, /कोई दिक्कत नहीं पकड़ी/);
  });
  it("@mention और HTML बेअसर", () => {
    assert.ok(!redact("hi @rolexdks <script>").includes("@rolexdks"));
    assert.ok(!redact("<b>").includes("<"));
  });
});
