'use strict';
const C = require('../lib/core');
const S = require('../lib/speech');
const R = require('../lib/report');
const PV = require('../lib/providers');

module.exports = async (req, res) => {
  if (C.cors(req, res)) return;
  const roles = {};
  for (const r of ['fast', 'deep', 'structured', 'fallback']) roles[r] = C.roleAvailable(r);
  res.setHeader('Cache-Control', 'no-store');
  return C.sendJson(res, {
    ok: true, configured: C.configured(), roles, paidRoutingEnabled: C.CONFIG.allowPaid, speech: C.configured() && S.speechConfigured(),
    // Yes/no only (never values or lengths): lets the operator see which variable is missing.
    checks: {
      groqKeySet: !!C.CONFIG.groqKey, serverSecretLongEnough: C.CONFIG.secret.length >= 32,
      azureSpeechKeySet: !!S.SPEECH.key, azureSpeechRegionValid: /^[a-z0-9]+$/.test(S.SPEECH.region),
      reportsStoreSet: R.reportsConfigured(),
      // Names of providers with a key set (never keys); training providers only if allowed.
      activeProviders: PV.activeProviders(),
    },
    serverVersion: C.SERVER_VERSION, protocolVersion: C.PROTOCOL_VERSION,
  });
};
