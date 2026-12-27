'use strict';
// OpenRouter (openrouter.ai/docs). Only model ids ending in ":free" are free; they never fall back
// to a paid endpoint. Free-model limits are per ACCOUNT (shared by every free model): 20 requests
// per minute and 50 per day while the account has bought fewer than 10 credits, 1000 per day after
// (openrouter.ai/docs/api-reference/limits, checked 2026-12-27). Successful responses carry no
// rate-limit headers; a 429 on the free limit carries X-RateLimit-Limit/Remaining/Reset (epoch ms).
//
// Privacy: OpenRouter keeps no prompts unless the account opts in. Some upstream providers may
// store data or train on it; we ask OpenRouter to route only to providers that do not
// (provider.data_collection = "deny") unless the operator allows it, and never for a request that
// carries a document or personal notes. A free model with no such endpoint then answers 404 and
// the router moves on.
const T = require('./types');
const { createAdapter } = require('./openaiCompat');
const env = require('./env');

function readRate(h) {
  const reqs = { limit: T.num(T.header(h, 'x-ratelimit-limit-requests')), remaining: T.num(T.header(h, 'x-ratelimit-remaining-requests')), window: 'minute' };
  const toks = { limit: T.num(T.header(h, 'x-ratelimit-limit-tokens')), remaining: T.num(T.header(h, 'x-ratelimit-remaining-tokens')), window: 'minute' };
  if (reqs.remaining === undefined && toks.remaining === undefined) return null;
  const rr = T.parseDuration(T.header(h, 'x-ratelimit-reset-requests'));
  const rt = T.parseDuration(T.header(h, 'x-ratelimit-reset-tokens'));
  if (rr != null) reqs.resetAt = Date.now() + rr;
  if (rt != null) toks.resetAt = Date.now() + rt;
  return { requests: reqs, tokens: toks, scope: 'model' };
}

function readError(status, body, h) {
  if (status !== 429) return null;
  const limit = T.num(T.header(h, 'x-ratelimit-limit'));
  const remaining = T.num(T.header(h, 'x-ratelimit-remaining'));
  const reset = T.num(T.header(h, 'x-ratelimit-reset'));
  // The free-model cap is account-wide: every :free model waits for the same reset.
  if (remaining === 0 && reset) return { untilMs: reset, scope: 'provider', kind: 'rate_limit', rate: { requests: { limit, remaining, resetAt: reset, window: limit && limit > 20 ? 'day' : 'minute' } } };
  return null;
}

module.exports = createAdapter({
  name: 'openrouter',
  label: 'OpenRouter',
  baseUrl: () => 'https://openrouter.ai/api/v1',
  key: () => env.get('OPENROUTER_API_KEY'),
  trainsOnFreePrompts: false,
  isFreeModel: (m) => m.endsWith(':free'),
  headers: () => ({ 'x-title': 'EfAi', 'http-referer': 'https://efeerzurum.com.tr' }),
  tweakBody(b, req) {
    const allow = env.flag('OPENROUTER_ALLOW_DATA_COLLECTION') && !req.sensitive;
    // Reasoning models think inside max_tokens; keep it short, hidden, and leave room for the answer.
    const hard = req.tier === 'deep' || req.json;
    b.reasoning = { effort: hard ? 'medium' : 'low', exclude: true };
    b.max_tokens += hard ? 3000 : 800;
    b.provider = { data_collection: allow ? 'allow' : 'deny', allow_fallbacks: true };
  },
  readRate,
  readError,
});
module.exports.readError = readError;
