// 20 नवंबर 2026 (मालिक): /image - सिर्फ़ Cloudflare FLUX-1 schnell, सिर्फ़ मालिक, लिमिट पर हिंदी संदेश, कोई दूसरी कंपनी नहीं.
import assert from "node:assert/strict";
import { afterEach, describe, it } from "node:test";
import { IMAGE_BANNED, IMAGE_MODEL, IMAGE_MODELS, IMAGE_STEPS, NEURONS_PER_IMAGE } from "../src/config.js";
import { IMAGES_PER_DAY, IMAGE_LIMIT_MSG, NO_TEXT, TEXT_NOTE, classify, finalPrompt, imageCost, imagesLeft, modelOrder, textPlan, utcDay } from "../src/image.js";
import { handle } from "../src/index.js";
import { clearLevelCache } from "../src/license.js";
import { errorResponse } from "../src/util.js";
import { KEYS, OWNER, ctx, env, mockFetch, req, token } from "./helpers.js";

const call = async (e, r, o = {}) => {
  try {
    return await handle(r, e, o.ctx ?? ctx(), { auth: { keys: KEYS }, ...o });
  } catch (err) {
    return errorResponse(err);
  }
};
const body = async (r) => ({ status: r.status, ...(await r.json()) });
const ai = (fn) => ({ run: fn });
const img = (tok, prompt, extra = {}) => req("/image", { method: "POST", tok, body: { prompt, ...extra } });
const SCHNELL = "@cf/black-forest-labs/flux-1-schnell";
const KLEIN = "@cf/black-forest-labs/flux-2-klein-4b";
/** klein का multipart वापस पढ़ो (prompt/width/height) */
const formOf = async (input) => Object.fromEntries((await new Response(input.multipart.body, { headers: { "content-type": input.multipart.contentType } }).formData()).entries());

let fx;
afterEach(() => {
  fx?.restore();
  fx = null;
  clearLevelCache();
});

describe("/image (FLUX)", () => {
  it("मालिक: साधारण माँग = schnell, steps 4, बिना अक्षर वाला prompt, base64 इमेज; बाहर कोई fetch नहीं; मॉडल का नाम जवाब में नहीं", async () => {
    fx = mockFetch(async () => new Response("{}"));
    let got;
    const e = env({ AI: ai(async (model, input) => ((got = { model, input }), { image: "/9j/AAAA" })) });
    const c = ctx();
    const r = await body(await call(e, img(await token(OWNER), "a red fox in snow"), { ctx: c }));
    await c.flush();
    assert.equal(r.status, 200);
    assert.equal(r.image, "/9j/AAAA");
    assert.equal(r.mime, "image/jpeg");
    assert.equal(r.size, 1024);
    assert.equal(got.model, SCHNELL);
    assert.equal(IMAGE_MODEL, SCHNELL);
    assert.deepEqual(got.input, { prompt: `a red fox in snow, ${NO_TEXT}`, steps: 4 });
    assert.equal(IMAGE_STEPS, 4);
    assert.equal(r.model, undefined);
    assert.ok(!JSON.stringify(r).includes("flux"));
    assert.equal(r.left_approx, imagesLeft(10_000 - 57.6));
    assert.equal(fx.calls.length, 0);
    const row = await e.DB.prepare("SELECT images FROM image_usage WHERE day = ?").bind(utcDay(Date.now())).first();
    assert.equal(row.images, 1);
    const n = await e.DB.prepare("SELECT model, images, neurons FROM image_neurons WHERE day = ?").bind(utcDay(Date.now())).first();
    assert.deepEqual({ ...n }, { model: "schnell", images: 1, neurons: 57.6 });
  });

  it("मालिक नहीं (मेहमान / दूसरा Google अकाउंट) = 403, मॉडल नहीं चलता", async () => {
    let n = 0;
    const e = env({ AI: ai(async () => (n++, { image: "x" })) });
    const guest = await body(await call(e, img(await token(), "a cat")));
    assert.equal(guest.status, 403);
    const other = await token({ ...OWNER, sub: "u2", email: "other@example.com" });
    assert.equal((await call(e, img(other, "a cat"))).status, 403);
    assert.equal((await call(e, req("/image/status", { tok: other }))).status, 403);
    assert.equal((await call(e, img(undefined, "a cat"))).status, 401);
    assert.equal(n, 0);
  });

  it("खाली / बहुत लंबा prompt = 400", async () => {
    const e = env({ AI: ai(async () => ({ image: "x" })) });
    const t = await token(OWNER);
    assert.equal((await call(e, img(t, "  "))).status, 400);
    assert.equal((await call(e, img(t, "a".repeat(2049)))).status, 400);
  });

  it("Cloudflare की रोज़ की सीमा (4006) = दोनों मॉडल आज़माए, फिर 429 IMAGE_LIMIT + ठीक वही हिंदी संदेश, फिर बची गिनती 0", async () => {
    fx = mockFetch(async () => new Response("{}"));
    const seen = [];
    const e = env({ AI: ai(async (m) => { seen.push(m); throw new Error("AiError: 4006: you have used up your daily free allocation of 10,000 neurons"); }) });
    const t = await token(OWNER);
    const r = await body(await call(e, img(t, "a cat")));
    assert.equal(r.status, 429);
    assert.equal(r.code, "IMAGE_LIMIT");
    assert.equal(r.error, "आज की मुफ़्त इमेज सीमा पूरी हो गई है, सुबह लगभग 5:30 बजे फिर चलेगा।");
    assert.equal(r.error, IMAGE_LIMIT_MSG);
    assert.deepEqual(seen, [SCHNELL, KLEIN]);
    assert.equal(fx.calls.length, 0); // किसी दूसरी सेवा पर नहीं गए
    const s = await body(await call(e, req("/image/status", { tok: t })));
    assert.equal(s.left_approx, 0);
    // सीमा पूरी दर्ज = अगली माँग पर Cloudflare को कॉल भी नहीं
    seen.length = 0;
    assert.equal((await call(e, img(t, "a dog"))).status, 429);
    assert.equal(seen.length, 0);
  });

  it("दूसरी गलती (सर्वर error) = अगला मॉडल; दोनों फ़ेल = 502, कोई बाहरी स्रोत नहीं", async () => {
    fx = mockFetch(async () => new Response("{}"));
    const seen = [];
    const e = env({ AI: ai(async (m) => { seen.push(m); throw new Error("model crashed (500)"); }) });
    const r = await body(await call(e, img(await token(OWNER), "a cat")));
    assert.equal(r.status, 502);
    assert.deepEqual(seen, [SCHNELL, KLEIN]);
    assert.equal(fx.calls.length, 0);
  });

  it("भाव config से: schnell 1024 = 57.6, klein-4b 1024 = 104.2, 512 = 26.05 => रोज़ लगभग 95; दिन UTC से (भारत 5:30)", () => {
    assert.equal(NEURONS_PER_IMAGE, 172.8); // पुराना अंदाज़ा (speed.js) - बदला नहीं
    assert.equal(imageCost("schnell"), 57.6);
    assert.equal(imageCost("schnell", 512), 57.6); // schnell साइज़ नहीं लेता
    assert.equal(imageCost("klein"), 104.2);
    assert.equal(imageCost("klein", 512), 26.05);
    assert.equal(IMAGES_PER_DAY, 95);
    assert.equal(imagesLeft(10_000 - 10 * 104.2), 85);
    assert.equal(imagesLeft(50), 0);
    assert.equal(imagesLeft(-5), 0);
    // 20 नवंबर 05:29 IST = 19 नवंबर 23:59 UTC; 05:30 IST = नया दिन
    assert.equal(utcDay(Date.parse("2026-11-19T23:59:00Z")), "2026-11-19");
    assert.equal(utcDay(Date.parse("2026-11-20T00:00:00Z")), "2026-11-20");
  });

  it("/image/status: मालिक को आज की लगभग बची गिनती", async () => {
    const e = env({ AI: ai(async () => ({ image: "x" })) });
    const r = await body(await call(e, req("/image/status", { tok: await token(OWNER) })));
    assert.equal(r.status, 200);
    assert.equal(r.left_approx, 95);
    assert.equal(r.left_neurons, 10_000);
  });
});

describe("/image स्मार्ट चुनाव, fallback, बजट (7 दिसंबर 2026)", () => {
  const okAi = (seen) => ai(async (model, input) => (seen.push({ model, input }), { image: "iVBORw0KGgo" }));

  it("तीन श्रेणियाँ: साधारण = schnell, फ़ोटो जैसी = klein-4b (multipart, 1024), ड्राफ़्ट = schnell", async () => {
    const t = await token(OWNER);
    const run = async (words) => {
      const seen = [];
      const e = env({ AI: okAi(seen) });
      const r = await body(await call(e, img(t, "an english prompt", { user_words: words })));
      assert.equal(r.status, 200);
      return seen;
    };
    assert.equal((await run("एक बिल्ली की इमेज बनाओ"))[0].model, SCHNELL);
    const photo = await run("फ़ोटो जैसी असली दिखने वाली पहाड़ की तस्वीर बनाओ");
    assert.equal(photo.length, 1);
    assert.equal(photo[0].model, KLEIN);
    const f = await formOf(photo[0].input);
    assert.equal(f.width, "1024");
    assert.equal(f.height, "1024");
    assert.equal(f.prompt, `an english prompt, ${NO_TEXT}`);
    assert.equal((await run("लोगो का एक rough ड्राफ़्ट बना दो"))[0].model, SCHNELL);
  });

  it("नियम (बिना LLM): क्वालिटी/ड्राफ़्ट/साधारण, मॉडल का नाम, छोटी इमेज", () => {
    assert.deepEqual(classify("a photorealistic portrait, highly detailed"), { kind: "quality", small: false, forced: "" });
    assert.equal(classify("कलात्मक पेंटिंग बनाओ").kind, "quality");
    assert.equal(classify("quick draft of a logo").kind, "draft");
    assert.equal(classify("एक पेड़ की तस्वीर").kind, "plain");
    assert.deepEqual(modelOrder(classify("सुंदर फ़ोटो जैसी")), ["klein", "schnell"]);
    assert.deepEqual(modelOrder(classify("सादा ड्राफ़्ट")), ["schnell", "klein"]);
    assert.deepEqual(modelOrder(classify("klein से बनाओ एक साधारण बिल्ली")), ["klein", "schnell"]);
    assert.deepEqual(modelOrder(classify("schnell से बनाओ, बहुत detailed")), ["schnell", "klein"]);
    assert.equal(classify("छोटी इमेज बनाओ").small, true);
    assert.equal(classify("जल्दी वाली बना दो").small, true);
    assert.deepEqual(modelOrder(classify("छोटी इमेज")), ["klein", "schnell"]); // 512 सिर्फ़ klein, सबसे सस्ता
  });

  it("छोटी इमेज = 512x512, klein पर चौथाई Neurons (26.05)", async () => {
    const seen = [];
    const e = env({ AI: okAi(seen) });
    const c = ctx();
    const r = await body(await call(e, img(await token(OWNER), "a cat", { user_words: "छोटी इमेज बनाओ बिल्ली की" }), { ctx: c }));
    await c.flush();
    assert.equal(r.size, 512);
    assert.equal(seen[0].model, KLEIN);
    assert.equal((await formOf(seen[0].input)).width, "512");
    const n = await e.DB.prepare("SELECT neurons FROM image_neurons WHERE model = 'klein'").first();
    assert.equal(n.neurons, 26.05);
  });

  it("पहला मॉडल जानबूझकर फ़ेल (test_fail) = बिना पूछे अगला चलता है; timeout भी", async () => {
    const t = await token(OWNER);
    const seen = [];
    const e = env({ AI: okAi(seen) });
    const r = await body(await call(e, img(t, "a cat", { user_words: "photorealistic cat", test_fail: ["klein"] })));
    assert.equal(r.status, 200);
    assert.deepEqual(seen.map((x) => x.model), [SCHNELL]);
    // 4006 पहले पर, दूसरा ठीक
    const seen2 = [];
    const e2 = env({ AI: ai(async (m) => { seen2.push(m); if (m === SCHNELL) throw new Error("AiError: 4006: daily free allocation"); return { image: "/9j/x" }; }) });
    assert.equal((await call(e2, img(t, "a cat"))).status, 200);
    assert.deepEqual(seen2, [SCHNELL, KLEIN]);
  });

  it("बजट: बचे Neurons कम = अगला सस्ता; दोनों के लायक नहीं = 429 हिंदी संदेश, Cloudflare को कॉल नहीं", async () => {
    const t = await token(OWNER);
    const seen = [];
    const e = env({ AI: okAi(seen) });
    // 80 बचे: klein (104.2) नहीं, schnell (57.6) हाँ
    const r = await body(await call(e, img(t, "x", { user_words: "highly detailed portrait", test_left: 80 })));
    assert.equal(r.status, 200);
    assert.deepEqual(seen.map((x) => x.model), [SCHNELL]);
    seen.length = 0;
    const r2 = await body(await call(e, img(t, "x", { test_left: 20 })));
    assert.equal(r2.status, 429);
    assert.equal(r2.error, IMAGE_LIMIT_MSG);
    assert.equal(seen.length, 0);
  });

  it("बजट D1 से: आज के इमेज + Workers AI चैट Neurons घटते हैं", async () => {
    const t = await token(OWNER);
    const seen = [];
    const e = env({ AI: okAi(seen) });
    const day = utcDay(Date.now());
    await e.DB.prepare("INSERT INTO image_neurons (day, model, images, neurons) VALUES (?, 'klein', 90, 9378)").bind(day).run();
    await e.DB.prepare("INSERT INTO provider_daily (day, provider, requests, tokens, neurons) VALUES (?, 'dk', 5, 100, 600)").bind(day).run();
    const s = await body(await call(e, req("/image/status", { tok: t })));
    assert.equal(s.left_neurons, 22);
    assert.equal(s.left_approx, 0);
    assert.equal((await call(e, img(t, "a cat"))).status, 429);
    assert.equal(seen.length, 0);
  });

  it("इमेज में अक्षर: हिंदी/लंबा = बिना अक्षर + overlay_text (ऐप ऊपर लिखे); छोटा अंग्रेज़ी शब्द = klein + चेतावनी", async () => {
    const t = await token(OWNER);
    const seen = [];
    const e = env({ AI: okAi(seen) });
    const r = await body(await call(e, img(t, 'a diwali poster with "शुभ दीपावली" written', { user_words: 'दिवाली का पोस्टर बनाओ, उस पर "शुभ दीपावली" लिखा हो' })));
    assert.equal(r.overlay_text, "शुभ दीपावली");
    assert.equal(r.text_note, undefined);
    const p = seen[0].model === KLEIN ? (await formOf(seen[0].input)).prompt : seen[0].input.prompt;
    assert.ok(!p.includes("शुभ"));
    assert.ok(p.endsWith(NO_TEXT));
    seen.length = 0;
    const r2 = await body(await call(e, img(t, "a cafe sign", { user_words: 'कैफ़े का बोर्ड बनाओ जिस पर "OPEN" लिखा हो' })));
    assert.equal(r2.text_note, TEXT_NOTE);
    assert.equal(seen[0].model, KLEIN);
    assert.match((await formOf(seen[0].input)).prompt, /"OPEN"/);
    assert.deepEqual(textPlan("एक बिल्ली बनाओ"), { mode: "none", text: "" });
    assert.equal(textPlan("poster with the text \"a very long english sentence here\"").mode, "overlay");
    assert.equal(finalPrompt('sunset "hello"', { mode: "none" }), `sunset, ${NO_TEXT}`);
  });

  it("सिर्फ़ सस्ते मॉडल: config में महँगे/बंद मॉडल कभी नहीं", () => {
    const ids = Object.values(IMAGE_MODELS).map((m) => m.id);
    assert.deepEqual(ids, [SCHNELL, KLEIN]);
    for (const bad of [...IMAGE_BANNED, "stable-diffusion-xl"]) assert.ok(!ids.some((id) => id.includes(bad)), bad);
    assert.deepEqual(IMAGE_BANNED, ["phoenix-1.0", "lucid-origin", "flux-2-dev", "flux-2-klein-9b"]);
  });
});
