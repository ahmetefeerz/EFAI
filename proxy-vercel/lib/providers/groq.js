'use strict';
// Groq (OpenAI-compatible). Free plan: no billing unless the organisation upgrades to the paid
// Developer plan. Limits are per organisation and per model; every response carries them:
//   x-ratelimit-limit/remaining/reset-requests → requests per DAY, …-tokens → tokens per MINUTE
// (console.groq.com/docs/rate-limits, checked 2026-12-27).
const T = require('./types');
const { createAdapter } = require('./openaiCompat');
const env = require('./env');

function readRate(h, _status, now = Date.now()) {
  const r = {
    requests: { limit: T.num(T.header(h, 'x-ratelimit-limit-requests')), remaining: T.num(T.header(h, 'x-ratelimit-remaining-requests')), window: 'day' },
    tokens: { limit: T.num(T.header(h, 'x-ratelimit-limit-tokens')), remaining: T.num(T.header(h, 'x-ratelimit-remaining-tokens')), window: 'minute' },
    scope: 'model',
  };
  const rr = T.parseDuration(T.header(h, 'x-ratelimit-reset-requests'));
  const rt = T.parseDuration(T.header(h, 'x-ratelimit-reset-tokens'));
  if (rr != null) r.requests.resetAt = now + rr;
  if (rt != null) r.tokens.resetAt = now + rt;
  if (r.requests.remaining === undefined && r.tokens.remaining === undefined) return null;
  return r;
}

function readError(status, body, h, now) {
  if (status !== 429) return null;
  const rate = readRate(h, status, now);
  // Daily request quota used up: wait for its reset, not just a few seconds.
  if (rate && rate.requests.remaining === 0 && rate.requests.resetAt) return { untilMs: rate.requests.resetAt, scope: 'model' };
  if (/per day|tpd|rpd/i.test(body)) return { retryAfterMs: 15 * 60000, scope: 'model' };
  return null;
}

module.exports = createAdapter({
  name: 'groq',
  label: 'Groq',
  baseUrl: () => env.get('GROQ_BASE_URL', 'https://api.groq.com/openai/v1'),
  key: () => env.get('GROQ_API_KEY'),
  trainsOnFreePrompts: false,
  // Billing is an account setting the API cannot report; GROQ_TIER=paid makes every model paid.
  isFreeModel: () => env.get('GROQ_TIER', 'free') !== 'paid',
  tweakBody(b, req) {
    if (req.model.startsWith('openai/gpt-oss')) {
      b.reasoning_effort = req.tier === 'deep' || req.json ? 'medium' : 'low';
      b.include_reasoning = false;
      b.max_tokens += b.reasoning_effort === 'medium' ? 1200 : 400;
    } else if (req.model.startsWith('qwen/')) {
      // Qwen's default format writes its thinking into the answer inside <think> tags.
      const hard = req.tier === 'deep' || req.json;
      b.reasoning_effort = hard ? 'low' : 'none';
      b.reasoning_format = 'hidden';
      if (hard) b.max_tokens += 1200;
    }
  },
  readRate,
  readError,
});
module.exports.readRate = readRate;
