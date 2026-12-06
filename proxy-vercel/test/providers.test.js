'use strict';
// Multi-provider routing. Each test file runs in its own process, so env set here is isolated.
process.env.SERVER_SECRET = 'x'.repeat(40);
process.env.GROQ_API_KEY = 'test-only-not-a-key';
process.env.OPENROUTER_API_KEY = 'test-only-not-a-key';
process.env.GEMINI_API_KEY = 'test-only-not-a-key';
process.env.MODELS_FAST = 'openai/gpt-oss-20b,openrouter:meta/llama-x:free,openrouter:meta/llama-x,gemini:gemini-flash,nvidia:some/model';
process.env.MODELS_DEEP = 'openai/gpt-oss-120b';
process.env.MODELS_STRUCTURED = 'openai/gpt-oss-120b';
process.env.MODELS_FALLBACK = 'cloudflare:@cf/meta/llama';
const test = require('node:test');
const assert = require('node:assert');
const PV = require('../lib/providers');
const C = require('../lib/core');

test('model refs: provider prefix, bare id is Groq, unknown prefix stays a Groq id', () => {
  assert.deepStrictEqual(PV.parseRef('openai/gpt-oss-20b'), { provider: 'groq', model: 'openai/gpt-oss-20b' });
  assert.deepStrictEqual(PV.parseRef('openrouter:meta/llama-x:free'), { provider: 'openrouter', model: 'meta/llama-x:free' });
  assert.deepStrictEqual(PV.parseRef('foo:bar'), { provider: 'groq', model: 'foo:bar' });
});

test('only free models of providers with a key; training providers need opt-in', () => {
  const fast = C.candidates('fast', 'chat').filter((c) => c.role === 'fast');
  assert.deepStrictEqual(fast.map((c) => `${c.provider}:${c.model}`), ['groq:openai/gpt-oss-20b', 'openrouter:meta/llama-x:free']);
  assert.ok(!PV.active('gemini'), 'Gemini trains on free prompts: off without ALLOW_TRAINING_PROVIDERS');
  assert.ok(!PV.active('nvidia'), 'no key');
  assert.ok(!PV.active('cloudflare'), 'no key/account');
  assert.strictEqual(C.roleAvailable('fallback'), false);
  assert.strictEqual(C.roleAvailable('fast'), true);
});

test('Groq-only reasoning options are not sent to other providers', () => {
  const msgs = [{ role: 'user', content: 'hi' }];
  const g = C.upstreamBody({ provider: 'groq', model: 'openai/gpt-oss-20b' }, msgs, { stream: true, json: false, tier: 'fast' });
  const o = C.upstreamBody({ provider: 'openrouter', model: 'openai/gpt-oss-20b:free' }, msgs, { stream: true, json: false, tier: 'fast' });
  assert.strictEqual(g.include_reasoning, false);
  assert.strictEqual(o.include_reasoning, undefined);
});
