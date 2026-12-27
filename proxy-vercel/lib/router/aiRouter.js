'use strict';
// AI router: picks a free model for each request from live state, and fails over between
// independent providers before the first token reaches the user.
//
// For each request:
//  1. plan   – every model that may serve the role (fast/deep/structured/fallback) is filtered:
//              provider key set and data policy allowed, model free (paid never by default),
//              JSON/streaming support, context large enough, not resting after failures, quota not
//              used up (provider-reported numbers). The rest are ranked by fit for the tier
//              (speed for Fast, reasoning for Deep), Turkish quality, recent error rate, measured
//              first-token latency and quota pressure.
//  2. run    – at most ROUTER_MAX_ATTEMPTS models are tried, inside one time budget. A model gets
//              a first-token deadline; failing it (or any error before the first token) moves on
//              to the next model, so the user sees one answer from one model. Once text has been
//              sent, the model is never switched: a break mid-answer ends the stream with an
//              `error` event (never `done`), so clients keep it as an interrupted answer.
//  3. learn  – outcomes update health (latency, error rate, rest periods with exponential backoff
//              and jitter, honouring Retry-After and reset headers) and quota (verified headers vs
//              local estimates).
const PV = require('../providers/registry');
const T = require('../providers/types');
const env = require('../providers/env');
const MR = require('./modelRegistry');
const H = require('./health');
const Q = require('./quota');
const F = require('./failover');
const store = require('./store');

const clamp = (v, lo, hi, d) => (Number.isFinite(v) ? Math.min(hi, Math.max(lo, v)) : d);
function cfg() {
  const n = (k, d) => Number(env.get(k, String(d)));
  return {
    allowPaid: env.flag('ALLOW_PAID_MODELS'),
    paid: new Set(env.list('PAID_MODELS')),
    maxAttempts: clamp(n('ROUTER_MAX_ATTEMPTS', 5), 1, 8, 5),
    firstTokenMs: { fast: clamp(n('ROUTER_FIRST_TOKEN_MS_FAST', 15000), 2000, 55000, 15000), deep: clamp(n('ROUTER_FIRST_TOKEN_MS_DEEP', 30000), 2000, 55000, 30000) },
    idleMs: clamp(n('ROUTER_IDLE_MS', 25000), 2000, 55000, 25000),
    budgetMs: clamp(n('ROUTER_BUDGET_MS', n('UPSTREAM_TIMEOUT_MS', 55000)), 5000, 58000, 55000),
    maxAnswerTokens: clamp(n('MAX_ANSWER_TOKENS', 1200), 64, 8192, 1200),
  };
}

const STRUCTURED = new Set(['plan', 'quiz', 'flashcards', 'ideas', 'story', 'avatar']);
function rolesFor(tier, task) {
  if (STRUCTURED.has(task)) return ['structured', 'deep', 'fast', 'fallback'];
  if (tier === 'deep') return ['deep', 'fast', 'fallback'];
  return ['fast', 'fallback', 'deep'];
}
// A healthy model meant for the job comes before a stronger one meant for another; repeated errors,
// slowness and a nearly used-up quota (up to 22 points together) can still reverse that.
const ROLE_WEIGHT = [14, 5, 2, 0];

/** Free under every rule we know: registry, the provider's account tier, the operator's PAID_MODELS, OpenRouter's live catalog. */
function isFreeRef(m) {
  if (!m.free || !PV.isFree(m.provider, m.model)) return false;
  if (m.provider === 'openrouter' && !MR.stillFreeOnOpenRouter(m.model)) return false;
  const c = cfg();
  return !c.paid.has(m.ref) && !c.paid.has(m.model);
}
function usable(ref) {
  const m = MR.meta(ref);
  if (!PV.active(m.provider)) return false;
  return cfg().allowPaid || isFreeRef(m);
}

const secretOk = () => env.get('SERVER_SECRET').length >= 32;
const configured = () => secretOk() && MR.ROLES.some((r) => MR.roleRefs(r).some(usable));
const roleAvailable = (role) => configured() && MR.roleRefs(role).some(usable);

/**
 * Ranked candidates for one request, plus what was left out and why (for the soonest retry time).
 * @param {{tier:string, task:string, json:boolean, stream:boolean, sensitive:boolean, tokens:number}} q
 */
function plan(q, now = Date.now()) {
  const c = cfg();
  const speedFirst = q.tier !== 'deep' && !q.json;
  const out = [], skipped = [], seen = new Set();
  rolesFor(q.tier, q.task).forEach((role, ri) => {
    const refs = MR.roleRefs(role);
    refs.forEach((ref, i) => {
      if (seen.has(ref)) return;
      seen.add(ref);
      const m = MR.meta(ref);
      const a = PV.adapter(m.provider);
      let why = null;
      if (!a || !PV.active(m.provider)) why = 'provider_inactive';
      else if (!c.allowPaid && !isFreeRef(m)) why = 'not_free';
      else if (q.sensitive && a.trainsOnFreePrompts) why = 'privacy';
      else if (a.blocksCountry && a.blocksCountry(q.country)) why = 'region';
      else if (q.json && !m.json) why = 'no_json';
      else if (q.stream && !m.stream) why = 'no_stream';
      else if (q.tokens + c.maxAnswerTokens > m.context) why = 'context';
      if (why) { skipped.push({ ref, why }); return; }
      const resting = H.restingUntil(ref, m.provider, now);
      if (resting) { skipped.push({ ref, why: 'resting', until: resting }); return; }
      const quota = Q.check(ref, m.provider, q.tokens + c.maxAnswerTokens, m.docLimits, now);
      if (!quota.ok) { skipped.push({ ref, why: 'quota', until: quota.until }); return; }
      const h = H.view(ref);
      let score = ROLE_WEIGHT[ri] + (speedFirst ? m.speed * 3 + m.quality : m.quality * 3 + m.speed) + m.turkish * 1.5 + (refs.length - i) * 0.25;
      if (h) {
        score -= h.errRate * 8;
        if (speedFirst && h.firstTokenMs != null) score -= Math.min(10, h.firstTokenMs / 1400);
      }
      score -= quota.pressure * 4;
      out.push({ ref, provider: m.provider, model: m.model, role, meta: m, score, quota });
    });
  });
  out.sort((x, y) => y.score - x.score);
  return { candidates: out, skipped };
}

// ---------------------------------------------------------------- logging (metadata only, masked)

function mask(s) {
  let t = String(s);
  for (const k of PV.secrets()) t = t.split(k).join('***');
  return t;
}
function log(fields) {
  const line = Object.entries(fields).filter(([, v]) => v != null && v !== '').map(([k, v]) => `${k}=${v}`).join(' ');
  console.log(mask('route ' + line));
}

// ---------------------------------------------------------------- run

/**
 * Answer one chat request through the best available model.
 * @param {{messages:object[], tier:string, task:string, json:boolean, stream:boolean, sensitive:boolean, signal?:AbortSignal, startedAt?:number}} inp
 * @param {{start(m:object):void, delta(t:string):void, done(i:object):void, error(code:string,msg:string):void, complete(text:string, role:string):void, fail(e:any[]):void, aborted?():void}} sink
 * @param {{fetch?:Function}} [deps]
 */
async function routeChat(inp, sink, deps = {}) {
  const c = cfg();
  const startedAt = inp.startedAt || Date.now();
  const deadline = startedAt + c.budgetMs;
  if (PV.active('openrouter')) MR.refreshCatalog(deps.catalogFetch || deps.fetch);
  await store.sync();

  const tokens = Q.estimateTokens(inp.messages);
  const { candidates, skipped } = plan({ tier: inp.tier, task: inp.task, json: inp.json, stream: inp.stream, sensitive: inp.sensitive, country: inp.country, tokens });
  if (!candidates.length) {
    const waits = skipped.filter((s) => s.until).map((s) => s.until - Date.now());
    log({ result: 'no_candidate', tier: inp.tier, task: inp.task, skipped: skipped.map((s) => s.why).join(',') });
    return sink.fail(F.clientError([], waits.length ? Math.max(1000, Math.min(...waits)) : null));
  }

  const errors = [], touched = [];
  try {
    return await run();
  } finally {
    await store.save(touched);
  }

  async function run() {
    let attempts = 0;
    const left = candidates.slice(), failed = {};
    while (left.length && attempts < c.maxAttempts) {
      // Best score first, but after a failure prefer the provider that failed least: models of one
      // provider often share the limit that was just hit.
      const fewest = Math.min(...left.map((k) => failed[k.provider] || 0));
      const cand = left.splice(left.findIndex((k) => (failed[k.provider] || 0) === fewest), 1)[0];
      if (inp.signal && inp.signal.aborted) return sink.aborted && sink.aborted();
      if (deadline - Date.now() < 3000) break;
      if (H.restingUntil(cand.ref, cand.provider) > Date.now()) continue; // its provider failed earlier in this request
      attempts++;
      touched.push(cand.ref, 'p:' + cand.provider);
      const r = await attempt(cand, inp, sink, { c, deadline, tokens, attempt: attempts }, deps);
      if (r.ok || r.committed) return;
      if (r.err.kind === 'aborted') return sink.aborted && sink.aborted();
      errors.push({ kind: r.err.kind, waitMs: r.waitMs });
      failed[cand.provider] = (failed[cand.provider] || 0) + 1;
    }
    if (!errors.length) {
      const waits = candidates.map((k) => H.restingUntil(k.ref, k.provider) - Date.now()).filter((v) => v > 0);
      return sink.fail(F.clientError([], waits.length ? Math.min(...waits) : null));
    }
    return sink.fail(F.clientError(errors));
  }
}

async function attempt(cand, inp, sink, ctx, deps) {
  const { c, deadline, tokens } = ctx;
  const a = PV.adapter(cand.provider);
  const ctl = new AbortController();
  const onAbort = () => ctl.abort({ kind: 'aborted' });
  if (inp.signal) { if (inp.signal.aborted) onAbort(); else inp.signal.addEventListener('abort', onAbort, { once: true }); }
  const left = () => Math.max(1000, deadline - Date.now());
  let timer = setTimeout(() => ctl.abort({ kind: 'timeout' }), Math.min(inp.json || inp.tier === 'deep' ? c.firstTokenMs.deep : c.firstTokenMs.fast, left()));
  const t0 = Date.now();
  let committed = false, it = null, ttft = null;
  Q.noteRequest(cand.ref, tokens + c.maxAnswerTokens);
  try {
    const h = await a.open({ model: cand.model, messages: inp.messages, stream: inp.stream, json: inp.json, tier: inp.tier, maxTokens: c.maxAnswerTokens, sensitive: inp.sensitive, signal: ctl.signal }, deps.fetch);
    Q.recordRate(cand.ref, cand.provider, h.rate);
    if (!h.stream) {
      clearTimeout(timer);
      let text = String(h.text || '');
      if (!text.trim()) throw new T.ProviderError('bad_output', { status: h.status });
      if (inp.json) {
        const s = text.indexOf('{'), e = text.lastIndexOf('}');
        try { JSON.parse(text.slice(s, e + 1)); } catch (err) { throw new T.ProviderError('bad_output', { status: h.status }); }
        text = text.slice(s, e + 1);
      }
      const ms = Date.now() - t0;
      H.recordSuccess(cand.ref, cand.provider, { latencyMs: ms, firstTokenMs: ms, status: h.status });
      log({ result: 'ok', mode: 'complete', provider: cand.provider, model: cand.model, role: cand.role, attempt: ctx.attempt, ms, in: h.usage && h.usage.promptTokens, out: h.usage && h.usage.completionTokens });
      sink.complete(text, cand.role);
      return { ok: true };
    }
    it = h.events()[Symbol.asyncIterator]();
    let first = null;
    while (!first) {
      const n = await it.next();
      if (n.done) throw new T.ProviderError('stream_interrupted', { status: h.status });
      if (n.value.type === 'delta') first = n.value;
      else if (n.value.type === 'end') throw new T.ProviderError('bad_output', { status: h.status });
    }
    ttft = Date.now() - t0;
    clearTimeout(timer);
    // From here on the answer belongs to this model.
    sink.start({ modelRole: cand.role });
    committed = true;
    sink.delta(first.text);
    const idle = () => { clearTimeout(timer); timer = setTimeout(() => ctl.abort({ kind: 'timeout' }), Math.min(c.idleMs, left())); };
    idle();
    let end = null;
    while (!end) {
      const n = await it.next();
      if (n.done) throw new T.ProviderError('stream_interrupted', { status: h.status });
      if (n.value.type === 'delta') { sink.delta(n.value.text); idle(); } else if (n.value.type === 'end') end = n.value;
    }
    clearTimeout(timer);
    const ms = Date.now() - t0;
    H.recordSuccess(cand.ref, cand.provider, { latencyMs: ms, firstTokenMs: ttft, status: h.status });
    log({ result: 'ok', mode: 'stream', provider: cand.provider, model: cand.model, role: cand.role, attempt: ctx.attempt, ttftMs: ttft, ms, finish: end.finishReason, in: end.usage && end.usage.promptTokens, out: end.usage && end.usage.completionTokens });
    sink.done({ finishReason: end.finishReason || 'stop' });
    return { ok: true };
  } catch (e) {
    clearTimeout(timer);
    let err = e instanceof T.ProviderError ? e : new T.ProviderError('server');
    if (ctl.signal.aborted && !(e instanceof T.ProviderError && (e.kind === 'timeout' || e.kind === 'aborted'))) err = new T.ProviderError(ctl.signal.reason && ctl.signal.reason.kind === 'timeout' ? 'timeout' : 'aborted');
    if (err.rate) Q.recordRate(cand.ref, cand.provider, err.rate);
    const cool = H.recordFailure(cand.ref, cand.provider, err);
    const now = Date.now();
    log({ result: err.kind, status: err.status || null, reason: err.reason, provider: cand.provider, model: cand.model, role: cand.role, attempt: ctx.attempt, ms: now - t0, ttftMs: ttft, committed: committed || null, restSec: cool.until ? Math.ceil((cool.until - now) / 1000) : null, restScope: cool.until ? cool.scope : null });
    if (committed) {
      if (err.kind === 'aborted') { if (sink.aborted) sink.aborted(); } else sink.error('UPSTREAM_UNAVAILABLE', 'The answer was interrupted.');
    }
    return { ok: false, err, committed, waitMs: cool.until ? cool.until - now : err.retryAfterMs };
  } finally {
    if (inp.signal) inp.signal.removeEventListener('abort', onAbort);
    if (it && it.return) { try { await it.return(); } catch (e) { /* closed */ } }
    if (!ctl.signal.aborted) ctl.abort({ kind: 'done' });
  }
}

/** Operator view (no keys, no prompts): providers, models with health and quota, catalog state. */
function diagnostics(now = Date.now()) {
  const hs = H.snapshot(now), qs = Q.snapshot(now);
  return {
    providers: PV.names().map((p) => ({ name: p, active: PV.active(p), inactiveReason: PV.inactiveReason(p), health: hs.providers[p] || null })),
    models: MR.allRefs().map((ref) => {
      const m = MR.meta(ref);
      return {
        ref, roles: MR.ROLES.filter((r) => MR.roleRefs(r).includes(ref)), free: isFreeRef(m), usable: usable(ref), unlisted: !!m.unlisted,
        context: m.context, maxOutput: m.maxOutput, stream: m.stream, json: m.json, verified: m.verified,
        health: hs.models[ref] || null,
        quota: { verified: qs.verified[ref] || qs.verified['p:' + m.provider] || null, estimatedThisInstance: qs.estimatedThisInstance[ref] || null, documented: m.docLimits },
      };
    }),
    openrouterCatalog: { loaded: !!MR.catalog.free, freeModels: MR.catalog.free ? MR.catalog.free.size : null, ageMin: MR.catalog.loadedAt ? Math.round((now - MR.catalog.loadedAt) / 60000) : null, error: MR.catalog.error },
    settings: (({ allowPaid, maxAttempts, firstTokenMs, idleMs, budgetMs }) => ({ allowPaid, maxAttempts, firstTokenMs, idleMs, budgetMs }))(cfg()),
  };
}

module.exports = { routeChat, plan, configured, roleAvailable, usable, isFreeRef, rolesFor, diagnostics, mask, STRUCTURED, cfg };
