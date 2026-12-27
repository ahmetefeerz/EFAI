'use strict';
// Shared router state. Vercel runs several short-lived instances, so what one of them learns
// (rest periods, latency, error rate, provider-reported quota) is kept in one hash in the KV store
// and read back by the others. Without a KV store the router simply works per instance.
//
// Cost: one HGETALL at most every 20 s per instance and one HSET per answered request. Last write
// wins; the numbers steer model choice and need no exact accounting. Never prompts, answers, keys.
// New keys and settings only take effect with a new deployment, so each deployment starts clean: a
// provider that was resting because of a bad key is tried again right after the key was replaced.
const KEY = 'rt:state:v1:' + (process.env.VERCEL_DEPLOYMENT_ID || 'local');
const SYNC_EVERY_MS = 20e3;
const KEEP_SEC = 3 * 86400;

let kv = null; // async (commands[][]) => [{result}] | null, set by the API handlers
let loadedAt = 0;
const parts = {}; // name → { dump(key) → object|undefined, load(key, object) }

const use = (fn) => { kv = fn; };
const register = (name, part) => { parts[name] = part; };

async function sync(now = Date.now()) {
  if (!kv || now - loadedAt < SYNC_EVERY_MS) return;
  loadedAt = now;
  try {
    const r = await kv([['HGETALL', KEY]]);
    const flat = (r && r[0] && r[0].result) || [];
    for (let i = 0; i + 1 < flat.length; i += 2) {
      let v = null;
      try { v = JSON.parse(flat[i + 1]); } catch (e) { continue; }
      for (const [name, part] of Object.entries(parts)) if (v && v[name]) part.load(flat[i], v[name], now);
    }
  } catch (e) { /* store unreachable: keep the local view */ }
}

/** Writes the state of the given keys (model refs and "p:<provider>"). Awaited so a frozen instance does not lose it. */
async function save(keys) {
  if (!kv || !keys.length) return;
  const args = [];
  for (const k of new Set(keys)) {
    const v = {};
    for (const [name, part] of Object.entries(parts)) { const d = part.dump(k); if (d) v[name] = d; }
    if (Object.keys(v).length) args.push(k, JSON.stringify(v));
  }
  if (!args.length) return;
  try { await kv([['HSET', KEY, ...args], ['EXPIRE', KEY, String(KEEP_SEC)]]); } catch (e) { /* best effort */ }
}

const reset = () => { loadedAt = 0; };

module.exports = { use, register, sync, save, reset };
