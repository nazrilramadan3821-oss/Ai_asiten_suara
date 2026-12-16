import { createHmac, randomBytes, scryptSync, timingSafeEqual } from 'node:crypto';
import { HttpError } from './errors.js';

const TOKEN_TTL_MS = 30 * 24 * 3600 * 1000;

const safeEqual = (a, b) => {
  const x = Buffer.from(a), y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
};

export function hashPassword(password, salt = randomBytes(16).toString('hex')) {
  return `${salt}:${scryptSync(password, salt, 32).toString('hex')}`;
}

export function checkPassword(password, stored) {
  return safeEqual(hashPassword(password, stored.split(':')[0]), stored);
}

const sign = (payload, secret) => createHmac('sha256', secret).update(payload).digest('base64url');

export function makeToken(user, secret, now = Date.now()) {
  const payload = Buffer.from(JSON.stringify({ u: user, e: now + TOKEN_TTL_MS })).toString('base64url');
  return `${payload}.${sign(payload, secret)}`;
}

export function readToken(token, secret, now = Date.now()) {
  const [payload, mac] = String(token || '').split('.');
  if (!payload || !mac || !safeEqual(mac, sign(payload, secret))) throw new HttpError(401, 'Sesi tidak valid. Silakan masuk lagi.');
  const { u, e } = JSON.parse(Buffer.from(payload, 'base64url').toString());
  if (e < now) throw new HttpError(401, 'Sesi berakhir. Silakan masuk lagi.');
  return u;
}

export function safeInvite(given, expected) {
  return safeEqual(String(given || ''), expected);
}

export class RateLimiter {
  constructor(max, windowMs) {
    this.max = max;
    this.windowMs = windowMs;
    this.hits = new Map();
  }

  check(key) {
    const now = Date.now();
    if (this.hits.size > 10000) this.hits.clear();
    const list = (this.hits.get(key) || []).filter((t) => now - t < this.windowMs);
    if (list.length >= this.max) throw new HttpError(429, 'Terlalu banyak permintaan. Coba lagi sebentar.');
    list.push(now);
    this.hits.set(key, list);
  }
}
