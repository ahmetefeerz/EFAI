'use strict';
// POST /v1/chat end to end with a fake provider: the wire contract the web and Android clients rely on.
process.env.SERVER_SECRET = 'x'.repeat(40);
for (const k of ['KV_REST_API_URL', 'KV_REST_API_TOKEN', 'UPSTASH_REDIS_REST_URL', 'UPSTASH_REDIS_REST_TOKEN', 'OPENROUTER_API_KEY', 'GEMINI_API_KEY']) delete process.env[k];
process.env.GROQ_API_KEY = 'mock-groq-key';
const test = require('node:test');
const assert = require('node:assert');
const { EventEmitter } = require('node:events');
const C = require('../lib/core');
const H = require('../lib/router/health');
const Q = require('../lib/router/quota');
const chat = require('../api/chat');
const router = require('../api/router');

const token = C.issueToken('web' + 'a'.repeat(32)).token;
const realFetch = globalThis.fetch;
test.beforeEach(() => { H.reset(); Q.reset(); });
test.afterEach(() => { globalThis.fetch = realFetch; });

function mockRes() {
  const r = new EventEmitter();
  Object.assign(r, { statusCode: 200, headers: {}, out: '', writableEnded: false, writableFinished: false });
  r.status = (c) => { r.statusCode = c; return r; };
  r.setHeader = (k, v) => { r.headers[k.toLowerCase()] = v; return r; };
  r.write = (t) => { r.out += t; return true; };
  r.end = (t) => { if (t) r.out += t; r.writableEnded = r.writableFinished = true; r.emit('close'); return r; };
  r.send = r.end;
  r.json = (o) => { r.setHeader('content-type', 'application/json'); return r.end(JSON.stringify(o)); };
  return r;
}
const mockReq = (body, headers = {}) => ({ method: 'POST', headers: { authorization: 'Bearer ' + token, 'x-forwarded-for': '192.0.2.1', ...headers }, body, socket: {} });
const events = (out) => out.trim().split('\n\n').map((b) => { const [e, d] = b.split('\n'); return [e.slice(7), JSON.parse(d.slice(6))]; });
const chunk = (o) => `data: ${JSON.stringify(o)}\n\n`;
const say = (t, end = true) => new Response(chunk({ choices: [{ delta: { content: t } }] }) + (end ? chunk({ choices: [{ delta: {}, finish_reason: 'stop' }] }) + 'data: [DONE]\n\n' : ''), { status: 200 });
const body = (text) => ({ messages: [{ role: 'user', content: text }], tier: 'fast', task: 'chat', stream: true });

test('SSE contract: meta, delta, done', async () => {
  globalThis.fetch = async () => say('Merhaba');
  const res = mockRes();
  await chat(mockReq(body('a')), res);
  assert.match(res.headers['content-type'], /text\/event-stream/);
  const ev = events(res.out);
  assert.deepEqual(ev.map((e) => e[0]), ['meta', 'delta', 'done']);
  assert.equal(ev[0][1].modelRole, 'fast');
  assert.equal(ev[1][1].text, 'Merhaba');
});

test('a dropped provider stream reaches the client as error, never done', async () => {
  globalThis.fetch = async () => say('yarım', false);
  const res = mockRes();
  await chat(mockReq(body('b')), res);
  assert.deepEqual(events(res.out).map((e) => e[0]), ['meta', 'delta', 'error']);
});

test('failure before the first token is a plain JSON error without upstream details', async () => {
  globalThis.fetch = async () => new Response('{"error":"secret upstream text mock-groq-key"}', { status: 500 });
  const res = mockRes();
  await chat(mockReq(body('c')), res);
  assert.equal(res.statusCode, 503);
  assert.equal(JSON.parse(res.out).code, 'UPSTREAM_UNAVAILABLE');
  assert.ok(!/secret|mock-/.test(res.out));
});

test('the same message sent twice at once makes one provider call', async () => {
  let n = 0, release;
  const gate = new Promise((r) => { release = r; });
  globalThis.fetch = async () => { n++; await gate; return say('tek'); };
  const r1 = mockRes(), r2 = mockRes();
  const first = chat(mockReq(body('d')), r1);
  await new Promise((r) => setTimeout(r, 20));
  await chat(mockReq(body('d')), r2);
  release();
  await first;
  assert.equal(n, 1);
  assert.equal(r2.statusCode, 429);
  assert.equal(events(r1.out).at(-1)[0], 'done');
});

test('a closed browser tab aborts the provider call', async () => {
  let aborted = false;
  globalThis.fetch = (u, init) => new Promise((_, rej) => init.signal.addEventListener('abort', () => { aborted = true; rej(new DOMException('x', 'AbortError')); }));
  const res = mockRes();
  const p = chat(mockReq(body('e')), res);
  await new Promise((r) => setTimeout(r, 20));
  res.emit('close');
  await p;
  assert.ok(aborted);
});

test('no session → 401 and no provider call', async () => {
  let n = 0;
  globalThis.fetch = async () => { n++; return say('x'); };
  const res = mockRes();
  await chat(mockReq(body('f'), { authorization: 'Bearer yanlis' }), res);
  assert.equal(res.statusCode, 401);
  assert.equal(n, 0);
});

test('/v1/router is hidden without the operator token and shows no key with it', async () => {
  const get = (auth) => ({ method: 'GET', headers: { authorization: auth, 'x-forwarded-for': '192.0.2.2' }, socket: {} });
  delete process.env.ROUTER_ADMIN_TOKEN;
  let res = mockRes();
  await router(get('Bearer '), res);
  assert.equal(res.statusCode, 404);
  process.env.ROUTER_ADMIN_TOKEN = 'mock-admin-'.padEnd(40, 'z');
  res = mockRes();
  await router(get('Bearer wrong'), res);
  assert.equal(res.statusCode, 404);
  res = mockRes();
  await router(get('Bearer ' + process.env.ROUTER_ADMIN_TOKEN), res);
  assert.equal(res.statusCode, 200);
  assert.ok(JSON.parse(res.out).serverVersion);
  assert.ok(!/mock-groq-key|mock-admin/.test(res.out));
});
