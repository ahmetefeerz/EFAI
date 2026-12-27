'use strict';
// Shared shapes for provider adapters (JSDoc only, no build step).
//
// Every adapter turns its provider's API into one internal format:
//   open(req) -> { status, rate, stream: true, events() }   events yields {type:'delta',text} … {type:'end',finishReason,usage}
//             -> { status, rate, stream: false, text, usage, finishReason }
// and every failure into a ProviderError with a normalized `kind`.

/**
 * @typedef {object} ChatRequest
 * @property {string} model            provider's own model id
 * @property {{role:string,content:string}[]} messages
 * @property {boolean} stream
 * @property {boolean} json            ask for one JSON object
 * @property {'fast'|'deep'} tier
 * @property {number} maxTokens
 * @property {boolean} sensitive       request carries a document or personal notes
 * @property {AbortSignal} signal      aborted by the router on timeout or when the client leaves
 */

/**
 * @typedef {object} RateInfo  Values a provider reported in its own response headers ("verified").
 * @property {{limit?:number,remaining?:number,resetAt?:number,window?:string}} [requests]
 * @property {{limit?:number,remaining?:number,resetAt?:number,window?:string}} [tokens]
 * @property {'model'|'provider'} [scope]  provider = the limit is shared by all of this provider's models
 */

// Normalized failure kinds. `cool` says how the router treats the model/provider afterwards.
const KINDS = {
  rate_limit: 'HTTP 429: quota or rate limit',
  auth: 'HTTP 401: key missing, wrong or revoked',
  forbidden: 'HTTP 403: plan, region or access restriction',
  payment: 'HTTP 402: credits needed',
  timeout: 'HTTP 408 or no first token in time',
  server: 'HTTP 5xx',
  network: 'connection failed',
  not_found: 'model does not exist (any more)',
  too_large: 'request larger than the model accepts',
  bad_request: 'HTTP 400 for this provider',
  stream_interrupted: 'stream ended before the provider finished',
  bad_output: 'empty or invalid answer',
  aborted: 'the user left or cancelled',
};

class ProviderError extends Error {
  /**
   * @param {keyof KINDS} kind
   * @param {{status?:number, retryAfterMs?:number|null, scope?:'model'|'provider', rate?:RateInfo|null, untilMs?:number|null, reason?:string|null}} [o]
   */
  constructor(kind, o = {}) {
    super(KINDS[kind] || kind);
    this.name = 'ProviderError';
    this.kind = kind;
    this.status = o.status == null ? 0 : o.status;
    this.retryAfterMs = o.retryAfterMs == null ? null : o.retryAfterMs;
    this.untilMs = o.untilMs == null ? null : o.untilMs; // absolute reset time when the provider gave one
    this.scope = o.scope || null;
    this.rate = o.rate || null;
    this.reason = o.reason || null; // fixed code from a known list, safe to log
  }
}

/** HTTP status (+ error body, never logged) → normalized kind. */
function classify(status, body = '') {
  const b = String(body).toLowerCase();
  if (status === 429) return 'rate_limit';
  if (status === 401) return 'auth';
  if (status === 402) return 'payment';
  if (status === 403) return 'forbidden';
  if (status === 404) return 'not_found';
  if (status === 408) return 'timeout';
  if (status === 413) return 'too_large';
  if (status >= 500) return 'server';
  if (status === 400 || status === 422) {
    if (/model[_ ]not[_ ]found|does not exist|decommissioned|not a valid model|no endpoints found|unknown model|is not supported/.test(b)) return 'not_found';
    if (/context[_ ]length|too many tokens|maximum context|reduce the length|request too large/.test(b)) return 'too_large';
    if (/resource_exhausted|quota/.test(b)) return 'rate_limit';
    return 'bad_request';
  }
  return 'server';
}

/** "2m59.56s", "7.66s", "120ms", "1h2m", "37s" → milliseconds (null if unreadable). */
function parseDuration(v) {
  const s = String(v == null ? '' : v).trim();
  if (!s) return null;
  if (/^\d+(\.\d+)?$/.test(s)) return Math.round(parseFloat(s) * 1000);
  const re = /(\d+(?:\.\d+)?)(ms|h|m|s)/g;
  let ms = 0, any = false, m;
  while ((m = re.exec(s))) { any = true; ms += parseFloat(m[1]) * ({ ms: 1, s: 1000, m: 60000, h: 3600000 })[m[2]]; }
  return any ? Math.round(ms) : null;
}

const header = (h, k) => (h && typeof h.get === 'function' ? h.get(k) : h ? h[k.toLowerCase()] : null);
const num = (v) => { const n = Number(v); return v != null && v !== '' && Number.isFinite(n) ? n : undefined; };

/** Retry-After in seconds or as an HTTP date → milliseconds. */
function retryAfterMs(h, now = Date.now()) {
  const v = header(h, 'retry-after');
  if (v == null || v === '') return null;
  const n = parseFloat(v);
  if (Number.isFinite(n) && /^\s*\d/.test(v)) return Math.max(0, Math.round(n * 1000));
  const t = Date.parse(v);
  return Number.isFinite(t) ? Math.max(0, t - now) : null;
}

module.exports = { KINDS, ProviderError, classify, parseDuration, retryAfterMs, header, num };
