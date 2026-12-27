'use strict';
// The one place model ids live. When a provider renames or retires a model, change it here (or
// override a role with MODELS_FAST / MODELS_DEEP / MODELS_STRUCTURED / MODELS_FALLBACK, comma
// separated "provider:model" refs; a bare id means Groq).
//
// Scores are 1–3 and only rank candidates: speed (latency), quality (reasoning), turkish (answer
// quality in Turkish, our main language). docLimits are what the provider's documentation states
// for the free tier; the router treats them as estimates and prefers values the provider reports
// in its own responses. `verified` is the date the entry was checked against official docs.
const PV = require('../providers/registry');
const env = require('../providers/env');

const ROLES = ['fast', 'deep', 'structured', 'fallback'];

// Groq's page has two tables; these are the "Free Plan Limits" rows.
const GROQ_DOC = { rpm: 10, rpd: 100, tpm: 8000, tpd: 200000, scope: 'organisation, per model', source: 'console.groq.com/docs/rate-limits; exact values on the account limits page' };
const OPENROUTER_DOC = { rpm: 20, rpd: 50, scope: 'account, shared by all :free models (1000/day after 10 credits bought)', source: 'openrouter.ai/docs/api-reference/limits' };
const GEMINI_DOC = { scope: 'project, per model', source: 'ai.google.dev/gemini-api/docs/rate-limits: values only in AI Studio' };

/** @type {object[]} order = tie-break preference */
const MODELS = [
  // Fast chat: Qwen first (first token 240-290 ms live). gpt-oss-20b explained only 2 of 10 less common
  // Turkish words correctly and invented 4 (live, 2026-12-27), so it is the backup.
  { ref: 'groq:qwen/qwen3.8-27b', free: true, stream: true, json: true, context: 131072, maxOutput: 32768, roles: ['fast', 'fallback', 'structured'], speed: 3, quality: 2, turkish: 3, docLimits: GROQ_DOC, verified: '2026-12-27' },
  { ref: 'groq:openai/gpt-oss-20b', free: true, stream: true, json: true, context: 131072, maxOutput: 65536, roles: ['fast', 'fallback'], speed: 3, quality: 2, turkish: 1, docLimits: GROQ_DOC, verified: '2026-12-27' },
  { ref: 'groq:openai/gpt-oss-120b', free: true, stream: true, json: true, context: 131072, maxOutput: 65536, roles: ['deep', 'structured'], speed: 2, quality: 3, turkish: 2, docLimits: GROQ_DOC, verified: '2026-12-27' },
  // Gemini: free only with a free-tier key (GEMINI_TIER=free); Carbon and Neon are paid-only, so they are not listed.
  { ref: 'gemini:gemini-helium', free: true, stream: true, json: true, context: 1048576, maxOutput: 65536, roles: ['deep', 'structured', 'fast'], speed: 2, quality: 3, turkish: 3, docLimits: GEMINI_DOC, verified: '2026-12-27' },
  { ref: 'gemini:gemini-3.8-flash', free: true, stream: true, json: true, context: 1048576, maxOutput: 65536, roles: ['fast', 'deep', 'structured'], speed: 3, quality: 3, turkish: 3, docLimits: GEMINI_DOC, verified: '2026-12-27' },
  { ref: 'gemini:gemini-3.1-flash-lite', free: true, stream: true, json: true, context: 1048576, maxOutput: 65536, roles: ['fast', 'fallback'], speed: 3, quality: 2, turkish: 2, docLimits: GEMINI_DOC, verified: '2026-12-27' },
  // OpenRouter ":free" models from the public catalog (openrouter.ai/api/v1/models, 2026-12-27).
  { ref: 'openrouter:z-ai/glm-5.3:free', free: true, stream: true, json: true, context: 1048576, maxOutput: 65536, roles: ['deep', 'structured', 'fallback'], speed: 1, quality: 3, turkish: 2, docLimits: OPENROUTER_DOC, verified: '2026-12-27' },
  { ref: 'openrouter:google/gemma-4-31b-it:free', free: true, stream: true, json: true, context: 262144, maxOutput: 32768, roles: ['fast', 'fallback', 'structured'], speed: 2, quality: 2, turkish: 3, docLimits: OPENROUTER_DOC, verified: '2026-12-27' },
  { ref: 'openrouter:google/gemma-4-26b-a4b-it:free', free: true, stream: true, json: true, context: 262144, maxOutput: 32768, roles: ['fast', 'fallback'], speed: 3, quality: 2, turkish: 2, docLimits: OPENROUTER_DOC, verified: '2026-12-27' },
];

const DEFAULT_META = { free: false, stream: true, json: true, context: 32768, maxOutput: 4096, speed: 2, quality: 2, turkish: 1, docLimits: null, verified: null, unlisted: true };

const byRef = new Map(MODELS.map((m) => [m.ref, m]));

/** Canonical ref: always "provider:model". */
function canon(ref) { const { provider, model } = PV.parseRef(ref); return `${provider}:${model}`; }

/**
 * Metadata for a ref. A model the registry does not list (operator added it with MODELS_*) is
 * free only if its provider's own rule says so (Groq/Cloudflare free plan, OpenRouter ":free").
 */
function meta(ref) {
  const r = canon(ref);
  const { provider, model } = PV.parseRef(r);
  const known = byRef.get(r);
  if (known) return { ...known, provider, model };
  return { ...DEFAULT_META, ref: r, provider, model, roles: [], free: provider !== 'gemini' && PV.isFree(provider, model) };
}

/** Refs for a role: the operator's MODELS_<ROLE> list if set, else every registry model that lists the role. */
function roleRefs(role) {
  const override = env.list('MODELS_' + role.toUpperCase());
  if (override.length) return override.map(canon);
  return MODELS.filter((m) => m.roles.includes(role)).map((m) => m.ref);
}

/** Every ref the router may consider, in registry order, then operator additions. */
function allRefs() {
  const seen = new Set();
  for (const m of MODELS) seen.add(m.ref);
  for (const role of ROLES) for (const r of roleRefs(role)) seen.add(r);
  return [...seen];
}

// ---------------------------------------------------------------- OpenRouter catalog check
// The public model list (no key) says which ":free" ids still exist and are still priced at 0.
// Fetched in the background at most every 6 hours; until it arrives, the ":free" id rule applies.
const catalog = { loadedAt: 0, free: null, pending: null, error: null };
const CATALOG_TTL = 6 * 3600 * 1000;

function refreshCatalog(fetchImpl = globalThis.fetch, now = Date.now()) {
  if (catalog.pending || (catalog.loadedAt && now - catalog.loadedAt < CATALOG_TTL)) return catalog.pending;
  const ctl = new AbortController();
  const t = setTimeout(() => ctl.abort(), 4000);
  catalog.pending = fetchImpl('https://openrouter.ai/api/v1/models', { signal: ctl.signal })
    .then((r) => (r.ok ? r.json() : Promise.reject(new Error('status ' + r.status))))
    .then((j) => {
      const free = new Set();
      for (const m of (j && j.data) || []) {
        const p = m.pricing || {};
        if (String(m.id).endsWith(':free') && Number(p.prompt) === 0 && Number(p.completion) === 0) free.add(m.id);
      }
      if (free.size) { catalog.free = free; catalog.loadedAt = Date.now(); catalog.error = null; }
    })
    .catch((e) => { catalog.error = String(e && e.message || e).slice(0, 80); catalog.loadedAt = Date.now() - CATALOG_TTL + 10 * 60000; })
    .finally(() => { clearTimeout(t); catalog.pending = null; });
  return catalog.pending;
}

/** False only when the catalog is loaded and the model is missing from it or no longer free. */
function stillFreeOnOpenRouter(model) { return !catalog.free || catalog.free.has(model); }
function setCatalog(ids) { catalog.free = ids ? new Set(ids) : null; catalog.loadedAt = ids ? Date.now() : 0; }

module.exports = { ROLES, MODELS, meta, canon, roleRefs, allRefs, refreshCatalog, stillFreeOnOpenRouter, setCatalog, catalog };
