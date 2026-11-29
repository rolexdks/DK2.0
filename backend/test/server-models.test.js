// 28 नवंबर 2026 (मालिक): ऐप के मॉडल-चिप में सर्वर के सारे मॉडल ("DK AI ...") - GET /ai/models, और /ai/chat में
// चुना मॉडल (body.first) सबसे पहले, न चले = चुपचाप बाकी कड़ी.
import assert from "node:assert/strict";
import { afterEach, describe, it } from "node:test";
import { handle } from "../src/index.js";
import { clearLevelCache } from "../src/license.js";
import { errorResponse } from "../src/util.js";
import { KEYS, OWNER, ctx, env, gem, mockFetch, oai, readSse, req, sse, token } from "./helpers.js";

const call = async (e, r, o = {}) => {
  try {
    return await handle(r, e, o.ctx ?? ctx(), { auth: { keys: KEYS }, ...o });
  } catch (err) {
    return errorResponse(err);
  }
};
const hi = { messages: [{ role: "user", content: "hi" }] };
const both = (url) => {
  if (url.includes("generativelanguage")) return new Response(sse([gem("जी")]), { status: 200 });
  if (url.includes("mistral")) return new Response(sse([oai("हाँ"), "[DONE]"]), { status: 200 });
  throw new Error("x");
};

let fx;
afterEach(() => {
  fx?.restore();
  fx = null;
  clearLevelCache();
});

describe("/ai/models", () => {
  it("लॉगिन ज़रूरी; चलने लायक कड़ियाँ (id + मॉडल), कोई key नहीं", async () => {
    assert.equal((await call(env(), req("/ai/models"))).status, 401);
    const r = await (await call(env(), req("/ai/models", { tok: await token(OWNER) }))).json();
    assert.equal(r.server_ai, true);
    assert.deepEqual(r.models, [
      { provider: "gemini", model: "gemini-3.8-flash" },
      { provider: "gemini-lite", model: "gemini-3.5-flash-lite" },
      { provider: "mistral", model: "mistral-small-latest" },
    ]);
    assert.ok(!JSON.stringify(r).includes("g-test") && !JSON.stringify(r).includes("m-test"));
  });

  it("बंद कंपनी (AI_OFF) सूची में नहीं", async () => {
    const r = await (await call(env({ AI_OFF: "mistral" }), req("/ai/models", { tok: await token(OWNER) }))).json();
    assert.deepEqual(r.models.map((m) => m.provider), ["gemini", "gemini-lite"]);
  });

  it("मुफ़्त वाले को सर्वर की AI नहीं (FREE_CHAT_UNLIMITED = \"0\") = खाली सूची (गलती नहीं)", async () => {
    const res = await call(env({ FREE_SERVER_AI: "", FREE_CHAT_UNLIMITED: "0" }), req("/ai/models", { tok: await token({ sub: "u-free" }) }));
    assert.equal(res.status, 200);
    const r = await res.json();
    assert.equal(r.server_ai, false);
    assert.deepEqual(r.models, []);
  });
});

describe("/ai/chat: चुना सर्वर मॉडल (first)", () => {
  it("first = mistral -> Mistral पहले", async () => {
    fx = mockFetch(both);
    const s = await readSse(await call(env(), req("/ai/chat", { method: "POST", tok: await token(OWNER), body: { ...hi, first: "mistral" } })));
    assert.equal(s.done.provider, "mistral");
    assert.ok(fx.calls[0].url.includes("mistral"));
  });

  it("चुना न चले = चुपचाप बाकी कड़ी", async () => {
    fx = mockFetch((url) => (url.includes("mistral") ? new Response("{}", { status: 429 }) : both(url)));
    const s = await readSse(await call(env(), req("/ai/chat", { method: "POST", tok: await token(OWNER), body: { ...hi, first: "mistral" } })));
    assert.equal(s.text, "जी");
    assert.equal(s.done.tried[0].provider, "mistral");
  });

  it("अनजान first = पहले जैसा क्रम", async () => {
    fx = mockFetch(both);
    const s = await readSse(await call(env(), req("/ai/chat", { method: "POST", tok: await token(OWNER), body: { ...hi, first: "nahi-hai" } })));
    assert.equal(s.done.provider, "gemini");
  });
});

// 29 नवंबर 2026 (मालिक): हर प्लान (बिना लाइसेंस की वाला भी) को सर्वर के सारे मुफ़्त मॉडल; Paid सिर्फ़ Premium / Boss को
describe("/ai/models: सबके लिए + Paid सिर्फ़ Premium / Boss", () => {
  const ONE = ["z-ai-glm-5.3-flash:free", "claude-opus-5-5", "gpt-6-luna:free", "gpt-6-luna", "roleplay-chat:free"];
  const oneList = () => Response.json({ object: "list", data: ONE.map((id) => ({ id, object: "model" })) });
  const full = (extra = {}) => env({ FREE_SERVER_AI: "", GROQ_API_KEY: "q-test", OPENAI_API_KEY: "o-test", ONEAI_API_KEY: "oa-test", ...extra });

  it("बिना लाइसेंस वाला: बड़ी कड़ी + DK चैट-कड़ी के चरण + One AI मुफ़्त; paid कुछ नहीं, keys नहीं", async () => {
    fx = mockFetch((url) => (url.endsWith("/v1/models") ? oneList() : new Response("{}", { status: 500 })));
    const r = await (await call(full(), req("/ai/models", { tok: await token({ sub: "u-free-all" }) }))).json();
    assert.equal(r.server_ai, true);
    assert.equal(r.chat, true);
    const ids = r.models.map((m) => m.model);
    for (const m of ["gemini-3.8-flash", "mistral-small-latest", "openai/gpt-oss-120b", "llama-3.1-8b-instant", "openai/gpt-oss-20b", "llama-3.3-70b-versatile"]) assert.ok(ids.includes(m), m);
    assert.ok(!ids.includes("gpt-6-astra"), "paid key वाली कंपनी नहीं");
    assert.ok(!ids.includes("claude-opus-5-5") && !ids.includes("gpt-6-luna"), "One AI paid नहीं");
    assert.ok(!r.models.some((m) => m.paid));
    assert.equal(new Set(ids).size, ids.length, "एक मॉडल एक बार");
    assert.ok(!JSON.stringify(r).includes("q-test") && !JSON.stringify(r).includes("oa-test"));
  });

  it("Boss (owner): One AI के paid मॉडल और paid key वाली कंपनी भी, paid: true के साथ (मना वाले नहीं)", async () => {
    fx = mockFetch((url) => (url.endsWith("/v1/models") ? oneList() : new Response("{}", { status: 500 })));
    const r = await (await call(full(), req("/ai/models", { tok: await token(OWNER) }))).json();
    const paid = r.models.filter((m) => m.paid).map((m) => m.model);
    assert.ok(paid.includes("claude-opus-5-5") && paid.includes("gpt-6-luna") && paid.includes("gpt-6-astra"), paid.join());
    assert.ok(!r.models.some((m) => m.model.startsWith("roleplay")));
    assert.ok(!r.models.some((m) => m.paid && m.model.endsWith(":free")));
  });

  it("first = DK चैट-कड़ी का चरण (groq-llama-70b) = वही चरण पहले", async () => {
    const seen = [];
    fx = mockFetch((url, init) => {
      if (url.includes("groq")) {
        seen.push(JSON.parse(init.body).model);
        return new Response(sse([oai("हाँ"), "[DONE]"]), { status: 200 });
      }
      return both(url);
    });
    const s = await readSse(await call(env({ GROQ_API_KEY: "q-test" }), req("/ai/chat", { method: "POST", tok: await token({ sub: "u-free-step" }), body: { ...hi, first: "groq-llama-70b" } })));
    assert.equal(s.done.model, "llama-3.3-70b-versatile");
    assert.deepEqual(seen, ["llama-3.3-70b-versatile"]);
  });

  it("मुफ़्त वाला paid key वाली कंपनी (first = openai) चुने = 403 NEED_PREMIUM", async () => {
    fx = mockFetch(both);
    const r = await call(env({ OPENAI_API_KEY: "o-test" }), req("/ai/chat", { method: "POST", tok: await token({ sub: "u-free-p" }), body: { ...hi, first: "openai" } }));
    assert.equal(r.status, 403);
    assert.equal((await r.json()).code, "NEED_PREMIUM");
    assert.equal(fx.calls.length, 0);
  });
});
