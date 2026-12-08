// 8 दिसंबर 2026 (मालिक): "OneAPIKey पूरी तरह हटाओ" - कड़ी, secret, रास्ते, सीमा, टेबल - कहीं नहीं बचे
import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { afterEach, describe, it } from "node:test";
import { AI_CHAIN, CHAT_CHAIN, PROVIDER_LIMITS, SECRET_NAMES } from "../src/config.js";
import { handle } from "../src/index.js";
import { errorResponse } from "../src/util.js";
import { KEYS, OWNER, ctx, env, mockFetch, req, token } from "./helpers.js";

let fx;
afterEach(() => fx?.restore());

const call = async (e, r) => {
  try {
    return await handle(r, e, ctx(), { auth: { keys: KEYS } });
  } catch (err) {
    return errorResponse(err);
  }
};

describe("One AI पूरी तरह हटा", () => {
  it("कड़ी, fallback, secret, सीमा में नहीं", () => {
    for (const c of [...AI_CHAIN, ...CHAT_CHAIN]) {
      assert.notEqual(c.id, "oneai");
      assert.notEqual(c.kind, "oneai");
      assert.ok(!String(c.base ?? "").includes("oneaiapikey"), c.id);
    }
    assert.ok(!SECRET_NAMES.some((n) => n.startsWith("ONEAI")));
    assert.equal(PROVIDER_LIMITS.oneai, undefined);
  });

  it("कोड की फाइल और टेबल नहीं; schema पुरानी टेबल मिटाता है", () => {
    assert.ok(!existsSync(new URL("../src/oneai.js", import.meta.url)));
    const src = ["ai.js", "config.js", "db.js", "index.js"].map((f) => readFileSync(new URL(`../src/${f}`, import.meta.url), "utf8")).join("\n");
    assert.ok(!/oneai/i.test(src));
    const schema = readFileSync(new URL("../schema.sql", import.meta.url), "utf8");
    assert.ok(!schema.includes("CREATE TABLE IF NOT EXISTS oneai_rank"));
    assert.ok(schema.includes("DROP TABLE IF EXISTS oneai_rank"));
  });

  it("/oneai/* रास्ते अब नहीं (404), first = oneai = आम कड़ी (कोई One AI अनुरोध नहीं)", async () => {
    fx = mockFetch(() => new Response("{}", { status: 500 }));
    const tok = await token(OWNER);
    for (const [path, method] of [["/oneai/chat", "POST"], ["/oneai/models", "GET"], ["/oneai/bench", "POST"]]) {
      const r = await call(env(), req(path, { method, tok, body: method === "POST" ? { messages: [{ role: "user", content: "hi" }] } : undefined }));
      assert.equal(r.status, 404, path);
    }
    await call(env({ ONEAI_API_KEY: "oa-test" }), req("/ai/chat", { method: "POST", tok, body: { messages: [{ role: "user", content: "hi" }], first: "oneai" } }));
    assert.ok(!fx.calls.some((c) => String(c.url ?? c[0] ?? c).includes("oneaiapikey")));
  });
});
