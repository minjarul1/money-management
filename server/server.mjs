#!/usr/bin/env node
// Money Manager sync server: accounts with emailed (or texted) login codes, one synced copy of each
// person's data, and the web dashboard. Zero dependencies: needs only Node.js 22.13+ (built-in SQLite).
//
//   node server.mjs            then open http://localhost:8080
//
// Settings come from environment variables or a `.env` file next to this script (see .env.example).

import http from 'node:http';
import https from 'node:https';
import net from 'node:net';
import tls from 'node:tls';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';

const here = path.dirname(fileURLToPath(import.meta.url));
if (fs.existsSync(path.join(here, '.env'))) process.loadEnvFile(path.join(here, '.env'));
const env = process.env;

export const config = {
  port: Number(env.PORT || 8080),
  host: env.HOST || '0.0.0.0',
  dataDir: path.resolve(here, env.DATA_DIR || 'data'),
  name: env.SERVER_NAME || 'Money Manager',
  smtp: env.SMTP_HOST ? {
    host: env.SMTP_HOST,
    port: Number(env.SMTP_PORT || 587),
    user: env.SMTP_USER || '',
    pass: env.SMTP_PASS || '',
    from: env.MAIL_FROM || env.SMTP_USER,
  } : null,
  // Optional SMS gateway for phone login: a URL with {to} and {text}, e.g. BulkSMSBD / SSL Wireless.
  smsUrl: env.SMS_URL || '',
  smsBody: env.SMS_BODY || '', // if set, POST this body (with {to} {text}) to SMS_URL instead of GET
  // Without SMTP, codes are printed in this console so you can still sign in on your own server.
  devCodes: env.DEV_CODES ? env.DEV_CODES === '1' : !env.SMTP_HOST,
  allowSignup: env.ALLOW_SIGNUP !== '0',
  tls: env.TLS_CERT && env.TLS_KEY ? { cert: fs.readFileSync(env.TLS_CERT), key: fs.readFileSync(env.TLS_KEY) } : null,
  maxBody: 30 * 1024 * 1024,
};

const CODE_MINUTES = 10;
const CODE_TRIES = 5;
const RESEND_SECONDS = 60;
const SESSION_DAYS = 180;

// ---------------------------------------------------------------- database

fs.mkdirSync(config.dataDir, { recursive: true });
const db = new DatabaseSync(path.join(config.dataDir, 'money-manager.db'));
db.exec(`
  PRAGMA journal_mode = WAL;
  CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY, v TEXT NOT NULL);
  CREATE TABLE IF NOT EXISTS users(
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    email TEXT UNIQUE, phone TEXT UNIQUE, created INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS codes(
    target TEXT PRIMARY KEY, hash TEXT NOT NULL, expires INTEGER NOT NULL,
    tries INTEGER NOT NULL DEFAULT 0, sent INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS sessions(
    hash TEXT PRIMARY KEY, user_id INTEGER NOT NULL, device TEXT NOT NULL DEFAULT '',
    created INTEGER NOT NULL, used INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS snapshots(
    user_id INTEGER PRIMARY KEY, version INTEGER NOT NULL, updated INTEGER NOT NULL, data TEXT NOT NULL);
`);
let secret = db.prepare('SELECT v FROM meta WHERE k = ?').get('secret')?.v;
if (!secret) {
  secret = crypto.randomBytes(32).toString('hex');
  db.prepare('INSERT INTO meta(k, v) VALUES (?, ?)').run('secret', secret);
}
export const closeDb = () => db.close();
const hmac = (s) => crypto.createHmac('sha256', secret).update(s).digest('hex');
const now = () => Date.now();

// ---------------------------------------------------------------- identifiers

export function normEmail(s) {
  const e = String(s || '').trim().toLowerCase();
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(e) && e.length <= 200 ? e : null;
}

/** Bangladesh numbers in any common form → +8801XXXXXXXXX. Other countries need a leading +. */
export function normPhone(s) {
  let p = String(s || '').replace(/[\s\-()]/g, '');
  if (/^01\d{9}$/.test(p)) p = '+88' + p;
  else if (/^8801\d{9}$/.test(p)) p = '+' + p;
  return /^\+\d{8,15}$/.test(p) ? p : null;
}

// ---------------------------------------------------------------- sending codes

function smtpSend(to, subject, text) {
  const c = config.smtp;
  return new Promise((resolve, reject) => {
    let sock = c.port === 465 ? tls.connect(c.port, c.host, { servername: c.host }) : net.connect(c.port, c.host);
    let buf = '';
    let waiting = null;
    const timer = setTimeout(() => fail(new Error('SMTP timeout')), 20000);
    const fail = (e) => { clearTimeout(timer); sock.destroy(); reject(e); };
    // A reply is complete at its first line that starts with "NNN " (multi-line replies use "NNN-").
    const check = () => {
      if (!waiting) return;
      const lines = buf.split('\r\n');
      for (let i = 0; i < lines.length - 1; i++) {
        if (/^\d{3} /.test(lines[i])) {
          const reply = lines.slice(0, i + 1).join('\r\n');
          buf = lines.slice(i + 1).join('\r\n');
          const w = waiting; waiting = null; w(reply); return;
        }
      }
    };
    const onData = (d) => { buf += d.toString('utf8'); check(); };
    const expect = (code, reply) => { if (!reply.startsWith(String(code))) throw new Error('SMTP: ' + reply.trim().split('\r\n').pop()); };
    const read = () => new Promise((r) => { waiting = r; check(); });
    const cmd = async (line, code) => { sock.write(line + '\r\n'); expect(code, await read()); };
    sock.on('data', onData);
    sock.on('error', fail);

    (async () => {
      expect(220, await read());
      const hello = 'EHLO money-manager';
      sock.write(hello + '\r\n'); let ehlo = await read(); expect(250, ehlo);
      if (c.port !== 465 && /STARTTLS/i.test(ehlo)) {
        await cmd('STARTTLS', 220);
        sock.removeListener('data', onData);
        sock = tls.connect({ socket: sock, servername: c.host });
        sock.on('data', onData); sock.on('error', fail);
        await new Promise((r) => sock.once('secureConnect', r));
        sock.write(hello + '\r\n'); expect(250, await read());
      }
      if (c.user) {
        await cmd('AUTH LOGIN', 334);
        await cmd(Buffer.from(c.user).toString('base64'), 334);
        await cmd(Buffer.from(c.pass).toString('base64'), 235);
      }
      const from = c.from.includes('<') ? c.from.match(/<(.+)>/)[1] : c.from;
      await cmd(`MAIL FROM:<${from}>`, 250);
      await cmd(`RCPT TO:<${to}>`, 250);
      await cmd('DATA', 354);
      const msg = [
        `From: ${c.from.includes('<') ? c.from : `${config.name} <${c.from}>`}`,
        `To: <${to}>`,
        `Subject: =?UTF-8?B?${Buffer.from(subject).toString('base64')}?=`,
        `Date: ${new Date().toUTCString()}`,
        `Message-ID: <${crypto.randomUUID()}@money-manager>`,
        'MIME-Version: 1.0',
        'Content-Type: text/plain; charset=UTF-8',
        'Content-Transfer-Encoding: base64',
        '',
        Buffer.from(text).toString('base64').replace(/.{76}/g, '$&\r\n'),
        '.',
      ].join('\r\n');
      await cmd(msg, 250);
      sock.write('QUIT\r\n');
      clearTimeout(timer); sock.end(); resolve();
    })().catch(fail);
  });
}

async function smsSend(to, text) {
  const fill = (t, enc) => t.replaceAll('{to}', enc(to.replace(/^\+/, ''))).replaceAll('{text}', enc(text));
  const url = fill(config.smsUrl, encodeURIComponent);
  const res = config.smsBody
    ? await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: fill(config.smsBody, encodeURIComponent) })
    : await fetch(url);
  if (!res.ok) throw new Error('SMS gateway answered ' + res.status);
}

const phoneEnabled = () => Boolean(config.smsUrl) || config.devCodes;

async function deliver(target, code) {
  const text = `Your ${config.name} code is ${code}. It works for ${CODE_MINUTES} minutes. If you did not ask for it, ignore this message.`;
  const isEmail = target.includes('@');
  if (isEmail && config.smtp) return smtpSend(target, `${code} is your ${config.name} code`, text);
  if (!isEmail && config.smsUrl) return smsSend(target, text);
  // No mail/SMS service configured: show the code to whoever runs this server.
  console.log(`[code] ${target}: ${code}  (set SMTP_HOST${isEmail ? '' : ' / SMS_URL'} to send it instead)`);
}

// ---------------------------------------------------------------- rate limits (in memory)

const hits = new Map();
function limited(key, max, windowMs) {
  const t = now();
  const list = (hits.get(key) || []).filter((x) => t - x < windowMs);
  if (list.length >= max) { hits.set(key, list); return true; }
  list.push(t); hits.set(key, list); return false;
}
setInterval(() => { const t = now(); for (const [k, v] of hits) if (v.every((x) => t - x > 3600e3)) hits.delete(k); }, 600e3).unref();

// ---------------------------------------------------------------- API

class HttpError extends Error { constructor(status, code, extra) { super(code); this.status = status; this.extra = extra; } }

function target(body) {
  if (body.email != null) {
    const e = normEmail(body.email); if (!e) throw new HttpError(400, 'bad_email'); return e;
  }
  if (body.phone != null) {
    if (!phoneEnabled()) throw new HttpError(400, 'phone_disabled');
    const p = normPhone(body.phone); if (!p) throw new HttpError(400, 'bad_phone'); return p;
  }
  throw new HttpError(400, 'need_email_or_phone');
}

function userFor(t) {
  const col = t.includes('@') ? 'email' : 'phone';
  return db.prepare(`SELECT * FROM users WHERE ${col} = ?`).get(t);
}

function auth(req) {
  const h = req.headers.authorization || '';
  const token = h.startsWith('Bearer ') ? h.slice(7) : null;
  if (!token) throw new HttpError(401, 'signed_out');
  const s = db.prepare('SELECT * FROM sessions WHERE hash = ?').get(hmac(token));
  if (!s || now() - s.used > SESSION_DAYS * 864e5) throw new HttpError(401, 'signed_out');
  if (now() - s.used > 3600e3) db.prepare('UPDATE sessions SET used = ? WHERE hash = ?').run(now(), s.hash);
  const user = db.prepare('SELECT * FROM users WHERE id = ?').get(s.user_id);
  if (!user) throw new HttpError(401, 'signed_out');
  return { user, session: s };
}

const publicUser = (u) => ({ email: u.email, phone: u.phone, created: u.created });

const routes = {
  'GET /api/health': () => ({
    ok: true, app: 'money-manager', name: config.name,
    login: { email: true, phone: phoneEnabled() }, signup: config.allowSignup,
  }),

  'POST /api/auth/start': async (req, body) => {
    const t = target(body);
    const ip = req.socket.remoteAddress || '';
    if (limited('ip:' + ip, 20, 3600e3) || limited('t:' + t, 5, 3600e3)) throw new HttpError(429, 'too_many');
    if (!config.allowSignup && !userFor(t)) throw new HttpError(403, 'signup_closed');
    const old = db.prepare('SELECT sent FROM codes WHERE target = ?').get(t);
    if (old && now() - old.sent < RESEND_SECONDS * 1000) {
      throw new HttpError(429, 'wait', { wait: Math.ceil((RESEND_SECONDS * 1000 - (now() - old.sent)) / 1000) });
    }
    const code = String(crypto.randomInt(0, 1e6)).padStart(6, '0');
    db.prepare('INSERT OR REPLACE INTO codes(target, hash, expires, tries, sent) VALUES (?, ?, ?, 0, ?)')
      .run(t, hmac(t + ':' + code), now() + CODE_MINUTES * 60e3, now());
    try { await deliver(t, code); } catch (e) {
      db.prepare('DELETE FROM codes WHERE target = ?').run(t);
      console.error('[send failed]', e.message);
      throw new HttpError(502, 'send_failed');
    }
    return { sent: true, to: t, minutes: CODE_MINUTES };
  },

  'POST /api/auth/verify': (req, body) => {
    const t = target(body);
    const code = String(body.code || '').replace(/\D/g, '');
    const row = db.prepare('SELECT * FROM codes WHERE target = ?').get(t);
    if (!row || row.expires < now()) throw new HttpError(400, 'code_expired');
    if (row.tries >= CODE_TRIES) { db.prepare('DELETE FROM codes WHERE target = ?').run(t); throw new HttpError(400, 'code_expired'); }
    const ok = code.length === 6 && crypto.timingSafeEqual(Buffer.from(row.hash), Buffer.from(hmac(t + ':' + code)));
    if (!ok) {
      db.prepare('UPDATE codes SET tries = tries + 1 WHERE target = ?').run(t);
      throw new HttpError(400, 'wrong_code', { left: CODE_TRIES - row.tries - 1 });
    }
    db.prepare('DELETE FROM codes WHERE target = ?').run(t);
    let user = userFor(t);
    if (!user) {
      const col = t.includes('@') ? 'email' : 'phone';
      db.prepare(`INSERT INTO users(${col}, created) VALUES (?, ?)`).run(t, now());
      user = userFor(t);
    }
    const token = crypto.randomBytes(32).toString('base64url');
    db.prepare('INSERT INTO sessions(hash, user_id, device, created, used) VALUES (?, ?, ?, ?, ?)')
      .run(hmac(token), user.id, String(body.device || '').slice(0, 80), now(), now());
    return { token, user: publicUser(user) };
  },

  'GET /api/me': (req) => {
    const { user } = auth(req);
    const snap = db.prepare('SELECT version, updated FROM snapshots WHERE user_id = ?').get(user.id);
    return { user: publicUser(user), sync: snap || null };
  },

  'POST /api/logout': (req) => {
    const { session } = auth(req);
    db.prepare('DELETE FROM sessions WHERE hash = ?').run(session.hash);
    return { ok: true };
  },

  'GET /api/data': (req) => {
    const { user } = auth(req);
    const snap = db.prepare('SELECT * FROM snapshots WHERE user_id = ?').get(user.id);
    return snap ? { version: snap.version, updated: snap.updated, data: JSON.parse(snap.data) } : { version: 0, updated: null, data: null };
  },

  // The phone merges the server copy into its own data first, then uploads the result with the version
  // it started from. If another device uploaded in between, it gets 409 and simply syncs again.
  'PUT /api/data': (req, body) => {
    const { user } = auth(req);
    if (!body.data || body.data.app !== 'money-manager') throw new HttpError(400, 'bad_data');
    const cur = db.prepare('SELECT version FROM snapshots WHERE user_id = ?').get(user.id)?.version || 0;
    if (Number(body.base) !== cur) throw new HttpError(409, 'out_of_date', { version: cur });
    const old = db.prepare('SELECT data FROM snapshots WHERE user_id = ?').get(user.id);
    if (old) keepLoanKinds(JSON.parse(old.data), body.data);
    const t = now();
    db.prepare('INSERT OR REPLACE INTO snapshots(user_id, version, updated, data) VALUES (?, ?, ?, ?)')
      .run(user.id, cur + 1, t, JSON.stringify(body.data));
    return { version: cur + 1, updated: t };
  },

  'DELETE /api/account': (req) => {
    const { user } = auth(req);
    db.prepare('DELETE FROM snapshots WHERE user_id = ?').run(user.id);
    db.prepare('DELETE FROM sessions WHERE user_id = ?').run(user.id);
    db.prepare('DELETE FROM users WHERE id = ?').run(user.id);
    return { ok: true };
  },
};

// ---------------------------------------------------------------- HTTP

const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon', '.json': 'application/json', '.webmanifest': 'application/manifest+json' };
const publicDir = path.join(here, 'public');

function send(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', 'Content-Length': Buffer.byteLength(body) });
  res.end(body);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0; const parts = [];
    req.on('data', (c) => { size += c.length; if (size > config.maxBody) { reject(new HttpError(413, 'too_big')); req.destroy(); } else parts.push(c); });
    req.on('end', () => {
      if (!parts.length) return resolve({});
      try { resolve(JSON.parse(Buffer.concat(parts).toString('utf8'))); } catch { reject(new HttpError(400, 'bad_json')); }
    });
    req.on('error', reject);
  });
}

function serveStatic(req, res, urlPath) {
  let file = path.normalize(path.join(publicDir, decodeURIComponent(urlPath)));
  if (!file.startsWith(publicDir)) { res.writeHead(403); return res.end(); }
  if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) file = path.join(publicDir, 'index.html');
  res.writeHead(200, {
    'Content-Type': TYPES[path.extname(file)] || 'application/octet-stream',
    'Cache-Control': 'no-cache', // revalidate, so an updated dashboard shows up at once
    'Content-Security-Policy': "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'",
    'X-Content-Type-Options': 'nosniff', 'Referrer-Policy': 'no-referrer',
  });
  fs.createReadStream(file).pipe(res);
}

export async function handle(req, res) {
  const url = new URL(req.url, 'http://x');
  if (!url.pathname.startsWith('/api/')) {
    if (req.method !== 'GET' && req.method !== 'HEAD') { res.writeHead(405); return res.end(); }
    return serveStatic(req, res, url.pathname);
  }
  const route = routes[`${req.method} ${url.pathname}`];
  if (!route) return send(res, 404, { error: 'not_found' });
  try {
    const body = req.method === 'GET' ? {} : await readBody(req);
    send(res, 200, await route(req, body));
  } catch (e) {
    if (e instanceof HttpError) send(res, e.status, { error: e.message, ...e.extra });
    else { console.error(e); send(res, 500, { error: 'server_error' }); }
  }
}

export function start(port = config.port) {
  const server = config.tls ? https.createServer(config.tls, handle) : http.createServer(handle);
  return new Promise((resolve) => server.listen(port, config.host, () => resolve(server)));
}

if (process.argv[1] && fileURLToPath(import.meta.url) === path.resolve(process.argv[1])) {
  const server = await start();
  const scheme = config.tls ? 'https' : 'http';
  const lan = Object.values((await import('node:os')).networkInterfaces()).flat()
    .filter((i) => i && i.family === 'IPv4' && !i.internal).map((i) => `${scheme}://${i.address}:${server.address().port}`);
  console.log(`${config.name} server running`);
  console.log(`  this computer: ${scheme}://localhost:${server.address().port}`);
  for (const u of lan) console.log(`  your network:  ${u}   <- put this in the phone app`);
  console.log(`  data:          ${config.dataDir}`);
  console.log(`  login codes:   email ${config.smtp ? 'by ' + config.smtp.host : 'shown here (no SMTP set)'}; phone ${config.smsUrl ? 'by SMS gateway' : phoneEnabled() ? 'shown here' : 'off'}`);
}

/**
 * An app older than 0.13 has no loans.kind and uploads borrowed debts without it, which would turn
 * them into money lent (and a newer phone could then text the lender). Rows without a kind keep the
 * kind the server already had for the same loan (same name, amount and creation time).
 */
export function keepLoanKinds(prev, next) {
  const kinds = new Map();
  for (const l of prev?.loans || []) if (l.kind) kinds.set(`${l.name}|${l.amount}|${l.created_ts}`, l.kind);
  for (const l of next?.loans || []) {
    if (l.kind) continue;
    const k = kinds.get(`${l.name}|${l.amount}|${l.created_ts}`);
    if (k) l.kind = k;
  }
}
