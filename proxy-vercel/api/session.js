'use strict';
const C = require('../lib/core');

module.exports = async (req, res) => {
  if (C.cors(req, res)) return;
  if (req.method !== 'POST') return C.sendError(res, 405, 'BAD_REQUEST', 'POST only');
  if (!C.configured()) return C.sendError(res, 503, 'NOT_CONFIGURED', 'The server has no AI provider configured');
  const hour = Math.floor(Date.now() / 3600000);
  if (await C.incr(`s:${C.clientIp(req)}:${hour}`, 3700) > C.CONFIG.sessionsPerIpHour) return C.sendError(res, 429, 'RATE_LIMITED', 'Too many sessions', 600);
  let b = req.body;
  try { if (typeof b === 'string') b = JSON.parse(b); } catch (e) { b = null; }
  const id = b && typeof b.installId === 'string' ? b.installId : '';
  if (id.length < 16 || id.length > C.LIMITS.MAX_INSTALL_ID_CHARS) return C.sendError(res, 400, 'BAD_REQUEST', 'Invalid install id');
  return C.sendJson(res, C.issueToken(id));
};
