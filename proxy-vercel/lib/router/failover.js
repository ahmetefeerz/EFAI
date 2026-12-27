'use strict';
// Failover policy: how long a model (or a whole provider) rests after each kind of failure, and
// which error the client gets when no candidate could answer.
//
// Waits grow exponentially with consecutive failures, with ±20 % jitter so instances do not retry
// in lockstep, and never undercut what the provider asked for (Retry-After, reset headers).

// base wait, cap, and whether the failure says something about the whole provider
const POLICY = {
  rate_limit: { base: 20e3, max: 15 * 60e3, scope: 'model' },
  auth: { base: 30 * 60e3, max: 6 * 3600e3, scope: 'provider' },
  payment: { base: 60 * 60e3, max: 12 * 3600e3, scope: 'provider' },
  forbidden: { base: 30 * 60e3, max: 6 * 3600e3, scope: 'model' },
  not_found: { base: 6 * 3600e3, max: 24 * 3600e3, scope: 'model' },
  timeout: { base: 20e3, max: 5 * 60e3, scope: 'model' },
  server: { base: 10e3, max: 5 * 60e3, scope: 'model' },
  network: { base: 15e3, max: 5 * 60e3, scope: 'provider' },
  stream_interrupted: { base: 10e3, max: 3 * 60e3, scope: 'model' },
  bad_output: { base: 0, max: 60e3, scope: 'model' },
  bad_request: { base: 0, max: 0, scope: 'model' },
  too_large: { base: 0, max: 0, scope: 'model' },
  aborted: { base: 0, max: 0, scope: 'model' },
};

const jitter = (ms, rnd = Math.random) => Math.round(ms * (0.8 + 0.4 * rnd()));

/**
 * @param {{kind:string, retryAfterMs?:number|null, untilMs?:number|null, scope?:string|null}} err
 * @param {number} streak consecutive failures of this model before this one
 * @returns {{scope:'model'|'provider', until:number}} until = 0 means no rest
 */
function cooldownFor(err, streak = 0, now = Date.now(), rnd = Math.random) {
  const p = POLICY[err.kind] || POLICY.server;
  const scope = err.scope || p.scope;
  let ms = p.base ? Math.min(p.max, p.base * 2 ** Math.min(streak, 10)) : 0;
  if (err.kind === 'bad_output' && streak >= 2) ms = 30e3; // one bad answer is noise, three in a row is a pattern
  ms = ms ? jitter(ms, rnd) : 0;
  let until = ms ? now + ms : 0;
  if (err.retryAfterMs != null && err.retryAfterMs > 0) until = Math.max(until, now + err.retryAfterMs);
  if (err.untilMs != null && err.untilMs > now) until = Math.max(until, err.untilMs);
  return { scope, until };
}

/** Failures that are about this request, not the model: nothing to rest. */
const blameless = (kind) => kind === 'aborted' || kind === 'bad_request' || kind === 'too_large';

/** The client-facing error after every attempt failed (same codes as before the router existed). */
function clientError(errors, soonestRetryMs = null) {
  const kinds = new Set(errors.map((e) => e.kind));
  const retryS = (ms) => Math.max(1, Math.ceil(ms / 1000));
  if (!errors.length) {
    if (soonestRetryMs != null) return [429, 'QUOTA_EXHAUSTED', 'The free AI quota is busy or used up. Try again shortly.', retryS(soonestRetryMs)];
    return [503, 'NO_MODEL_AVAILABLE', 'No allowed model is configured', null];
  }
  if (kinds.has('rate_limit')) {
    const waits = errors.filter((e) => e.kind === 'rate_limit').map((e) => e.waitMs).filter((v) => v > 0);
    return [429, 'QUOTA_EXHAUSTED', 'The free AI quota is busy or used up. Try again shortly.', waits.length ? Math.min(retryS(Math.min(...waits)), 3600) : 30];
  }
  if ([...kinds].every((k) => k === 'too_large')) return [413, 'PAYLOAD_TOO_LARGE', 'Request too large for the model.', null];
  if ([...kinds].every((k) => k === 'auth' || k === 'forbidden' || k === 'payment')) return [503, 'UPSTREAM_AUTH', 'The server could not authenticate with the AI provider.', null];
  if (kinds.has('bad_output')) return [502, 'UPSTREAM_UNAVAILABLE', 'The model returned an invalid answer', null];
  return [503, 'UPSTREAM_UNAVAILABLE', 'The AI provider is temporarily unavailable.', null];
}

module.exports = { POLICY, cooldownFor, blameless, clientError, jitter };
