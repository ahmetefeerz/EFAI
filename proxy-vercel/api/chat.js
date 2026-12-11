'use strict';
const C = require('../lib/core');

async function readBody(req) {
  if (req.body && typeof req.body === 'object') return { body: req.body, size: Buffer.byteLength(JSON.stringify(req.body)) };
  if (typeof req.body === 'string') return { body: JSON.parse(req.body), size: Buffer.byteLength(req.body) };
  return { body: null, size: 0 };
}

module.exports = async (req, res) => {
  if (C.cors(req, res)) return;
  if (req.method !== 'POST') return C.sendError(res, 405, 'BAD_REQUEST', 'POST only');
  const auth = String(req.headers.authorization || '');
  const subject = C.verifyToken(auth.startsWith('Bearer ') ? auth.slice(7).trim() : '');
  if (!subject) return C.sendError(res, 401, 'UNAUTHORIZED', 'Session missing or expired');

  const ip = C.clientIp(req), minute = Math.floor(Date.now() / 60000), day = new Date().toISOString().slice(0, 10);
  const [nIp, nUser] = await Promise.all([C.incr(`ip:${ip}:${minute}`, 90), C.incr(`u:${subject}:${minute}`, 90)]);
  if (nIp > C.CONFIG.ipPerMinute || nUser > C.CONFIG.perMinute) return C.sendError(res, 429, 'RATE_LIMITED', 'Too many requests', 60);

  let parsed;
  try { parsed = await readBody(req); } catch (e) { return C.sendError(res, 400, 'BAD_REQUEST', 'Malformed request'); }
  if (parsed.size > C.CONFIG.maxBodyBytes) return C.sendError(res, 413, 'PAYLOAD_TOO_LARGE', 'Request too large');
  const b = parsed.body;
  const bad = C.validate(b);
  if (bad) return C.sendError(res, 400, 'BAD_REQUEST', bad);
  if (!C.configured()) return C.sendError(res, 503, 'NOT_CONFIGURED', 'The server has no AI provider configured');

  const [nUserDay, nDay] = await Promise.all([C.incr(`ud:${subject}:${day}`, 90000), C.incr(`day:${day}`, 90000)]);
  if (nUserDay > C.CONFIG.perUserDay || nDay > C.CONFIG.dailyBudget) return C.sendError(res, 429, 'RATE_LIMITED', 'Daily limit reached', 3600);

  const tier = b.tier || 'fast', task = b.task || 'chat';
  const structured = C.STRUCTURED.has(task);
  const stream = b.stream !== false && !structured;
  const messages = C.buildMessages(b);
  const list = C.candidates(tier, task);
  if (!list.length) return C.sendError(res, 503, 'NO_MODEL_AVAILABLE', 'No allowed model is configured');

  let last = [503, 'UPSTREAM_UNAVAILABLE', 'The AI provider is temporarily unavailable.', null];
  for (const c of list) {
    const t0 = Date.now();
    const ctl = new AbortController();
    const timer = setTimeout(() => ctl.abort(), C.CONFIG.timeoutMs);
    let up;
    try { up = await C.callUpstream(c, C.upstreamBody(c, messages, { stream, json: structured, tier }), ctl.signal); }
    catch (e) { clearTimeout(timer); C.logCall(stream ? 'stream' : 'complete', c, 0, t0); last = C.mapUpstreamFailure(0); continue; }
    if (!up.ok) {
      clearTimeout(timer);
      try { await up.text(); } catch (e) { /* drain; never log: it may echo the prompt */ }
      C.logCall(stream ? 'stream' : 'complete', c, up.status, t0);
      last = C.mapUpstreamFailure(up.status, C.retryAfterOf(up));
      if (up.status === 400 || up.status === 413) break; // the request itself is the problem
      continue; // 429 / 5xx / auth on this model: try the next candidate
    }

    if (!stream) {
      let text = '';
      try { const j = await up.json(); text = (j.choices && j.choices[0] && j.choices[0].message && j.choices[0].message.content) || ''; }
      catch (e) { text = ''; }
      clearTimeout(timer);
      C.logCall('complete', c, 200, t0);
      if (!text.trim()) { last = [502, 'UPSTREAM_UNAVAILABLE', 'Empty answer', null]; continue; }
      if (structured) {
        const s = text.indexOf('{'), e = text.lastIndexOf('}');
        try { JSON.parse(text.slice(s, e + 1)); } catch (err) { console.log(`structured output rejected role=${c.role}`); last = [502, 'UPSTREAM_UNAVAILABLE', 'The model returned an invalid object', null]; continue; }
        text = text.slice(s, e + 1);
      }
      return C.sendJson(res, { text, modelRole: c.role });
    }

    // Streaming: translate the provider's SSE into EfAi's meta/delta/done/error events.
    res.status(200);
    res.setHeader('Content-Type', 'text/event-stream; charset=utf-8');
    res.setHeader('Cache-Control', 'no-cache, no-transform');
    res.setHeader('X-Accel-Buffering', 'no');
    const sse = (event, data) => res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
    sse('meta', { modelRole: c.role });
    const reader = up.body.getReader();
    const dec = new TextDecoder();
    let buf = '', ok = true;
    req.on('close', () => ctl.abort());
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        buf += dec.decode(value, { stream: true });
        let nl;
        while ((nl = buf.indexOf('\n')) >= 0) {
          const line = buf.slice(0, nl).trim(); buf = buf.slice(nl + 1);
          if (!line.startsWith('data:')) continue;
          const data = line.slice(5).trim();
          if (!data || data === '[DONE]') continue;
          let obj; try { obj = JSON.parse(data); } catch (e) { continue; }
          if (obj.error) { ok = false; break; }
          const delta = obj.choices && obj.choices[0] && obj.choices[0].delta && obj.choices[0].delta.content;
          if (delta) sse('delta', { text: delta });
        }
        if (!ok) break;
      }
    } catch (e) { ok = false; }
    clearTimeout(timer);
    C.logCall('stream', c, ok ? 200 : 502, t0);
    if (ok) sse('done', { finishReason: 'stop' });
    else sse('error', { code: 'UPSTREAM_UNAVAILABLE', message: 'The answer was interrupted.' });
    return res.end();
  }
  const [status, code, message, retry] = last;
  return C.sendError(res, status, code, message, retry);
};
