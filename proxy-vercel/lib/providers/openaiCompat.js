'use strict';
// One adapter for every provider that speaks the OpenAI chat-completions protocol (Groq, Gemini's
// OpenAI endpoint, OpenRouter, NVIDIA NIM, Cloudflare Workers AI). Provider files only describe
// what differs: base URL, key, extra headers/body fields, how they report limits and errors.
//
// Nothing here logs: error bodies may echo the prompt, so they are read only to classify the error.
const T = require('./types');

const MAX_ERROR_BODY = 4096;

/**
 * @param {object} spec
 * @param {string} spec.name
 * @param {string} spec.label
 * @param {() => string} spec.baseUrl
 * @param {() => string} spec.key
 * @param {boolean} [spec.trainsOnFreePrompts]
 * @param {(model:string) => boolean} [spec.isFreeModel]
 * @param {(req:object) => object} [spec.headers]
 * @param {(body:object, req:object) => void} [spec.tweakBody]
 * @param {(headers:Headers, status:number) => object|null} [spec.readRate]
 * @param {(status:number, body:string, headers:Headers, now:number) => object|null} [spec.readError]
 * @param {(fetchImpl?:Function) => Function} [spec.fetch]
 */
function createAdapter(spec) {
  const configured = () => !!(spec.key() && spec.baseUrl());

  function body(req) {
    const b = { model: req.model, messages: req.messages, stream: !!req.stream, max_tokens: req.maxTokens, temperature: req.json ? 0.4 : 0.7 };
    if (req.json) b.response_format = { type: 'json_object' };
    if (spec.tweakBody) spec.tweakBody(b, req);
    return b;
  }

  async function open(req, fetchImpl = globalThis.fetch) {
    const now = Date.now();
    let res;
    try {
      res = await fetchImpl(spec.baseUrl().replace(/\/+$/, '') + '/chat/completions', {
        method: 'POST',
        headers: { authorization: 'Bearer ' + spec.key(), 'content-type': 'application/json', ...(spec.headers ? spec.headers(req) : {}) },
        body: JSON.stringify(body(req)),
        signal: req.signal,
      });
    } catch (e) {
      throw abortedOr(req.signal, new T.ProviderError('network'));
    }
    const rate = spec.readRate ? safe(() => spec.readRate(res.headers, res.status)) : null;
    if (!res.ok) {
      let text = '';
      try { text = (await res.text()).slice(0, MAX_ERROR_BODY); } catch (e) { /* drained */ }
      const kind = T.classify(res.status, text);
      const hint = (spec.readError && safe(() => spec.readError(res.status, text, res.headers, now))) || {};
      const after = T.retryAfterMs(res.headers, now);
      throw new T.ProviderError(hint.kind || kind, {
        status: res.status, rate: hint.rate || rate, scope: hint.scope, reason: hint.reason,
        retryAfterMs: hint.retryAfterMs != null ? hint.retryAfterMs : after,
        untilMs: hint.untilMs != null ? hint.untilMs : null,
      });
    }
    if (!req.stream) {
      let j;
      try { j = await res.json(); } catch (e) { throw abortedOr(req.signal, new T.ProviderError('bad_output', { status: res.status })); }
      const c = j && j.choices && j.choices[0];
      return { status: res.status, rate, stream: false, text: (c && c.message && c.message.content) || '', finishReason: (c && c.finish_reason) || null, usage: usageOf(j) };
    }
    if (!res.body) throw new T.ProviderError('bad_output', { status: res.status });
    return { status: res.status, rate, stream: true, events: () => events(res.body, req.signal) };
  }

  return { name: spec.name, label: spec.label, trainsOnFreePrompts: !!spec.trainsOnFreePrompts, isFreeModel: spec.isFreeModel || (() => true), blocksCountry: spec.blocksCountry || (() => false), configured, body, open, keyValue: spec.key };
}

/**
 * Reads an OpenAI-style SSE body. The stream counts as finished only when the provider says so
 * ([DONE] or a finish_reason); a body that just stops is an interruption, never a complete answer.
 */
async function* events(stream, signal) {
  const reader = stream.getReader();
  const dec = new TextDecoder();
  let buf = '', finishReason = null, done = false, usage = null;
  const handle = (line) => {
    if (!line.startsWith('data:')) return null;
    const data = line.slice(5).trim();
    if (!data) return null;
    if (data === '[DONE]') { done = true; return null; }
    let obj;
    try { obj = JSON.parse(data); } catch (e) { return null; }
    if (obj.error) throw new T.ProviderError(T.classify(Number(obj.error.code) || 500, JSON.stringify(obj.error)) === 'rate_limit' ? 'rate_limit' : 'stream_interrupted');
    const u = usageOf(obj);
    if (u) usage = u;
    const c = obj.choices && obj.choices[0];
    if (c && c.finish_reason) finishReason = c.finish_reason;
    return (c && c.delta && c.delta.content) || null;
  };
  try {
    for (;;) {
      let r;
      try { r = await reader.read(); } catch (e) { throw abortedOr(signal, new T.ProviderError('stream_interrupted')); }
      if (r.done) break;
      buf += dec.decode(r.value, { stream: true });
      let nl;
      while ((nl = buf.search(/\r?\n|\r/)) >= 0) {
        const line = buf.slice(0, nl);
        buf = buf.slice(nl + (buf[nl] === '\r' && buf[nl + 1] === '\n' ? 2 : 1));
        const text = handle(line.trim());
        if (text) yield { type: 'delta', text };
      }
      if (done) break;
    }
    buf += dec.decode();
    if (buf.trim()) { const text = handle(buf.trim()); if (text) yield { type: 'delta', text }; }
  } finally {
    try { reader.releaseLock(); } catch (e) { /* already released */ }
  }
  if (!done && !finishReason) throw abortedOr(signal, new T.ProviderError('stream_interrupted'));
  yield { type: 'end', finishReason: finishReason || 'stop', usage };
}

function usageOf(j) {
  const u = j && (j.usage || (j.x_groq && j.x_groq.usage));
  if (!u) return null;
  const n = (v) => (Number.isFinite(Number(v)) ? Number(v) : undefined);
  return { promptTokens: n(u.prompt_tokens), completionTokens: n(u.completion_tokens), totalTokens: n(u.total_tokens) };
}

/** A failure caused by our own abort (timeout or the user leaving) is reported as that, not as a provider fault. */
function abortedOr(signal, err) {
  if (signal && signal.aborted) {
    const why = signal.reason && signal.reason.kind;
    return new T.ProviderError(why === 'timeout' ? 'timeout' : 'aborted');
  }
  return err;
}

function safe(fn) { try { return fn(); } catch (e) { return null; } }

module.exports = { createAdapter, events, usageOf };
