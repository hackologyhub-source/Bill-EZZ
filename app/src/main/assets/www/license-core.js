/* Billezz Pro licence core. Shared by the app (browser) and the Key Generator (Node).
   Key = 16-byte payload + 64-byte ECDSA P-256 signature, written in Crockford Base32 (128 characters).
   The app only holds the PUBLIC key, so keys cannot be made without the generator's private key. */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory();
  else root.BPLic = factory();
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';
  const ALPHA = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
  const EPOCH = Date.UTC(2024, 0, 1) / 864e5;
  const PLAN_NAMES = { 1: 'Pro', 2: 'Premium', 3: 'Max' };
  const PLATFORM_BITS = { android: 1, windows: 2, web: 4 };
  const ALG = { name: 'ECDSA', namedCurve: 'P-256' };

  function subtle() {
    if (typeof globalThis !== 'undefined' && globalThis.crypto && globalThis.crypto.subtle) return globalThis.crypto.subtle;
    if (typeof require === 'function') return require('crypto').webcrypto.subtle;
    throw new Error('Secure crypto is not available in this window');
  }

  function b32enc(bytes) {
    let bits = 0, val = 0, out = '';
    for (const b of bytes) {
      val = (val << 8) | b; bits += 8;
      while (bits >= 5) { out += ALPHA[(val >>> (bits - 5)) & 31]; bits -= 5; }
      val &= (1 << bits) - 1;
    }
    if (bits > 0) out += ALPHA[(val << (5 - bits)) & 31];
    return out;
  }
  function b32dec(str) {
    let bits = 0, val = 0; const out = [];
    for (const ch of str) {
      const i = ALPHA.indexOf(ch); if (i < 0) return null;
      val = (val << 5) | i; bits += 5;
      if (bits >= 8) { out.push((val >>> (bits - 8)) & 255); bits -= 8; }
      val &= (1 << bits) - 1;
    }
    return new Uint8Array(out);
  }
  const clean = s => String(s || '').toUpperCase().replace(/[\s\-_]/g, '').replace(/O/g, '0').replace(/[IL]/g, '1');

  /* ---- days ---- */
  const dayNum = (y, m, d) => Math.round(Date.UTC(y, m - 1, d) / 864e5) - EPOCH;
  const todayNum = () => { const n = new Date(); return dayNum(n.getFullYear(), n.getMonth() + 1, n.getDate()); };
  const dayFromStr = s => { const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(s)); if (!m) throw new Error('Bad date'); return dayNum(+m[1], +m[2], +m[3]); };
  const dateStr = n => new Date((n + EPOCH) * 864e5).toISOString().slice(0, 10);

  /* ---- device id ---- */
  async function sha256(str) { return new Uint8Array(await subtle().digest('SHA-256', new TextEncoder().encode(str))); }
  async function deviceId(seed) {
    const h = await sha256('BPDEV|' + seed), s = b32enc(h.slice(0, 7)).slice(0, 10);
    return s.slice(0, 5) + '-' + s.slice(5);
  }
  async function dev32(id) {
    const h = await sha256('DEV|' + clean(id)), v = new DataView(h.buffer).getUint32(0) >>> 0;
    return v || 1;
  }

  /* ---- payload / key ---- */
  function buildPayload(o) {
    const p = new Uint8Array(16), v = new DataView(p.buffer);
    v.setUint8(0, 1); v.setUint8(1, o.plan); v.setUint8(2, o.platforms); v.setUint8(3, o.users);
    v.setUint16(4, o.issue); v.setUint16(6, o.days || 0); v.setUint32(8, o.device32 || 0); v.setUint32(12, o.serial || 0);
    return p;
  }
  function encodeKey(payload, sig) {
    const all = new Uint8Array(80); all.set(payload, 0); all.set(sig, 16);
    return 'BP1-' + b32enc(all).match(/.{8}/g).join('-');
  }
  function parseKey(str) {
    let s = clean(str);
    if (s.length === 131 && s.startsWith('BP1')) s = s.slice(3);
    if (s.length !== 128) return null;
    const b = b32dec(s);
    return b && b.length === 80 ? { payload: b.slice(0, 16), sig: b.slice(16) } : null;
  }
  function readPayload(p) {
    const v = new DataView(p.buffer, p.byteOffset, 16), issue = v.getUint16(4), days = v.getUint16(6);
    const plan = v.getUint8(1);
    return {
      version: v.getUint8(0), plan, planName: PLAN_NAMES[plan] || '?', platforms: v.getUint8(2), users: v.getUint8(3),
      issue, issueDate: dateStr(issue), days, expires: days ? issue + days : 0, expiresDate: days ? dateStr(issue + days) : '',
      device32: v.getUint32(8), deviceBound: v.getUint32(8) !== 0, serial: v.getUint32(12)
    };
  }

  /* ---- sign / verify ---- */
  async function generateKeyPair() {
    const kp = await subtle().generateKey(ALG, true, ['sign', 'verify']);
    const priv = await subtle().exportKey('jwk', kp.privateKey), pub = await subtle().exportKey('jwk', kp.publicKey);
    return { privateJwk: priv, publicJwk: { kty: 'EC', crv: 'P-256', x: pub.x, y: pub.y } };
  }
  async function sign(payload, privateJwk) {
    const k = await subtle().importKey('jwk', privateJwk, ALG, false, ['sign']);
    return new Uint8Array(await subtle().sign({ name: 'ECDSA', hash: 'SHA-256' }, k, payload));
  }
  async function fingerprint(pub) {
    const h = await sha256('PUB|' + pub.x + pub.y);
    return Array.from(h.slice(0, 6)).map(b => b.toString(16).padStart(2, '0')).join('').toUpperCase().match(/.{4}/g).join('-');
  }
  async function verify(keyStr, pubJwk, ctx) {
    ctx = ctx || {};
    const bad = (code, msg, info) => ({ ok: false, code, msg, info: info || null });
    const parsed = parseKey(keyStr);
    if (!parsed) return bad('format', 'That does not look like a Billezz Pro licence key.');
    if (!pubJwk || !pubJwk.x) return bad('nopub', 'This copy of the app has no licence public key.');
    let good = false;
    try {
      const k = await subtle().importKey('jwk', { kty: 'EC', crv: 'P-256', x: pubJwk.x, y: pubJwk.y, ext: true }, ALG, false, ['verify']);
      good = await subtle().verify({ name: 'ECDSA', hash: 'SHA-256' }, k, parsed.sig, parsed.payload);
    } catch (e) { return bad('crypto', 'Licence check is not available in this window (' + e.message + ').'); }
    if (!good) return bad('sig', 'This key is not valid. Check for typing mistakes, or ask for a new key.');
    const info = readPayload(parsed.payload);
    if (info.version !== 1 || !PLAN_NAMES[info.plan]) return bad('format', 'This key is from a newer version. Please update the app.', info);
    const today = ctx.today != null ? ctx.today : todayNum();
    if (ctx.platform && !(info.platforms & PLATFORM_BITS[ctx.platform])) return bad('platform', 'This key is not for ' + ({ android: 'Android', windows: 'Windows', web: 'the web version' }[ctx.platform]) + '.', info);
    if (info.deviceBound && ctx.dev32 != null && info.device32 !== ctx.dev32) return bad('device', 'This key was made for a different device. Send us this device\'s ID to get a new key.', info);
    if (info.issue > today + 1) return bad('notyet', 'This key starts on ' + info.issueDate + '. Check the date on this device.', info);
    if (info.days && today >= info.expires) return bad('expired', 'This key expired on ' + info.expiresDate + '.', info);
    return { ok: true, code: 'ok', msg: '', info };
  }

  return { ALPHA, PLAN_NAMES, PLATFORM_BITS, b32enc, b32dec, clean, dayNum, todayNum, dayFromStr, dateStr, deviceId, dev32,
           buildPayload, encodeKey, parseKey, readPayload, generateKeyPair, sign, verify, fingerprint };
});
