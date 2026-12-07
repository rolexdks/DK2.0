// 7 दिसंबर 2026 (मालिक): दूसरी OpenRouter key (OPENROUTER_API_KEY_1) fallback में, Mistral बड़ी कड़ी में, दोनों deploy से Worker तक.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { afterEach, describe, it } from "node:test";
import { resetLoginCache } from "../src/auth.js";
import { AI_CHAIN, CHAT_FALLBACK, SECRET_NAMES } from "../src/config.js";
import { handle } from "../src/index.js";
import { KEYS, OWNER, ctx, env, mockFetch, oai, readSse, req, sse, token } from "./helpers.js";

let fx;
afterEach(() => {
  fx?.restore();
  fx = null;
  resetLoginCache();
});

const call = async (e, body) => {
  try {
    return await handle(req("/ai/chat", { method: "POST", tok: await token(OWNER), body }), e, ctx(), { auth: { keys: KEYS }, chatLog: () => {} });
  } catch (err) {
    const { errorResponse } = await import("../src/util.js");
    return errorResponse(err);
  }
};
const auth = (c) => c.init?.headers?.authorization ?? c.init?.headers?.Authorization ?? "";

describe("दूसरी OpenRouter key + Mistral", () => {
  it("दोनों secret deploy workflow से Worker तक जाते हैं", () => {
    for (const n of ["MISTRAL_API_KEY", "OPENROUTER_API_KEY", "OPENROUTER_API_KEY_1"]) assert.ok(SECRET_NAMES.includes(n), n);
    const wf = readFileSync(new URL("../../.github/workflows/deploy-backend.yml", import.meta.url), "utf8");
    assert.ok(wf.includes("OPENROUTER_API_KEY_1: ${{ secrets.OPENROUTER_API_KEY_1 }}"));
    assert.ok(wf.includes("MISTRAL_API_KEY: ${{ secrets.MISTRAL_API_KEY }}"));
  });

  it("बड़ी कड़ी: Mistral तीसरे नंबर पर, OpenRouter की दूसरी key (altSecret) उसी जगह", () => {
    const ids = AI_CHAIN.map((c) => c.id);
    assert.equal(ids[2], "mistral");
    assert.equal(AI_CHAIN[2].secret, "MISTRAL_API_KEY");
    const o = AI_CHAIN.find((c) => c.id === "openrouter");
    assert.equal(o.secret, "OPENROUTER_API_KEY");
    assert.equal(o.altSecret, "OPENROUTER_API_KEY_1");
  });

  it("बड़ी कड़ी: पहली OpenRouter key 429 = दूसरी key से जवाब", async () => {
    fx = mockFetch((url, init) => {
      const key = init?.headers?.authorization ?? init?.headers?.Authorization ?? "";
      if (url.includes("openrouter") && key.includes("or-two")) return new Response(sse([oai("दूसरी key")]), { status: 200 });
      return new Response("{}", { status: url.includes("openrouter") ? 429 : 500 });
    });
    const e = env({ GEMINI_API_KEY: "", MISTRAL_API_KEY: "", OPENROUTER_API_KEY: "or-one", OPENROUTER_API_KEY_1: "or-two" });
    const s = await readSse(await call(e, { messages: [{ role: "user", content: "hi" }] }));
    assert.equal(s.done.provider, "openrouter");
    assert.equal(s.text, "दूसरी key");
  });

  it("चैट-स्क्रीन कड़ी: OpenRouter चरण की दूसरी key (altSecret), क्रम वही", () => {
    const st = CHAT_FALLBACK.steps.find((c) => c.id === "openrouter-free");
    assert.equal(st.secret, "OPENROUTER_API_KEY");
    assert.equal(st.altSecret, "OPENROUTER_API_KEY_1");
  });

  it("चैट-स्क्रीन कड़ी: पहली key 429 = उसी चरण में दूसरी key; सिर्फ़ दूसरी key हो तब भी चले", async () => {
    const e = env({ GEMINI_API_KEY: "", OPENROUTER_API_KEY: "or-one", OPENROUTER_API_KEY_1: "or-two" });
    fx = mockFetch((url, init) => {
      const key = init?.headers?.authorization ?? init?.headers?.Authorization ?? "";
      if (key.includes("or-two")) return new Response(sse([oai("ठीक")]), { status: 200 });
      return new Response("{}", { status: 429 });
    });
    const s = await readSse(await call(e, { messages: [{ role: "user", content: "hi" }], chat_chain: true }));
    assert.equal(s.done.provider, "openrouter");
    assert.equal(s.text, "ठीक");
    assert.equal(fx.calls.filter((c) => c.url.includes("openrouter")).length, 2);
    assert.ok(fx.calls.some((c) => auth(c).includes("or-two")));

    fx.restore();
    fx = mockFetch(() => new Response(sse([oai("अकेली")]), { status: 200 }));
    const s2 = await readSse(await call(env({ GEMINI_API_KEY: "", OPENROUTER_API_KEY_1: "or-two" }), { messages: [{ role: "user", content: "hi" }], chat_chain: true }));
    assert.equal(s2.done.provider, "openrouter");
    assert.ok(auth(fx.calls[0]).includes("or-two"));
  });
});
