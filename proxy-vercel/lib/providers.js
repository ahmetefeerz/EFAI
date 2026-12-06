'use strict';
// Free-tier, OpenAI-compatible LLM providers the proxy can route to (source: the CC0 list
// github.com/mnfst/awesome-free-llm-apis, checked 2026-12-07). A provider is active only when the
// operator sets its key as an environment variable; models are chosen per role in MODELS_* as
// "provider:model" (a bare model id means Groq). No key or model id is hard-coded for the app.
//
// Excluded on purpose: providers that need a payment card, are non-commercial only (Cohere),
// need no key at all (no abuse control), or require national ID verification.
const env = (k, d = '') => (process.env[k] === undefined || process.env[k] === '' ? d : String(process.env[k]).trim());

const CATALOG = {
  groq: {
    label: 'Groq',
    baseUrl: () => env('GROQ_BASE_URL', 'https://api.groq.com/openai/v1'),
    key: () => env('GROQ_API_KEY'),
    trainsOnFreePrompts: false,
  },
  gemini: {
    label: 'Google Gemini',
    baseUrl: () => 'https://generativelanguage.googleapis.com/v1beta/openai',
    key: () => env('GEMINI_API_KEY'),
    // Google may use free-tier prompts to improve its products: off unless the operator opts in
    // (ALLOW_TRAINING_PROVIDERS=true) and the privacy policy says so.
    trainsOnFreePrompts: true,
  },
  openrouter: {
    label: 'OpenRouter',
    baseUrl: () => 'https://openrouter.ai/api/v1',
    key: () => env('OPENROUTER_API_KEY'),
    trainsOnFreePrompts: false,
    // Only the ":free" variants are free; anything else needs ALLOW_PAID_MODELS=true.
    isFreeModel: (m) => m.endsWith(':free'),
    headers: () => ({ 'x-title': 'EfAi' }),
  },
  nvidia: {
    label: 'NVIDIA NIM',
    baseUrl: () => 'https://integrate.api.nvidia.com/v1',
    key: () => env('NVIDIA_API_KEY'),
    trainsOnFreePrompts: false,
  },
  cloudflare: {
    label: 'Cloudflare Workers AI',
    baseUrl: () => {
      const id = env('CLOUDFLARE_ACCOUNT_ID');
      return /^[a-f0-9]{32}$/.test(id) ? `https://api.cloudflare.com/client/v4/accounts/${id}/ai/v1` : '';
    },
    key: () => env('CLOUDFLARE_API_TOKEN'),
    trainsOnFreePrompts: false,
  },
};

const allowTraining = () => env('ALLOW_TRAINING_PROVIDERS', 'false') === 'true';

/** "gemini:gemini-x" → { provider: 'gemini', model: 'gemini-x' }; a bare id (or unknown prefix) is Groq. */
function parseRef(ref) {
  const i = ref.indexOf(':');
  if (i > 0) {
    const p = ref.slice(0, i);
    if (CATALOG[p]) return { provider: p, model: ref.slice(i + 1) };
  }
  return { provider: 'groq', model: ref };
}

/** True when this provider can be called now: key (and base URL) set, and its data policy allowed. */
function active(name) {
  const p = CATALOG[name];
  if (!p || !p.key() || !p.baseUrl()) return false;
  if (p.trainsOnFreePrompts && !allowTraining()) return false;
  return true;
}

/** Free-tier check on top of the operator's PAID_MODELS list. */
function isFree(provider, model) {
  const p = CATALOG[provider];
  return !(p && p.isFreeModel) || p.isFreeModel(model);
}

const activeProviders = () => Object.keys(CATALOG).filter(active);

module.exports = { CATALOG, parseRef, active, isFree, activeProviders, allowTraining };
