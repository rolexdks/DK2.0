import assert from "node:assert/strict";
import { afterEach, describe, it } from "node:test";
import { GUIDE, GUIDE_VOICE, onGuideVoice, pcmToWav } from "../src/guide.js";
import { handle } from "../src/index.js";
import { errorResponse } from "../src/util.js";
import { ctx, env, mockFetch, req } from "./helpers.js";

const call = async (e, r, o = {}) => {
  try {
    return await handle(r, e, ctx(), { cache: null, ...o });
  } catch (err) {
    return errorResponse(err);
  }
};
const audio = (rate = 24000) => ({
  candidates: [{ content: { parts: [{ inlineData: { mimeType: `audio/L16;codec=pcm;rate=${rate}`, data: btoa("\u0001\u0002\u0003\u0004") } }] } }],
});

let fx;
afterEach(() => {
  fx?.restore();
  fx = null;
});

describe("सेटअप-गाइड की आवाज़ (/guide/voice)", () => {
  it("बिना लॉगिन, तय id = WAV (Gemini TTS, सर्वर की key)", async () => {
    fx = mockFetch(() => new Response(JSON.stringify(audio()), { status: 200 }));
    const r = await call(env(), req("/guide/voice?id=welcome"));
    assert.equal(r.status, 200);
    assert.equal(r.headers.get("content-type"), "audio/wav");
    assert.match(r.headers.get("cache-control"), /public, max-age=2592000/);
    const b = new Uint8Array(await r.arrayBuffer());
    assert.equal(String.fromCharCode(...b.slice(0, 4)), "RIFF");
    assert.equal(b.length, 48);
    const sent = JSON.parse(fx.calls[0].init.body);
    assert.ok(sent.contents[0].parts[0].text.endsWith(GUIDE.welcome));
    assert.equal(sent.generationConfig.speechConfig.voiceConfig.prebuiltVoiceConfig.voiceName, GUIDE_VOICE);
    assert.equal(fx.calls[0].init.headers["x-goog-api-key"], "g-test");
  });

  it("अनजान id / मनमाना लेख = 404, Gemini को कुछ नहीं", async () => {
    fx = mockFetch(() => new Response("{}", { status: 200 }));
    for (const id of ["", "hack", "__proto__", "toString"]) {
      const r = await call(env(), req("/guide/voice?id=" + id));
      assert.equal(r.status, 404, id);
    }
    assert.equal(fx.calls.length, 0);
  });

  it("पहला मॉडल फ़ेल = अगला मॉडल; सब फ़ेल = 502", async () => {
    fx = mockFetch((url) => (url.includes("3.1") ? new Response("x", { status: 429 }) : new Response(JSON.stringify(audio()), { status: 200 })));
    assert.equal((await call(env(), req("/guide/voice?id=key"))).status, 200);
    assert.equal(fx.calls.length, 2);
    fx.restore();
    fx = mockFetch(() => new Response("x", { status: 500 }));
    assert.equal((await call(env(), req("/guide/voice?id=key"))).status, 502);
  });

  it("cache में हो तो Gemini को दोबारा नहीं", async () => {
    const store = new Map();
    const cache = { match: async (k) => store.get(k.url)?.clone(), put: async (k, v) => void store.set(k.url, v) };
    fx = mockFetch(() => new Response(JSON.stringify(audio()), { status: 200 }));
    const c = ctx();
    await onGuideVoice(req("/guide/voice?id=perms"), env(), c, { cache });
    await c.flush();
    const r = await onGuideVoice(req("/guide/voice?id=perms"), env(), ctx(), { cache });
    assert.equal(r.status, 200);
    assert.equal(fx.calls.length, 1);
  });

  it("सर्वर key नहीं = 503", async () => {
    assert.equal((await call(env({ GEMINI_API_KEY: "" }), req("/guide/voice?id=welcome"))).status, 503);
  });

  it("हर कदम का लेख, WAV header सही", () => {
    assert.deepEqual(Object.keys(GUIDE), ["welcome", "login", "details", "perms", "key", "guide"]);
    const w = pcmToWav(new Uint8Array(10), 16000);
    const v = new DataView(w.buffer);
    assert.equal(v.getUint32(24, true), 16000);
    assert.equal(v.getUint32(40, true), 10);
  });
});
