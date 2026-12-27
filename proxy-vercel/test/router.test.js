'use strict';
// AI router with mocked provider HTTP: the real adapters, health, quota and failover code run
// against a fake fetch, so no API key and no network are needed. Run: node --test test/
process.env.SERVER_SECRET = 'x'.repeat(40);
const test = require('node:test');
const assert = require('node:assert');
const PV = require('../lib/providers/registry');
const T = require('../lib/providers/types');
const MR = require('../lib/router/modelRegistry');
const H = require('../lib/router/health');
const Q = require('../lib/router/quota');
const F = require('../lib/router/failover');
const R = require('../lib/router/aiRouter');
const store = require('../lib/router/store');
const gemini = require('../lib/providers/gemini');

const KEYS = { GROQ_API_KEY: 'mock-groq-key', OPENROUTER_API_KEY: 'mock-openrouter-key', GEMINI_API_KEY: 'mock-gemini-key', GEMINI_TIER: 'free', ALLOW_TRAINING_PROVIDERS: 'true' };
const EXTRA = ['MODELS_FAST', 'MODELS_DEEP', 'MODELS_STRUCTURED', 'MODELS_FALLBACK', 'PAID_MODELS', 'ALLOW_PAID_MODELS', 'GROQ_TIER', 'NVIDIA_API_KEY', 'ROUTER_FIRST_TOKEN_MS_FAST', 'ROUTER_MAX_ATTEMPTS', 'OPENROUTER_ALLOW_DATA_COLLECTION'];
function setup(only = ['groq', 'gemini', 'openrouter'], extra = {}) {
  for (const k of [...Object.keys(KEYS), ...EXTRA]) delete process.env[k];
  if (only.includes('groq')) process.env.GROQ_API_KEY = KEYS.GROQ_API_KEY;
  if (only.includes('openrouter')) process.env.OPENROUTER_API_KEY = KEYS.OPENROUTER_API_KEY;
  if (only.includes('gemini')) Object.assign(process.env, { GEMINI_API_KEY: KEYS.GEMINI_API_KEY, GEMINI_TIER: 'free', ALLOW_TRAINING_PROVIDERS: 'true' });
  Object.assign(process.env, extra);
  H.reset(); Q.reset(); MR.setCatalog(null);
}

// ---------------------------------------------------------------- mock provider HTTP

const enc = new TextEncoder();
const HOST = { groq: 'api.groq.com', gemini: 'generativelanguage.googleapis.com', openrouter: 'openrouter.ai' };

/** SSE answer. end: false = the connection drops without [DONE]/finish_reason. */
function answer(texts, { headers = {}, end = true, eol = '\n' } = {}) {
  const lines = texts.map((t) => `data: ${JSON.stringify({ choices: [{ delta: { content: t } }] })}`);
  if (end) { lines.push(`data: ${JSON.stringify({ choices: [{ delta: {}, finish_reason: 'stop' }], usage: { prompt_tokens: 9, completion_tokens: 3 } })}`, 'data: [DONE]'); }
  const body = lines.map((l) => l + eol + eol).join('');
  return () => new Response(new ReadableStream({ start(c) { for (let i = 0; i < body.length; i += 11) c.enqueue(enc.encode(body.slice(i, i + 11))); c.close(); } }), { status: 200, headers });
}
const fail = (status, body = '{}', headers = {}) => () => new Response(body, { status, headers });
/** Accepts the request but never sends a token; ends only when the router aborts. */
const hang = () => (signal) => new Response(new ReadableStream({ start(c) { signal.addEventListener('abort', () => { try { c.error(new Error('aborted')); } catch (e) { /* closed */ } }); } }), { status: 200 });

/** plan: { groq: [answer(..), fail(..)], … } one entry per call, the last repeats. */
function mockFetch(plan) {
  const calls = [];
  const f = async (url, init) => {
    const provider = Object.keys(HOST).find((p) => url.includes(HOST[p]));
    const body = JSON.parse(init.body);
    calls.push({ provider, model: body.model, body, auth: init.headers.authorization });
    const seq = plan[provider];
    if (!seq) throw new TypeError('fetch failed');
    const n = calls.filter((c) => c.provider === provider).length;
    return seq[Math.min(n, seq.length) - 1](init.signal);
  };
  f.calls = calls;
  return f;
}

function recorder() {
  const ev = [];
  return {
    ev,
    start: (m) => ev.push(['meta', m]), delta: (t) => ev.push(['delta', t]), done: (i) => ev.push(['done', i]),
    error: (c) => ev.push(['error', c]), complete: (t, r) => ev.push(['complete', t, r]), fail: (e) => ev.push(['fail', e]), aborted: () => ev.push(['aborted']),
    text: () => ev.filter((e) => e[0] === 'delta').map((e) => e[1]).join(''),
    names: () => ev.map((e) => e[0]).filter((n, i, a) => !(n === 'delta' && a[i - 1] === 'delta')),
  };
}
const ask = (over = {}) => ({ messages: [{ role: 'user', content: 'Kara delik nedir?' }], tier: 'fast', task: 'chat', json: false, stream: true, sensitive: false, ...over });
const providersOf = (f) => f.calls.map((c) => c.provider);

// ---------------------------------------------------------------- each provider answers

for (const p of ['gemini', 'groq', 'openrouter']) {
  test(`${p} answers: one call, streamed text, done after the provider finished`, async () => {
    setup([p]);
    const f = mockFetch({ [p]: [answer(['Mer', 'haba'])] });
    const s = recorder();
    await R.routeChat(ask(), s, { fetch: f });
    assert.deepEqual(s.names(), ['meta', 'delta', 'done']);
    assert.equal(s.text(), 'Merhaba');
    assert.equal(f.calls.length, 1);
    assert.equal(f.calls[0].auth, 'Bearer ' + KEYS[p.toUpperCase() + '_API_KEY']);
    const ref = `${p}:${f.calls[0].model}`;
    assert.ok(H.view(ref).okAt > 0 && H.view(ref).firstTokenMs != null);
  });
}

test('CRLF streams and bytes split anywhere are read the same', async () => {
  setup(['groq']);
  const f = mockFetch({ groq: [answer(['a', 'b', 'ç'], { eol: '\r\n' })] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.equal(s.text(), 'abç');
  assert.equal(s.ev.at(-1)[0], 'done');
});

// ---------------------------------------------------------------- failover before the first token

test('Gemini quota used up → next provider answers; Gemini model rests until midnight Pacific', async () => {
  setup();
  const body = JSON.stringify([{ error: { code: 429, status: 'RESOURCE_EXHAUSTED', details: [{ '@type': 'type.googleapis.com/google.rpc.QuotaFailure', violations: [{ quotaId: 'GenerateRequestsPerDayPerProjectPerModel-FreeTier' }] }, { '@type': 'type.googleapis.com/google.rpc.RetryInfo', retryDelay: '31s' }] } }]);
  const f = mockFetch({ gemini: [fail(429, body)], groq: [answer(['ok'])] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.deepEqual(providersOf(f), ['gemini', 'groq']);
  assert.equal(s.text(), 'ok');
  assert.deepEqual(s.names(), ['meta', 'delta', 'done'], 'the user sees one clean answer');
  const until = H.restingUntil('gemini:' + f.calls[0].model, 'gemini');
  assert.ok(Math.abs(until - gemini.nextPacificMidnight()) < 5000);
});

test('Gemini per-minute quota uses the retryDelay it reports', () => {
  const e = gemini.readError(429, '{"error":{"details":[{"retryDelay":"31s"},{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]}}', null, 0);
  assert.equal(e.retryAfterMs, 31000);
});

test('Groq 429 with Retry-After → failover, and Groq model waits at least that long', async () => {
  setup(['groq', 'openrouter']);
  const f = mockFetch({ groq: [fail(429, '{}', { 'retry-after': '40' })], openrouter: [answer(['yedek'])] });
  const s = recorder();
  const t0 = Date.now();
  await R.routeChat(ask(), s, { fetch: f });
  assert.equal(s.text(), 'yedek');
  const ref = 'groq:' + f.calls[0].model;
  assert.equal(f.calls[0].provider, 'groq');
  assert.ok(H.restingUntil(ref, 'groq') >= t0 + 40000);
  assert.equal(H.view(ref).lastStatus, 429);
});

test('invalid key (401) rests the whole provider and never retries its other models', async () => {
  setup(['groq', 'openrouter']);
  const f = mockFetch({ groq: [fail(401, '{"error":"invalid api key mock-groq-key"}')], openrouter: [answer(['tamam'])] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.equal(providersOf(f).filter((p) => p === 'groq').length, 1);
  assert.equal(s.text(), 'tamam');
  assert.ok(H.restingUntil('groq:openai/gpt-oss-120b', 'groq') > Date.now() + 20 * 60000);
});

test('provider timeout before the first token → failover', async () => {
  setup(['groq', 'openrouter'], { ROUTER_FIRST_TOKEN_MS_FAST: '2000' });
  const f = mockFetch({ groq: [hang()], openrouter: [answer(['geldi'])] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.equal(s.text(), 'geldi');
  assert.equal(H.view('groq:' + f.calls[0].model).lastKind, 'timeout');
});

test('5xx and network errors fail over too', async () => {
  setup(['groq', 'openrouter']);
  const f = mockFetch({ groq: [fail(503)], openrouter: [answer(['x'])] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.equal(s.text(), 'x');
  setup(['groq', 'openrouter']);
  const f2 = mockFetch({ openrouter: [answer(['y'])] });
  const s2 = recorder();
  await R.routeChat(ask(), s2, { fetch: f2 });
  assert.equal(s2.text(), 'y');
  assert.equal(H.view('groq:' + f2.calls[0].model).lastKind, 'network');
});

test('every provider fails → one honest error, at most ROUTER_MAX_ATTEMPTS calls', async () => {
  setup(undefined, { ROUTER_MAX_ATTEMPTS: '3' });
  const f = mockFetch({ groq: [fail(500)], gemini: [fail(500)], openrouter: [fail(500)] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.equal(s.ev.length, 1);
  const [status, code] = s.ev[0][1];
  assert.deepEqual([status, code], [503, 'UPSTREAM_UNAVAILABLE']);
  assert.ok(f.calls.length <= 3);
  setup(['groq']);
  const s2 = recorder();
  await R.routeChat(ask(), s2, { fetch: mockFetch({ groq: [fail(429, '{}', { 'retry-after': '12' })] }) });
  assert.equal(s2.ev[0][1][1], 'QUOTA_EXHAUSTED');
  assert.ok(s2.ev[0][1][3] >= 1);
});

test('under load the attempts are spread over providers until a free model answers', async () => {
  setup(['groq', 'openrouter']);
  const busy = fail(429, '{}');
  const f = mockFetch({ groq: [busy, answer(['sonunda'])], openrouter: [busy] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.deepEqual(providersOf(f), ['groq', 'openrouter', 'groq']);
  assert.equal(s.text(), 'sonunda');
  assert.deepEqual(s.names(), ['meta', 'delta', 'done']);
});

test('fast chat asks Qwen first; gpt-oss-20b is its backup on Groq', async () => {
  setup(['groq']);
  const f = mockFetch({ groq: [fail(429, '{}'), answer(['yedek'])] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.deepEqual(f.calls.map((c) => c.model), ['qwen/qwen3.8-27b', 'openai/gpt-oss-20b']);
  assert.equal(s.text(), 'yedek');
  setup();
  const plan = R.plan({ tier: 'fast', task: 'chat', json: false, stream: true, sensitive: true, tokens: 50 });
  assert.equal(plan.candidates[0].model, 'qwen/qwen3.8-27b', 'also ahead of OpenRouter when Gemini is not allowed');
  assert.equal(R.plan({ tier: 'deep', task: 'chat', json: false, stream: true, sensitive: true, tokens: 50 }).candidates[0].model, 'openai/gpt-oss-120b', 'deep mode is unchanged');
});

test('Qwen on Groq is told to keep its thinking out of the answer', () => {
  setup(['groq']);
  const b = PV.adapter('groq').body({ model: 'qwen/qwen3.8-27b', messages: [], stream: true, json: false, tier: 'fast', maxTokens: 1200 });
  assert.equal(b.reasoning_format, 'hidden');
  assert.equal(b.include_reasoning, undefined, 'the two options exclude each other');
});

test('the same request is never sent twice to one model', async () => {
  setup(undefined, { ROUTER_MAX_ATTEMPTS: '6' });
  const f = mockFetch({ groq: [fail(500)], gemini: [fail(500)], openrouter: [fail(500)] });
  await R.routeChat(ask(), recorder(), { fetch: f });
  const refs = f.calls.map((c) => `${c.provider}:${c.model}`);
  assert.equal(new Set(refs).size, refs.length);
});

// ---------------------------------------------------------------- after the first token

test('a break mid-answer ends with error, not done, and no other model continues it', async () => {
  setup(['groq', 'openrouter']);
  const f = mockFetch({ groq: [answer(['Yarım ', 'cüm'], { end: false })], openrouter: [answer(['başka'])] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.deepEqual(s.names(), ['meta', 'delta', 'error']);
  assert.equal(s.text(), 'Yarım cüm');
  assert.equal(f.calls.length, 1);
  assert.equal(H.view('groq:' + f.calls[0].model).lastKind, 'stream_interrupted');
});

test('the user cancels: the provider call is aborted, nothing is retried or blamed', async () => {
  setup(['groq', 'openrouter']);
  const ac = new AbortController();
  const f = mockFetch({ groq: [hang()], openrouter: [answer(['istenmeyen'])] });
  const s = recorder();
  const p = R.routeChat(ask({ signal: ac.signal }), s, { fetch: f });
  await new Promise((r) => setTimeout(r, 30));
  ac.abort();
  await p;
  assert.deepEqual(s.ev, [['aborted']]);
  assert.equal(f.calls.length, 1);
  assert.equal(H.restingUntil('groq:' + f.calls[0].model, 'groq'), 0);
});

// ---------------------------------------------------------------- quota, recovery, removed models

test('Groq headers are kept as verified quota; an exhausted daily quota blocks until its reset', async () => {
  setup(['groq']);
  const headers = { 'x-ratelimit-limit-requests': '100', 'x-ratelimit-remaining-requests': '0', 'x-ratelimit-reset-requests': '1h2m', 'x-ratelimit-limit-tokens': '8000', 'x-ratelimit-remaining-tokens': '7000', 'x-ratelimit-reset-tokens': '7.66s' };
  const f = mockFetch({ groq: [answer(['1'], { headers })] });
  await R.routeChat(ask(), recorder(), { fetch: f });
  const ref = 'groq:' + f.calls[0].model;
  const v = Q.snapshot().verified[ref];
  assert.equal(v.requests.limit, 100);
  assert.equal(v.tokens.remaining, 7000);
  const q = { tier: 'fast', task: 'chat', json: false, stream: true, sensitive: false, tokens: 50 };
  assert.ok(!R.plan(q).candidates.some((c) => c.ref === ref), 'used up now');
  assert.ok(R.plan(q, Date.now() + 63 * 60000).candidates.some((c) => c.ref === ref), 'back after the reset');
});

test('estimates are labelled estimates and only lower the rank', () => {
  setup(['groq']);
  for (let i = 0; i < 9; i++) Q.noteRequest('groq:openai/gpt-oss-20b', 100);
  const c = Q.check('groq:openai/gpt-oss-20b', 'groq', 100, MR.meta('groq:openai/gpt-oss-20b').docLimits);
  assert.equal(c.ok, true);
  assert.equal(c.basis, 'estimated');
  assert.ok(c.pressure >= 0.9);
});

test('a model that no longer exists rests for hours; one missing from the OpenRouter catalog is skipped', async () => {
  setup(['openrouter']);
  const f = mockFetch({ openrouter: [fail(404, '{"error":{"message":"No endpoints found"}}'), answer(['diğer model'])] });
  const s = recorder();
  await R.routeChat(ask(), s, { fetch: f });
  assert.equal(s.text(), 'diğer model');
  assert.ok(H.restingUntil('openrouter:' + f.calls[0].model, 'openrouter') > Date.now() + 4 * 3600e3);
  setup(['openrouter']);
  MR.setCatalog(['google/gemma-4-31b-it:free']);
  const q = { tier: 'fast', task: 'chat', json: false, stream: true, sensitive: false, tokens: 50 };
  assert.deepEqual(R.plan(q).candidates.map((c) => c.model), ['google/gemma-4-31b-it:free']);
});

test('a provider comes back after its rest, and a success clears its record', async () => {
  setup(['groq']);
  H.recordFailure('groq:openai/gpt-oss-20b', 'groq', new T.ProviderError('server', { status: 502 }), 0);
  const q = { tier: 'fast', task: 'chat', json: false, stream: true, sensitive: false, tokens: 50 };
  assert.ok(!R.plan(q, 1000).candidates.some((c) => c.ref === 'groq:openai/gpt-oss-20b'));
  assert.ok(R.plan(q, 10 * 60000).candidates.some((c) => c.ref === 'groq:openai/gpt-oss-20b'));
  H.recordSuccess('groq:openai/gpt-oss-20b', 'groq', { latencyMs: 500, firstTokenMs: 200 }, 10 * 60000);
  assert.equal(H.view('groq:openai/gpt-oss-20b').streak, 0);
});

test('waits double with each failure in a row, stay within the cap and honour Retry-After', () => {
  const half = () => 0.5; // no jitter
  const w = [0, 1, 2, 20].map((n) => F.cooldownFor({ kind: 'server' }, n, 0, half).until);
  assert.deepEqual(w, [10e3, 20e3, 40e3, 300e3]);
  assert.equal(F.cooldownFor({ kind: 'server', retryAfterMs: 90000 }, 0, 0, half).until, 90000);
  assert.equal(F.cooldownFor({ kind: 'aborted' }, 3, 0).until, 0);
});

// ---------------------------------------------------------------- choosing models, never paying

test('Fast picks a fast model first, Deep a strong one', () => {
  setup();
  const q = { task: 'chat', json: false, stream: true, sensitive: false, tokens: 50 };
  const fast = R.plan({ ...q, tier: 'fast' }).candidates[0];
  const deep = R.plan({ ...q, tier: 'deep' }).candidates[0];
  assert.equal(fast.meta.speed, 3);
  assert.equal(deep.meta.quality, 3);
  assert.equal(deep.role, 'deep');
});

test('measured latency and errors move a model down the list', () => {
  setup(['groq']);
  const q = { tier: 'fast', task: 'chat', json: false, stream: true, sensitive: false, tokens: 50 };
  const top = R.plan(q).candidates[0].ref;
  for (let i = 0; i < 4; i++) H.recordSuccess(top, 'groq', { latencyMs: 30000, firstTokenMs: 14000 });
  H.recordFailure(top, 'groq', new T.ProviderError('bad_output'));
  assert.notEqual(R.plan(q).candidates[0].ref, top);
});

test('no paid model can be chosen by default, in any role or tier', () => {
  setup(undefined, { NVIDIA_API_KEY: 'mock-nvidia-key', MODELS_DEEP: 'nvidia:some/model,gemini:gemini-4-carbon,openrouter:openai/gpt-x,groq:openai/gpt-oss-120b,openrouter:z-ai/glm-5.3:free', PAID_MODELS: 'openai/gpt-oss-120b' });
  for (const tier of ['fast', 'deep']) for (const task of ['chat', 'quiz']) {
    for (const c of R.plan({ tier, task, json: task === 'quiz', stream: task !== 'quiz', sensitive: false, tokens: 50 }).candidates) {
      assert.ok(R.isFreeRef(MR.meta(c.ref)), c.ref);
      assert.ok(!['nvidia:some/model', 'gemini:gemini-4-carbon', 'openrouter:openai/gpt-x', 'groq:openai/gpt-oss-120b'].includes(c.ref), c.ref);
    }
  }
  assert.equal(R.plan({ tier: 'deep', task: 'chat', json: false, stream: true, sensitive: false, tokens: 50 }).candidates[0].ref, 'openrouter:z-ai/glm-5.3:free');
});

test('a key declared as paid tier is not used for free routing', () => {
  setup(['groq'], { GROQ_TIER: 'paid' });
  assert.equal(R.plan({ tier: 'fast', task: 'chat', json: false, stream: true, sensitive: false, tokens: 50 }).candidates.length, 0);
  setup(['gemini']);
  process.env.GEMINI_TIER = 'paid';
  assert.equal(R.configured(), false);
});

// ---------------------------------------------------------------- privacy

test('documents and personal notes never reach a provider that trains on free prompts', async () => {
  setup();
  const q = { tier: 'fast', task: 'chat', json: false, stream: true, tokens: 50 };
  assert.ok(R.plan({ ...q, sensitive: false }).candidates.some((c) => c.provider === 'gemini'));
  assert.ok(!R.plan({ ...q, sensitive: true }).candidates.some((c) => c.provider === 'gemini'));
  const f = mockFetch({ openrouter: [answer(['x'])] });
  process.env.OPENROUTER_ALLOW_DATA_COLLECTION = 'true';
  delete process.env.GROQ_API_KEY;
  await R.routeChat(ask({ sensitive: true }), recorder(), { fetch: f });
  assert.equal(f.calls[0].body.provider.data_collection, 'deny');
});

test('Gemini stays off until the tier is declared and training is allowed', () => {
  setup(['gemini']);
  delete process.env.GEMINI_TIER;
  assert.equal(PV.inactiveReason('gemini'), 'tier_not_declared');
  process.env.GEMINI_TIER = 'free';
  delete process.env.ALLOW_TRAINING_PROVIDERS;
  assert.equal(PV.inactiveReason('gemini'), 'training_not_allowed');
});

test('free Gemini is not offered to users in the EEA, Switzerland or the UK', () => {
  setup();
  const q = { tier: 'fast', task: 'chat', json: false, stream: true, sensitive: false, tokens: 50 };
  const has = (country) => R.plan({ ...q, country }).candidates.some((c) => c.provider === 'gemini');
  assert.deepEqual(['TR', 'US', 'DE', 'CH', 'GB', 'NO'].map(has), [true, true, false, false, false, false]);
});

test('a refused Gemini key rests all of Gemini, and only a fixed reason code is logged', async () => {
  setup();
  const lines = [];
  const orig = console.log;
  console.log = (l) => lines.push(l);
  const f = mockFetch({ gemini: [fail(403, '{"error":{"status":"PERMISSION_DENIED","message":"Your API key was reported as leaked. GIZLI"}}')], groq: [answer(['ok'])] });
  try { await R.routeChat(ask(), recorder(), { fetch: f }); } finally { console.log = orig; }
  assert.deepEqual(providersOf(f), ['gemini', 'groq']);
  assert.ok(H.restingUntil('gemini:gemini-helium', 'gemini') > Date.now());
  assert.match(lines[0], /reason=key_leaked/);
  assert.ok(!/GIZLI/.test(lines.join()));
});

test('logs carry no key and no prompt', async () => {
  setup(['groq', 'openrouter']);
  const lines = [];
  const orig = console.log;
  console.log = (l) => lines.push(l);
  try {
    await R.routeChat(ask({ messages: [{ role: 'user', content: 'GIZLI-SORU' }] }), recorder(), { fetch: mockFetch({ groq: [fail(401, 'mock-groq-key GIZLI-SORU')], openrouter: [answer(['GIZLI-CEVAP'])] }) });
  } finally { console.log = orig; }
  assert.ok(lines.length >= 2);
  assert.ok(!/GIZLI|mock-/.test(lines.join('\n')), lines.join('\n'));
  assert.equal(R.mask('Bearer mock-groq-key'), 'Bearer ***');
});

// ---------------------------------------------------------------- structured (non-stream) answers

test('structured answers: invalid JSON from one model → next model', async () => {
  setup(['groq']);
  const json = (t) => () => new Response(JSON.stringify({ choices: [{ message: { content: t }, finish_reason: 'stop' }] }), { status: 200 });
  const f = mockFetch({ groq: [json('üzgünüm'), json('```json\n{"title":"Plan"}\n```')] });
  const s = recorder();
  await R.routeChat(ask({ task: 'plan', json: true, stream: false }), s, { fetch: f });
  assert.equal(s.ev[0][0], 'complete');
  assert.equal(s.ev[0][1], '{"title":"Plan"}');
  assert.equal(f.calls[0].body.response_format.type, 'json_object');
});

test('shared state: another instance learns rest periods and verified quota from the store', async () => {
  setup(['groq', 'openrouter']);
  const hash = new Map();
  store.use(async (cmds) => cmds.map(([op, , ...a]) => {
    if (op === 'HSET') { for (let i = 0; i < a.length; i += 2) hash.set(a[i], a[i + 1]); return { result: 1 }; }
    return { result: op === 'HGETALL' ? [...hash].flat() : 1 };
  }));
  try {
    const headers = { 'retry-after': '120', 'x-ratelimit-limit-requests': '100', 'x-ratelimit-remaining-requests': '40', 'x-ratelimit-reset-requests': '1h' };
    const f = mockFetch({ groq: [fail(429, 'GIZLI', headers)], openrouter: [answer(['ok'])] });
    await R.routeChat(ask(), recorder(), { fetch: f });
    const ref = 'groq:' + f.calls[0].model;
    assert.ok(!/GIZLI|Kara delik|mock-/.test([...hash.values()].join()), 'no prompt, body or key is stored');
    H.reset(); Q.reset(); // a fresh instance
    assert.equal(H.restingUntil(ref, 'groq'), 0);
    await store.sync();
    assert.ok(H.restingUntil(ref, 'groq') > Date.now() + 100000);
    assert.equal(Q.snapshot().verified[ref].requests.remaining, 40);
  } finally { store.use(null); }
});

test('reasoning room, honest technology note for Gemini, caller messages untouched', () => {
  setup();
  const messages = [{ role: 'system', content: 'S' }, { role: 'user', content: 'u' }];
  const req = { model: 'gemini-helium', messages, stream: true, json: false, tier: 'fast', maxTokens: 1200 };
  const g = PV.adapter('gemini').body(req);
  assert.ok(g.max_tokens > 1200 && /Gemini API/.test(g.messages[0].content));
  assert.equal(messages[0].content, 'S');
  assert.equal(PV.adapter('openrouter').body({ ...req, model: 'x:free' }).reasoning.exclude, true);
});

test('durations and Retry-After dates are read', () => {
  assert.equal(T.parseDuration('2m59.56s'), 179560);
  assert.equal(T.parseDuration('7.66s'), 7660);
  assert.equal(T.parseDuration('120ms'), 120);
  assert.equal(T.parseDuration('1h2m'), 3720000);
  assert.equal(T.retryAfterMs({ 'retry-after': '3' }), 3000);
  assert.equal(T.retryAfterMs({ 'retry-after': new Date(10000).toUTCString() }, 4000), 6000);
});
