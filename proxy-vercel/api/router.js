'use strict';
// GET /v1/router — operator-only view of the AI router: which providers are active, each model's
// health, rest periods and quota (provider-reported values and this instance's estimates kept
// apart). Needs Authorization: Bearer <ROUTER_ADMIN_TOKEN> (at least 32 characters); without that
// variable the endpoint does not exist. Never returns keys, prompts or answers.
const crypto = require('crypto');
const C = require('../lib/core');
const R = require('../lib/router/aiRouter');
const store = require('../lib/router/store');

store.use(C.kvPipeline);

function allowed(req) {
  const want = String(process.env.ROUTER_ADMIN_TOKEN || '').trim();
  if (want.length < 32) return false;
  const auth = String(req.headers.authorization || '');
  const got = Buffer.from(auth.startsWith('Bearer ') ? auth.slice(7).trim() : '');
  const w = Buffer.from(want);
  return got.length === w.length && crypto.timingSafeEqual(got, w);
}

module.exports = async (req, res) => {
  if (req.method !== 'GET') return C.sendError(res, 405, 'BAD_REQUEST', 'GET only');
  const hour = Math.floor(Date.now() / 3600000);
  if (await C.incr(`adm:${C.clientIp(req)}:${hour}`, 3700) > 60) return C.sendError(res, 429, 'RATE_LIMITED', 'Too many requests', 600);
  if (!allowed(req)) return C.sendError(res, 404, 'BAD_REQUEST', 'Not found');
  await store.sync();
  res.setHeader('Cache-Control', 'no-store');
  return C.sendJson(res, { at: new Date().toISOString(), serverVersion: C.SERVER_VERSION, ...R.diagnostics() });
};
