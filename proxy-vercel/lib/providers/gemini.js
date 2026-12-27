'use strict';
// Google Gemini through its OpenAI-compatible endpoint (ai.google.dev/gemini-api/docs/openai).
//
// Billing: a key from a project WITHOUT billing uses the free tier; the same key in a project WITH
// billing is charged. The API cannot tell us which, so the operator must say GEMINI_TIER=free;
// without it Gemini stays off (paid use is never switched on by default).
//
// Privacy: on the free tier ("Unpaid Services") Google uses prompts and answers to improve its
// products, human reviewers may read them, and Google asks not to send sensitive, confidential or
// personal information (ai.google.dev/gemini-api/terms, checked 2026-12-27). So Gemini also needs
// ALLOW_TRAINING_PROVIDERS=true, and the router never sends it a request that carries a document or
// the user's personal notes.
//
// Region: the same terms allow only Paid Services for users in the EEA, Switzerland and the UK, so
// requests from there skip Gemini while the key is on the free tier.
//
// Limits: per project and per model, shown only in AI Studio; no rate-limit headers. A 429 body
// carries RetryInfo.retryDelay and the quota id (…PerDay… / …PerMinute…). Daily quotas reset at
// midnight Pacific time.
const { createAdapter } = require('./openaiCompat');
const env = require('./env');

/** Next 00:00 in America/Los_Angeles, as epoch ms. */
function nextPacificMidnight(now = Date.now()) {
  const f = new Intl.DateTimeFormat('en-US', { timeZone: 'America/Los_Angeles', hourCycle: 'h23', hour: 'numeric', minute: 'numeric', second: 'numeric' });
  const p = Object.fromEntries(f.formatToParts(new Date(now)).map((x) => [x.type, x.value]));
  const since = ((+p.hour * 60 + +p.minute) * 60 + +p.second) * 1000;
  return now - since + 86400000;
}

const PAID_ONLY = new Set('AT BE BG HR CY CZ DK EE FI FR DE GR HU IE IT LV LT LU MT NL PL PT RO SK SI ES SE IS LI NO CH GB'.split(' '));

/** Why Google refused the key: a fixed code, so nothing from the response text reaches the logs. */
const REASONS = [
  [/reported as leaked/i, 'key_leaked'],
  [/FREE_TIER_VERIFICATION_REQUIRED/, 'verification_required'],
  [/SERVICE_DISABLED|has not been used in project|it is disabled/i, 'api_disabled'],
  [/API_KEY_SERVICE_BLOCKED|API_KEY_[A-Z_]*_BLOCKED|requests? to this api .* (are|is) blocked/i, 'key_restricted'],
  [/project has been denied access|CONSUMER_SUSPENDED/i, 'project_denied'],
  [/billing|payment/i, 'billing'],
  [/location is not supported/i, 'location'],
  [/PERMISSION_DENIED/, 'permission_denied'],
];
const reasonOf = (body) => (REASONS.find(([re]) => re.test(body)) || [null, 'other'])[1];

function readError(status, body, _h, now = Date.now()) {
  // Key and project problems hit every Gemini model alike: rest the provider, not one model at a time.
  if (status === 401 || status === 403) return { scope: 'provider', reason: reasonOf(body) };
  if (status === 400 && /API_KEY_INVALID|api key not valid/i.test(body)) return { kind: 'auth', scope: 'provider', reason: 'key_invalid' };
  if (status !== 429 && !/RESOURCE_EXHAUSTED/.test(body)) return null;
  const m = /"retryDelay"\s*:\s*"(\d+(?:\.\d+)?)s"/.exec(body);
  if (/PerDay/i.test(body)) return { kind: 'rate_limit', untilMs: nextPacificMidnight(now), scope: 'model' };
  return { kind: 'rate_limit', retryAfterMs: m ? Math.ceil(parseFloat(m[1]) * 1000) : null, scope: 'model' };
}

const NOTE = "\n\nTechnology note for this answer: it is generated with Google's Gemini API through EfAi's own server. If the user explicitly asks about the underlying technology, say this instead of naming open-source models.";

const FREE = () => env.get('GEMINI_TIER') === 'free';

module.exports = createAdapter({
  name: 'gemini',
  label: 'Google Gemini',
  baseUrl: () => 'https://generativelanguage.googleapis.com/v1beta/openai',
  key: () => (env.get('GEMINI_TIER') ? env.get('GEMINI_API_KEY') : ''),
  trainsOnFreePrompts: true,
  // Per-model free status lives in the model registry; this only says whether the key is on the free tier.
  isFreeModel: FREE,
  blocksCountry: (c) => FREE() && PAID_ONLY.has(c),
  tweakBody(b, req) {
    // Thinking cannot be turned off and its tokens count against max_tokens: leave room for it.
    const hard = req.tier === 'deep' || req.json;
    b.reasoning_effort = hard ? 'medium' : 'low';
    b.max_tokens += hard ? 4000 : 1000;
    // The shared persona says EfAi runs on open-source models; that is not true for this answer.
    b.messages = b.messages.map((m, i) => (i === 0 && m.role === 'system' ? { ...m, content: m.content + NOTE } : m));
  },
  readError,
});
module.exports.nextPacificMidnight = nextPacificMidnight;
module.exports.readError = readError;
