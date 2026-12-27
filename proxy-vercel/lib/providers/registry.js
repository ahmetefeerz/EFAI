'use strict';
// Provider registry: which adapters exist, and which of them may be called right now.
//
// A provider is active only when the operator set its key as an environment variable and its data
// policy is allowed. Excluded from defaults on purpose: providers that need a payment card, are
// non-commercial only (Cohere), need no key (no abuse control) or require national ID verification.
// NVIDIA NIM's free API access is for development and prototyping, so its models count as paid
// (usable only with ALLOW_PAID_MODELS=true). Cloudflare Workers AI has a real free daily allocation
// on the free plan (requests beyond it fail instead of being billed).
const { createAdapter } = require('./openaiCompat');
const env = require('./env');

const ADAPTERS = {
  groq: require('./groq'),
  gemini: require('./gemini'),
  openrouter: require('./openrouter'),
  nvidia: createAdapter({
    name: 'nvidia', label: 'NVIDIA NIM',
    baseUrl: () => 'https://integrate.api.nvidia.com/v1',
    key: () => env.get('NVIDIA_API_KEY'),
    isFreeModel: () => false,
  }),
  cloudflare: createAdapter({
    name: 'cloudflare', label: 'Cloudflare Workers AI',
    baseUrl: () => {
      const id = env.get('CLOUDFLARE_ACCOUNT_ID');
      return /^[a-f0-9]{32}$/.test(id) ? `https://api.cloudflare.com/client/v4/accounts/${id}/ai/v1` : '';
    },
    key: () => env.get('CLOUDFLARE_API_TOKEN'),
    isFreeModel: () => env.get('CLOUDFLARE_PLAN', 'free') !== 'paid',
  }),
};

// Tests swap adapters for mocks; production never calls this.
const overrides = new Map();
const adapter = (name) => overrides.get(name) || ADAPTERS[name] || null;
function setAdapter(name, a) { if (a) overrides.set(name, a); else overrides.delete(name); }

const allowTraining = () => env.flag('ALLOW_TRAINING_PROVIDERS');

/** "gemini:gemini-x" → { provider: 'gemini', model: 'gemini-x' }; a bare id (or unknown prefix) is Groq. */
function parseRef(ref) {
  const i = ref.indexOf(':');
  if (i > 0) {
    const p = ref.slice(0, i);
    if (ADAPTERS[p]) return { provider: p, model: ref.slice(i + 1) };
  }
  return { provider: 'groq', model: ref };
}

/** Why a provider cannot be used now, or null when it can. Never reveals key values. */
function inactiveReason(name) {
  const a = adapter(name);
  if (!a) return 'unknown';
  if (!a.configured()) return name === 'gemini' && env.get('GEMINI_API_KEY') && !env.get('GEMINI_TIER') ? 'tier_not_declared' : 'not_configured';
  if (a.trainsOnFreePrompts && !allowTraining()) return 'training_not_allowed';
  return null;
}
const active = (name) => inactiveReason(name) === null;

/** The provider's own free check (account tier, ":free" ids). The model registry adds per-model status. */
function isFree(provider, model) { const a = adapter(provider); return !!a && a.isFreeModel(model); }

const activeProviders = () => Object.keys(ADAPTERS).filter(active);
const names = () => Object.keys(ADAPTERS);

/** Configured key values, for masking anything that is ever logged. */
function secrets() {
  return ['GROQ_API_KEY', 'GEMINI_API_KEY', 'OPENROUTER_API_KEY', 'NVIDIA_API_KEY', 'CLOUDFLARE_API_TOKEN', 'SERVER_SECRET', 'ROUTER_ADMIN_TOKEN']
    .map((k) => env.get(k)).filter((v) => v.length >= 8);
}

module.exports = { ADAPTERS, CATALOG: ADAPTERS, adapter, setAdapter, parseRef, active, inactiveReason, isFree, activeProviders, allowTraining, names, secrets };
