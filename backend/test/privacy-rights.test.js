// 7 दिसंबर 2026 (मालिक, निजता): "मेरा डेटा" देखो / मिटाओ - सिर्फ़ अपना, दूसरे का कभी नहीं.
import assert from "node:assert/strict";
import { afterEach, describe, it } from "node:test";
import { handle } from "../src/index.js";
import { clearLevelCache } from "../src/license.js";
import { errorResponse } from "../src/util.js";
import { KEYS, ctx, env, req, token } from "./helpers.js";

const call = async (e, r) => {
  try { return await handle(r, e, ctx(), { auth: { keys: KEYS } }); } catch (err) { return errorResponse(err); }
};
afterEach(() => clearLevelCache());

function seed(e) {
  const d = e.DB.db;
  for (const uid of ["u1", "u2"]) {
    d.run("INSERT INTO usage (uid, day, voice_seconds, chat_count) VALUES (?, '2026-12-07', 30, 4)", [uid]);
    d.run("INSERT INTO live_grants (uid, until_ms) VALUES (?, 99)", [uid]);
    d.run("INSERT INTO license_uses (key_id, uid, activated_at) VALUES ('k', ?, 1)", [uid]);
    d.run("INSERT INTO tasks (id, owner, title, status, created_at, updated_at) VALUES (?, ?, 't', 'done', 1, 1)", ["t-" + uid, uid]);
  }
}
const count = (e, sql) => e.DB.db.exec(sql)[0].values[0][0];

describe("निजता: मेरा डेटा", () => {
  it("बिना login = 401", async () => {
    assert.equal((await call(env(), req("/me/data"))).status, 401);
    assert.equal((await call(env(), req("/me/delete", { method: "POST", body: { confirm: "DELETE" } }))).status, 401);
  });

  it("/me/data = सिर्फ़ अपना डेटा", async () => {
    const e = env(); seed(e);
    const r = await call(e, req("/me/data", { tok: await token({ sub: "u1" }) }));
    assert.equal(r.status, 200);
    const b = await r.json();
    assert.equal(b.uid, "u1");
    assert.equal(b.data.usage.length, 1);
    assert.equal(b.data.usage[0].chat_count, 4);
    assert.equal(b.data.licenses.length, 1);
    assert.equal(b.data.live_grants.length, 1);
    assert.equal(b.data.tasks.length, 1);
    assert.ok(!JSON.stringify(b).includes("u2"));
    assert.ok(!JSON.stringify(b).includes("key_hash"));
  });

  it("/me/delete बिना confirm = 400, कुछ नहीं मिटा", async () => {
    const e = env(); seed(e);
    const r = await call(e, req("/me/delete", { method: "POST", tok: await token({ sub: "u1" }), body: {} }));
    assert.equal(r.status, 400);
    assert.equal(count(e, "SELECT COUNT(*) FROM usage"), 2);
  });

  it("/me/delete = अपना सब मिटा, दूसरे का बचा", async () => {
    const e = env(); seed(e);
    const r = await call(e, req("/me/delete", { method: "POST", tok: await token({ sub: "u1" }), body: { confirm: "DELETE" } }));
    assert.equal(r.status, 200);
    assert.deepEqual((await r.json()).deleted, { usage: 1, licenses: 1, live_grants: 1, tasks: 1 });
    for (const [t, col] of [["usage", "uid"], ["license_uses", "uid"], ["live_grants", "uid"], ["tasks", "owner"]]) {
      assert.equal(count(e, `SELECT COUNT(*) FROM ${t} WHERE ${col} = 'u1'`), 0, t);
      assert.equal(count(e, `SELECT COUNT(*) FROM ${t} WHERE ${col} = 'u2'`), 1, t);
    }
  });
});
