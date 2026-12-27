'use strict';
// POST /v1/chat — protocol v1, unchanged for clients: JSON {text, modelRole} for structured tasks,
// otherwise SSE events meta → delta… → done, or error. Model choice and failover: lib/router.
const crypto = require('crypto');
const C = require('../lib/core');
const R = require('../lib/router/aiRouter');
const store = require('../lib/router/store');

store.use(C.kvPipeline);

async function readBody(req) {
  if (req.body && typeof req.body === 'object') return { body: req.body, size: Buffer.byteLength(JSON.stringify(req.body)) };
  if (typeof req.body === 'string') return { body: JSON.parse(req.body), size: Buffer.byteLength(req.body) };
  return { body: null, size: 0 };
}

// The same user sending the same request while it is still being answered (double click, resend
// on a flaky connection) gets RATE_LIMITED instead of a second model call. Per instance.
const inFlight = new Set();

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

  const dupKey = subject + ':' + crypto.createHash('sha256').update(JSON.stringify(b)).digest('base64url').slice(0, 22);
  if (inFlight.has(dupKey)) return C.sendError(res, 429, 'RATE_LIMITED', 'The same request is already being answered', 5);
  inFlight.add(dupKey);

  const task = b.task || 'chat';
  const json = C.STRUCTURED.has(task);
  const stream = b.stream !== false && !json;
  // A document or the user's own notes make the request sensitive: never sent to providers that
  // train on free-tier prompts.
  const sensitive = !!b.attachment || (Array.isArray(b.memory) && b.memory.length > 0);
  // Set by Vercel's edge from the caller's address; used only for provider region rules, never logged.
  const country = String(req.headers['x-vercel-ip-country'] || '').toUpperCase();

  const client = new AbortController();
  res.on('close', () => { if (!res.writableFinished) client.abort(); });
  let open = false;
  const sse = (event, data) => res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
  const sink = {
    start(meta) {
      open = true;
      res.status(200);
      res.setHeader('Content-Type', 'text/event-stream; charset=utf-8');
      res.setHeader('Cache-Control', 'no-cache, no-transform');
      res.setHeader('X-Accel-Buffering', 'no');
      sse('meta', meta);
    },
    delta(text) { sse('delta', { text }); },
    done(info) { sse('done', { finishReason: info.finishReason || 'stop' }); res.end(); },
    error(code, message) { sse('error', { code, message }); res.end(); },
    complete(text, modelRole) { C.sendJson(res, { text, modelRole }); },
    fail([status, code, message, retry]) { C.sendError(res, status, code, message, retry); },
    aborted() { if (open) res.end(); else if (!res.writableEnded) res.end(); },
  };
  try {
    await R.routeChat({ messages: C.buildMessages(b), tier: b.tier || 'fast', task, json, stream, sensitive, country, signal: client.signal }, sink);
  } catch (e) {
    console.log('route crash ' + R.mask(String(e && e.name)));
    if (open) { if (!res.writableEnded) sink.error('UPSTREAM_UNAVAILABLE', 'The answer was interrupted.'); }
    else if (!res.writableEnded) C.sendError(res, 503, 'UPSTREAM_UNAVAILABLE', 'The AI provider is temporarily unavailable.');
  } finally {
    inFlight.delete(dupKey);
  }
};
