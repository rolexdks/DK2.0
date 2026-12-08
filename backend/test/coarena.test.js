// 7 दिसंबर 2026 (मालिक): Coarena API (COARENA_API_KEY) - सारी कड़ियों में, सिर्फ़ free tier वाले मॉडल, और वह सूची अपने-आप बदले.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { afterEach, describe, it } from "node:test";
import { coarenaFree, namesIn } from "../src/coarena.js";
import { CHAT_CHAIN, COARENA, SECRET_NAMES } from "../src/config.js";
import { handle } from "../src/index.js";
import { clearLevelCache } from "../src/license.js";
import { errorResponse } from "../src/util.js";
import { KEYS, OWNER, ctx, env, mockFetch, oai, readSse, req, sse, token } from "./helpers.js";

const call = async (e, r, o = {}) => {
  try {
    return await handle(r, e, o.ctx ?? ctx(), { auth: { keys: KEYS }, ...o });
  } catch (err) {
    return errorResponse(err);
  }
};
const BASE = "https://coarena.ai/api/v1";
/** id -> भाव (बड़ा = महँगा) */
const LIST = { "gpt-6-2-sol": 30, "kimi-k3": 5, "gpt-6-luna": 2, "gemini-3-8-flash": 1, "deepseek-v4-1-flash-1017": 0.5 };
const modelsRes = (list = LIST) =>
  Response.json({ object: "list", data: Object.entries(list).map(([id, p]) => ({ id, object: "model", pricing: { prompt: String(p / 1e6), completion: String(p / 1e6) } })) });
const pay402 = (free) =>
  Response.json({ error: { type: "payment_required", message: `This model needs credits. Free models: ${free.join(", ")}.` } }, { status: 402 });
const coEnv = (extra = {}) => env({ GEMINI_API_KEY: "", MISTRAL_API_KEY: "", COARENA_API_KEY: "co-secret-1", ...extra });

/** नकली Coarena: free = मुफ़्त सूची, tier = is_free_tier, list = असली सूची */
function coarena({ free = ["gpt-6-luna", "gemini-3-8-flash", "deepseek-v4-1-flash-1017"], tier = true, list = LIST, reply = "को" } = {}) {
  const st = { free, tier, list };
  const fx = mockFetch((url, init) => {
    if (url === BASE + "/models") return modelsRes(st.list);
    if (url === BASE + "/key") return Response.json({ data: { is_free_tier: st.tier } });
    if (url === BASE + "/chat/completions") {
      const b = JSON.parse(init.body);
      if (!st.free.includes(b.model)) return pay402(st.free);
      if (b.stream === false) return Response.json({ choices: [{ message: { content: "x" } }] });
      return new Response(sse([oai(reply + ":" + b.model), "[DONE]"]), { status: 200 });
    }
    throw new Error("no route " + url);
  });
  fx.st = st;
  return fx;
}

let fx;
afterEach(() => {
  fx?.restore();
  fx = null;
  clearLevelCache();
});

describe("Coarena: config, secret, deploy", () => {
  it("कड़ी में NVIDIA के ठीक बाद, paid से पहले; secret का नाम deploy workflow में; कोड में कुंजी नहीं", () => {
    const ids = CHAT_CHAIN.map((c) => c.id);
    assert.equal(ids.indexOf("coarena"), ids.indexOf("nvidia") + 1);
    assert.ok(ids.indexOf("coarena") < ids.indexOf("deepseek"));
    assert.equal(CHAT_CHAIN.find((c) => c.id === "coarena").secret, "COARENA_API_KEY");
    assert.ok(SECRET_NAMES.includes("COARENA_API_KEY"));
    const wf = readFileSync(new URL("../../.github/workflows/deploy-backend.yml", import.meta.url), "utf8");
    assert.ok(wf.includes("COARENA_API_KEY: ${{ secrets.COARENA_API_KEY }}"));
    assert.ok(/for n in [^;]*\bCOARENA_API_KEY\b/.test(wf));
    const src = readFileSync(new URL("../src/coarena.js", import.meta.url), "utf8");
    assert.ok(!/(sk|co)-[A-Za-z0-9]{12,}/.test(src));
    assert.equal(COARENA.base, BASE);
  });

  it("402 वाले पाठ से नाम: लंबा नाम पहले (gpt-6 बनाम gpt-6-luna), अनजान नाम नहीं", () => {
    const ids = ["gpt-6", "gpt-6-luna", "kimi-k3", "kimi-k3-1-pro"];
    assert.deepEqual(namesIn("Free models: gpt-6-luna, kimi-k3-1-pro, foo-1", ids), ["gpt-6-luna", "kimi-k3-1-pro"]);
    assert.deepEqual(namesIn("", ids), []);
  });
});

describe("Coarena: free tier वाली सूची अपने-आप", () => {
  it("free tier कुंजी: सबसे महँगा 1 token के लिए पूछो -> 402 के नाम = मुफ़्त सूची (बड़ा पहले)", async () => {
    fx = coarena();
    const e = coEnv();
    const free = await coarenaFree(e, 1_000);
    assert.deepEqual(free, ["gpt-6-luna", "gemini-3-8-flash", "deepseek-v4-1-flash-1017"]);
    const probe = fx.calls.filter((c) => c.url.endsWith("/chat/completions")).map((c) => JSON.parse(c.init.body));
    assert.equal(probe.length, 1);
    assert.equal(probe[0].model, "gpt-6-2-sol");
    assert.equal(probe[0].max_tokens, 1);
    // /models पर कुंजी नहीं जाती
    assert.equal(fx.calls.find((c) => c.url.endsWith("/models")).init.headers?.authorization, undefined);
    // याद में: दोबारा नेटवर्क नहीं
    const n = fx.calls.length;
    await coarenaFree(e, 2_000);
    assert.equal(fx.calls.length, n);
  });

  it("मुफ़्त मॉडल हटे / नया आया = याद पुरानी होते ही नई सूची (पुराना नाम नहीं)", async () => {
    fx = coarena();
    const e = coEnv();
    await coarenaFree(e, 1_000);
    fx.st.list = { "gpt-6-2-sol": 30, "kimi-k3": 5, "gemini-3-8-flash": 1, "nova-2-lite": 0.2 };
    fx.st.free = ["gemini-3-8-flash", "nova-2-lite"];
    const later = 1_000 + COARENA.freeCacheMs + COARENA.modelsCacheMs;
    assert.deepEqual(await coarenaFree(e, later), ["gemini-3-8-flash", "nova-2-lite"]);
  });

  it("पैसे वाली कुंजी: कोई पूछताछ नहीं (पैसा न कटे) - defaults जो असली सूची में हैं", async () => {
    fx = coarena({ tier: false });
    const free = await coarenaFree(coEnv(), 1_000);
    assert.deepEqual(free, ["gpt-6-luna", "gemini-3-8-flash", "deepseek-v4-1-flash-1017"]);
    assert.equal(fx.calls.filter((c) => c.url.endsWith("/chat/completions")).length, 0);
  });

  it("कुंजी नहीं = खाली सूची, कोई नेटवर्क नहीं", async () => {
    fx = coarena();
    assert.deepEqual(await coarenaFree(env(), 1_000), []);
    assert.equal(fx.calls.length, 0);
  });
});

describe("Coarena: /ai/chat और /ai/models", () => {
  it("सिर्फ़ Coarena कुंजी: मुफ़्त मॉडल से जवाब, Bearer कुंजी", async () => {
    fx = coarena();
    const s = await readSse(await call(coEnv(), req("/ai/chat", { method: "POST", tok: await token(OWNER), body: { task: "coder", messages: [{ role: "user", content: "hi" }] } })));
    assert.equal(s.done.provider, "coarena");
    assert.equal(s.done.model, "gpt-6-luna");
    const sent = fx.calls.filter((c) => c.url.endsWith("/chat/completions") && JSON.parse(c.init.body).stream === true);
    assert.equal(sent[0].init.headers.authorization, "Bearer co-secret-1");
  });

  it("चुना मॉडल (first = coarena, model) मुफ़्त सूची में = वही; पैसे वाला चुना = अपने-आप मुफ़्त वाला", async () => {
    fx = coarena();
    const e = coEnv();
    const ask = async (model) =>
      readSse(await call(e, req("/ai/chat", { method: "POST", tok: await token(OWNER), body: { task: "coder", first: "coarena", model, chain: ["coarena"], messages: [{ role: "user", content: "hi" }] } })));
    assert.equal((await ask("gemini-3-8-flash")).done.model, "gemini-3-8-flash");
    assert.equal((await ask("gpt-6-2-sol")).done.model, "gpt-6-luna");
  });

  it("चलते-चलते 402 (मॉडल अब मुफ़्त नहीं) = उसी कंपनी का अगला मुफ़्त मॉडल, और वह सूची से बाहर", async () => {
    fx = coarena();
    const e = coEnv();
    await coarenaFree(e, Date.now());
    fx.st.free = ["gemini-3-8-flash", "deepseek-v4-1-flash-1017"];
    const s = await readSse(await call(e, req("/ai/chat", { method: "POST", tok: await token(OWNER), body: { task: "coder", messages: [{ role: "user", content: "hi" }] } })));
    assert.equal(s.done.model, "gemini-3-8-flash");
    assert.ok(!(await coarenaFree(e, Date.now())).includes("gpt-6-luna"));
  });

  it("/ai/models: Coarena के सिर्फ़ मुफ़्त मॉडल + chain_ids में coarena; कुंजी जवाब में नहीं", async () => {
    fx = coarena();
    const r = await (await call(coEnv(), req("/ai/models", { tok: await token(OWNER) }))).json();
    const co = r.models.filter((m) => m.provider === "coarena").map((m) => m.model);
    assert.deepEqual(co, ["gpt-6-luna", "gemini-3-8-flash", "deepseek-v4-1-flash-1017"]);
    assert.ok(!r.models.some((m) => m.provider === "coarena" && m.model === "auto"));
    assert.ok(r.chain_ids.includes("coarena"));
    assert.ok(!JSON.stringify(r).includes("co-secret-1"));
  });
});
