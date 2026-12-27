'use strict';
// Environment access for adapters. Read on every call so tests (and Vercel) can change values.
const get = (k, d = '') => (process.env[k] === undefined || process.env[k] === '' ? d : String(process.env[k]).trim());
const flag = (k) => get(k, 'false') === 'true';
const list = (k) => get(k).split(',').map((s) => s.trim()).filter(Boolean);
module.exports = { get, flag, list };
